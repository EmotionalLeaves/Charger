package com.emotionalleaves.gamelibrary

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.emotionalleaves.gamelibrary.data.Db
import com.emotionalleaves.gamelibrary.data.ProgressStore
import com.emotionalleaves.gamelibrary.data.Repo
import com.emotionalleaves.gamelibrary.data.SearchIndex
import com.emotionalleaves.gamelibrary.data.toggleUpNext
import com.emotionalleaves.gamelibrary.domain.Everything
import com.emotionalleaves.gamelibrary.domain.Everything.Kind
import com.emotionalleaves.gamelibrary.domain.News
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The "Search everything" index, built from a real database: every kind is found, and the cache holds until something changes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class EverythingIndexTest {
    private fun repo(): Repo = runBlocking {
        val db = Db(ApplicationProvider.getApplicationContext(), null)
        val now = ProgressStore.now()
        listOf(Triple(413150, "Stardew Valley", "[\"Farming Sim\",\"Cozy\",\"Co-op\"]"), Triple(1145360, "Hades", "[\"Roguelike\",\"Action\"]"),
            Triple(620, "Portal 2", "[\"Puzzle\",\"Co-op\"]")).forEachIndexed { i, (a, n, tags) ->
            db.exec("INSERT INTO games(appid,name,playtime_forever,playtime_2weeks,rtime_last_played,has_stats,first_seen,last_seen) VALUES(?,?,?,?,?,?,?,?)",
                a, n, 100 * (i + 1), 0, now - 86400, 1, now - 400 * 86400, now)
            db.exec("INSERT INTO store_tags(appid,fetched_at,type,is_free,tags) VALUES(?,?,?,?,?)", a, now, "game", 0, tags)
        }
        db.updateUserGame(1145360, notes = "Stuck on the Bone Hydra boss. Try the spear.")
        db.exec("INSERT INTO sessions(appid,started_at,planned_min,ended_at,note) VALUES(?,?,?,?,?)", 413150, now - 86400, 15, now - 85000, "Finished the bridge, next: the greenhouse")
        db.exec("INSERT INTO achievements(appid,fetched_at,achieved,total,best_seen_pct,detail) VALUES(?,?,?,?,?,?)", 1145360, now, 1, 2, 50,
            "[{\"name\":\"Escaped Tartarus\",\"achieved\":true,\"icon\":\"https://x/1.jpg\",\"at\":$now,\"desc\":\"Clear the first region\",\"pct\":80,\"api\":\"A\"}," +
                "{\"name\":\"Hydra Slayer\",\"achieved\":false,\"icon\":\"\",\"at\":0,\"desc\":\"Defeat the Bone Hydra\",\"pct\":45.5,\"api\":\"B\"}]")
        val r = Repo(db)
        r.news.save(413150, listOf(News.Item("g1", 413150, "Stardew Valley 1.7 update: a first look", "https://example.com/n1", now - 3600, News.Kind.BIG,
            "A peek at the greenhouse changes coming soon.")), now)
        r.createCollection("Couch co-op", 620)
        db.setJson("wishlist_items", JsonArray(listOf(JsonObject(mapOf("appid" to JsonPrimitive(1868140), "name" to JsonPrimitive("DAVE THE DIVER"),
            "pct" to JsonPrimitive(97), "reviews" to JsonPrimitive(1000), "cents" to JsonPrimitive(1999), "discount" to JsonPrimitive(25), "price" to JsonPrimitive("$14.99"))))))
        r.reload()
        r
    }

    @Test fun everyKindIsFound() {
        val r = repo()
        val b = SearchIndex.build(r, r.games.value, listOf(Everything.Doc(Kind.FEATURE, "Your sky", body = "stars", ref = "sky")))
        val idx = b.index
        fun kinds(q: String) = Everything.search(idx, q).map { it.kind }
        fun first(q: String, k: Kind) = Everything.search(idx, q).first { it.kind == k }.hits.first().doc

        assertEquals(Kind.GAME, kinds("stardew").first())
        assertTrue(Kind.GAME in kinds("co-op"))                                   // by tag
        assertEquals(1145360, first("hydra", Kind.NOTE).appid)                    // your note
        assertEquals("Hydra Slayer", first("hydra", Kind.ACH).title)              // an achievement's name…
        assertEquals("Hydra Slayer", first("ach: bone", Kind.ACH).title)          // …and its description
        assertTrue(first("hydra", Kind.ACH).sub.contains("45% of players"))
        assertTrue(first("tartarus", Kind.ACH).sub.contains("earned"))
        assertEquals(413150, first("bridge", Kind.JOURNAL).appid)                 // the play journal
        assertEquals(listOf(Kind.JOURNAL, Kind.NEWS), kinds("greenhouse").sorted())  // a journal note and a news post's text
        assertEquals("g1\nhttps://example.com/n1", first("news: update", Kind.NEWS).ref)
        assertEquals("Couch co-op", first("couch", Kind.COLLECTION).title)
        assertEquals("1 game", first("couch", Kind.COLLECTION).sub)
        assertEquals(1868140, first("diver", Kind.STORE).appid)
        assertEquals(1868140, b.store.getValue(1868140).appid)
        assertEquals("theme", first("colours", Kind.SETTING).ref)                 // a setting by another word for it
        assertEquals("sky", first("stars", Kind.FEATURE).ref)
        assertTrue(idx.suggestions.contains("co-op"))
    }

    @Test fun theIndexIsCachedUntilSomethingChanges() {
        val r = repo()
        SearchIndex.clear()
        val games = r.games.value
        val a = SearchIndex.get(r, games)
        assertSame(a, SearchIndex.get(r, games))
        // Reloading the same library, pinning, marking news seen, other settings: the same index.
        runBlocking { r.reload() }
        assertSame(a, SearchIndex.get(r, r.games.value))
        r.toggleUpNext(620)
        r.news.markSeen(listOf("g1"))
        r.db.set("simple_mode", true)
        r.db.exec("INSERT INTO activity(kind,appid,at) VALUES(?,?,?)", "x", 620, ProgressStore.now())
        r.db.exec("INSERT OR REPLACE INTO news_checked(appid, checked_at) VALUES(?,?)", 620, ProgressStore.now())
        assertSame(a, SearchIndex.get(r, r.games.value))
        // Each kind of indexed write builds it again, with the change in it.
        fun changed(what: String, write: () -> Unit, check: (Everything.Index) -> Boolean) {
            val before = SearchIndex.get(r, r.games.value)
            write()
            val after = SearchIndex.get(r, r.games.value)
            assertNotSame(what, before, after)
            assertTrue(what, check(after.index))
        }
        fun finds(idx: Everything.Index, q: String, k: Kind) = Everything.search(idx, q).any { it.kind == k }
        changed("note", { r.db.updateUserGame(620, notes = "Wheatley is great") }) { finds(it, "wheatley", Kind.NOTE) }
        changed("journal", { r.db.exec("UPDATE sessions SET note=? WHERE appid=?", "Planted the starfruit", 413150) }) { finds(it, "starfruit", Kind.JOURNAL) }
        changed("collection", { r.createCollection("Puzzle night", 620) }) { finds(it, "puzzle night", Kind.COLLECTION) }
        changed("news", { r.news.save(620, listOf(News.Item("g2", 620, "Portal 2 anniversary", "https://example.com/n2", ProgressStore.now(), News.Kind.BIG, "")))
            }) { finds(it, "anniversary", Kind.NEWS) }
        changed("wishlist", { r.db.setJson("wishlist_items", JsonArray(listOf(JsonObject(mapOf("appid" to JsonPrimitive(1), "name" to JsonPrimitive("Celeste")))))) }) {
            finds(it, "celeste", Kind.STORE) }
        changed("restore", { r.db.exec("DELETE FROM settings WHERE key=?", "collections"); r.db.clearSettingsCache() }) { !finds(it, "puzzle night", Kind.COLLECTION) }
    }

    @Test fun aRebuildOnlyParsesAchievementsThatChanged() {
        val r = repo()
        SearchIndex.clear()
        val parsed0 = SearchIndex.parsedAchievementGames
        val a = SearchIndex.get(r, r.games.value)
        assertEquals(1, SearchIndex.parsedAchievementGames - parsed0)
        r.db.updateUserGame(620, notes = "A note")
        val b = SearchIndex.get(r, r.games.value)
        assertNotSame(a, b)
        assertEquals("unchanged achievements are reused", 1, SearchIndex.parsedAchievementGames - parsed0)
        assertTrue(Everything.search(b.index, "tartarus").any { it.kind == Kind.ACH })
        // A fresh answer from Steam is parsed again.
        val now = ProgressStore.now()
        r.db.exec("UPDATE achievements SET fetched_at=?, achieved=2, detail=? WHERE appid=?", now + 5,
            "[{\"name\":\"Escaped Tartarus\",\"achieved\":true,\"at\":$now},{\"name\":\"Hydra Slayer\",\"achieved\":true,\"at\":$now}]", 1145360)
        val c = SearchIndex.get(r, r.games.value)
        assertEquals(2, SearchIndex.parsedAchievementGames - parsed0)
        assertTrue(Everything.search(c.index, "hydra slayer").first { it.kind == Kind.ACH }.hits.first().doc.sub.contains("earned"))
    }

    @Test fun upNextTogglesLikeTheLongPressMenu() {
        val r = repo()
        r.db.setInts("up_next", listOf(1, 2, 3))
        assertTrue(r.toggleUpNext(620))
        assertEquals(listOf(620, 1, 2), r.db.intList("up_next"))   // to the front, never more than three
        assertFalse(r.toggleUpNext(620))
        assertEquals(listOf(1, 2), r.db.intList("up_next"))
    }
}
