package com.emotionalleaves.gamelibrary.domain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.util.Locale

/**
 * 🪪 Your gamer card: a profile card to show off. The rules live here (pure, so they're easy to test): which stats show,
 * which three games are fanned across the top, the "vibe" line, the text that's copied, and how the choices are saved.
 */
object GamerCard {
    /** The settings key the card's choices are saved under (one JSON object). */
    const val KEY = "gamer_card"
    const val MAX_STATS = 4
    const val MOTTO_MAX = 40
    const val GAMES = 3

    enum class Style(val id: String, val label: String, val emoji: String) {
        Holo("holo", "Holo", "🌈"), Paper("paper", "Paper", "📜"), Midnight("midnight", "Midnight", "🌌");
        companion object { fun of(id: String?): Style = entries.firstOrNull { it.id == id } ?: Holo }
    }

    enum class Stat(val id: String, val emoji: String, val title: String) {
        HoursYear("hours_year", "⏱️", "Hours played this year"),
        Finished("finished", "🏁", "Games finished"),
        Rarest("rarest", "💎", "Rarest achievement"),
        Trophies("trophies", "🏆", "Trophies"),
        Achievements("achievements", "🏅", "Steam achievements"),
        Perfect("perfect", "💯", "Games at 100%"),
        Played("played", "🎮", "Games played"),
        Tried("tried", "🧭", "Library explored"),
        PlayDays("play_days", "📅", "Days with play this year"),
        Sessions("sessions", "🕹️", "Sessions"),
        Cards("cards", "🃏", "Cards collected"),
        TopGenre("genre", "🎨", "Favourite kind of game");
        companion object { fun of(id: String): Stat? = entries.firstOrNull { it.id == id } }
    }

    val DEFAULT_STATS = listOf(Stat.HoursYear, Stat.Finished, Stat.Rarest, Stat.Trophies).map { it.id }

    /**
     * What you chose. [games]: up to three appids (missing ones are filled with your most played). [color]: the signature
     * colour as ARGB, 0 = your theme's accent; [colorFrom] says where it came from ("theme:Ocean", "art:413150").
     */
    data class Settings(
        val games: List<Int> = emptyList(),
        val stats: List<String> = DEFAULT_STATS,
        val color: Long = 0L,
        val colorFrom: String = "",
        val motto: String = "",
        val style: Style = Style.Holo,
    ) {
        /** The same choices, tidied: known stats only, at most four, a one-line motto that fits. */
        fun normalized(): Settings = copy(
            games = games.distinct().take(GAMES),
            stats = stats.filter { Stat.of(it) != null }.distinct().take(MAX_STATS).ifEmpty { DEFAULT_STATS },
            motto = cleanMotto(motto),
        )

        fun toJson(): JsonObject = normalized().let { s ->
            JsonObject(mapOf(
                "games" to JsonArray(s.games.map { JsonPrimitive(it) }),
                "stats" to JsonArray(s.stats.map { JsonPrimitive(it) }),
                "color" to JsonPrimitive(s.color),
                "colorFrom" to JsonPrimitive(s.colorFrom),
                "motto" to JsonPrimitive(s.motto),
                "style" to JsonPrimitive(s.style.id),
            ))
        }

        companion object {
            /** Anything unreadable (or nothing saved yet) gives the defaults, never an error. */
            fun from(e: JsonElement?): Settings {
                val o = e as? JsonObject ?: (e as? JsonPrimitive)?.takeIf { it.isString }?.let { runCatching { Json.parseToJsonElement(it.content) as? JsonObject }.getOrNull() }
                    ?: return Settings()
                fun arr(k: String) = (o[k] as? JsonArray).orEmpty()
                return runCatching {
                    Settings(
                        games = arr("games").mapNotNull { it.jsonPrimitive.intOrNull },
                        stats = if (o["stats"] is JsonArray) arr("stats").map { it.jsonPrimitive.content } else DEFAULT_STATS,
                        color = (o["color"] as? JsonPrimitive)?.longOrNull ?: 0L,
                        colorFrom = (o["colorFrom"] as? JsonPrimitive)?.content.orEmpty(),
                        motto = (o["motto"] as? JsonPrimitive)?.content.orEmpty(),
                        style = Style.of((o["style"] as? JsonPrimitive)?.content),
                    ).normalized()
                }.getOrDefault(Settings())
            }
        }
    }

    /** One line, no more than [MOTTO_MAX] characters (emoji are never cut in half). */
    fun cleanMotto(s: String): String {
        val one = s.replace(Regex("\\s+"), " ").trimStart()
        if (one.codePointCount(0, one.length) <= MOTTO_MAX) return one
        return one.substring(0, one.offsetByCodePoints(0, MOTTO_MAX))
    }

    /** Ticks a stat on or off. Never more than four, and never none (the last one stays). */
    fun toggleStat(chosen: List<String>, id: String): List<String> = when {
        id in chosen -> if (chosen.size <= 1) chosen else chosen - id
        chosen.size >= MAX_STATS -> chosen
        else -> chosen + id
    }

    /** The three games fanned across the card: the ones you chose (if you still have them), then your most played. */
    fun topGames(games: List<GameView>, chosen: List<Int>, n: Int = GAMES): List<GameView> {
        val byId = games.associateBy { it.appid }
        val picked = chosen.distinct().mapNotNull { byId[it] }.take(n).toMutableList()
        val real = games.filter { it.root != Genres.ROOT_TOOLS && it.root != Genres.ROOT_DEMOS }
        for (g in real.filter { it.playtime > 0 }.sortedWith(compareBy({ -it.playtime }, { it.name }))) {
            if (picked.size >= n) break
            if (picked.none { it.appid == g.appid }) picked += g
        }
        // A brand-new library with nothing played yet: show what's there rather than an empty fan.
        for (g in real.sortedBy { it.name }) {
            if (picked.size >= n) break
            if (picked.none { it.appid == g.appid }) picked += g
        }
        return picked
    }

    // ------------------------------------------------------------------ numbers

    data class Rare(val game: String, val name: String, val pct: Float)

    /** Everything a stat could show, read once off the main thread. */
    data class Numbers(
        val year: Int = 0,
        val minutesYear: Int = 0,
        val finished: Int = 0,
        val rarest: Rare? = null,
        val trophies: Int = 0,
        val achievements: Int = 0,
        val perfect: Int = 0,
        val played: Int = 0,
        val owned: Int = 0,
        val playDays: Int = 0,
        val sessions: Int = 0,
        val cards: Int = 0,
        val topGenre: String? = null,
    )

    /** A stat as the card shows it: a big [value], a small [label], and sometimes a [detail] (the rarest one's name). */
    data class Shown(val stat: Stat, val value: String, val label: String, val detail: String? = null)

    fun hours(minutes: Int): String = when {
        minutes <= 0 -> "0 h"
        minutes < 60 -> "$minutes min"
        else -> "${minutes / 60} h"
    }

    /** "0.8%", "12%": one decimal only when it matters. */
    fun pct(p: Float): String = if (p < 10f) String.format(Locale.US, "%.1f%%", p).replace(".0%", "%") else "${Math.round(p)}%"

    private fun pl(n: Int, one: String, many: String) = if (n == 1) one else many

    /** How [stat] reads for these [n]umbers; null when there's nothing honest to show (no achievements yet, say). */
    fun show(stat: Stat, n: Numbers): Shown? = when (stat) {
        Stat.HoursYear -> Shown(stat, hours(n.minutesYear), if (n.year > 0) "played in ${n.year}" else "played this year")
        Stat.Finished -> Shown(stat, "${n.finished}", pl(n.finished, "game finished", "games finished"))
        Stat.Rarest -> n.rarest?.let { Shown(stat, pct(it.pct), "rarest achievement", "${it.name} · ${it.game}") }
        Stat.Trophies -> Shown(stat, "${n.trophies}", pl(n.trophies, "trophy", "trophies"))
        Stat.Achievements -> Shown(stat, "${n.achievements}", pl(n.achievements, "achievement", "achievements"))
        Stat.Perfect -> Shown(stat, "${n.perfect}", pl(n.perfect, "game at 100%", "games at 100%"))
        Stat.Played -> Shown(stat, "${n.played}", pl(n.played, "game played", "games played"))
        Stat.Tried -> if (n.owned == 0) null else Shown(stat, "${n.played * 100 / n.owned}%", "of library explored")
        Stat.PlayDays -> Shown(stat, "${n.playDays}", pl(n.playDays, "day with play", "days with play"))
        Stat.Sessions -> Shown(stat, "${n.sessions}", pl(n.sessions, "session", "sessions"))
        Stat.Cards -> Shown(stat, "${n.cards}", pl(n.cards, "card collected", "cards collected"))
        Stat.TopGenre -> n.topGenre?.let { Shown(stat, it, "favourite kind") }
    }

    /** The chosen stats, in the chosen order, leaving out any with nothing to show. */
    fun shown(chosen: List<String>, n: Numbers): List<Shown> =
        chosen.mapNotNull { Stat.of(it) }.distinct().take(MAX_STATS).mapNotNull { show(it, n) }

    // ------------------------------------------------------------------ vibe

    data class Vibe(val line: String, val why: List<String>)

    /** Words that describe how you like to play, by the tags of what you play most (first match wins). */
    private val FLAVOURS: List<Pair<String, Set<String>>> = listOf(
        "Cozy" to setOf("cozy", "relaxing", "farming sim", "life sim", "wholesome", "cute", "family friendly"),
        "Fearless" to setOf("souls-like", "difficult", "precision platformer", "bullet hell", "soulslike"),
        "Story-loving" to setOf("story rich", "choices matter", "visual novel", "narrative", "interactive fiction"),
        "One-more-run" to setOf("roguelike", "roguelite", "action roguelike", "bullet heaven", "deckbuilding"),
        "Thoughtful" to setOf("strategy", "grand strategy", "turn-based strategy", "turn-based combat", "card game", "puzzle", "tactics"),
        "Master-builder" to setOf("automation", "city builder", "base building", "colony sim", "building", "management", "sandbox"),
        "Wide-roaming" to setOf("open world", "exploration", "open world survival craft", "adventure"),
        "Quick-draw" to setOf("fps", "shooter", "battle royale", "pvp", "arena shooter", "competitive"),
        "Brave" to setOf("horror", "survival horror", "psychological horror"),
    )

    /** The noun each Gaming DNA archetype becomes (see Your DNA). */
    private val NOUNS = mapOf(
        "Deep Diver" to "deep diver", "Completionist" to "completionist", "Genre Hopper" to "genre hopper",
        "Explorer" to "explorer", "Cozy Wanderer" to "wanderer",
    )

    private val TIMES = mapOf(
        YearStory.TimeOfDay.Morning to "morning", YearStory.TimeOfDay.Afternoon to "afternoon",
        YearStory.TimeOfDay.Evening to "evening", YearStory.TimeOfDay.Night to "night-owl",
    )

    /** When you usually play, from the hours (0–23) games were started or last played. Needs a few to say anything. */
    fun usualTime(hours: List<Int>): YearStory.TimeOfDay? {
        if (hours.size < 3) return null
        val counts = hours.groupingBy { YearStory.TimeOfDay.of(it) }.eachCount()
        val best = counts.maxByOrNull { it.value } ?: return null
        // A real habit, not a coin toss: the top time needs at least 40% of them.
        return best.key.takeIf { best.value * 10 >= hours.size * 4 }
    }

    /**
     * "Cozy evening explorer": a flavour from your favourite tags (weighted, most first), when you usually play, and your
     * Gaming DNA archetype. Each part is left out when there's nothing to go on; never a judgement.
     */
    fun vibe(tags: List<String>, time: YearStory.TimeOfDay?, archetype: String?): Vibe {
        val why = ArrayList<String>()
        val top = tags.take(8).map { it.lowercase() }
        var flavour: String? = null
        loop@ for (t in top) for ((word, set) in FLAVOURS) if (t in set) {
            flavour = word; why += "You love ${tags[top.indexOf(t)]} games"; break@loop
        }
        val timeWord = time?.let { TIMES[it] }?.also { why += "You mostly play ${time.label}" }
        var noun = archetype?.let { NOUNS[it] }?.also { why += "Your Gaming DNA says $archetype" } ?: "player"
        // "Cozy … cozy wanderer" says it twice: keep the flavour, drop the repeat from the noun.
        if (flavour != null) noun = noun.split(' ').filterNot { it.equals(flavour, ignoreCase = true) }.joinToString(" ").ifEmpty { "player" }
        if (flavour == null && timeWord == null && noun == "player") return Vibe("Just getting started", listOf("Play a little and your vibe will show up here"))
        val line = listOfNotNull(flavour, timeWord, noun).joinToString(" ").replaceFirstChar { it.titlecase(Locale.ROOT) }
        return Vibe(line, why)
    }

    // ------------------------------------------------------------------ text

    /** A passport's machine-readable line: "GL<PLAYER<<DAFFY<DERP<<LV12<<2026<<<". Letters and digits only, padded with '<'. */
    fun machineLine(name: String, level: Int, year: Int, length: Int = 40): String {
        val clean = java.text.Normalizer.normalize(name.uppercase(Locale.ROOT), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "").replace(Regex("[^A-Z0-9]+"), "<").trim('<').ifEmpty { "PLAYER" }.take(18)
        return "GL<PLAYER<<$clean<<LV$level<<$year".padEnd(length, '<').take(length)
    }

    /** What "Copy profile text" puts on the clipboard. */
    fun profileText(name: String, level: Gamify.Level, vibe: String, motto: String, stats: List<Shown>, games: List<String>): String = buildString {
        appendLine("🪪 ${name.ifBlank { "Player" }} · Level ${level.level} ${level.title}")
        appendLine(vibe)
        if (motto.isNotBlank()) appendLine("“${motto.trim()}”")
        if (stats.isNotEmpty()) appendLine(stats.joinToString(" · ") { s -> "${s.stat.emoji} ${s.value} ${s.label}" + (s.detail?.let { " ($it)" } ?: "") })
        if (games.isNotEmpty()) appendLine("Top games: " + games.joinToString(", "))
        append("Made with Game Library")
    }
}
