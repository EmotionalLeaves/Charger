package com.emotionalleaves.gamelibrary

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.emotionalleaves.gamelibrary.data.Db
import com.emotionalleaves.gamelibrary.data.Repo
import com.emotionalleaves.gamelibrary.data.SteamParse
import com.emotionalleaves.gamelibrary.data.fastStrings
import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.Logic
import com.emotionalleaves.gamelibrary.domain.MapLayout
import com.emotionalleaves.gamelibrary.ui.screens.LibrarySearch
import com.emotionalleaves.gamelibrary.ui.screens.sortGamesFast
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.random.Random

/** The faster versions of hot paths must give exactly the answers the plain versions give. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class FastPathTest {
    private fun slow(s: String): List<String>? = runCatching { (Json.parseToJsonElement(s) as JsonArray).map { it.jsonPrimitive.content } }.getOrNull()

    @Test fun fastStringsMatchesTheJsonParser() {
        val cases = listOf("[]", " [ ] ", "[\"a\"]", "[\"Action\", \"Free to Play\"]", "[\"Tom Clancy\\u2019s\",\"a\\\"b\",\"c\\\\d\",\"e\\/f\\n\"]",
            "[\"ünïcødé ✨\", \"™\"]", "\n[\"x\"]\n")
        for (c in cases) assertEquals(c, slow(c), fastStrings(c))
        // Not a plain array of strings: no fast answer, the JSON parser decides (numbers, broken text, objects).
        for (c in listOf("[1001,1002]", "[\"a\",]", "[\"a\"", "{}", "", "[\"a\"] x", "[\"\\x\"]", "[\"\\u12G4\"]", "[\"\\u+123\"]", "null", "[null]"))
            assertNull(c, fastStrings(c))
        // Random strings built by the real encoder round-trip identically.
        val rnd = Random(7)
        repeat(300) {
            val items = List(rnd.nextInt(0, 8)) { String(CharArray(rnd.nextInt(0, 12)) { (rnd.nextInt(1, 0x2FF)).toChar() }) }
            val text = JsonArray(items.map { JsonPrimitive(it) }).toString()
            assertEquals(text, items, fastStrings(text))
            assertEquals(text, slow(text), fastStrings(text))
        }
    }

    private fun library(n: Int = 600): List<GameView> {
        val rnd = Random(3)
        val words = listOf("Star", "Dark", "Valley", "Souls", "Hollow", "Knight", "Tom Clancy’s", "Half-Life™", "Café", "Zero", "dark", "STAR")
        val tags = listOf("Action", "RPG", "Cozy", "Souls-like", "Open World", "Roguelike", "Farming Sim", "Co-op", "Puzzle")
        return List(n) { i ->
            GameView(i, "${words[rnd.nextInt(words.size)]} ${words[rnd.nextInt(words.size)]}", if (rnd.nextBoolean()) 0 else rnd.nextInt(0, 50) * 60,
                rnd.nextLong(0, 5) * 1000, "Games", listOf("RPGs", "Puzzle & Platformers", "Action-Adventure")[rnd.nextInt(3)],
                firstSeen = rnd.nextLong(0, 4) * 1000, tags = tags.shuffled(rnd).take(rnd.nextInt(0, 6)))
        }
    }

    @Test fun librarySearchMatchesLogicSearch() {
        val games = library()
        val idx = LibrarySearch(games)
        for (q in listOf("s", "st", "star", "dark souls", "DARK", "tom clancy's", "half life", "cafe", "café", "rpg", "co-op", "cozy star", "  ", "zz", "'"))
            for (limit in listOf(5, 60, 120)) assertEquals("$q/$limit", Logic.search(games, q, limit).map { it.appid }, idx.search(q, limit).map { it.appid })
    }

    @Test fun sortGamesFastMatchesMapLayout() {
        val games = library()
        Logic.lengthHints = games.filter { it.appid % 3 == 0 }.associate { it.appid to (it.appid % 7) * 100 }
        try {
            for (k in listOf("playtime", "last", "added", "length", "name", "other"))
                assertEquals(k, MapLayout.sortGames(games, k), sortGamesFast(games, k))
        } finally { Logic.lengthHints = emptyMap() }
    }

    @Test fun reloadingTheLibraryGivesTheSameGames() {
        val db = Db(ApplicationProvider.getApplicationContext(), null)
        val repo = Repo(db)
        repo.storeOwned(SteamParse.parse(fixture("owned_games.json")))
        val a = repo.loadGames()
        // A change to one game's tags or group is picked up on the next load (the per-game cache checks what it was built from).
        val first = a.first()
        db.exec("INSERT OR REPLACE INTO store_tags(appid,fetched_at,type,is_free,tags) VALUES(?,?,?,?,?)", first.appid, 1, "game", 0, "[\"Farming Sim\",\"Cozy\"]")
        val b = repo.loadGames()
        val fresh = Repo(db).loadGames()
        assertEquals(fresh, b)
        assertEquals(listOf("Farming Sim", "Cozy"), b.first { it.appid == first.appid }.tags)
        db.updateUserGame(first.appid, groupOverride = "Stealth")
        assertEquals("Stealth", repo.loadGames().first { it.appid == first.appid }.group)
        assertEquals(Repo(db).loadGames(), repo.loadGames())
        runBlocking { repo.reload() }
        assertEquals(repo.games.value.map { it.name.lowercase() }, repo.games.value.map { it.name.lowercase() }.sorted())
    }

    @Test fun prewarmLoadsSettingsButNeverHidesANewerValue() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        ctx.deleteDatabase("prewarm.db")
        Db(ctx, "prewarm.db").apply {
            set("theme", "Nebula"); set("sound", false); set("big", "y".repeat(Db.PREWARM_MAX_CHARS + 10)); setInts("up_next", listOf(1, 2))
            close()
        }
        val db = Db(ctx, "prewarm.db")
        // Written in this process: the cache has the newest value. The row below stands in for an older value the warm-up
        // might have read just before the write landed; it must not replace the newer one.
        db.set("theme", "Sunset")
        db.exec("UPDATE settings SET value=? WHERE key='theme'", "\"Old\"")
        db.prewarm()
        assertEquals("Sunset", db.str("theme"))
        assertEquals(false, db.bool("sound", true))
        assertEquals(listOf(1, 2), db.intList("up_next"))
        assertEquals("big values are read when needed", Db.PREWARM_MAX_CHARS + 10, db.str("big").length)
        db.close()
    }

    @Test fun savedAchievementsReadsWhatWasStored() {
        val repo = Repo(Db(ApplicationProvider.getApplicationContext(), null))
        assertNull(repo.savedAchievements(5))
        repo.db.exec("INSERT INTO achievements(appid,fetched_at,achieved,total,best_seen_pct,detail) VALUES(?,?,?,?,?,?)", 5, 1, 1, 2, 50,
            "[{\"name\":\"A\",\"achieved\":true,\"icon\":\"i\",\"at\":3,\"desc\":\"d\",\"pct\":12.5,\"api\":\"X\"},{\"name\":\"B\",\"achieved\":false,\"icon\":\"\",\"at\":0,\"desc\":\"\",\"pct\":-1,\"api\":\"Y\"}]")
        val s = repo.savedAchievements(5)!!
        assertEquals(1, s.achieved); assertEquals(2, s.total)
        assertEquals(listOf("A", "B"), s.items.map { it.name })
        assertTrue(s.items[0].achieved); assertEquals(12.5f, s.items[0].pct)
        assertEquals(runBlocking { repo.achievements(5) }!!.items, s.items)
    }
}
