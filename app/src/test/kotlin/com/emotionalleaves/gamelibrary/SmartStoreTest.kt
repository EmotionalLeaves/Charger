package com.emotionalleaves.gamelibrary

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.emotionalleaves.gamelibrary.data.Backup
import com.emotionalleaves.gamelibrary.data.Db
import com.emotionalleaves.gamelibrary.data.ProgressStore
import com.emotionalleaves.gamelibrary.data.Repo
import com.emotionalleaves.gamelibrary.data.SearchIndex
import com.emotionalleaves.gamelibrary.data.SmartStore
import com.emotionalleaves.gamelibrary.domain.Everything
import com.emotionalleaves.gamelibrary.domain.Everything.Kind
import com.emotionalleaves.gamelibrary.domain.SmartCollections
import com.emotionalleaves.gamelibrary.domain.SmartCollections.Cond
import com.emotionalleaves.gamelibrary.domain.SmartCollections.Smart
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** ✨ Smart collections against a real database: saving, templates, undo, backups, the search index and the cache. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SmartStoreTest {
    private fun repo(): Repo = runBlocking {
        val db = Db(ApplicationProvider.getApplicationContext(), null)
        val now = ProgressStore.now()
        listOf(Triple(413150, "Stardew Valley", "[\"Farming Sim\",\"Cozy\"]") to 9000, Triple(1145360, "Hades", "[\"Roguelike\",\"Action\"]") to 3000,
            Triple(620, "Portal 2", "[\"Puzzle\",\"Co-op\"]") to 0).forEach { (t, play) ->
            val (a, n, tags) = t
            db.exec("INSERT INTO games(appid,name,playtime_forever,playtime_2weeks,rtime_last_played,has_stats,first_seen,last_seen) VALUES(?,?,?,?,?,?,?,?)",
                a, n, play, 0, if (play > 0) now - 86400 else 0, 1, now - 400 * 86400, now)
            db.exec("INSERT INTO store_tags(appid,fetched_at,type,is_free,tags) VALUES(?,?,?,?,?)", a, now, "game", 0, tags)
        }
        db.exec("INSERT INTO achievements(appid,fetched_at,achieved,total,best_seen_pct,detail) VALUES(?,?,?,?,?,?)", 413150, now, 9, 10, 90, "[]")
        val r = Repo(db)
        r.reload()
        r
    }

    @Test fun savesTemplatesDeletesAndUndoes() {
        val r = repo()
        val s = r.smart
        assertEquals(emptyList<Smart>(), s.all())
        val cozy = s.addTemplate("cozy")!!
        assertEquals("cozy", cozy.template)
        assertEquals("a ready-made one is added once", cozy, s.addTemplate("cozy"))
        assertEquals(1, s.all().size)
        val mine = s.save(Smart(s.newId(), "  Never tried  ", "🎲", conds = listOf(Cond(SmartCollections.Kind.PLAYTIME, listOf("never")))))
        assertEquals("Never tried", mine.name)
        assertEquals(listOf("cozy", mine.id), s.all().map { it.id })
        s.save(mine.copy(emoji = "🌙"))
        assertEquals("🌙", s.get(mine.id)!!.emoji)
        val gone = s.delete("cozy")!!
        assertEquals(listOf(mine.id), s.all().map { it.id })
        s.restore(gone.first, gone.second)
        assertEquals("undo puts it back where it was", listOf("cozy", mine.id), s.all().map { it.id })
        assertEquals(null, s.delete("nope"))
    }

    @Test fun evaluatedOnceUntilSomethingChanges() {
        val r = repo()
        val s = r.smart
        s.addTemplate("almost"); s.addTemplate("cozy")
        Thread.sleep(2 * com.emotionalleaves.gamelibrary.data.BUMP_COALESCE_MS + 100)   // let the change notice land first
        val games = r.games.value
        val a = s.results(games)
        assertEquals(listOf(413150), a["almost"]!!.map { it.appid })
        assertEquals("cozy or puzzle", setOf(413150, 620), a["cozy"]!!.map { it.appid }.toSet())
        val n = s.evaluations
        assertSame(a, s.results(games))
        assertEquals("the second ask is a cache hit", n, s.evaluations)
        assertEquals(listOf(413150), s.peek("almost"))
        // New rules: worked out again.
        s.save(s.get("cozy")!!.copy(conds = listOf(Cond(SmartCollections.Kind.TAG, listOf("puzzle")))))
        assertEquals(listOf(620), s.results(games)["cozy"]!!.map { it.appid })
        assertEquals(n + 1, s.evaluations)
    }

    @Test fun goalsRuleReadsOpenGoals() {
        val r = repo()
        val g = r.goals.add(620, "Finish the co-op campaign")!!
        r.goals.add(413150, "Marry someone")
        r.db.exec("UPDATE goals SET done_at=? WHERE appid=?", ProgressStore.now(), 413150)
        val s = r.smart.save(Smart("g", "Goals", conds = listOf(Cond(SmartCollections.Kind.GOALS))))
        assertEquals(listOf(g.appid), r.smart.results(r.games.value)[s.id]!!.map { it.appid })
    }

    @Test fun inBackupsAndSearch() {
        val r = repo()
        val stamp = r.db.indexStamp
        val mine = r.smart.save(Smart("s1", "Rainy Sunday", "☔", conds = listOf(Cond(SmartCollections.Kind.TAG, listOf("cozy", "puzzle")))))
        assertTrue("saving moves the search index on", r.db.indexStamp > stamp)
        // Search everything finds it by name, with its ✨ and how many games it holds.
        val idx = SearchIndex.build(r, r.games.value).index
        val hit = Everything.search(idx, "rainy").first { it.kind == Kind.COLLECTION }.hits.first().doc
        assertEquals(SearchIndex.SMART_REF + mine.id, hit.ref)
        assertEquals("☔", hit.image)
        assertEquals("✨ Smart collection · 2 games", hit.sub)
        assertTrue(Everything.search(idx, "smart").any { it.kind == Kind.COLLECTION })
        // Backups carry it (it's a setting), and a restore brings it back.
        val json = Backup.export(r.db)
        assertTrue(json.contains(SmartStore.KEY))
        val other = repo()
        assertNotNull(Backup.import(other.db, json))
        assertEquals(listOf(mine), other.smart.all())
    }
}
