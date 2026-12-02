package com.emotionalleaves.gamelibrary.domain

import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The Trophy room: everything you've earned, sorted into wings of a little museum. Pure, so the shaping is easy to test;
 * the screen only loads the raw lists and draws what comes out of here.
 */
object Trophies {
    /** One medal on the velvet: earned (with when) or still to come (with how close). */
    data class Slot(val badge: Gamify.Badge, val earnedAt: Long?, val have: Int, val goal: Int) {
        val earned: Boolean get() = earnedAt != null
    }

    /** A finished game, as a golden plaque. [finishedAt] (unix seconds) is null when we don't know when it happened. */
    data class Plaque(val appid: Int, val name: String, val finishedAt: Long?, val minutes: Int)

    /** One of your rarest Steam achievements, in its own glass case. */
    data class Gem(val appid: Int, val game: String, val name: String, val desc: String, val icon: String, val pct: Float, val at: Long)

    /** A Journey season you walked all the way through. */
    data class Star(val month: YearMonth, val season: Journey.Season)

    data class Champion(val appid: Int, val name: String, val at: Long)

    data class Hall(val slots: List<Slot>, val plaques: List<Plaque>, val gems: List<Gem>, val stars: List<Star>, val champions: List<Champion>) {
        val earned: Int get() = slots.count { it.earned }
        val isEmpty: Boolean get() = earned == 0 && plaques.isEmpty() && gems.isEmpty() && stars.isEmpty() && champions.isEmpty()
    }

    const val GEMS = 6

    /** Earned medals first (newest first), then the ones still to come, closest first. */
    fun slots(earned: Map<String, Long>, totals: Gamify.Totals, badges: List<Gamify.Badge> = Gamify.BADGES): List<Slot> {
        val all = badges.map { b ->
            val (have, goal) = Gamify.badgeProgress(b, totals)
            Slot(b, earned[b.id], have, goal)
        }
        val (got, todo) = all.partition { it.earned }
        return got.sortedByDescending { it.earnedAt } +
            todo.withIndex().sortedWith(compareByDescending<IndexedValue<Slot>> { it.value.have.toFloat() / it.value.goal.coerceAtLeast(1) }.thenBy { it.index }).map { it.value }
    }

    /** Finished games, the most recently finished first; ones without a date follow, by name. */
    fun plaques(games: Collection<GameView>, finishedAt: Map<Int, Long>): List<Plaque> =
        games.filter { it.status == "Finished" }
            .map { Plaque(it.appid, it.name, finishedAt[it.appid]?.takeIf { t -> t > 0 }, it.playtime) }
            .sortedWith(compareBy<Plaque> { it.finishedAt == null }.thenByDescending { it.finishedAt ?: 0 }.thenBy { it.name.lowercase() })

    /** The [n] rarest achievements you own: lowest global share first, each achievement once. */
    fun gems(owned: List<Gem>, n: Int = GEMS): List<Gem> =
        owned.filter { it.pct in 0f..100f && it.name.isNotBlank() }
            .distinctBy { it.appid to it.name }
            .sortedWith(compareBy<Gem> { it.pct }.thenByDescending { it.at }.thenBy { it.name })
            .take(n)

    /** Season stars from the Journey's stamps ("2026-11"), oldest first; anything unreadable is skipped. */
    fun stars(stamps: List<String>): List<Star> =
        stamps.mapNotNull { runCatching { YearMonth.parse(it.trim()) }.getOrNull() }.distinct().sorted().map { Star(it, Journey.season(it)) }

    fun champions(raw: List<Pair<Int, Long>>, names: Map<Int, String>): List<Champion> =
        raw.mapNotNull { (a, at) -> names[a]?.let { Champion(a, it, at) } }

    // ------------------------------------------------------------------ words

    /** "only 2.1% of players", always with a sensible number of decimals. */
    fun pctLabel(pct: Float): String {
        val num = when {
            pct < 0.1f -> return "fewer than 0.1% of players"
            pct < 10f -> String.format(Locale.US, "%.1f", pct).removeSuffix(".0")
            else -> pct.toInt().toString()
        }
        return if (pct < 50f) "only $num% of players" else "$num% of players"
    }

    enum class Rarity(val label: String, val color: Long) {
        Mythic("Mythic", 0xFFF472B6), Legendary("Legendary", 0xFFFBBF24), Epic("Epic", 0xFFA78BFA),
        Rare("Rare", 0xFF60A5FA), Uncommon("Uncommon", 0xFF34D399),
    }

    fun rarity(pct: Float): Rarity = when {
        pct < 1f -> Rarity.Mythic
        pct < 5f -> Rarity.Legendary
        pct < 15f -> Rarity.Epic
        pct < 35f -> Rarity.Rare
        else -> Rarity.Uncommon
    }

    /** Descriptions that read as a goal, not a fact, for trophies whose own wording is a bare count. */
    private val HINTS = mapOf(
        "cozy_soul" to "Play 5 cozy sessions",
        "heart_check" to "Check in with a face 10 times",
        "comeback" to "Return to a game after 60+ days away",
    )

    /** A kind nudge for a trophy you don't have yet. Never "you haven't", only what's next. */
    fun hint(s: Slot): String {
        val base = HINTS[s.badge.id] ?: s.badge.desc
        return when {
            s.have >= s.goal -> "$base · on its way"   // done, and handed out at the next reward check
            s.goal > 1 && s.have > 0 -> "$base · ${s.have} of ${s.goal}"
            else -> base
        }
    }

    // ------------------------------------------------------------------ the spotlight

    enum class Kind { Trophy, Finished, Gem, Star, Champion }

    /** What the spotlight shows about any one thing in the room. */
    data class Exhibit(
        val kind: Kind, val key: String, val title: String, val kicker: String, val lines: List<String>, val color: Long,
        val emoji: String = "", val appid: Int? = null, val icon: String = "", val earned: Boolean = true,
    )

    private val DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.UK)
    private val SHORT = DateTimeFormatter.ofPattern("d MMM", Locale.UK)
    private val MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.UK)

    fun day(at: Long, zone: ZoneId): String = DAY.format(Instant.ofEpochSecond(at).atZone(zone))
    fun shortDay(at: Long, zone: ZoneId): String = SHORT.format(Instant.ofEpochSecond(at).atZone(zone))
    fun month(m: YearMonth): String = MONTH.format(m)

    fun exhibit(s: Slot, zone: ZoneId): Exhibit {
        val b = s.badge
        return if (s.earnedAt != null) Exhibit(Kind.Trophy, "b:${b.id}", b.name, "${b.tier} trophy", buildList {
            add(b.desc)
            add("Earned ${day(s.earnedAt, zone)}")
            if (b.xp > 0) add("+${b.xp} XP · +1 🃏 pack")
        }, b.color, b.emoji)
        else Exhibit(Kind.Trophy, "b:${b.id}", b.name, "Still to come", buildList {
            add(HINTS[b.id] ?: b.desc)
            if (s.have >= s.goal) add("Done! It's on its way to your shelf.")
            else {
                if (s.goal > 1) add("${s.have} of ${s.goal} so far")
                add("No rush. It'll wait here for you.")
            }
        }, b.color, b.emoji, earned = false)
    }

    fun exhibit(p: Plaque, zone: ZoneId): Exhibit = Exhibit(Kind.Finished, "f:${p.appid}", p.name, "Finished game", buildList {
        add(if (p.finishedAt != null) "Finished ${day(p.finishedAt, zone)}" else "Finished. Every ending counts.")
        if (p.minutes >= 60) add("${p.minutes / 60} h of play") else if (p.minutes > 0) add("${p.minutes} min of play")
    }, 0xFFFBBF24, "🏁", appid = p.appid)

    fun exhibit(g: Gem, zone: ZoneId): Exhibit {
        val r = rarity(g.pct)
        return Exhibit(Kind.Gem, "g:${g.appid}:${g.name}", g.name, "${r.label} find", buildList {
            if (g.desc.isNotBlank()) add(g.desc)
            add(pctLabel(g.pct).replaceFirstChar { it.uppercase() } + " have this")
            add(g.game + if (g.at > 0) " · ${day(g.at, zone)}" else "")
        }, r.color, "💎", appid = g.appid, icon = g.icon)
    }

    fun exhibit(s: Star): Exhibit = Exhibit(Kind.Star, "s:${s.month}", "${s.season.name} star", "Season star", listOf(
        "You walked all ${Journey.TIERS} tiers of ${s.season.name}.", month(s.month),
    ), s.season.colorB, s.season.emoji)

    fun exhibit(c: Champion, zone: ZoneId): Exhibit = Exhibit(Kind.Champion, "c:${c.appid}", c.name, "Showdown champion", listOf(
        "Won a Showdown on ${day(c.at, zone)}", "Crowned by you, fair and square.",
    ), 0xFFFDE047, "👑", appid = c.appid)
}
