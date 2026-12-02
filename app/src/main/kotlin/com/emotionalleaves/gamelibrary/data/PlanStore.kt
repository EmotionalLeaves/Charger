package com.emotionalleaves.gamelibrary.data

import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.Logic
import com.emotionalleaves.gamelibrary.domain.Plan
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.time.LocalDate
import java.time.ZoneId
import kotlin.random.Random

/**
 * Database side of the Play plan, all in the settings store (no tables):
 * - `play_plan`: the planned items, as `[{"d":"2026-12-02","a":413150,"m":30,"t":"evening"}, …]` (forgotten after three weeks);
 * - `plan_let_go`: recent plans you chose not to move (so the soft "move it?" offer doesn't ask twice).
 * XP for a kept plan goes through [ProgressStore.award] with the ref `plan:<date>:<appid>`, so it can only pay once.
 */
class PlanStore(private val db: Db, private val progress: ProgressStore, private val zone: ZoneId = ZoneId.systemDefault()) {

    fun items(): List<Plan.Item> = (db.getJson(KEY) as? JsonArray)?.mapNotNull { el ->
        runCatching {
            val o = el as JsonObject
            Plan.Item(LocalDate.parse(o["d"]!!.jsonPrimitive.content), o["a"]!!.jsonPrimitive.intOrNull!!,
                o["m"]?.jsonPrimitive?.intOrNull ?: 30, o["t"]?.jsonPrimitive?.content?.takeIf { it.isNotEmpty() },
                o["c"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0L)
        }.getOrNull()
    } ?: emptyList()

    @Synchronized
    fun save(items: List<Plan.Item>, today: LocalDate = LocalDate.now(zone)) {
        db.setJson(KEY, JsonArray(Plan.prune(items, today).sortedWith(compareBy({ it.date }, { it.order })).map { i ->
            JsonObject(buildMap {
                put("d", JsonPrimitive(i.date.toString())); put("a", JsonPrimitive(i.appid)); put("m", JsonPrimitive(i.minutes))
                i.time?.let { put("t", JsonPrimitive(it)) }
                if (i.madeAt > 0) put("c", JsonPrimitive(i.madeAt))
            })
        }))
    }

    /** Applies [change] to the plan atomically. Returns true if anything changed. */
    @Synchronized
    fun edit(change: (List<Plan.Item>) -> List<Plan.Item>): Boolean {
        val before = items()
        // Anything new (or moved to another day) is stamped with now, so only play from here on counts for it.
        val old = before.map { it.key }.toSet()
        val now = ProgressStore.now()
        val after = change(before).map { if (it.key !in old && it.madeAt == 0L) it.copy(madeAt = now) else if (it.key !in old) it.copy(madeAt = maxOf(it.madeAt, now)) else it }
        if (after == before) return false
        save(after)
        return true
    }

    fun add(item: Plan.Item) = edit { Plan.add(it, item) }
    fun remove(item: Plan.Item) = edit { Plan.remove(it, item) }
    fun move(item: Plan.Item, to: LocalDate) = edit { Plan.move(it, item, to) }
    fun update(item: Plan.Item, minutes: Int = item.minutes, time: String? = item.time) =
        edit { l -> l.map { if (it.date == item.date && it.appid == item.appid) it.copy(minutes = minutes, time = time) else it } }

    /** Which planned games were played on which day, between [from] and [to] (inclusive). Only looks at planned games. */
    fun played(from: LocalDate, to: LocalDate, items: List<Plan.Item> = items()): com.emotionalleaves.gamelibrary.domain.Played {
        val ids = items.filter { !it.date.isBefore(from) && !it.date.isAfter(to) }.map { it.appid }.distinct()
        if (ids.isEmpty()) return emptyMap()
        val start = Logic.dayStart(from, zone); val end = Logic.dayStart(to.plusDays(1), zone)
        val inList = ids.joinToString(",")   // ints only, safe to inline
        val kinds = ProgressStore.PLAY_KINDS.joinToString(",") { "'$it'" }
        val events = db.query("SELECT appid, at FROM activity WHERE kind IN ($kinds) AND appid IN ($inList) AND at>=? AND at<?", start, end) { it.getInt(0) to it.getLong(1) } +
            // Steam's own "last played" time is exact, even when the sync that noticed it came the next morning.
            db.query("SELECT appid, rtime_last_played FROM games WHERE appid IN ($inList) AND rtime_last_played>=? AND rtime_last_played<?", start, end) { it.getInt(0) to it.getLong(1) }
        // The last snapshot before the range too, so a rise on the first day is seen.
        val snaps = db.query("SELECT appid, taken_at, playtime_forever FROM snapshots WHERE appid IN ($inList) AND taken_at<? AND taken_at>=? ORDER BY appid, taken_at",
            end, start - 30L * 86400) { Logic.Snap(it.getInt(0), it.getLong(1), it.getInt(2)) }
        return Plan.playedDays(events, snaps, from, to, zone)
    }

    /** Everything a plan view needs for one week, in one read. */
    @androidx.compose.runtime.Immutable
    data class View(val weekStart: LocalDate, val today: LocalDate, val items: List<Plan.Item>, val played: com.emotionalleaves.gamelibrary.domain.Played) {
        fun kept(i: Plan.Item) = Plan.isKept(i, played)
        val week: Plan.Week get() = Plan.week(items, weekStart, today, played)
        val line: String? get() = Plan.weekLine(items, weekStart, today, played)
        val openToday: List<Plan.Item> get() = Plan.openToday(items, today, played)
        val todayItems: List<Plan.Item> get() = Plan.onDay(items, today)
        val next: Plan.Item? get() = items.filter { it.date.isAfter(today) }.minWithOrNull(compareBy({ it.date }, { it.order }))
    }

    fun view(weekStart: LocalDate = Plan.weekStart(LocalDate.now(zone)), today: LocalDate = LocalDate.now(zone)): View {
        val items = items()
        val from = minOf(weekStart, today.minusDays(7)); val to = maxOf(weekStart.plusDays(6), today)
        return View(weekStart, today, items, played(from, to, items))
    }

    /** Today's open plans, in order (the first one is Today's pick). */
    fun openToday(today: LocalDate = LocalDate.now(zone)): List<Plan.Item> {
        val items = items()
        val open = if (items.none { it.date == today }) emptyList() else Plan.openToday(items, today, played(today, today, items))
        lastOpen = today to open
        return open
    }

    /** Today's open plans from a [view] already read (its played days cover today), so nothing is read twice. */
    fun openToday(view: View): List<Plan.Item> {
        val open = if (view.items.none { it.date == view.today }) emptyList() else Plan.openToday(view.items, view.today, view.played)
        lastOpen = view.today to open
        return open
    }

    /** The last answer of [openToday], so Today's first frame shows the right pick instead of one you've already played. */
    @Volatile var lastOpen: Pair<LocalDate, List<Plan.Item>>? = null
    fun openTodayCached(today: LocalDate = LocalDate.now(zone)): List<Plan.Item> =
        lastOpen?.takeIf { it.first == today }?.second ?: Plan.onDay(items(), today)

    /** The newest recent plan that didn't happen and that you haven't let go of, for a soft "move it?" offer. */
    fun slipped(today: LocalDate = LocalDate.now(zone)): Plan.Item? {
        val items = items()
        val gone = db.strList(LET_GO).toSet()
        return Plan.slipped(items, today, played(today.minusDays(3), today, items)).firstOrNull { it.key !in gone }
    }

    /** "Not now": the plan stays in the past where it was, and isn't offered again. */
    @Synchronized
    fun letGo(item: Plan.Item) = db.setStrs(LET_GO, (db.strList(LET_GO) + item.key).distinct().takeLast(40))

    /** Moves a slipped plan to the first free day from [today] on. Returns the new date, or null if two weeks are full. */
    @Synchronized
    fun reschedule(item: Plan.Item, today: LocalDate = LocalDate.now(zone)): LocalDate? {
        val to = Plan.nextFreeDay(items(), today, item.appid) ?: return null
        return if (move(item, to)) to else null
    }

    /** Fills the empty days of the week starting [weekStart]. Returns what was added (for undo). */
    @Synchronized
    fun autoPlan(weekStart: LocalDate, games: List<GameView>, snoozed: Set<Int>, today: LocalDate = LocalDate.now(zone),
                 rng: Random = Random(weekStart.toEpochDay() * 31 + today.toEpochDay())): List<Plan.Item> {
        val items = items()
        val added = Plan.autoPlan(items, weekStart, today, games, db.intList("up_next"), snoozed, rng)
        if (added.isNotEmpty()) save(items + added, today)
        return added
    }

    /** Takes back what [autoPlan] added. */
    @Synchronized
    fun undo(added: List<Plan.Item>) = edit { l -> l.filterNot { i -> added.any { it.date == i.date && it.appid == i.appid } } }

    /**
     * Pays +[Plan.KEPT_XP] XP for each planned game you played (this week and last), once each. Empty rewards if
     * there's nothing new. Safe to call often: Today and the plan screen both call it when things change.
     */
    @Synchronized
    fun claimKept(games: Map<Int, GameView>, today: LocalDate = LocalDate.now(zone)): Rewards {
        val lvl = progress.level().level
        val r = Rewards(levelBefore = lvl, levelAfter = lvl)
        val items = items().filter { !it.date.isAfter(today) && !it.date.isBefore(today.minusDays(7)) }
        if (items.isEmpty()) return r
        val played = played(today.minusDays(7), today, items)
        var n = 0
        for (i in items) if (Plan.isKept(i, played)) {
            val got = progress.award(KIND, "plan:${i.date}:${i.appid}", Plan.KEPT_XP, i.appid, "Kept a plan: ${games[i.appid]?.name ?: "a game"}")
            if (got > 0) { r.xp += got; n++ }
        }
        if (n > 0) {
            r.note = if (n == 1) "📅 Plan kept" else "📅 $n plans kept"
            r.levelAfter = progress.level().level
        }
        return r
    }

    companion object {
        const val KEY = "play_plan"
        const val LET_GO = "plan_let_go"
        const val KIND = "plan_kept"
    }
}
