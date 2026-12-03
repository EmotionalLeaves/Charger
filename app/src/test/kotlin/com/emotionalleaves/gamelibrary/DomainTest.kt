package com.emotionalleaves.gamelibrary

import com.emotionalleaves.gamelibrary.data.SteamParse
import com.emotionalleaves.gamelibrary.data.StoreParse
import com.emotionalleaves.gamelibrary.domain.Cards
import com.emotionalleaves.gamelibrary.domain.Gamify
import com.emotionalleaves.gamelibrary.domain.Journey
import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.Genres
import com.emotionalleaves.gamelibrary.domain.Logic
import com.emotionalleaves.gamelibrary.domain.Plan
import com.emotionalleaves.gamelibrary.domain.Remind
import com.emotionalleaves.gamelibrary.domain.TodayBoard
import com.emotionalleaves.gamelibrary.domain.MapLayout
import com.emotionalleaves.gamelibrary.domain.World
import com.emotionalleaves.gamelibrary.update.UpdateCheck
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.emotionalleaves.gamelibrary.domain.Room
import java.time.LocalDate
import kotlin.math.hypot
import kotlin.random.Random

fun fixture(name: String): String = DomainTest::class.java.classLoader!!.getResource(name)!!.readText()

fun gv(appid: Int, name: String = "Game $appid", playtime: Int = 0, group: String = "RPGs", root: String = Genres.ROOT_GAMES,
       status: String? = null, tags: List<String> = emptyList(), lastPlayed: Long = 0) =
    GameView(appid, name, playtime, lastPlayed, root, group, status, tags = tags)

class DomainTest {
    // ------------------------------------------------------------ genres
    @Test fun realLibrarySampleClassifies() {
        val wrong = Json.parseToJsonElement(fixture("real_library_sample.json")).jsonArray.mapNotNull { e ->
            val o = e as JsonObject
            val name = o["name"]!!.jsonPrimitive.content
            val (_, group) = Genres.classify(name, o["type"]!!.jsonPrimitive.content, o["is_free"]!!.jsonPrimitive.content == "true",
                o["genres"]!!.jsonArray.map { it.jsonPrimitive.content }, tags = o["tags"]!!.jsonArray.map { it.jsonPrimitive.content })
            val want = o["expected"]!!.jsonPrimitive.content
            if (group != want) "$name: $group != $want" else null
        }
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }

    @Test fun everyGroupHasAColor() = Genres.GROUP_NAMES.forEach { assertTrue(it, it in Genres.COLORS) }

    @Test fun overrideWins() {
        assertEquals(Genres.ROOT_GAMES to "Shooters", Genres.classify("Stardew Valley", genres = listOf("Simulation"), override = "Shooters"))
    }

    // ------------------------------------------------------------ steam parsing
    @Test fun ownedGamesSkipBrokenRows() {
        val games = SteamParse.owned(SteamParse.parse(fixture("owned_games.json")))
        assertEquals(listOf(413150, 1145360, 730, 1091500), games.map { it.appid })
        assertEquals(2410, games[0].playtimeForever)
        assertTrue(SteamParse.ownedHidden(SteamParse.parse(fixture("owned_private.json"))))
        assertFalse(SteamParse.ownedHidden(SteamParse.parse(fixture("owned_games.json"))))
    }

    @Test fun appDetailsParse() {
        val d = SteamParse.appDetails(413150, SteamParse.parse(fixture("appdetails_stardew.json")))
        assertTrue(d.ok); assertEquals(listOf(123, 456), d.dlc)
        assertFalse("<b>" in d.shortDescription)
        assertFalse(SteamParse.appDetails(999, SteamParse.parse(fixture("appdetails_fail.json"))).ok)
    }

    @Test fun achievementsFallBackToApiName() {
        val a = SteamParse.achievements(SteamParse.parse(fixture("achievements_player.json")), SteamParse.parse(fixture("achievements_schema.json")))
        assertEquals(2, a.count { it.achieved }); assertEquals(4, a.size)
        assertEquals("Greenhorn", a[0].name); assertEquals("Achievement_3", a[3].name)
    }

    @Test fun profileInput() {
        assertEquals(SteamParse.Profile.Vanity("gabelogannewell"), SteamParse.parseProfileInput("https://steamcommunity.com/id/gabelogannewell/"))
        assertEquals(SteamParse.Profile.Id("76561197960287930"), SteamParse.parseProfileInput("steamcommunity.com/profiles/76561197960287930"))
        assertNull(SteamParse.parseProfileInput("hello world!!"))
    }

    @Test fun storeItemsAndTags() {
        val names = SteamParse.tagList(SteamParse.parse(fixture("real_taglist.json")))
        assertTrue(names.size > 300); assertEquals("Action", names[19])
        val items = SteamParse.storeItems(SteamParse.parse(fixture("real_store_items.json")), names)
        assertEquals("software", items.getValue(431960).type)
    }

    // ------------------------------------------------------------ owned DLC from the store
    @Test fun storeUserdata() {
        assertEquals(listOf(10, 20, 30), StoreParse.ownedApps("""{"rgWishlist":[],"rgOwnedPackages":[1],"rgOwnedApps":[10,20,30]}"""))
        assertEquals(emptyList<Int>(), StoreParse.ownedApps("""{"rgOwnedApps":[]}"""))
        assertNull(StoreParse.ownedApps("<html>login</html>"))
        assertTrue(StoreParse.cookieOk("sessionid=a; steamLoginSecure=7656%7C%7Cabc"))
        assertFalse(StoreParse.cookieOk("sessionid=a"))
        assertFalse(StoreParse.cookieOk(null))
    }

    // ------------------------------------------------------------ logic
    @Test fun pickFallsBackWhenMoodEmpty() {
        val games = listOf(gv(1, playtime = 500, tags = listOf("Horror")), gv(2, playtime = 900, tags = listOf("Horror")))
        assertTrue(Logic.moodFilter(games, "cozy").isEmpty())
        assertNotNull(Logic.pick(games, "cozy"))
    }

    @Test fun pickAvoidsLastPick() {
        val games = listOf(gv(1), gv(2))
        repeat(30) { assertEquals(2, Logic.pick(games, null, Random(it), avoid = setOf(1))!!.appid) }
    }

    @Test fun finishedAndToolsNeverPicked() {
        val games = listOf(gv(1, status = "Finished"), gv(2, root = Genres.ROOT_TOOLS), gv(3, status = "Not for me"))
        assertNull(Logic.pick(games, null))
    }

    @Test fun rediscoveryCapsAtThree() {
        val now = 2_000_000_000L
        val games = (1..20).map { gv(it, playtime = it * 100, lastPlayed = now - it * 86400L * 30) }
        val r = Logic.rediscovery(games, now)
        assertTrue(r.size <= 3); assertEquals(r.size, r.map { it.second.appid }.toSet().size)
    }

    @Test fun searchFindsByName() {
        val games = listOf(gv(1, "Stardew Valley"), gv(2, "Hades"), gv(3, "Hades II"))
        assertEquals(listOf(2, 3), Logic.search(games, "hades").map { it.appid }.sorted())
    }

    // ------------------------------------------------------------ gamify
    @Test fun levelsMonotonic() {
        var last = 0
        for (lvl in 2..40) { val t = Gamify.threshold(lvl); assertTrue(t > last); last = t }
        assertEquals(1, Gamify.levelFor(0).level)
        assertEquals(2, Gamify.levelFor(Gamify.threshold(2)).level)
        assertTrue("first level comes quickly", Gamify.threshold(2) <= 120)
    }

    @Test fun dailyQuestsStablePerDay() {
        val d = LocalDate.of(2026, 12, 1)
        assertEquals(Gamify.dailyQuests(d), Gamify.dailyQuests(d))
        assertEquals(3, Gamify.dailyQuests(d).size)
        assertEquals(3, Gamify.dailyQuests(d).map { it.id }.toSet().size)
    }

    @Test fun badgeTiers() {
        assertTrue(Gamify.BADGES.all { it.tier in setOf("Bronze", "Silver", "Gold") })
        assertEquals(Gamify.BADGES.size, Gamify.BADGE_BY_ID.size)
    }

    // ------------------------------------------------------------ cards
    @Test fun rarityGrowsWithPlay() {
        assertEquals(Cards.Rarity.COMMON, Cards.rarity(gv(1, playtime = 0)))
        assertEquals(Cards.Rarity.RARE, Cards.rarity(gv(1, playtime = 12 * 60)))
        assertEquals(Cards.Rarity.EPIC, Cards.rarity(gv(1, playtime = 60, status = "Finished")))
        assertEquals(Cards.Rarity.LEGENDARY, Cards.rarity(gv(1, playtime = 200 * 60)))
    }

    @Test fun everyPackHasARareOrBetter() {
        val games = (1..60).map { gv(it, playtime = if (it % 10 == 0) 20 * 60 else 30) }
        repeat(200) { seed ->
            val pack = Cards.openPack(games, Random(seed))
            assertEquals(Cards.PACK_SIZE, pack.size)
            assertEquals("no repeats in one pack", Cards.PACK_SIZE, pack.map { it.game.appid }.toSet().size)
            assertTrue(pack.any { it.rarity >= Cards.Rarity.RARE })
            assertEquals("best card last", pack.maxOf { it.rarity }, pack.last().rarity)
        }
        assertTrue(Cards.openPack(emptyList()).isEmpty())
    }

    // ------------------------------------------------------------ map + world geometry
    @Test fun mapLayoutNoOverlapAndEdgesResolve() {
        val games = (1..80).map { gv(it, group = Genres.GROUP_NAMES[it % 7], playtime = it) }
        val expanded = setOf(MapLayout.groupId(Genres.ROOT_GAMES, Genres.GROUP_NAMES[1]))
        val l = MapLayout.layout(games, expanded)
        l.edges.forEach { assertNotNull(l.byId[it.a]); assertNotNull(l.byId[it.b]) }
        val boxes = l.nodes.filter { it.kind == "group" || it.kind == "game" }
        for (i in boxes.indices) for (j in i + 1 until boxes.size) {
            val a = boxes[i]; val b = boxes[j]
            val overlap = a.x < b.x + b.w && b.x < a.x + a.w && a.y < b.y + b.h && b.y < a.y + a.h
            assertFalse("${a.label} overlaps ${b.label}", overlap)
        }
        assertTrue(l.nodes.all { it.x + it.w <= l.width + 1 && it.y + it.h <= l.height + 1 })
        assertEquals(1f, MapLayout.fitScale(0f, 400f))
    }

    @Test fun groupSortAndFilter() {
        val games = listOf(gv(1, "b", 10, status = "Playing"), gv(2, "a", 0), gv(3, "c", 99, status = "Finished"))
        assertEquals(listOf(2, 1, 3), MapLayout.sortGames(games, "name").map { it.appid })
        assertEquals(listOf(3, 1, 2), MapLayout.sortGames(games, "playtime").map { it.appid })
        assertEquals(listOf(2), MapLayout.filterGames(games, "unplayed").map { it.appid })
        assertEquals(listOf(2), MapLayout.filterGames(games, "Backlog").map { it.appid })
    }

    @Test fun worldIslandsDontOverlapAndFogLifts() {
        val games = (1..300).map { gv(it, group = Genres.GROUP_NAMES[(it * 7) % Genres.GROUP_NAMES.size], playtime = if (it % 3 == 0) 60 else 0) }
        val w = World.build(games)
        assertTrue(w.islands.size >= 10)
        for (i in w.islands.indices) for (j in i + 1 until w.islands.size) {
            val a = w.islands[i]; val b = w.islands[j]
            assertTrue("${a.group} touches ${b.group}", hypot(a.x - b.x, a.y - b.y) >= a.r + b.r)
        }
        w.islands.forEach { assertTrue(it.x - it.r >= 0 && it.y - it.r >= 0 && it.x + it.r <= w.width && it.y + it.r <= w.height) }
        val isl = w.islands.first()
        val full = isl.copy(tried = isl.total)
        assertTrue(World.fog(full).isEmpty())
        assertTrue(World.fog(isl.copy(tried = 0)).size > World.fog(isl.copy(tried = isl.total / 2)).size)
        assertEquals(World.coast(isl), World.coast(isl))
        assertEquals(isl.group, World.hit(w, isl.x, isl.y)?.group)
        assertEquals(w.islands.filter { it.discovered }.map { it.group }.toSet(), World.newlyDiscovered(w, emptySet()).map { it.group }.toSet())
        assertTrue(World.build(emptyList()).islands.isEmpty())
    }

    // ------------------------------------------------------------ updates
    @Test fun versionCompare() {
        assertTrue(UpdateCheck.isNewer("v2.0.1", "2.0.0"))
        assertTrue(UpdateCheck.isNewer("v2.0.0", "1.7.1"))
        assertFalse(UpdateCheck.isNewer("v2.0.0", "2.0.0"))
        assertFalse(UpdateCheck.isNewer("v1.9", "2.0.0"))
    }

    @Test fun releaseParse() {
        val json = """{"tag_name":"v2.1.0","draft":false,"prerelease":false,"body":"## What's new\n- Cards!\nSHA-256: x",
            "assets":[{"name":"GameLibrary-2.1.0.apk","browser_download_url":"https://github.com/x/y/releases/download/v2.1.0/a.apk","size":123,"digest":"sha256:abc"}]}"""
        val r = UpdateCheck.parse(json, "2.0.0")!!
        assertEquals("2.1.0", r.version); assertEquals("abc", r.sha256); assertEquals("What's new", r.note)
        assertNull(UpdateCheck.parse(json, "2.1.0"))
        assertNull(UpdateCheck.parse(json.replace("\"prerelease\":false", "\"prerelease\":true"), "1.0.0"))
    }

    @Test fun setsNeedTwoCardsAndCompleteOnce() {
        val games = listOf(gv(1, group = "RPGs"), gv(2, group = "RPGs"), gv(3, group = "Shooters"), gv(4, group = "Puzzle & Platformers"), gv(5, group = "Puzzle & Platformers"))
        val sets = Cards.sets(games, setOf(1, 2, 3, 4))
        assertEquals(listOf("Puzzle & Platformers", "RPGs"), sets.map { it.group })
        assertTrue(sets.first { it.group == "RPGs" }.complete)
        assertFalse(sets.first { it.group == "Puzzle & Platformers" }.complete)
        assertEquals(4, sets.first { it.group == "Puzzle & Platformers" }.games.first().appid)
    }

    @Test fun triagePoolOnlyUnsortedUnplayed() {
        val games = listOf(gv(1), gv(2, playtime = 5), gv(3, status = "Not for me"), gv(4), gv(5, root = Genres.ROOT_TOOLS))
        assertEquals(listOf(1), com.emotionalleaves.gamelibrary.ui.screens.triagePool(games, setOf(4)).map { it.appid })
    }

    @Test fun bingoCardIsStableAllWeekWithFreeMiddle() {
        val mon = java.time.LocalDate.of(2026, 11, 30)
        val a = com.emotionalleaves.gamelibrary.domain.Bingo.card(mon, listOf("Roguelike", "Farming", "Shooter"))
        val b = com.emotionalleaves.gamelibrary.domain.Bingo.card(mon.plusDays(6), listOf("Roguelike", "Farming", "Shooter"))
        assertEquals(a, b)
        assertEquals(9, a.size)
        assertEquals("free", a[4].id)
        assertEquals(9, a.map { it.id }.distinct().size)
        assertEquals(2, a.count { it.id.startsWith("g:") })
        assertTrue(a != com.emotionalleaves.gamelibrary.domain.Bingo.card(mon.plusDays(7), listOf("Roguelike", "Farming", "Shooter")))
    }

    @Test fun bingoLinesAndNudge() {
        val B = com.emotionalleaves.gamelibrary.domain.Bingo
        val none = List(9) { it == 4 }
        assertTrue(B.lines(none).isEmpty())
        assertEquals(2, B.closest(none))
        val diag = List(9) { it in setOf(0, 4, 8) }
        assertEquals(listOf(6), B.lines(diag))
        assertEquals(8, B.lines(List(9) { true }).size)
        val f = com.emotionalleaves.gamelibrary.domain.Gamify.Facts(sessions = 5)
        f.groups += "Farming"
        assertEquals(3, B.have(com.emotionalleaves.gamelibrary.domain.Bingo.Cell("s3", "", "", 3), f))
        assertEquals(1, B.have(com.emotionalleaves.gamelibrary.domain.Bingo.Cell("g:Farming", "", ""), f))
        assertEquals(0, B.have(com.emotionalleaves.gamelibrary.domain.Bingo.Cell("g:Shooter", "", ""), f))
    }

    @Test fun duelStatsDealAndRounds() {
        val D = com.emotionalleaves.gamelibrary.domain.Duel
        val wk = java.time.LocalDate.of(2026, 11, 30)
        fun gv(id: Int, mins: Int) = com.emotionalleaves.gamelibrary.domain.GameView(id, "G$id", mins, 0, "Action", "Shooter")
        val big = D.fighter(gv(1, 300 * 60), true, 80, wk)
        assertEquals(100, big[com.emotionalleaves.gamelibrary.domain.Duel.Stat.POWER]); assertEquals(100, big[com.emotionalleaves.gamelibrary.domain.Duel.Stat.RARITY]); assertEquals(80, big[com.emotionalleaves.gamelibrary.domain.Duel.Stat.MASTERY])
        val small = D.fighter(gv(2, 0), false, null, wk)
        assertEquals(1, small[com.emotionalleaves.gamelibrary.domain.Duel.Stat.POWER]); assertEquals(18, small[com.emotionalleaves.gamelibrary.domain.Duel.Stat.RARITY]); assertEquals(1, small[com.emotionalleaves.gamelibrary.domain.Duel.Stat.MASTERY])
        com.emotionalleaves.gamelibrary.domain.Duel.Stat.entries.forEach { assertTrue(big[it] in 1..100 && small[it] in 1..100) }
        assertEquals(1, D.round(big, small, com.emotionalleaves.gamelibrary.domain.Duel.Stat.POWER)); assertEquals(-1, D.round(small, big, com.emotionalleaves.gamelibrary.domain.Duel.Stat.POWER)); assertEquals(0, D.round(big, big, com.emotionalleaves.gamelibrary.domain.Duel.Stat.LUCK))
        val lib = (1..40).map { D.fighter(gv(it, it * 120), false, null, wk) }
        assertNull(D.deal(lib.take(4), lib))
        val (hand, rival) = D.deal(lib.take(8), lib, kotlin.random.Random(3))!!
        assertEquals(5, hand.size); assertEquals(5, rival.size)
        assertTrue(hand.map { it.game.appid }.intersect(rival.map { it.game.appid }.toSet()).isEmpty())
        assertTrue(D.yourTurn(0) && !D.yourTurn(1) && D.yourTurn(4))
    }

    @Test fun dailyBossDecks() {
        val D = com.emotionalleaves.gamelibrary.domain.Duel
        val wk = java.time.LocalDate.of(2026, 11, 30)
        fun gv(id: Int, mins: Int) = com.emotionalleaves.gamelibrary.domain.GameView(id, "G$id", mins, 0, "Action", "Shooter")
        val lib = (1..30).map { D.fighter(gv(it, if (it <= 10) 0 else it * 600), false, null, wk) }
        val mine = lib.drop(20)
        val hoard = D.bossDeck(D.BOSSES.first { it.id == "hoarder" }, mine, lib, kotlin.random.Random(1))!!
        assertEquals(5, hoard.size)
        assertTrue(hoard.all { it.game.playtime >= 23 * 600 })
        val stranger = D.bossDeck(D.BOSSES.first { it.id == "stranger" }, mine, lib)!!
        assertTrue(stranger.all { it.game.playtime == 0 })
        assertEquals(D.bossFor(java.time.LocalDate.of(2026, 12, 2)), D.bossFor(java.time.LocalDate.of(2026, 12, 2)))
        assertEquals(D.BOSSES.size, (0 until D.BOSSES.size).map { D.bossFor(java.time.LocalDate.of(2026, 12, 1).plusDays(it.toLong())) }.toSet().size)
    }

    @Test fun newSquaresAndQuestsOnlyJoinLater() {
        val B = com.emotionalleaves.gamelibrary.domain.Bingo
        assertEquals(B.POOL.size, B.POOL.map { it.id }.toSet().size)
        val before = (0 until 20).flatMap { B.card(java.time.LocalDate.of(2026, 11, 30).minusWeeks(it.toLong()), listOf("A", "B")) }
        assertTrue("duel/ach/treasure squares never appear before their start week", before.none { it.id in setOf("duel", "ach", "treasure2") })
        val later = (0 until 30).flatMap { B.card(java.time.LocalDate.of(2026, 12, 14).plusWeeks(it.toLong()), listOf("A", "B")) }
        assertTrue(later.any { it.id == "treasure2" })
        assertTrue("no treasure square without a world", (0 until 30).flatMap { B.card(java.time.LocalDate.of(2026, 12, 14).plusWeeks(it.toLong()), listOf("A"), hasWorld = false) }.none { it.id == "treasure2" })
        val G = com.emotionalleaves.gamelibrary.domain.Gamify
        assertTrue(G.dailyQuests(java.time.LocalDate.of(2026, 12, 2)).none { it.id == "duel" || it.id == "ach" })
        assertEquals(B.cell("g:Farming").text, "Play something Farming")
    }

    @Test fun worldSkyFollowsTheClock() {
        val noon = com.emotionalleaves.gamelibrary.ui.screens.skyFor(12f)
        val midnight = com.emotionalleaves.gamelibrary.ui.screens.skyFor(0f)
        val dusk = com.emotionalleaves.gamelibrary.ui.screens.skyFor(19f)
        assertEquals(0f, noon.second); assertEquals(1f, midnight.second)
        assertTrue(dusk.third > 0.5f && dusk.second in 0.1f..0.9f)
    }

    @Test fun gamingDnaArchetypes() {
        fun gv(id: Int, mins: Int, group: String) = com.emotionalleaves.gamelibrary.domain.GameView(id, "G$id", mins, 0, "Games", group)
        val D = com.emotionalleaves.gamelibrary.ui.screens.Dna
        assertEquals("Deep Diver", D.of(listOf(gv(1, 6000, "RPGs"), gv(2, 100, "Shooters"), gv(3, 0, "Puzzle")), 0).archetype.name)
        assertEquals("Completionist", D.of(listOf(gv(1, 100, "RPGs"), gv(2, 100, "Shooters"), gv(3, 100, "Puzzle"), gv(4, 100, "Racing")), 3).archetype.name)
        val p = D.of(listOf(gv(1, 600, "RPGs"), gv(2, 150, "Shooters"), gv(3, 0, "Puzzle")), 0)
        assertEquals(1f, p.axes.first().second); assertEquals(0.5f, p.axes[1].second)
        assertEquals(66, p.playedShare)
        assertEquals("Cozy Wanderer", D.of(emptyList(), 0).archetype.name)
    }

    @Test fun petGrowsAndNeverGetsSad() {
        val P = com.emotionalleaves.gamelibrary.domain.Pet
        assertEquals(0, P.stage(1)); assertEquals(0, P.stage(2)); assertEquals(1, P.stage(3)); assertEquals(4, P.stage(60))
        assertEquals(1, P.toNextStage(2)); assertEquals(null, P.toNextStage(25))
        val d = java.time.LocalDate.of(2026, 12, 2)
        assertEquals(com.emotionalleaves.gamelibrary.domain.Pet.Mood.Happy, P.mood(d, d, false))
        assertEquals(com.emotionalleaves.gamelibrary.domain.Pet.Mood.Content, P.mood(d, d.minusDays(3), false))
        assertEquals(com.emotionalleaves.gamelibrary.domain.Pet.Mood.Sleepy, P.mood(d, d.minusDays(9), false))
        assertEquals(com.emotionalleaves.gamelibrary.domain.Pet.Mood.Sleepy, P.mood(d, null, false))
        assertEquals(com.emotionalleaves.gamelibrary.domain.Pet.Mood.Content, P.mood(d, null, true))   // a pat always perks it up
        assertEquals("none", P.wearing("wizard", 5, d)); assertEquals("wizard", P.wearing("wizard", 20, d))
        assertEquals("santa", P.wearing("santa", 1, d)); assertEquals("none", P.wearing("santa", 50, d.withMonth(7)))
        assertEquals("none", P.wearing("bogus", 50, d))
        com.emotionalleaves.gamelibrary.domain.Pet.Mood.entries.forEach { m -> (0..4).forEach { st -> (-3..40).forEach { assertTrue(P.line(m, st, it).isNotBlank()) } } }
    }

    @Test fun petFormFollowsWhatYouPlayMost() {
        val P = com.emotionalleaves.gamelibrary.domain.Pet
        fun g(id: Int, mins: Int, group: String, root: String = Genres.ROOT_GAMES) = GameView(id, "G$id", mins, 0, root, group)
        // Nothing played (or only unplayed/unsorted things): Classic.
        assertEquals(P.CLASSIC, P.formFor(emptyList()))
        assertEquals(P.CLASSIC, P.formFor(listOf(g(1, 0, "RPGs"), g(2, 500, Genres.UNSORTED))))
        // Most playtime wins, summed across the groups a form covers.
        assertEquals("mage", P.formFor(listOf(g(1, 900, "RPGs"), g(2, 300, "Shooters"))))
        assertEquals("ace", P.formFor(listOf(g(1, 500, "RPGs"), g(2, 300, "Shooters"), g(3, 300, "Looter Shooters"))))
        assertEquals("tinker", P.formFor(listOf(g(1, 200, "Factory & Automation"), g(2, 200, "Strategy & Tower Defense"), g(3, 300, "RPGs"))))
        // Free games count; tools and demos don't.
        assertEquals("meadow", P.formFor(listOf(g(1, 400, "Farming & Life Sims", Genres.ROOT_FREE), g(2, 9000, "Utilities", Genres.ROOT_TOOLS),
            g(3, 9000, "RPGs", Genres.ROOT_DEMOS))))
        // A tie goes to the earlier form, so it's stable.
        assertEquals("mage", P.formFor(listOf(g(1, 100, "Story & Narrative"), g(2, 100, "RPGs"))))
        // Every group has a form, every form id is unique and resolvable, and unknown ids fall back to Classic.
        Genres.GROUP_NAMES.forEach { grp -> assertTrue(grp, P.FORMS.any { grp in it.groups }) }
        assertEquals(P.FORMS.size, P.FORMS.map { it.id }.toSet().size)
        assertTrue(P.FORMS.size in 8..10)
        assertEquals(P.CLASSIC, P.form("bogus").id)
        // Earned: Classic always, the current one always, anything with an hour or more.
        val lib = listOf(g(1, 600, "RPGs"), g(2, 59, "Shooters"), g(3, 30, "Survival & Crafting"), g(4, 30, "Survival & Crafting"))
        assertEquals(setOf(P.CLASSIC, "mage", "snug"), P.earnedForms(lib))
        assertEquals(setOf(P.CLASSIC, "mage", "snug", "puzzler"), P.earnedForms(lib, current = "puzzler"))
        assertEquals(setOf(P.CLASSIC), P.earnedForms(emptyList()))
    }

    @Test fun showdownBracketPlaysOut() {
        val B = com.emotionalleaves.gamelibrary.domain.Bracket
        var b = com.emotionalleaves.gamelibrary.domain.Bracket(listOf(listOf(1, 2, 3, 4, 5, 6, 7, 8)))
        assertEquals(1 to 2, b.match); assertEquals(0, b.round); assertEquals("Quarter-finals", B.roundName(b.round, b.size))
        b = b.pick(2); assertEquals(3 to 4, b.match); assertEquals(null, b.champion)   // one pick is not a win
        b = b.pick(3); b = b.pick(6); assertEquals(7 to 8, b.match); b = b.pick(8)
        assertEquals(listOf(2, 3, 6, 8), b.rounds[1]); assertEquals(2 to 3, b.match); assertEquals("Semi-finals", B.roundName(b.round, b.size))
        b = b.pick(3); assertEquals(6 to 8, b.match); assertEquals(null, b.champion); b = b.pick(6)
        assertEquals("Final", B.roundName(b.round, b.size)); assertEquals(3 to 6, b.match); assertEquals(null, b.champion)
        b = b.pick(6); assertEquals(null, b.match); assertEquals(6, b.champion); assertEquals(7, b.picksMade); assertEquals(7, b.picksTotal)
        assertEquals(b, B.decode(b.encode()))
        assertEquals(null, B.decode("")); assertEquals(null, B.decode("1,2,3"))
        // Seeding: up next first, needs four games, never finished ones.
        val games = (1..12).map { gv(it, status = if (it == 12) "Finished" else null) }
        val s = B.seed(games, listOf(5), emptySet(), kotlin.random.Random(1))!!
        assertEquals(8, s.size); assertTrue(5 in s.rounds[0]); assertFalse(12 in s.rounds[0])
        assertEquals(4, B.seed(games.take(5), emptyList(), emptySet())!!.size)
        assertEquals(null, B.seed(games.take(3), emptyList(), emptySet()))
    }

    @Test fun skyConstellationsAreConnectedAndStable() {
        val S = com.emotionalleaves.gamelibrary.domain.Sky
        val games = (1..20).map { gv(it, playtime = it * 30, group = if (it % 3 == 0) "Puzzle" else "RPGs") } + gv(99, playtime = 0)
        val sky = S.build(games)
        assertEquals(2, sky.size); assertEquals(20, sky.sumOf { it.stars.size })
        sky.forEach { c -> assertEquals(c.stars.size - 1, c.links.size) }
        assertEquals(sky, S.build(games.shuffled()))   // same library, same sky
        sky.flatMap { it.stars }.forEach { assertTrue(it.x in 0f..1f && it.y in 0f..S.HEIGHT) }
        assertTrue(S.magnitude(200.0) > S.magnitude(1.0))
    }

    @Test fun librarySearchFindsFeatures() {
        val F = com.emotionalleaves.gamelibrary.ui.screens.FEATURES
        fun hits(q: String) = F.filter { it.matches(q) }.map { it.name }
        assertTrue("Your sky" in hits("sky")); assertTrue("Your sky" in hits("Stars"))
        assertTrue("Card duel" in hits("duel")); assertTrue("Card packs" in hits("pack"))
        // Old names still find things after a rename.
        assertTrue("Card packs" in hits("open packs")); assertTrue("Your year" in hits("wrapped")); assertTrue("Your world" in hits("world map"))
        assertTrue("Play journal" in hits("journal")); assertTrue("Settings" in hits("energy"))
        assertEquals(emptyList<String>(), hits("s"))   // one letter is too vague
        assertEquals(emptyList<String>(), hits("hollow knight"))
    }

    @Test fun journeySeasonsTiersAndRewards() {
        val J = com.emotionalleaves.gamelibrary.domain.Journey
        assertEquals(12, J.SEASONS.size)
        assertEquals((1..12).toList(), J.SEASONS.map { it.month })
        assertEquals(12, J.SEASONS.map { it.name }.toSet().size)
        assertEquals("Winter Journey", J.season(LocalDate.of(2026, 12, 2)).name)
        assertEquals("Fresh Start", J.season(LocalDate.of(2027, 1, 31)).name)
        // Tiers: 100 XP each, capped at 30.
        assertEquals(0, J.tierFor(0)); assertEquals(0, J.tierFor(99)); assertEquals(1, J.tierFor(100)); assertEquals(17, J.tierFor(1750))
        assertEquals(30, J.tierFor(3000)); assertEquals(30, J.tierFor(99999)); assertEquals(0, J.tierFor(-5))
        assertEquals(50 to 100, J.progress(750)); assertEquals(0 to 0, J.progress(3200))
        // Casual (~1,500–2,000 XP) lands in tiers 15–20; keen (~100 XP a day) finishes.
        assertTrue(J.tierFor(1500) in 15..20 && J.tierFor(2000) in 15..20)
        assertEquals(J.TIERS, J.tierFor(100 * 30))
        assertEquals(30, J.daysLeft(LocalDate.of(2026, 12, 2))); assertEquals(1, J.daysLeft(LocalDate.of(2026, 2, 28)))
        // Rewards: every tier gives something, keepsakes in their place, a special tier 30.
        for (s in J.SEASONS) {
            val rs = (1..J.TIERS).map { J.reward(it, s) }
            assertTrue(rs.last() is Journey.Reward.Finale)
            assertEquals(Journey.Reward.CardBack(s.back), J.reward(J.BACK_TIER, s))
            assertEquals(Journey.Reward.Hat(s.hat), J.reward(J.HAT_TIER, s))
            assertTrue(rs.count { it is Journey.Reward.Packs } >= 15)   // mostly packs
            assertTrue(rs.any { it is Journey.Reward.Shards })
            rs.forEach { assertTrue(J.label(it, s).isNotBlank()); assertTrue(J.emoji(it, s).isNotBlank()) }
            assertTrue(J.reward(J.HAT_TIER, s).let { (it as Journey.Reward.Hat).id } in com.emotionalleaves.gamelibrary.domain.Pet.HATS.map { it.id })
        }
    }

    @Test fun journeyHatsOnlyUnlockWhenOwned() {
        val P = com.emotionalleaves.gamelibrary.domain.Pet
        val d = LocalDate.of(2026, 12, 2)
        val muffs = P.HATS.first { it.id == "j_earmuffs" }
        assertFalse(P.hatUnlocked(muffs, 99, d))                   // no level unlocks it
        assertTrue(P.hatUnlocked(muffs, 1, d.withMonth(7), setOf("j_earmuffs")))   // owned: any month, any level
        assertEquals("none", P.wearing("j_earmuffs", 50, d))
        assertEquals("j_earmuffs", P.wearing("j_earmuffs", 1, d, setOf("j_earmuffs")))
        assertEquals("wizard", P.wearing("wizard", 20, d, setOf("j_earmuffs")))     // normal hats unchanged
    }

    // ------------------------------------------------------------ play plan
    @Test fun planWeekMathAndEditing() {
        val P = com.emotionalleaves.gamelibrary.domain.Plan
        val wed = LocalDate.of(2026, 12, 2)
        val mon = LocalDate.of(2026, 11, 30)
        assertEquals(mon, P.weekStart(wed)); assertEquals(mon, P.weekStart(mon)); assertEquals(mon, P.weekStart(LocalDate.of(2026, 12, 6)))
        assertEquals((0L..6L).map { mon.plusDays(it) }, P.days(mon))
        assertEquals("Today", P.dayLabel(wed, wed)); assertEquals("Tomorrow", P.dayLabel(wed.plusDays(1), wed))
        assertEquals("today", P.dayPhrase(wed, wed)); assertEquals("yesterday", P.dayPhrase(wed.minusDays(1), wed))
        assertTrue(P.isWeekend(LocalDate.of(2026, 12, 5))); assertFalse(P.isWeekend(wed))
        assertEquals(Plan.Time.EVENING, P.defaultTime(wed)); assertEquals(Plan.Time.AFTERNOON, P.defaultTime(LocalDate.of(2026, 12, 6)))
        assertEquals("🌙 Evening · 30 min", P.describe(Plan.Item(wed, 1, 30, "evening"))); assertEquals("15 min", P.describe(Plan.Item(wed, 1, 15)))

        var l = emptyList<com.emotionalleaves.gamelibrary.domain.Plan.Item>()
        l = P.add(l, Plan.Item(wed, 1, 30, "evening")); l = P.add(l, Plan.Item(wed, 2, 15, "morning"))
        assertEquals(2, l.size)
        assertEquals("two a day at most", l, P.add(l, Plan.Item(wed, 3)))
        assertEquals(listOf(2, 1), P.onDay(l, wed).map { it.appid })            // morning before evening
        l = P.add(l, Plan.Item(wed, 1, 60, "evening"))                                // same game, same day: updated, not doubled
        assertEquals(2, l.size); assertEquals(60, l.first { it.appid == 1 }.minutes)
        val thu = wed.plusDays(1)
        l = P.move(l, l.first { it.appid == 1 }, thu)
        assertEquals(listOf(2), P.onDay(l, wed).map { it.appid }); assertEquals(listOf(1), P.onDay(l, thu).map { it.appid })
        val full = P.add(P.add(l, Plan.Item(thu, 7)), Plan.Item(wed, 8))
        assertEquals("can't move onto a full day", full, P.move(full, full.first { it.appid == 2 }, thu))
        assertEquals(LocalDate.of(2026, 12, 4), P.nextFreeDay(full, wed))
        assertEquals(listOf(1, 7), P.remove(full, Plan.Item(wed, 2)).let { P.remove(it, Plan.Item(wed, 8)) }.map { it.appid })
        assertEquals(listOf(1), P.prune(listOf(Plan.Item(wed, 1), Plan.Item(wed.minusDays(30), 2)), wed).map { it.appid })
    }

    @Test fun planMatchesPlayAndNeverCountsMisses() {
        val P = com.emotionalleaves.gamelibrary.domain.Plan
        val zone = java.time.ZoneId.of("UTC")
        val mon = LocalDate.of(2026, 11, 30); val tue = mon.plusDays(1); val wed = mon.plusDays(2)
        fun at(d: LocalDate, h: Int) = d.atStartOfDay(zone).toEpochSecond() + h * 3600L
        val i1 = Plan.Item(mon, 1); val i2 = Plan.Item(tue, 2); val i3 = Plan.Item(wed, 3, 30, "morning"); val i4 = Plan.Item(wed, 4, 15, "evening"); val i5 = Plan.Item(mon.plusDays(4), 5)
        val items = listOf(i1, i2, i3, i4, i5)
        val played = P.playedDays(
            listOf(1 to at(mon, 12), 9 to at(mon, 13), 1 to at(mon.minusDays(3), 12)),
            listOf(Logic.Snap(3, at(wed, 8), 100), Logic.Snap(3, at(wed, 20), 130), Logic.Snap(2, at(mon, 9), 50), Logic.Snap(2, at(tue, 22), 50)),
            mon, wed, zone,
        )
        assertEquals(setOf(1, 9), played[mon]?.keys); assertNull("no rise, no play", played[tue]); assertEquals(setOf(3), played[wed]?.keys)
        // Planned after you'd already played doesn't count; planned before does.
        assertFalse(P.isKept(i1.copy(madeAt = at(mon, 13)), played)); assertTrue(P.isKept(i1.copy(madeAt = at(mon, 11)), played))
        // A rise after a long gap isn't credited to the sync's day.
        assertTrue(P.playedDays(emptyList(), listOf(Logic.Snap(7, at(mon, 9), 10), Logic.Snap(7, at(wed, 9), 50)), mon, wed, zone).isEmpty())
        assertTrue(P.isKept(i1, played)); assertFalse(P.isKept(i2, played)); assertTrue(P.isKept(i3, played))
        assertEquals(listOf(i4), P.openToday(items, wed, played))
        assertEquals("the one that slipped is only offered, softly", listOf(i2), P.slipped(items, wed, played))
        assertFalse("and it quietly slides off the week", i2 in P.visible(items, wed, played))
        val w = P.week(items, mon, wed, played)
        assertEquals(2, w.kept); assertEquals(4, w.total); assertEquals(0.5f, w.frac, 0.001f)
        assertEquals("2 planned sessions played this week ✨", P.weekLine(items, mon, wed, played))
        assertEquals("Planned 2, played 2 🎯", P.weekLine(listOf(i1, i3, i5), mon, wed, played))
        assertNull("nothing played yet: no line at all", P.weekLine(listOf(i2, i4), mon, wed, played))
        assertTrue(P.slipped(items, mon.plusDays(10), played).isEmpty())       // long gone, never mentioned
    }

    @Test fun autoPlanIsGentleAndRespectsSnoozes() {
        val P = com.emotionalleaves.gamelibrary.domain.Plan
        val mon = LocalDate.of(2026, 11, 30)
        val games = listOf(gv(10, status = "Playing", playtime = 300), gv(11, playtime = 90), gv(50, status = "Playing", playtime = 500)) +
            (20..25).map { gv(it, tags = listOf("Roguelike"), playtime = 45) } + (30..33).map { gv(it, tags = listOf("Cozy", "Relaxing")) } +
            (40..43).map { gv(it) } + gv(60, status = "Finished")
        val added = P.autoPlan(emptyList(), mon, mon, games, listOf(11), setOf(50), Random(1))
        val dows = added.map { it.date.dayOfWeek }
        assertEquals("work-day evenings with rest days between, plus the weekend",
            listOf(java.time.DayOfWeek.MONDAY, java.time.DayOfWeek.WEDNESDAY, java.time.DayOfWeek.FRIDAY, java.time.DayOfWeek.SATURDAY, java.time.DayOfWeek.SUNDAY), dows)
        assertEquals("your Up next pin leads", 11, added.first().appid)
        assertTrue(added.any { it.appid == 10 })
        assertTrue("never a snoozed or finished game", added.none { it.appid == 50 || it.appid == 60 })
        assertTrue(added.all { it.minutes in P.LENGTHS })
        assertTrue(added.filter { P.isWeekend(it.date) }.all { it.time == "afternoon" })
        assertTrue(added.filterNot { P.isWeekend(it.date) }.all { it.time == "evening" })
        assertTrue(added.groupBy { it.appid }.values.all { it.size <= 3 })
        // Mid-week: from today on, planned days left alone, and today is offered even on a rest day.
        val tue = mon.plusDays(1)
        val mid = P.autoPlan(listOf(Plan.Item(mon.plusDays(4), 10)), mon, tue, games, emptyList(), emptySet(), Random(2))
        assertEquals(listOf(tue, mon.plusDays(2), mon.plusDays(5), mon.plusDays(6)), mid.map { it.date })
        assertTrue(P.autoPlan(emptyList(), mon, mon, listOf(gv(1, status = "Finished")), emptyList(), emptySet()).isEmpty())
    }

    // ------------------------------------------------------------ companion's room
    @Test fun roomUnlocksComeFromThingsYouAlreadyDo() {
        val none = Room.Facts()
        val start = Room.owned(none, emptySet())
        assertEquals(setOf("bed", "console", "poster", "plant"), start)
        assertFalse(Room.unlocked(Room.BY_ID["lights"]!!, none.copy(level = 9)))
        assertTrue(Room.unlocked(Room.BY_ID["lights"]!!, none.copy(level = 10)))
        assertTrue(Room.unlocked(Room.BY_ID["moon"]!!, none.copy(seasons = 1)))
        assertTrue(Room.unlocked(Room.BY_ID["trophies"]!!, none.copy(trophies = 3)))
        assertTrue(Room.unlocked(Room.BY_ID["fishbowl"]!!, none.copy(cards = 10)))
        assertTrue(Room.unlocked(Room.BY_ID["beanbag"]!!, none.copy(sessions = 3)))
        assertTrue(Room.unlocked(Room.BY_ID["frame"]!!, none.copy(achievements = 10)))
        assertTrue(Room.unlocked(Room.BY_ID["record"]!!, none.copy(finished = 1)))
        // Seasonal: around in its month, and kept once you've had it.
        assertTrue(Room.unlocked(Room.BY_ID["tree"]!!, none.copy(month = 12)))
        assertFalse(Room.unlocked(Room.BY_ID["tree"]!!, none.copy(month = 3)))
        assertTrue(Room.unlocked(Room.BY_ID["tree"]!!, none.copy(month = 3), setOf("tree")))
        assertEquals(7 to 10, Room.progress(Room.Unlock.Level(10), none.copy(level = 7)))
        // Every item has a friendly hint, ids are unique, and each kind has a slot to go in.
        assertEquals("Unlocks at level 10", Room.hint(Room.BY_ID["lights"]!!))
        assertEquals("Finish a Journey season", Room.hint(Room.BY_ID["moon"]!!))
        assertEquals(Room.ITEMS.size, Room.ITEMS.map { it.id }.toSet().size)
        Room.ITEMS.forEach { i -> assertTrue(i.id, Room.hint(i).isNotBlank()); assertTrue(Room.Slot.entries.any { it.kind == i.kind }) }
    }

    @Test fun roomLayoutPlacesResolvesAndAutoFills() {
        val owned = setOf("bed", "console", "poster", "plant", "lamp", "beanbag", "lights")
        // Nothing saved: the starter room.
        assertEquals(Room.DEFAULT_LAYOUT, Room.resolve(null, owned))
        // Wrong kinds, unknown or unowned items and duplicates are dropped.
        val messy = mapOf(Room.Slot.Left to "lamp", Room.Slot.Right to "arcade", Room.Slot.WallLeft to "poster", Room.Slot.WallRight to "poster", Room.Slot.FloorLeft to "nope")
        assertEquals(mapOf(Room.Slot.WallLeft to "poster"), Room.resolve(messy, owned))
        // Placing moves an item rather than copying it; the wrong kind changes nothing; null empties.
        var l = Room.place(Room.DEFAULT_LAYOUT, Room.Slot.Left, "console")
        assertEquals("console", l[Room.Slot.Left]); assertNull(l[Room.Slot.Right])
        assertEquals(l, Room.place(l, Room.Slot.Left, "poster"))
        l = Room.place(l, Room.Slot.FloorLeft, null)
        assertEquals("", l[Room.Slot.FloorLeft])   // emptied on purpose
        // Round trip through the settings store, including an emptied slot.
        assertEquals(l, Room.decode(Room.encode(l)))
        assertEquals(l.filterValues { it.isNotEmpty() }, Room.resolve(Room.decode(Room.encode(l)), owned))
        // A slot you emptied stays empty when something new unlocks.
        assertEquals("", Room.autoPlace(l, listOf("lamp"))[Room.Slot.FloorLeft])
        // New things fill empty spots of their kind, never pushing anything out.
        val auto = Room.autoPlace(Room.DEFAULT_LAYOUT, listOf("lamp", "beanbag", "lights"))
        assertEquals("lamp", auto[Room.Slot.FloorRight]); assertEquals("lights", auto[Room.Slot.Ceiling])
        assertEquals("bed", auto[Room.Slot.Left]); assertEquals("console", auto[Room.Slot.Right])
        assertFalse("no room for a third big thing", "beanbag" in auto.values)
    }

    @Test fun roomTimeOfDay() {
        assertEquals(Room.Daypart.Morning, Room.daypart(8f))
        assertEquals(Room.Daypart.Day, Room.daypart(13f))
        assertEquals(Room.Daypart.Evening, Room.daypart(19f))
        assertEquals(Room.Daypart.Night, Room.daypart(23f))
        assertEquals(Room.Daypart.Night, Room.daypart(2f))
        assertEquals(0f, Room.darkness(12f), 0f); assertEquals(1f, Room.darkness(23f), 0f)
        assertTrue(Room.darkness(19f) in 0.1f..0.9f)
        assertTrue(Room.bedtime(23f)); assertTrue(Room.bedtime(3f)); assertFalse(Room.bedtime(15f))
    }

    @Test fun changelogShowsEverythingSinceYouLastLooked() {
        val C = com.emotionalleaves.gamelibrary.domain.Changelog
        val text = "# Changelog\n\n## 2.10.0\n- Big thing\n- Detail one\n\n## 2.9.1\n- Small fix\n\n## 2.9.0\n- Older\n- More\n"
        val e = C.parse(text)
        assertEquals(listOf("2.10.0", "2.9.1", "2.9.0"), e.map { it.version })
        assertEquals("Big thing", e[0].title); assertEquals(listOf("Detail one"), e[0].lines)
        assertEquals(listOf("2.10.0", "2.9.1"), C.since(e, "2.9.0").map { it.version })
        assertTrue(C.newer("2.10.0", "2.9.9")); assertFalse(C.newer("2.9.0", "2.9.0"))
        // The shipped file parses too.
        val shipped = java.io.File("src/main/assets/changelog.md").takeIf { it.exists() }?.readText()
        if (shipped != null) assertTrue(C.parse(shipped).size >= 5)
    }

    // ------------------------------------------------------------ Today board widget
    @Test fun todayBoardStripShowsPlannedPlayedAndNeverMisses() {
        val T = com.emotionalleaves.gamelibrary.domain.TodayBoard
        val mon = LocalDate.of(2026, 11, 30); val wed = mon.plusDays(2)
        val zone = java.time.ZoneId.systemDefault()
        fun at(d: LocalDate, h: Int) = d.atTime(h, 0).atZone(zone).toEpochSecond()
        val kept = Plan.Item(mon, 1, madeAt = at(mon, 8))
        val missed = Plan.Item(mon.plusDays(1), 2, madeAt = at(mon, 8))          // Tuesday, not played
        val todayOpen = Plan.Item(wed, 3)
        val friday = Plan.Item(mon.plusDays(4), 4)
        val sunday2 = listOf(Plan.Item(mon.plusDays(6), 5), Plan.Item(mon.plusDays(6), 6))
        val played: com.emotionalleaves.gamelibrary.domain.Played = mapOf(mon to mapOf(1 to at(mon, 20)))
        val s = T.strip(listOf(kept, missed, todayOpen, friday) + sunday2, mon, wed, played, java.util.Locale.UK)
        assertEquals(7, s.size)
        assertEquals(listOf("M", "T", "W", "T", "F", "S", "S"), s.map { it.letter })
        assertEquals(listOf(TodayBoard.Mark.Played, TodayBoard.Mark.None, TodayBoard.Mark.Planned, TodayBoard.Mark.None, TodayBoard.Mark.Planned, TodayBoard.Mark.None, TodayBoard.Mark.Planned), s.map { it.mark })
        assertEquals(listOf(false, false, true, false, false, false, false), s.map { it.today })
        assertEquals("a past plan that didn't happen isn't counted", 0, s[1].planned)
        assertEquals(2, s[6].planned)
        // Played today: ✓ instead of the ring.
        val s2 = T.strip(listOf(todayOpen), mon, wed, mapOf(wed to mapOf(3 to at(wed, 18))))
        assertEquals(TodayBoard.Mark.Played, s2[2].mark)
        // Empty plan: a quiet strip, today still highlighted.
        val e = T.strip(emptyList(), mon, mon.plusDays(6), emptyMap())
        assertTrue(e.all { it.mark == TodayBoard.Mark.None }); assertTrue(e.last().today)
    }

    @Test fun todayBoardSegmentsQuestsAndKindWords() {
        val T = com.emotionalleaves.gamelibrary.domain.TodayBoard
        assertEquals(0, T.segments(0f)); assertEquals(0, T.segments(Float.NaN)); assertEquals(1, T.segments(0.01f))
        assertEquals(5, T.segments(0.55f)); assertEquals(9, T.segments(0.999f)); assertEquals(10, T.segments(1f)); assertEquals(10, T.segments(3f))
        val q = Gamify.DAILY_POOL
        val none = T.quests(emptyList())
        assertEquals("No quests today. Play whatever you like.", none.line)
        val some = T.quests(listOf(q[0] to true, q[1] to false, q[2] to false))
        assertEquals(1, some.done); assertEquals(3, some.total); assertEquals(q[1], some.next)
        assertTrue(some.line.startsWith("1/3 quests · next: ${q[1].emoji}"))
        val all = T.quests(listOf(q[0] to true, q[1] to true))
        assertEquals("All 2 quests done today ✨", all.line); assertNull(all.next)
        // Kind words: the week's own line wins; otherwise nothing ever sounds like a telling-off.
        assertEquals("Planned 2, played 2 🎯", T.cheer("Planned 2, played 2 🎯", some, 9))
        val lines = listOf(T.cheer(null, null, 8), T.cheer(null, null, 14), T.cheer(null, null, 21), T.cheer(null, some, 21), T.cheer(null, all, 21))
        assertEquals(5, lines.distinct().size)
        for (l in lines) for (bad in listOf("streak", "missed", "behind", "failed", "lost")) assertFalse(l, l.lowercase().contains(bad))
    }

    // ------------------------------------------------------------------ plan reminders
    private val rz = java.time.ZoneId.of("America/Chicago")
    private fun rAt(d: LocalDate, h: Int, m: Int = 0) = d.atTime(h, m).atZone(rz).toInstant()
    private val rWed = LocalDate.of(2026, 12, 2)
    private val rSat = LocalDate.of(2026, 12, 5)
    private fun decide(now: java.time.Instant, items: List<Plan.Item>, st: Remind.State = Remind.State(),
                       played: com.emotionalleaves.gamelibrary.domain.Played = emptyMap(), times: Remind.Times = Remind.Times()) =
        Remind.decide(now, rz, items, played, st, times)

    @Test fun remindWaitsForItsTimeThenOnce() {
        val i = Plan.Item(rWed, 367520, 30, "evening")
        val early = decide(rAt(rWed, 19), listOf(i))
        assertNull(early.item)
        assertEquals("wakes at the evening time", rAt(rWed, 19, 30), early.next)
        val due = decide(rAt(rWed, 19, 35), listOf(i))
        assertEquals(i, due.item)
        assertEquals("nothing more tonight: next look is after quiet hours", rAt(rWed.plusDays(1), 8), due.next)
        // Afterwards (sent today, same plan remembered) nothing comes again, today or any other day.
        val st = Remind.State(sent = setOf(i.key), lastDay = rWed)
        assertNull(decide(rAt(rWed, 20), listOf(i), st).item)
        assertNull("never the same plan twice", decide(rAt(rWed, 20), listOf(i), st.copy(lastDay = rWed.minusDays(1))).item)
    }

    @Test fun remindAtMostOnePerDay() {
        val a = Plan.Item(rSat, 1, 30, "afternoon"); val e = Plan.Item(rSat, 2, 60, "evening")
        val first = decide(rAt(rSat, 16, 40), listOf(a, e))
        assertEquals(a, first.item)
        assertTrue("the evening plan isn't a wake-up today", first.next.atZone(rz).toLocalDate().isAfter(rSat))
        val st = Remind.State(sent = setOf(a.key), lastDay = rSat)
        assertNull("second plan that day stays quiet", decide(rAt(rSat, 19, 40), listOf(a, e), st).item)
        // Next day it's a fresh day.
        val sun = Plan.Item(rSat.plusDays(1), 3, 30, "afternoon")
        assertEquals(sun, decide(rAt(rSat.plusDays(1), 16, 31), listOf(a, e, sun), st).item)
        // Two due at once: the first in time-of-day order.
        assertEquals(a, decide(rAt(rSat, 18, 10), listOf(Plan.Item(rSat, 4, 30, null), a)).item)
    }

    @Test fun remindSkipsPlayedSnoozedAndLetGo() {
        val i = Plan.Item(rWed, 7, 30, "evening", madeAt = 100)
        val played = mapOf(rWed to mapOf(7 to rAt(rWed, 18).epochSecond))
        assertNull("already played today", decide(rAt(rWed, 19, 40), listOf(i), played = played).item)
        // Played before the plan was made doesn't count as played for it.
        val before = mapOf(rWed to mapOf(7 to 50L))
        assertEquals(i, decide(rAt(rWed, 19, 40), listOf(i), played = before).item)
        val S = Remind.State()
        assertNull("snoozed", decide(rAt(rWed, 19, 40), listOf(i), S.copy(snoozed = setOf(7))).item)
        assertNull("let go", decide(rAt(rWed, 19, 40), listOf(i), S.copy(letGo = setOf(i.key))).item)
        assertNull("removed plans are simply gone", decide(rAt(rWed, 19, 40), emptyList()).item)
    }

    @Test fun remindNotWhileYoureInTheApp() {
        val i = Plan.Item(rWed, 7, 30, "evening")
        val S = Remind.State(lastSeen = rAt(rWed, 19).epochSecond)
        val d = decide(rAt(rWed, 19, 35), listOf(i), S)
        assertNull(d.item)
        assertEquals("tries again two hours after you were here", rAt(rWed, 21), d.next)
        assertEquals(i, decide(rAt(rWed, 21, 1), listOf(i), S).item)
        // Here at 20:30: two hours later is quiet time, so not tonight at all.
        val late = decide(rAt(rWed, 20, 45), listOf(i), S.copy(lastSeen = rAt(rWed, 20, 30).epochSecond))
        assertNull(late.item)
        assertNull(decide(rAt(rWed, 21, 50), listOf(i), S.copy(lastSeen = rAt(rWed, 20, 30).epochSecond)).item)
        assertEquals(rAt(rWed.plusDays(1), 8), late.next)
    }

    @Test fun remindQuietHoursAndStaleness() {
        val e = Plan.Item(rWed, 7, 30, "evening")
        assertNull("past 10 pm: never", decide(rAt(rWed, 22, 30), listOf(e)).item)
        assertNull("before 8 am: never", decide(rAt(rWed, 7, 59), listOf(Plan.Item(rWed, 7, 30, null)), times = Remind.Times(anyTime = 6 * 60)).item)
        // A time set inside quiet hours moves to 8 am, or (at night) doesn't happen.
        assertEquals(rAt(rSat, 8), Remind.dueAt(Plan.Item(rSat, 1, 30, "morning"), Remind.Times(morning = 6 * 60), rz)!!.toInstant())
        assertNull(Remind.dueAt(Plan.Item(rSat, 1, 30, "evening"), Remind.Times(evening = 23 * 60), rz))
        // An afternoon plan is old news by the evening: dropped, never sent at an odd hour.
        assertNull(decide(rAt(rWed, 19, 31), listOf(Plan.Item(rWed, 7, 30, "afternoon"))).item)
        assertNotNull(decide(rAt(rWed, 19, 29), listOf(Plan.Item(rWed, 7, 30, "afternoon"))).item)
        // Safety-net checks never land in quiet hours.
        for (h in listOf(17, 20, 23, 3)) {
            val n = decide(rAt(rWed, h), emptyList()).next.atZone(rz)
            assertFalse("$h -> $n", Remind.isQuiet(n))
            assertTrue(n.toInstant().epochSecond - rAt(rWed, h).epochSecond <= Remind.MAX_WAIT_S + 12 * 3600)
        }
        assertEquals(rAt(rWed, 9), decide(rAt(rWed, 3), emptyList()).next)
        assertEquals("nothing planned: look again in six hours", rAt(rWed, 16), decide(rAt(rWed, 10), emptyList()).next)
    }

    @Test fun remindWeekendMorningsAndDefaults() {
        val t = Remind.Times()
        assertEquals(listOf(600, 990, 1170, 1080), listOf(t.morning, t.afternoon, t.evening, t.anyTime))
        assertNull("at work on a weekday morning", Remind.dueAt(Plan.Item(rWed, 1, 30, "morning"), t, rz))
        assertEquals(rAt(rSat, 10), Remind.dueAt(Plan.Item(rSat, 1, 30, "morning"), t, rz)!!.toInstant())
        assertEquals(rAt(rWed, 10), Remind.dueAt(Plan.Item(rWed, 1, 30, "morning"), t.copy(weekdayMornings = true), rz)!!.toInstant())
        assertEquals(rAt(rWed, 18), Remind.dueAt(Plan.Item(rWed, 1, 30, null), t, rz)!!.toInstant())
        assertNull(decide(rAt(rWed, 10, 30), listOf(Plan.Item(rWed, 1, 30, "morning"))).item)
        assertNotNull(decide(rAt(rSat, 10, 30), listOf(Plan.Item(rSat, 1, 30, "morning"))).item)
        // Next check from Friday night finds Saturday's plan.
        val fri = rSat.minusDays(1)
        val sat = listOf(Plan.Item(rSat, 1, 30, "morning"))
        assertEquals("the overnight safety net waits for 8 am", rAt(rSat, 8), decide(rAt(fri, 21), sat).next)
        assertEquals(rAt(rSat, 10), decide(rAt(rSat, 8), sat).next)
    }

    @Test fun remindAcrossDst() {
        val spring = LocalDate.of(2026, 3, 8)   // clocks jump 2:00 -> 3:00 in Chicago
        val i = Plan.Item(spring, 5, 30, "evening")
        assertEquals(java.time.Instant.parse("2026-03-09T00:30:00Z"), Remind.dueAt(i, Remind.Times(), rz)!!.toInstant())
        val night = decide(rAt(spring.minusDays(1), 22, 30), listOf(i))
        assertEquals("the morning check is at 8 local time, not 8 + 1", java.time.Instant.parse("2026-03-08T13:00:00Z"), night.next)
        assertEquals(i, decide(java.time.Instant.parse("2026-03-09T00:31:00Z"), listOf(i)).item)
        val fall = LocalDate.of(2026, 11, 1)   // 2:00 -> 1:00
        val j = Plan.Item(fall, 5, 30, "evening")
        assertEquals(java.time.Instant.parse("2026-11-02T01:30:00Z"), Remind.dueAt(j, Remind.Times(), rz)!!.toInstant())
        assertNull(decide(java.time.Instant.parse("2026-11-02T01:29:00Z"), listOf(j)).item)
        assertEquals(j, decide(java.time.Instant.parse("2026-11-02T01:31:00Z"), listOf(j)).item)
        assertEquals(java.time.Instant.parse("2026-11-01T14:00:00Z"), decide(rAt(fall.minusDays(1), 23), listOf(j)).next)
    }

    @Test fun remindCopyIsWarm() {
        val c = Remind.copy(Plan.Item(rWed, 367520, 30, "evening"), "Hollow Knight", null)
        assertEquals("🌙 Hollow Knight tonight?", c.title)
        assertTrue(c.text.contains("30 min"))
        val many = (0L..20L).map { Remind.copy(Plan.Item(rWed.plusDays(it), 367520, 15, null), "Hades", "Bean") }
        assertTrue("the companion shows up sometimes", many.any { "Bean is saving you the comfy spot" in it.text })
        assertTrue("…but not every time", many.any { "Bean" !in it.text })
        for (x in many + c) for (bad in listOf("should", "missed", "don't forget", "streak", "failed", "behind"))
            assertFalse(x.text, (x.title + x.text).lowercase().contains(bad))
        assertEquals("4:30 pm", Remind.label(990)); assertEquals("10 am", Remind.label(600)); assertEquals("12 pm", Remind.label(720))
        assertEquals(21 * 60 + 30, Remind.step(21 * 60 + 30, 1)); assertEquals(8 * 60, Remind.step(8 * 60, -1)); assertEquals(17 * 60, Remind.step(990, 1))
    }

    @Test fun exploreListsEveryFeatureExactlyOnce() {
        val all = com.emotionalleaves.gamelibrary.ui.screens.FEATURES
        val ids = all.filter { it.inExplore }.map { it.id }
        val listed = com.emotionalleaves.gamelibrary.ui.screens.EXPLORE_GROUPS.flatMap { it.second }
        assertEquals(listed.size, listed.toSet().size)
        assertEquals(emptyList<String>(), listed.filter { it !in ids })      // no typos, and no tabs (Settings has its own)
        assertEquals(emptyList<String>(), ids.filter { it !in listed })      // nothing forgotten
        // One name and one emoji per feature.
        assertEquals(all.size, all.map { it.name }.toSet().size)
        assertEquals(all.size, all.map { it.id }.toSet().size)
        assertEquals(all.size, all.map { it.emoji }.toSet().size)
        // Journey's emoji follows the season: no month may borrow another feature's.
        val others = all.filter { it.id != "journey" }.map { it.emoji }.toSet()
        for (m in Journey.SEASONS) assertFalse(m.emoji, m.emoji in others)
    }

    @Test fun todayCardsCanAllBeHidden() {
        val S = com.emotionalleaves.gamelibrary.ui.screens.TODAY_CARDS
        val keys = S.flatMap { it.second }
        assertEquals(keys.size, keys.toSet().size)
        for (k in listOf("little", "x:wrapped", "x:treasure", "x:trophy", "x:nearly", "pet", "packs", "draw", "advent", "quests", "journey", "plan", "target", "sale"))
            assertTrue(k, k in keys)
        assertEquals(listOf("x:sugg", "x:sugg_title"), com.emotionalleaves.gamelibrary.ui.screens.todayCardGroup("x:sugg"))
        assertEquals(listOf("x:showdown"), com.emotionalleaves.gamelibrary.ui.screens.todayCardGroup("x:showdown"))
        assertEquals(listOf("an advent door", "3 card packs", "a quest to claim"),
            com.emotionalleaves.gamelibrary.ui.screens.littleLabels(listOf("advent", "packs", "quests"), 1, 3))
    }

    @Test fun oneSaleNoteSaysBoth() {
        val W = com.emotionalleaves.gamelibrary.notify.SaleWorker.Companion
        val (t, x) = W.alertCopy(com.emotionalleaves.gamelibrary.notify.SaleWorker.Companion.Sale("Hades", 50, "$12.49", lowest = true), 2, listOf("Celeste"))
        assertEquals("Hades is 50% off", t)
        assertTrue(x, "lowest we've seen" in x && "1 more from your wishlist" in x && "Celeste is free to keep" in x)
        val (t2, _) = W.alertCopy(null, 0, listOf("Celeste", "Portal", "Terraria"))
        assertEquals("🎁 Celeste and 2 more are free to keep", t2)
        for (s in listOf(t, x, t2)) for (bad in listOf("hurry", "last chance", "don't miss", "!")) assertFalse(s, s.lowercase().contains(bad))
    }
}
