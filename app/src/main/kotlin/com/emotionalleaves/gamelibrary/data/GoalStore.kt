package com.emotionalleaves.gamelibrary.data

import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.Gamify
import com.emotionalleaves.gamelibrary.domain.Goal
import com.emotionalleaves.gamelibrary.domain.Goals

/**
 * Database side of 🎯 Goals: the `goals` table (one row per goal or step; `parent_id` for steps, `pos` for your order,
 * `done_at` once ticked, `next` for the one starred "Next up"). Every write goes through [Db.exec]/[Db.insert] with the
 * table's name first, so Search everything notices it. XP for a finished goal goes through [ProgressStore.award] with
 * the ref `goal:<id>`: once per goal, ever. Unticking never takes XP back, and ticking again never pays twice.
 * Call everything here off the main thread.
 */
class GoalStore(private val db: Db, private val progress: ProgressStore) {

    private fun row(c: android.database.Cursor) = Goal(c.getLong(0), c.getInt(1), if (c.isNull(2)) null else c.getLong(2), c.getString(3),
        c.getInt(4), if (c.isNull(5)) null else c.getLong(5), c.getInt(6) != 0, c.getLong(7))

    private val COLS = "id, appid, parent_id, text, pos, done_at, next, created_at"

    /** One game's goals and steps (done ones too). */
    fun forGame(appid: Int): List<Goal> = db.query("SELECT $COLS FROM goals WHERE appid=?", appid, row = ::row)

    /** Every goal of every game (a small table: what the Goals screen and Today read). */
    fun all(): List<Goal> = db.query("SELECT $COLS FROM goals", row = ::row)

    fun get(id: Long): Goal? = db.one("SELECT $COLS FROM goals WHERE id=?", id, row = ::row)

    /** Each game's one next step, for games that have anything still to do. */
    fun nextUps(): Map<Int, Goal> = all().groupBy { it.appid }.mapNotNull { (a, l) -> Goals.nextUp(l)?.let { a to it } }.toMap()

    /** This game's one next step, if it has one. */
    fun nextUp(appid: Int): Goal? = Goals.nextUp(forGame(appid))

    /**
     * Adds a goal (or a step, under [parentId]) at the end of its list. [next]: star it straight away. Returns the new
     * goal, or null when the text is blank or the goal already has [Goals.MAX_STEPS] steps. A step asked for under a
     * step goes under that step's goal instead (one level only).
     */
    @Synchronized
    fun add(appid: Int, text: String, parentId: Long? = null, next: Boolean = false, now: Long = ProgressStore.now()): Goal? {
        val t = Goals.clean(text) ?: return null
        var parent = parentId?.let { get(it) }
        if (parent != null && parent.parentId != null) parent = get(parent.parentId!!)
        if (parentId != null && parent == null) return null
        val all = forGame(appid)
        if (parent != null && !Goals.canAddStep(all, parent)) return null
        val pos = (all.filter { it.parentId == parent?.id }.maxOfOrNull { it.pos } ?: -1) + 1
        var id = 0L
        db.tx {
            if (next) db.exec("UPDATE goals SET next=0 WHERE appid=? AND next=1", appid)
            id = db.insert("INSERT INTO goals(appid, parent_id, text, pos, done_at, next, created_at) VALUES(?,?,?,?,?,?,?)",
                appid, parent?.id, t, pos, null, if (next) 1 else 0, now)
        }
        return get(id)
    }

    fun edit(id: Long, text: String): Boolean {
        val t = Goals.clean(text) ?: return false
        db.exec("UPDATE goals SET text=? WHERE id=?", t, id)
        return true
    }

    /** Deletes a goal (and its steps). Returns what went, for [restore] (Undo). */
    @Synchronized
    fun delete(id: Long): List<Goal> {
        val gone = db.query("SELECT $COLS FROM goals WHERE id=? OR parent_id=?", id, id, row = ::row)
        if (gone.isEmpty()) return gone
        db.tx { db.exec("DELETE FROM goals WHERE id=? OR parent_id=?", id, id) }
        return gone
    }

    /** Puts back what [delete] took, exactly as it was (same ids, so a finished goal can't pay out again). */
    @Synchronized
    fun restore(rows: List<Goal>) {
        if (rows.isEmpty()) return
        db.tx {
            // Only one star per game: a restored starred goal takes it back.
            rows.firstOrNull { it.next }?.let { db.exec("UPDATE goals SET next=0 WHERE appid=? AND next=1", it.appid) }
            // Goals before their steps.
            rows.sortedBy { if (it.parentId == null) 0 else 1 }.forEach { g ->
                db.exec("INSERT OR REPLACE INTO goals(id, appid, parent_id, text, pos, done_at, next, created_at) VALUES(?,?,?,?,?,?,?,?)",
                    g.id, g.appid, g.parentId, g.text, g.pos, g.doneAt, if (g.next) 1 else 0, g.createdAt)
            }
        }
    }

    /** Saves a new order for siblings (top-level goals, or one goal's steps): positions 0, 1, 2… in [ids]' order. */
    @Synchronized
    fun reorder(ids: List<Long>) {
        if (ids.isEmpty()) return
        db.tx { ids.forEachIndexed { i, id -> db.exec("UPDATE goals SET pos=? WHERE id=?", i, id) } }
    }

    /** Stars [id] as this game's next step (or clears the star with null). One star per game. */
    @Synchronized
    fun setNext(appid: Int, id: Long?) {
        db.tx {
            db.exec("UPDATE goals SET next=0 WHERE appid=? AND next=1", appid)
            if (id != null) db.exec("UPDATE goals SET next=1 WHERE id=? AND appid=? AND done_at IS NULL", id, appid)
        }
    }

    /**
     * Ticks [id] (and what finishes with it, see [Goals.finish]). Pays its XP once ever; a goal finished by its last step
     * pays too. The star moves on to the next open thing. Returns the rewards to celebrate (empty if nothing new) and
     * what changed, for [undo].
     */
    @Synchronized
    fun complete(id: Long, games: Map<Int, GameView>, now: Long = ProgressStore.now()): Completion {
        val before = progress.totalXp()
        val lvl = Gamify.levelFor(before).level
        val none = Completion(Rewards(levelBefore = lvl, levelAfter = lvl), emptyList(), null, null)
        val g = get(id) ?: return none
        val all = forGame(g.appid)
        val f = Goals.finish(all, id)
        if (f.done.isEmpty()) return none
        val finished = f.done + listOfNotNull(f.parentDone)
        val starred = all.firstOrNull { it.next && !it.done }
        val passOn = starred != null && starred.id in finished
        val nextGoal = if (passOn) Goals.nextAfter(all, f.parentDone ?: id)?.takeIf { it.id !in finished } else null
        db.tx {
            finished.forEach { db.exec("UPDATE goals SET done_at=?, next=0 WHERE id=? AND done_at IS NULL", now, it) }
            if (nextGoal != null) db.exec("UPDATE goals SET next=1 WHERE id=?", nextGoal.id)
        }
        val name = games[g.appid]?.name ?: "a game"
        // XP for what you ticked, and for its goal if that finished with it. Steps that finish with their goal pay nothing extra.
        var xp = progress.award(Goals.XP_KIND, Goals.ref(id), Goals.xp(g), g.appid, "Goal in $name: ${g.text}", now)
        f.parentDone?.let { p -> all.firstOrNull { it.id == p }?.let { pg -> xp += progress.award(Goals.XP_KIND, Goals.ref(p), Goals.xp(pg), g.appid, "Goal in $name: ${pg.text}", now) } }
        val r = if (xp > 0) progress.evaluate(games, before + xp) else Rewards()
        r.xp += xp
        r.levelBefore = lvl
        r.levelAfter = progress.level().level
        return Completion(r, finished, if (passOn) starred?.id else null, nextGoal?.id)
    }

    /** What [complete] did: its [rewards], the ids it ticked, and where the star was ([starFrom]) and went ([starTo]). */
    class Completion(val rewards: Rewards, val finished: List<Long>, val starFrom: Long?, val starTo: Long?)

    /** Takes a [complete] back: unticked again, the star where it was. The XP stays (and can't be earned twice). */
    @Synchronized
    fun undo(c: Completion) {
        if (c.finished.isEmpty()) return
        db.tx {
            c.finished.forEach { db.exec("UPDATE goals SET done_at=NULL WHERE id=?", it) }
            if (c.starFrom != null) {
                c.starTo?.let { db.exec("UPDATE goals SET next=0 WHERE id=?", it) }
                db.exec("UPDATE goals SET next=1 WHERE id=?", c.starFrom)
            }
        }
    }

    /** Unticks [id] (only that one: its steps stay as they are). XP already earned stays earned. */
    fun reopen(id: Long) = db.exec("UPDATE goals SET done_at=NULL WHERE id=?", id)
}
