package com.emotionalleaves.gamelibrary

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.emotionalleaves.gamelibrary.data.Backup
import com.emotionalleaves.gamelibrary.data.Db
import com.emotionalleaves.gamelibrary.data.ProgressStore
import com.emotionalleaves.gamelibrary.data.Repo
import com.emotionalleaves.gamelibrary.data.SearchIndex
import com.emotionalleaves.gamelibrary.domain.Everything
import com.emotionalleaves.gamelibrary.domain.Everything.Kind
import com.emotionalleaves.gamelibrary.domain.Goal
import com.emotionalleaves.gamelibrary.domain.Goals
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 🎯 Goals: the rules (order, next up, steps, ideas) and the table (XP once, undo, backup, search). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class GoalsTest {
    private fun g(id: Long, text: String, pos: Int = id.toInt(), parent: Long? = null, done: Long? = null, next: Boolean = false, appid: Int = 1) =
        Goal(id, appid, parent, text, pos, done, next, 100L + id)

    // ------------------------------------------------------------------ rules

    @Test fun treesKeepYourOrderAndOneLevel() {
        val all = listOf(g(1, "Beat the Hydra", pos = 2), g(2, "Find the 3rd key", pos = 0), g(3, "Try the bow", pos = 1),
            g(4, "Get the map", pos = 1, parent = 2), g(5, "Open the vault", pos = 0, parent = 2), g(6, "Orphan step", parent = 99),
            g(7, "Step of a step", parent = 4))
        val t = Goals.trees(all)
        assertEquals(listOf("Find the 3rd key", "Try the bow", "Beat the Hydra", "Orphan step", "Step of a step"), t.map { it.goal.text })
        assertEquals(listOf("Open the vault", "Get the map"), t.first().steps.map { it.text })
        // Nothing disappears: an orphan step and a step under a step both show as goals of their own.
        assertEquals(all.size, t.sumOf { 1 + it.steps.size })
    }

    @Test fun openDoneAndReadingOrder() {
        val all = listOf(g(1, "A"), g(2, "B", done = 500), g(3, "C"), g(4, "C1", parent = 3), g(5, "C2", parent = 3, done = 400), g(6, "D", done = 600))
        assertEquals(listOf("A", "C"), Goals.open(all).map { it.goal.text })
        assertEquals(listOf("D", "B"), Goals.done(all).map { it.goal.text })   // newest first
        assertEquals(listOf("A", "C", "C1"), Goals.order(all).map { it.text })
        // Done steps sit under the open ones; "1 of 2 steps" only once one's done.
        val c = Goals.open(all)[1]
        assertEquals(listOf("C1", "C2"), c.steps.map { it.text })
        assertEquals("1 of 2 steps", Goals.stepsLine(c))
        assertNull(Goals.stepsLine(Goals.open(listOf(g(1, "A"), g(2, "A1", parent = 1)))[0]))
    }

    @Test fun nextUpIsTheStarElseTheFirstConcreteStep() {
        val base = listOf(g(1, "Beat the Hydra"), g(2, "Get the spear", parent = 1), g(3, "Try the bow"))
        assertEquals("Get the spear", Goals.nextUp(base)?.text)             // the first goal's first open step
        assertFalse(Goals.starred(base))
        val starred = base.map { if (it.id == 3L) it.copy(next = true) else it }
        assertEquals("Try the bow", Goals.nextUp(starred)?.text)
        assertTrue(Goals.starred(starred))
        // A star on something finished doesn't count.
        assertEquals("Get the spear", Goals.nextUp(base.map { if (it.id == 3L) it.copy(next = true, doneAt = 1) else it })?.text)
        assertNull(Goals.nextUp(emptyList()))
        assertNull(Goals.nextUp(listOf(g(1, "Done", done = 5))))
    }

    @Test fun theStarPassesOnInReadingOrder() {
        val all = listOf(g(1, "A"), g(2, "A1", parent = 1), g(3, "A2", parent = 1), g(4, "B"), g(5, "C"))
        assertEquals("A2", Goals.nextAfter(all, 2)?.text)   // the next step
        assertEquals("B", Goals.nextAfter(all, 3)?.text)    // then the next goal
        assertEquals("B", Goals.nextAfter(all, 1)?.text)    // a finished goal takes its steps with it
        assertEquals("A", Goals.nextAfter(all, 5)?.text)    // wraps round
        assertNull(Goals.nextAfter(listOf(g(1, "Only")), 1))
    }

    @Test fun finishingCascadesBothWays() {
        val all = listOf(g(1, "A"), g(2, "A1", parent = 1), g(3, "A2", parent = 1, done = 9), g(4, "A3", parent = 1))
        // A goal done is done: its open steps finish with it.
        assertEquals(Goals.Finish(listOf(1L, 2L, 4L), null), Goals.finish(all, 1))
        // A step that isn't the last: only itself.
        assertEquals(Goals.Finish(listOf(2L), null), Goals.finish(all, 2))
        // The last open step finishes its goal too.
        assertEquals(Goals.Finish(listOf(4L), 1L), Goals.finish(all.map { if (it.id == 2L) it.copy(doneAt = 10) else it }, 4))
        // Already done, or unknown: nothing.
        assertEquals(Goals.Finish(emptyList(), null), Goals.finish(all, 3))
        assertEquals(Goals.Finish(emptyList(), null), Goals.finish(all, 42))
    }

    @Test fun movingStepsAndLimits() {
        assertEquals(listOf(2, 1, 3), Goals.move(listOf(1, 2, 3), 1, 0))
        assertEquals(listOf(2, 3, 1), Goals.move(listOf(1, 2, 3), 0, 2))
        assertEquals(listOf(1, 2, 3), Goals.move(listOf(1, 2, 3), 0, 7))
        val parent = g(1, "A")
        val five = listOf(parent) + (2..6).map { g(it.toLong(), "s$it", parent = 1) }
        assertFalse(Goals.canAddStep(five, parent))
        assertTrue(Goals.canAddStep(five.dropLast(1), parent))
        assertFalse("steps can't have steps", Goals.canAddStep(five, five[1]))
        assertEquals("Beat the Hydra", Goals.clean("  Beat   the\nHydra "))
        assertNull(Goals.clean("   "))
        assertEquals(Goals.MAX_TEXT, Goals.clean("x".repeat(500))!!.length)
    }

    @Test fun ideasComeFromTheEasiestLockedAchievementsOnly() {
        val locked = listOf(Triple("Bloodless", "Clear a chamber without damage", 12f), Triple("Escaped", "Clear Tartarus", 80f),
            Triple("Hydra Slayer", "Defeat the Bone Hydra", 45f), Triple("", "nameless", 99f), Triple("Rare one", "", 1f))
        val ideas = Goals.ideas(locked, emptyList())
        assertEquals(listOf("Try: Escaped", "Try: Hydra Slayer", "Try: Bloodless"), ideas.map { it.label })
        assertEquals("Hydra Slayer: Defeat the Bone Hydra", ideas[1].text)
        // Never one that's already a goal.
        assertEquals(listOf("Try: Hydra Slayer", "Try: Bloodless", "Try: Rare one"),
            Goals.ideas(locked, listOf(g(1, "Escaped: Clear Tartarus"))).map { it.label })
        assertEquals(listOf("Try: Escaped", "Try: Bloodless"), Goals.ideas(locked, listOf(g(1, "Hydra Slayer, with the spear")), 2).map { it.label })
    }

    // ------------------------------------------------------------------ the table

    private fun repo(): Repo = runBlocking {
        val db = Db(ApplicationProvider.getApplicationContext(), null)
        val now = ProgressStore.now()
        listOf(1145360 to "Hades", 413150 to "Stardew Valley").forEach { (a, n) ->
            db.exec("INSERT INTO games(appid,name,playtime_forever,playtime_2weeks,rtime_last_played,has_stats,first_seen,last_seen) VALUES(?,?,?,?,?,?,?,?)",
                a, n, 100, 0, now - 86400, 1, now - 400 * 86400, now)
        }
        Repo(db).also { it.reload() }
    }

    @Test fun addReorderStarAndSteps() {
        val r = repo(); val s = r.goals
        val a = s.add(1145360, "  Beat the   Hydra ")!!
        val b = s.add(1145360, "Try the spear")!!
        val c = s.add(1145360, "Find the 3rd key", next = true)!!
        assertNull(s.add(1145360, "   "))
        assertEquals("Beat the Hydra", a.text)
        assertEquals(listOf(0, 1, 2), listOf(a, b, c).map { it.pos })
        assertEquals(c.id, s.nextUp(1145360)?.id)
        s.reorder(listOf(c.id, a.id, b.id))
        assertEquals(listOf("Find the 3rd key", "Beat the Hydra", "Try the spear"), Goals.open(s.forGame(1145360)).map { it.goal.text })
        // One star per game.
        s.setNext(1145360, b.id)
        assertEquals(listOf(b.id), s.forGame(1145360).filter { it.next }.map { it.id })
        s.setNext(1145360, null)
        assertEquals(c.id, s.nextUp(1145360)?.id)   // back to the first in your order
        // Steps: one level, five at most; a step asked for under a step goes under its goal.
        val s1 = s.add(1145360, "Get the spear", parentId = a.id)!!
        val s2 = s.add(1145360, "Under a step", parentId = s1.id)!!
        assertEquals(a.id, s2.parentId)
        repeat(3) { s.add(1145360, "more $it", parentId = a.id) }
        assertNull(s.add(1145360, "sixth", parentId = a.id))
        assertNull(s.add(1145360, "nowhere", parentId = 9999))
        assertTrue(s.edit(b.id, "Try the bow"))
        assertFalse(s.edit(b.id, "  "))
        assertEquals("Try the bow", s.get(b.id)?.text)
        // Other games aren't touched.
        assertTrue(s.forGame(413150).isEmpty())
        assertEquals(mapOf(1145360 to c.id), s.nextUps().mapValues { it.value.id })
    }

    @Test fun finishingPaysOnceAndUndoNeverFarms() {
        val r = repo(); val s = r.goals
        val a = s.add(1145360, "Beat the Hydra", next = true)!!
        val b = s.add(1145360, "Try the bow")!!
        val xp0 = r.progress.totalXp()
        val c = s.complete(a.id, r.gameMap())
        assertEquals(Goals.GOAL_XP, c.rewards.xp)
        assertEquals(xp0 + Goals.GOAL_XP, r.progress.totalXp())
        assertNotNull(s.get(a.id)?.doneAt)
        // The star moved on to what's next.
        assertEquals(b.id, s.forGame(1145360).single { it.next }.id)
        // Undo: open again, star back. XP only goes up: it stays, and ticking again pays nothing.
        s.undo(c)
        assertNull(s.get(a.id)?.doneAt)
        assertEquals(a.id, s.forGame(1145360).single { it.next }.id)
        assertEquals(xp0 + Goals.GOAL_XP, r.progress.totalXp())
        assertEquals(0, s.complete(a.id, r.gameMap()).rewards.xp)
        s.reopen(a.id); assertEquals(0, s.complete(a.id, r.gameMap()).rewards.xp)
        // Ticking something already done changes nothing.
        assertTrue(s.complete(a.id, r.gameMap()).finished.isEmpty())
        // Delete and Undo bring back the same goal (same id, same XP ref): still nothing more to earn.
        val gone = s.delete(a.id)
        assertNull(s.get(a.id))
        s.restore(gone)
        assertEquals(a.id, s.get(a.id)?.id)
        s.reopen(a.id); assertEquals(0, s.complete(a.id, r.gameMap()).rewards.xp)
        // A new goal never reuses a deleted one's id (so it can still pay).
        s.delete(b.id)
        val n = s.add(1145360, "Fresh one")!!
        assertTrue(n.id > b.id)
        assertEquals(Goals.GOAL_XP, s.complete(n.id, r.gameMap()).rewards.xp)
        assertEquals(xp0 + 2 * Goals.GOAL_XP, r.progress.totalXp())
    }

    @Test fun stepsFinishTheirGoal() {
        val r = repo(); val s = r.goals
        val a = s.add(1145360, "Clear Elysium")!!
        val x = s.add(1145360, "Beat the champions", parentId = a.id)!!
        val y = s.add(1145360, "Get the boon", parentId = a.id)!!
        s.setNext(1145360, x.id)
        val first = s.complete(x.id, r.gameMap())
        assertEquals(Goals.STEP_XP, first.rewards.xp)
        assertEquals(y.id, s.forGame(1145360).single { it.next }.id)
        assertNull(s.get(a.id)?.doneAt)
        val last = s.complete(y.id, r.gameMap())
        assertEquals("the last step pays for itself and its goal", Goals.STEP_XP + Goals.GOAL_XP, last.rewards.xp)
        assertNotNull(s.get(a.id)?.doneAt)
        assertNull(s.nextUp(1145360))
        // Finishing a goal with open steps ticks them too, but pays only for the goal.
        val b = s.add(1145360, "Another")!!
        s.add(1145360, "step one", parentId = b.id); s.add(1145360, "step two", parentId = b.id)
        assertEquals(Goals.GOAL_XP, s.complete(b.id, r.gameMap()).rewards.xp)
        assertTrue(s.forGame(1145360).all { it.done })
        // Deleting a goal takes its steps; Undo puts them all back.
        val gone = s.delete(a.id)
        assertEquals(3, gone.size)
        s.restore(gone)
        assertEquals(3, s.forGame(1145360).count { it.id == a.id || it.parentId == a.id })
    }

    @Test fun backupCarriesGoalsAndRestoreIsExact() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val r = repo(); val s = r.goals
        val a = s.add(1145360, "Beat the Hydra", next = true)!!
        s.add(1145360, "Get the spear", parentId = a.id)
        s.complete(s.add(413150, "Finish the bridge")!!.id, r.gameMap())
        val text = Backup.export(r.db)
        assertTrue("goals" in Backup.TABLES)
        // Into a fresh phone: everything comes back, done dates, star and steps included.
        val b = repo()
        assertNotNull(Backup.import(b.db, text))
        val before = r.goals.all().sortedBy { it.id }
        assertEquals(before, b.goals.all().sortedBy { it.id })
        assertEquals(a.id, b.goals.nextUp(1145360)?.id)
        // Restoring something else and undoing it puts this phone's goals back exactly.
        Backup.saveBeforeRestore(ctx, b.db)
        val other = repo(); other.goals.add(620, "Someone else's goal")
        Backup.import(b.db, Backup.export(other.db))
        assertTrue(b.goals.all().any { it.text == "Someone else's goal" })
        assertTrue(Backup.undoRestore(ctx, b.db))
        assertEquals(before, b.goals.all().sortedBy { it.id })
    }

    @Test fun mergingABackupNeverReplacesADifferentGoal() {
        val mine = repo(); mine.goals.add(1145360, "My goal")
        val other = repo(); val g = other.goals.add(620, "Their goal")!!; other.goals.add(620, "Their step", parentId = g.id)
        assertNotNull(Backup.import(mine.db, Backup.export(other.db)))
        val all = mine.goals.all()
        assertTrue(all.any { it.text == "My goal" && it.appid == 1145360 })
        val theirs = all.first { it.text == "Their goal" }
        assertEquals(theirs.id, all.first { it.text == "Their step" }.parentId)
        assertEquals(3, all.size)
    }

    @Test fun searchFindsGoals() {
        val r = repo(); val s = r.goals
        SearchIndex.clear()
        val idx0 = SearchIndex.get(r, r.games.value)
        assertTrue(Everything.search(idx0.index, "hydra").none { it.kind == Kind.GOAL })
        val stamp = r.db.indexStamp
        val a = s.add(1145360, "Beat the Bone Hydra", next = true)!!
        assertTrue("a goal write moves the index stamp", r.db.indexStamp > stamp)
        s.add(1145360, "Try the bow")
        val idx = SearchIndex.get(r, r.games.value).index
        val hit = Everything.search(idx, "hydra").first { it.kind == Kind.GOAL }.hits.first().doc
        assertEquals(1145360, hit.appid)
        assertEquals("Beat the Bone Hydra", hit.title)
        assertTrue(hit.sub, "next up" in hit.sub && "Hades" in hit.sub)
        assertEquals(listOf(Kind.GOAL), Everything.search(idx, "goals: bow").map { it.kind })
        assertEquals(Kind.GOAL, Everything.parse("todo: key").kind)
        // Ticked: still found, said as done.
        s.complete(a.id, r.gameMap())
        val done = Everything.search(SearchIndex.get(r, r.games.value).index, "hydra").first { it.kind == Kind.GOAL }.hits.first().doc
        assertTrue(done.sub, "done" in done.sub)
    }

    @Test fun migrationKeepsEverythingElse() {
        // The goals table is the newest migration: an older database upgrades without losing a row.
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val name = "goals-migration-test.db"
        ctx.deleteDatabase(name)
        val old = object : android.database.sqlite.SQLiteOpenHelper(ctx, name, null, Db.MIGRATIONS.size - 1) {
            override fun onCreate(db: android.database.sqlite.SQLiteDatabase) {
                for (m in Db.MIGRATIONS.dropLast(1)) m.split(';').map { it.trim() }.filter { it.isNotEmpty() }.forEach { db.execSQL(it) }
            }
            override fun onUpgrade(db: android.database.sqlite.SQLiteDatabase, o: Int, n: Int) {}
        }
        old.writableDatabase.execSQL("INSERT INTO user_game(appid, notes) VALUES(620, 'kept')")
        old.close()
        val db = Db(ctx, name)
        assertEquals("kept", db.userGame(620).notes)
        assertEquals(0L, db.long("SELECT COUNT(*) FROM goals"))
        db.close(); ctx.deleteDatabase(name)
    }
}
