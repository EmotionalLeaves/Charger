package com.emotionalleaves.gamelibrary

import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.Genres
import com.emotionalleaves.gamelibrary.domain.Setup
import com.emotionalleaves.gamelibrary.domain.SmartCollections
import com.emotionalleaves.gamelibrary.domain.SmartCollections.Cond
import com.emotionalleaves.gamelibrary.domain.SmartCollections.Facts
import com.emotionalleaves.gamelibrary.domain.SmartCollections.Kind
import com.emotionalleaves.gamelibrary.domain.SmartCollections.Match
import com.emotionalleaves.gamelibrary.domain.SmartCollections.Smart
import com.emotionalleaves.gamelibrary.domain.SmartCollections.Sort
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import kotlin.random.Random

/** ✨ Smart collections: every kind of rule, ALL/ANY, sorting, the templates, saving, and speed on a big library. */
class SmartCollectionsTest {
    private val now = 1_800_000_000L
    private val day = 86400L
    private val today = LocalDate.of(2026, 12, 3)

    private fun g(id: Int, name: String, minutes: Int = 0, lastDaysAgo: Int? = null, group: String = "Roguelikes & Roguelites", root: String = Genres.ROOT_GAMES,
                  status: String? = null, addedDaysAgo: Int = 400, tags: List<String> = emptyList(), setup: Int = Setup.UNKNOWN) =
        GameView(id, name, minutes, lastDaysAgo?.let { now - it * day } ?: 0, root, group, status, now - addedDaysAgo * day, 0, tags, setup)

    private val sofa = Setup.flags(listOf("Full controller support"))
    private val coop = Setup.flags(listOf("Online Co-op"))
    private val lib = listOf(
        g(1, "Hades", 3000, 70, tags = listOf("Roguelike", "Action"), status = "Playing", setup = sofa),
        g(2, "Stardew Valley", 9000, 2, group = "Farming & Life Sims", tags = listOf("Farming Sim", "Cozy"), setup = sofa or coop),
        g(3, "Vampire Survivors", 60, 300, tags = listOf("Casual", "Arcade")),
        g(4, "Celeste", 0, group = "Puzzle & Platformers", tags = listOf("Platformer", "Short"), addedDaysAgo = 10),
        g(5, "Witcher 3", 700, 90, group = "RPGs", tags = listOf("RPG"), status = "Finished"),
        g(6, "Wallpaper Engine", 0, root = Genres.ROOT_TOOLS, group = "Tools", tags = listOf("Casual")),
        g(7, "Dead Cells", 500, 100, tags = listOf("Roguelite"), status = "Dropped", setup = Setup.flags(listOf("Single-player"))),
    )
    private val facts = Facts(now, today, achPct = mapOf(1 to 58, 2 to 90, 5 to 100, 7 to 0), upNext = setOf(4), withNotes = setOf(1), withGoals = setOf(2),
        gfn = setOf(1, 5), boost = setOf(5, 7), oldestSeen = now - 400 * day)

    private fun ids(s: Smart) = SmartCollections.evaluate(s, lib, facts).map { it.appid }
    private fun one(c: Cond, match: Match = Match.ALL) = Smart("x", "x", conds = listOf(c), match = match)

    @Test fun everyKindOfRule() {
        assertEquals(listOf(4), ids(one(Cond(Kind.GENRE, listOf("Puzzle & Platformers")))))
        assertEquals("a genre rule may ask for tools", listOf(6), ids(one(Cond(Kind.GENRE, listOf(Genres.ROOT_TOOLS))).copy(sort = Sort.NAME)))
        assertEquals("tags match without case; tools left out", listOf(3), ids(one(Cond(Kind.TAG, listOf("casual")))))
        assertEquals(listOf(1, 2, 3, 4), ids(one(Cond(Kind.STATUS, listOf("Finished", "Dropped"), not = true)).copy(sort = Sort.NAME)).sorted())
        assertEquals("Backlog includes games with no status", listOf(2, 3, 4), ids(one(Cond(Kind.STATUS, listOf("Backlog")))).sorted())
        assertEquals(listOf(2, 3, 4), ids(one(Cond(Kind.STATUS, listOf(SmartCollections.NO_STATUS)))).sorted())
        assertEquals(listOf(4), ids(one(Cond(Kind.PLAYTIME, listOf("never")))))
        assertEquals(listOf(3, 4), ids(one(Cond(Kind.PLAYTIME, listOf("lt2")))).sorted())
        assertEquals(listOf(7), ids(one(Cond(Kind.PLAYTIME, listOf("2to10")))))
        assertEquals(listOf(5, 7), ids(one(Cond(Kind.PLAYTIME, listOf("2to20")))).sorted())
        assertEquals(listOf(1, 2, 5), ids(one(Cond(Kind.PLAYTIME, listOf("gt10")))).sorted())
        assertEquals(listOf(2), ids(one(Cond(Kind.PLAYED, days = 30))))
        assertEquals("never played counts as not played lately", listOf(1, 3, 4, 5, 7), ids(one(Cond(Kind.PLAYED, days = 30, not = true))).sorted())
        assertEquals(listOf(4), ids(one(Cond(Kind.ADDED, days = 30))))
        assertEquals(listOf(7), ids(one(Cond(Kind.ACHIEVEMENTS, listOf("none")))))
        assertEquals(listOf(1), ids(one(Cond(Kind.ACHIEVEMENTS, listOf("some")))))
        assertEquals(listOf(2, 5), ids(one(Cond(Kind.ACHIEVEMENTS, listOf("80")))).sorted())
        assertEquals(listOf(2), ids(one(Cond(Kind.ACHIEVEMENTS, listOf("almost")))))
        assertEquals(listOf(5), ids(one(Cond(Kind.ACHIEVEMENTS, listOf("all")))))
        assertEquals(listOf(1, 2), ids(one(Cond(Kind.SETUP, listOf(Setup.SOFA)))).sorted())
        assertEquals(listOf(2), ids(one(Cond(Kind.SETUP, listOf(Setup.TOGETHER)))))
        assertEquals(listOf(1, 5), ids(one(Cond(Kind.CLOUD, listOf("gfn")))).sorted())
        assertEquals(listOf(1, 5, 7), ids(one(Cond(Kind.CLOUD, listOf("any")))).sorted())
        assertEquals(listOf(4), ids(one(Cond(Kind.UP_NEXT))))
        assertEquals(listOf(1), ids(one(Cond(Kind.NOTES))))
        assertEquals(listOf(2), ids(one(Cond(Kind.GOALS))))
    }

    @Test fun allAndAnySortAndLimit() {
        val conds = listOf(Cond(Kind.TAG, listOf("Roguelike", "Roguelite")), Cond(Kind.PLAYTIME, listOf("never")))
        assertEquals(emptyList<Int>(), ids(Smart("a", "a", conds = conds)))
        assertEquals("by name: Celeste, Dead Cells, Hades", listOf(4, 7, 1), ids(Smart("a", "a", match = Match.ANY, conds = conds)))
        val any = Smart("a", "a", match = Match.ANY, conds = conds)
        assertEquals(listOf(1, 7, 4), ids(any.copy(sort = Sort.MOST)))
        assertEquals(listOf(4, 7, 1), ids(any.copy(sort = Sort.LEAST)))
        assertEquals(listOf(1, 7, 4), ids(any.copy(sort = Sort.RECENT)))
        assertEquals(listOf(4), ids(any.copy(sort = Sort.ADDED, limit = 1)))
        val daily = ids(any.copy(sort = Sort.DAILY))
        assertEquals("the same all day", daily, ids(any.copy(sort = Sort.DAILY)))
        assertEquals(setOf(1, 4, 7), daily.toSet())
        assertEquals("no rules: the whole library, minus tools", 6, ids(Smart("e", "e")).size)
        assertEquals("a rule with nothing chosen is ignored", 6, ids(one(Cond(Kind.TAG))).size)
    }

    @Test fun templatesFillAsDescribed() {
        fun t(key: String) = SmartCollections.evaluate(SmartCollections.template(key)!!.smart, lib, facts).map { it.appid }.toSet()
        assertEquals(setOf(3, 4), t("short"))
        assertEquals("2–20 h, not played in 60 days, not finished or dropped", emptySet<Int>(), t("unfinished"))
        val more = lib + g(8, "Slay the Spire", 900, 120)
        assertEquals(setOf(8), SmartCollections.evaluate(SmartCollections.template("unfinished")!!.smart, more, facts).map { it.appid }.toSet())
        assertEquals(setOf(2), t("cozy"))
        assertEquals(setOf(1, 2), t("sofa"))
        assertEquals(setOf(2), t("together"))
        assertEquals(setOf(4), t("fresh"))
        assertEquals(setOf(2), t("almost"))
        assertEquals(7, SmartCollections.TEMPLATES.size)
    }

    @Test fun readsAsASentence() {
        val s = Smart("x", "x", conds = listOf(Cond(Kind.GENRE, listOf("Roguelikes & Roguelites")), Cond(Kind.PLAYTIME, listOf("never"))))
        assertEquals("Games in Roguelikes & Roguelites and never played", SmartCollections.sentence(s))
        assertEquals("Games tagged Cozy, Relaxing or Puzzle or not played in the last 2 months",
            SmartCollections.sentence(Smart("x", "x", match = Match.ANY, conds = listOf(Cond(Kind.TAG, listOf("Cozy", "Relaxing", "Puzzle")), Cond(Kind.PLAYED, days = 60, not = true)))))
        assertEquals("not Finished, Dropped or Not for me", SmartCollections.phrase(Cond(Kind.STATUS, listOf("Finished", "Dropped", "Not for me"), not = true)))
        assertEquals("added over a month ago", SmartCollections.phrase(Cond(Kind.ADDED, days = 30, not = true)))
        assertEquals("good on the sofa", SmartCollections.phrase(Cond(Kind.SETUP, listOf(Setup.SOFA))))
        assertEquals("Every game in your library", SmartCollections.sentence(Smart("x", "x")))
        // Every kind reads without crashing, with and without "not".
        Kind.entries.forEach { k -> listOf(false, true).forEach { n -> assertTrue(SmartCollections.phrase(Cond(k, listOf("x"), 7, n)).isNotBlank()) } }
    }

    @Test fun savesAndLoadsEverything() {
        val list = SmartCollections.TEMPLATES.map { it.smart } + Smart("s1", "Mine", "🌙", Match.ANY,
            listOf(Cond(Kind.NOTES, not = true), Cond(Kind.CLOUD, listOf("boost")), Cond(Kind.ADDED, days = 14)), Sort.LEAST, 20)
        val back = SmartCollections.fromJson(kotlinx.serialization.json.Json.parseToJsonElement(SmartCollections.toJson(list).toString()))
        assertEquals(list, back)
        // Unknown rules (from a newer version) and broken entries are skipped, not fatal.
        val odd = kotlinx.serialization.json.Json.parseToJsonElement("""[{"id":"a","name":"A","rules":[{"kind":"price"},{"kind":"notes"}]}, 5, {"name":"no id"}]""")
        assertEquals(listOf(Smart("a", "A", conds = listOf(Cond(Kind.NOTES)))), SmartCollections.fromJson(odd))
        assertEquals(emptyList<Smart>(), SmartCollections.fromJson(null))
        assertTrue(SmartCollections.newId(listOf("x")).startsWith("s"))
    }

    /** 2,000 games, 10 smart collections (every template and three of your own): well under a frame's worth of work each time. */
    @Test fun fastOnABigLibrary() {
        val r = Random(7)
        val groups = listOf("Roguelikes & Roguelites", "Farming & Life Sims", "RPGs", "Puzzle & Platformers", "Shooters", "Strategy")
        val tagPool = listOf("Cozy", "Relaxing", "Roguelike", "Short", "Casual", "Arcade", "Puzzle", "RPG", "Open World", "Co-op", "Farming Sim", "Horror", "Story Rich",
            "Pixel Graphics", "Strategy", "Difficult", "Sci-fi", "Fantasy", "Platformer", "Simulation")
        val big = (1..2000).map { i ->
            g(i, "Game $i ${r.nextInt(100000)}", if (r.nextInt(3) == 0) 0 else r.nextInt(6000), if (r.nextBoolean()) r.nextInt(400) else null,
                groups[r.nextInt(groups.size)], status = listOf(null, null, "Playing", "Finished", "Dropped")[r.nextInt(5)], addedDaysAgo = r.nextInt(500),
                tags = List(15) { tagPool[r.nextInt(tagPool.size)] }.distinct(), setup = if (r.nextBoolean()) sofa or coop else Setup.UNKNOWN)
        }
        val f = Facts(now, today, achPct = big.filter { r.nextInt(3) == 0 }.associate { it.appid to r.nextInt(101) }, upNext = setOf(5, 9),
            withNotes = (1..300).toSet(), gfn = (1..800).toSet(), boost = (500..1200).toSet(), oldestSeen = now - 500 * day)
        val ten = SmartCollections.TEMPLATES.map { it.smart } + listOf(
            Smart("a", "A", conds = listOf(Cond(Kind.GENRE, listOf("RPGs", "Strategy")), Cond(Kind.CLOUD, listOf("any")), Cond(Kind.NOTES, not = true)), sort = Sort.DAILY),
            Smart("b", "B", match = Match.ANY, conds = listOf(Cond(Kind.TAG, listOf("Horror", "Difficult")), Cond(Kind.PLAYED, days = 14)), sort = Sort.RECENT),
            Smart("c", "C", conds = listOf(Cond(Kind.STATUS, listOf("Backlog")), Cond(Kind.PLAYTIME, listOf("never", "gt10")), Cond(Kind.UP_NEXT, not = true)), sort = Sort.NAME, limit = 50),
        )
        assertEquals(10, ten.size)
        repeat(5) { SmartCollections.evaluateAll(ten, big, f) }   // warm up the JIT
        val runs = 20
        val t0 = System.nanoTime()
        var total = 0
        repeat(runs) { total += SmartCollections.evaluateAll(ten, big, f).values.sumOf { it.size } }
        val ms = (System.nanoTime() - t0) / 1e6 / runs
        println("Smart collections: 10 over 2,000 games in %.2f ms (%d games placed)".format(ms, total / runs))
        assertTrue("took $ms ms", ms < 60.0)
        assertTrue(total > 0)
    }
}
