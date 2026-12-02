package com.emotionalleaves.gamelibrary.data

import com.emotionalleaves.gamelibrary.domain.Journey
import com.emotionalleaves.gamelibrary.domain.Logic
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * Database side of the Journey (all in the settings store, no tables):
 * - `journey_claimed:<yyyy-MM>`: tiers claimed that month;
 * - `journey_hats` / `journey_backs`: season keepsakes you own (forever);
 * - `journey_stamps`: seasons you finished (tier 30), for the album;
 * - `journey_start` / `journey_settled`: the first season seen and the last past season paid out.
 * Packs go through [ProgressStore.grantPacks] with the ref `journey:<yyyy-MM>:tier:<n>`, so a tier can never pay twice.
 */
class JourneyStore(private val db: Db, private val progress: ProgressStore, private val zone: ZoneId = ZoneId.systemDefault()) {

    @androidx.compose.runtime.Immutable
    data class State(val month: YearMonth, val season: Journey.Season, val points: Int, val tier: Int, val claimed: Set<Int>, val daysLeft: Int,
                     val stamps: List<String> = emptyList()) {
        /** Reached and not yet claimed, lowest first. */
        val claimable: List<Int> get() = (1..tier).filter { it !in claimed }
        val into: Int get() = Journey.progress(points).first
        val needed: Int get() = Journey.progress(points).second
        val finished: Boolean get() = tier >= Journey.TIERS
    }

    fun points(month: YearMonth): Int {
        val start = Logic.dayStart(month.atDay(1), zone)
        val end = Logic.dayStart(month.plusMonths(1).atDay(1), zone)
        return db.long("SELECT COALESCE(SUM(amount),0) FROM xp_events WHERE at>=? AND at<?", start, end).toInt()
    }

    fun claimed(month: YearMonth): Set<Int> = db.intList("journey_claimed:$month").toSet()

    fun ownedHats(): Set<String> = db.strList("journey_hats").toSet()
    fun ownedBacks(): Set<String> = db.strList("journey_backs").toSet()
    fun stamps(): List<String> = db.strList("journey_stamps")

    fun state(today: LocalDate = LocalDate.now(zone)): State {
        val m = YearMonth.from(today)
        if (db.str("journey_start").isEmpty()) db.set("journey_start", m.toString())
        val pts = points(m)
        return State(m, Journey.season(m), pts, Journey.tierFor(pts), claimed(m), Journey.daysLeft(today), stamps())
    }

    /** Claims one reached tier (once). Null if it isn't reached yet or was already claimed. */
    @Synchronized
    fun claim(tier: Int, today: LocalDate = LocalDate.now(zone)): Rewards? {
        val m = YearMonth.from(today)
        if (tier !in 1..Journey.tierFor(points(m))) return null
        val r = newRewards()
        // One transaction: the tier is never marked claimed without its reward (e.g. if the app is killed halfway).
        var ok = false
        db.tx { ok = grant(m, tier, r) }
        return if (ok) r else null
    }

    /** Claims every reached tier this month. Empty rewards if there was nothing to claim. */
    @Synchronized
    fun claimAll(today: LocalDate = LocalDate.now(zone)): Rewards {
        val m = YearMonth.from(today)
        val r = newRewards()
        db.tx { for (t in 1..Journey.tierFor(points(m))) grant(m, t, r) }
        return r
    }

    /**
     * After a season ends, whatever you reached but didn't claim is simply given to you (never lost for missing days).
     * Covers every past month since the Journey first appeared, up to a year back. Returns the newest settled season
     * with what was handed out, or null if there was nothing to give.
     */
    @Synchronized
    fun settlePast(today: LocalDate = LocalDate.now(zone)): Pair<YearMonth, Rewards>? {
        val now = YearMonth.from(today)
        val start = runCatching { YearMonth.parse(db.str("journey_start")) }.getOrNull()
        if (start == null) { db.set("journey_start", now.toString()); return null }
        val settled = runCatching { YearMonth.parse(db.str("journey_settled")) }.getOrNull()
        var m = maxOf(start, settled?.plusMonths(1) ?: start, now.minusMonths(12))
        val r = newRewards()
        var last: YearMonth? = null
        var given = 0
        while (m < now) {
            val before = claimed(m).size
            val mm = m
            db.tx {
                for (t in 1..Journey.tierFor(points(mm))) grant(mm, t, r)
                db.set("journey_settled", mm.toString())
            }
            if (claimed(m).size > before) { last = m; given += claimed(m).size - before }
            m = m.plusMonths(1)
        }
        if (given == 0 || last == null) return null
        r.note = "$given Journey reward${if (given > 1) "s" else ""} added" + if (r.note.isNotEmpty()) " · ${r.note}" else ""
        return last to r
    }

    private fun newRewards() = progress.level().level.let { Rewards(levelBefore = it, levelAfter = it) }

    /** Gives one tier's reward (once), adding it to [r]. Returns false if it was already claimed. */
    private fun grant(m: YearMonth, tier: Int, r: Rewards): Boolean {
        val key = "journey_claimed:$m"
        val done = db.intList(key)
        if (tier in done) return false
        db.setInts(key, done + tier)
        val s = Journey.season(m)
        val ref = "journey:$m:tier:$tier"
        val bits = ArrayList<String>()
        when (val rw = Journey.reward(tier, s)) {
            is Journey.Reward.Packs -> if (progress.grantPacks(rw.n, ref)) r.packs += rw.n
            is Journey.Reward.Shards -> { addShards(rw.n); bits += "+${rw.n} ✨ shards" }
            is Journey.Reward.Hat -> { addTo("journey_hats", rw.id); bits += "${s.hatEmoji} ${s.hatName}" }
            is Journey.Reward.CardBack -> { addTo("journey_backs", rw.id); bits += "🎴 ${s.backName} card back" }
            is Journey.Reward.Finale -> {
                if (progress.grantPacks(rw.packs, ref)) r.packs += rw.packs
                addShards(rw.shards); bits += "+${rw.shards} ✨ shards"
                addTo("journey_stamps", m.toString()); bits += "🌟 ${s.name} star"
                if (addTo("journey_hats", Journey.LAUREL)) bits += "🏆 Golden laurel"
            }
        }
        progress.log("journey")
        if (bits.isNotEmpty()) r.note = (listOf(r.note).filter { it.isNotEmpty() } + bits).joinToString(" · ")
        return true
    }

    /** Shards are "copies minus spent", so a gift lowers the spent count (as treasure and Advent do). */
    private fun addShards(n: Int) = db.addInt("shards_spent", -(n))

    private fun addTo(key: String, v: String): Boolean {
        val l = db.strList(key)
        if (v in l) return false
        db.setStrs(key, l + v)
        return true
    }
}
