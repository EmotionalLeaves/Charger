package com.emotionalleaves.gamelibrary

import com.emotionalleaves.gamelibrary.domain.CaseShelves
import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.Genres
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CasesTest {
    private val now = 1_800_000_000L
    private val day = 86_400L

    private fun all(shelves: List<CaseShelves.Shelf>) = shelves.flatMap { s -> s.games.map { it.appid } }

    private val lib = listOf(
        gv(1, "Alpha", playtime = 600, group = "RPGs", lastPlayed = now - 2 * day),
        gv(2, "Beta", playtime = 0, group = "RPGs"),
        gv(3, "Gamma", playtime = 50, group = "Shooters", status = "Finished", lastPlayed = now - 90 * day),
        gv(4, "Delta", playtime = 900, group = "RPGs", status = "Playing", lastPlayed = now - 20 * day),
        gv(5, "Demo", playtime = 5, group = "RPGs", root = Genres.ROOT_DEMOS),
        gv(6, "Tool", group = "Utilities", root = Genres.ROOT_TOOLS, lastPlayed = now - 800 * day, playtime = 30),
        gv(7, "Eps", playtime = 10, group = Genres.UNSORTED, status = "Backlog"),
        gv(8, "Zeta", playtime = 0, group = "Shooters", status = "Dropped"),
    )

    @Test fun everyGameIsOnExactlyOneShelfInEveryMode() {
        for (mode in CaseShelves.MODES.keys + "nonsense") {
            val ids = all(CaseShelves.shelves(lib, mode, now))
            assertEquals(mode, lib.map { it.appid }.sorted(), ids.sorted())
            assertTrue(mode, CaseShelves.shelves(lib, mode, now).none { it.games.isEmpty() })
        }
        assertTrue(CaseShelves.shelves(emptyList(), "genre", now).isEmpty())
    }

    @Test fun genreShelvesAreFullestFirstWithDemosAndToolsLast() {
        val s = CaseShelves.byGenre(lib)
        assertEquals(listOf("RPGs", "Shooters", Genres.UNSORTED, "Demos & prologues", "Tools & utilities"), s.map { it.title })
        // Most played first within a shelf.
        assertEquals(listOf(4, 1, 2), s[0].games.map { it.appid })
        assertEquals(Genres.color("RPGs"), s[0].color)
        // Keys are unique (they key the lazy list).
        assertEquals(s.size, s.map { it.key }.toSet().size)
    }

    @Test fun statusShelves() {
        assertEquals("Playing", CaseShelves.statusOf(GameView(9, "R", 10, now, "Games", "RPGs", recent = 30)))
        assertEquals("Started", CaseShelves.statusOf(gv(10, playtime = 10)))
        assertEquals("Never played", CaseShelves.statusOf(gv(11)))
        val s = CaseShelves.byStatus(lib)
        assertEquals(listOf("status:Playing", "status:Backlog", "status:Started", "status:Never played", "status:Finished", "status:Dropped"), s.map { it.key })
        assertEquals(listOf(4), s[0].games.map { it.appid })
    }

    @Test fun recentShelvesBucketByLastPlayed() {
        assertEquals("This week", CaseShelves.recencyOf(now - day, 10, now))
        assertEquals("This month", CaseShelves.recencyOf(now - 20 * day, 10, now))
        assertEquals("This year", CaseShelves.recencyOf(now - 200 * day, 10, now))
        assertEquals("Longer ago", CaseShelves.recencyOf(now - 400 * day, 10, now))
        assertEquals("Longer ago", CaseShelves.recencyOf(0, 10, now))
        assertEquals("Never played", CaseShelves.recencyOf(0, 0, now))
        val s = CaseShelves.byRecent(lib, now)
        assertEquals(listOf("recent:This week", "recent:This month", "recent:This year", "recent:Longer ago", "recent:Never played"), s.map { it.key })
        assertEquals(listOf(1), s[0].games.map { it.appid })
        // Never played is alphabetical.
        assertEquals(listOf("Beta", "Zeta"), s.last().games.map { it.name })
    }
}
