package com.emotionalleaves.gamelibrary

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.emotionalleaves.gamelibrary.data.Db
import com.emotionalleaves.gamelibrary.data.ProgressStore
import com.emotionalleaves.gamelibrary.data.Repo
import com.emotionalleaves.gamelibrary.domain.Logic
import com.emotionalleaves.gamelibrary.domain.MapLayout
import com.emotionalleaves.gamelibrary.ui.AppState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.random.Random

/**
 * Times the hot paths behind startup, the Library and Today on a big library (2,000 games with tags, history and
 * achievements). The numbers are printed ("PERF …") for comparing before/after a change; the assertions are generous
 * on purpose (CI machines vary a lot) and only catch something going badly wrong, like a query per game.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PerfTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()

    private val TAGS = listOf("Action", "Adventure", "RPG", "Indie", "Strategy", "Simulation", "Casual", "Puzzle", "Platformer", "Roguelike",
        "Roguelite", "Open World", "Story Rich", "Pixel Graphics", "Cozy", "Relaxing", "Farming Sim", "Horror", "Survival", "Co-op",
        "Multiplayer", "FPS", "Shooter", "Sci-fi", "Fantasy", "Card Game", "Deckbuilding", "Metroidvania", "Souls-like", "City Builder",
        "Automation", "Sandbox", "Exploration", "Atmospheric", "Great Soundtrack", "Difficult", "Anime", "Visual Novel", "Racing", "Sports")
    private val WORDS = listOf("Star", "Dark", "Valley", "Souls", "Legend", "Quest", "Hollow", "Knight", "Space", "City", "Farm", "Dungeon",
        "Tale", "Night", "Sky", "Iron", "Blade", "Dream", "Forest", "Ocean", "Cyber", "Punk", "Witch", "Crystal", "Shadow", "Light", "War", "Zero")

    /** A file-backed database (so "cold start" can reopen it) seeded with a large, realistic library. */
    private fun seeded(name: String, games: Int = 2000): Db {
        ctx.deleteDatabase(name)
        val db = Db(ctx, name)
        val rnd = Random(42)
        val now = ProgressStore.now()
        db.set("steam_key", "test"); db.set("steamid", "1"); db.set("persona", "Perf")
        db.tx {
            for (i in 0 until games) {
                val appid = 10_000 + i * 10
                val name0 = "${WORDS[rnd.nextInt(WORDS.size)]} ${WORDS[rnd.nextInt(WORDS.size)]}${if (rnd.nextInt(3) == 0) " ${rnd.nextInt(2, 5)}" else ""}"
                val play = if (rnd.nextInt(3) == 0) 0 else rnd.nextInt(1, 20_000)
                db.exec("INSERT INTO games(appid,name,playtime_forever,playtime_2weeks,rtime_last_played,has_stats,first_seen,last_seen) VALUES(?,?,?,?,?,?,?,?)",
                    appid, "$name0 #$i", play, if (rnd.nextInt(20) == 0) 120 else 0, if (play > 0) now - rnd.nextLong(1, 400) * 86400 else 0, 1,
                    now - rnd.nextLong(0, 900) * 86400, now)
                val tags = TAGS.shuffled(rnd).take(rnd.nextInt(6, 20))
                db.exec("INSERT INTO store_tags(appid,fetched_at,type,is_free,tags) VALUES(?,?,?,?,?)", appid, now, "game", 0,
                    JsonArray(tags.map { JsonPrimitive(it) }).toString())
                db.exec("INSERT INTO appdetails(appid,fetched_at,ok,type,is_free,short_description,genres,categories,tags,dlc) VALUES(?,?,?,?,?,?,?,?,?,?)",
                    appid, now, 1, "game", 0, "A game.", "[\"Action\",\"Indie\"]", "[\"Single-player\",\"Steam Achievements\",\"Full controller support\"]", "[]", "[]")
                if (rnd.nextInt(10) == 0) db.exec("INSERT INTO user_game(appid,status,notes) VALUES(?,?,?)", appid, listOf("Playing", "Finished", "Dropped")[rnd.nextInt(3)], "")
                // Steam playtime history: a snapshot at most syncs where the game was played.
                if (play > 0) { var p = play / 2; for (d in 0 until rnd.nextInt(1, 12)) { p += rnd.nextInt(0, 90); db.exec("INSERT INTO snapshots(appid,taken_at,playtime_forever) VALUES(?,?,?)", appid, now - (60 - d * 5) * 86400L, p) } }
                if (play > 600 && rnd.nextInt(4) == 0) {
                    val n = rnd.nextInt(10, 60); val got = rnd.nextInt(0, n)
                    val det = (1..n).joinToString(",", "[", "]") { k -> "{\"name\":\"Ach $k\",\"achieved\":${k <= got},\"icon\":\"https://x/$k.jpg\",\"at\":${now - k * 3600},\"desc\":\"Do thing $k\",\"pct\":${rnd.nextInt(1, 99)},\"api\":\"A$k\"}" }
                    db.exec("INSERT INTO achievements(appid,fetched_at,achieved,total,best_seen_pct,detail) VALUES(?,?,?,?,?,?)", appid, now, got, n, got * 100 / n, det)
                }
                if (rnd.nextInt(4) == 0) db.exec("INSERT INTO cards(appid,copies,foil,first_at,last_at) VALUES(?,?,?,?,?)", appid, rnd.nextInt(1, 4), 0, now, now)
            }
            for (k in 0 until 600) {
                val appid = 10_000 + rnd.nextInt(games) * 10; val at = now - rnd.nextLong(0, 200) * 86400
                db.exec("INSERT INTO sessions(appid,started_at,planned_min,mood_before,mood_after,ended_at,note) VALUES(?,?,?,?,?,?,?)",
                    appid, at, 15, rnd.nextInt(1, 6), rnd.nextInt(1, 6), at + 900, if (rnd.nextInt(3) == 0) "note $k" else null)
                db.exec("INSERT INTO activity(kind,appid,at,meta) VALUES(?,?,?,?)", "session_start", appid, at, null)
                db.exec("INSERT INTO xp_events(kind,ref,amount,appid,label,at) VALUES(?,?,?,?,?,?)", "session_done", "perf:$k", 25, appid, "Played", at)
            }
        }
        // Cloud lists are big (GeForce NOW and Boosteroid each have a few thousand games).
        db.setJson("cloud_gfn", JsonObject((0 until 2500).associate { (10_000 + it * 7).toString() to JsonPrimitive(100_000_000L + it) }))
        db.setInts("cloud_boost", (0 until 3000).map { 10_000 + it * 5 })
        db.setInts("up_next", listOf(10_010, 10_020))
        return db
    }

    private inline fun time(warm: Int = 4, runs: Int = 9, block: () -> Unit): Double {
        repeat(warm) { block() }
        val t = (1..runs).map { val s = System.nanoTime(); block(); (System.nanoTime() - s) / 1e6 }.sorted()
        return t[t.size / 2]
    }

    private val mainThread = ArrayList<Double>()

    private fun report(name: String, ms: Double) = println("PERF %-34s %8.2f ms".format(name, ms))

    @Test fun hotPathsOnABigLibrary() {
        val db = seeded("perf.db")
        val repo = Repo(db)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        runBlocking { repo.reload() }
        val games = repo.games.value
        assertEquals(2000, games.size)

        // First load of a process (nothing classified yet), then a reload (after a sync or a status change).
        val loadCold = time { Repo(db).loadGames() }
        report("loadGames, first (2000 games)", loadCold)
        val load = time { repo.loadGames() }
        report("loadGames, reload", load)

        // The stored tag/genre/category lists the library load reads, parsed the old way and the new way.
        val stored = db.query("SELECT t.tags, d.genres, d.categories FROM store_tags t JOIN appdetails d ON d.appid=t.appid") {
            listOf(it.getString(0), it.getString(1), it.getString(2)) }.flatten()
        report("parse 6000 string lists, JSON tree", time { stored.forEach { s -> (kotlinx.serialization.json.Json.parseToJsonElement(s) as JsonArray).map { (it as JsonPrimitive).content } } })
        report("parse 6000 string lists, fastStrings", time { stored.forEach { com.emotionalleaves.gamelibrary.data.fastStrings(it) } })

        // Typing "stard" one letter at a time, then a two-word query.
        val queries = listOf("s", "st", "sta", "star", "stard", "dark souls")
        val searchOld = time { queries.forEach { Logic.search(games, it, 120) } }
        report("search x6, Logic.search (old)", searchOld)
        val search = time { val idx = com.emotionalleaves.gamelibrary.ui.screens.LibrarySearch(games); queries.forEach { idx.search(it, 120) } }
        report("search x6, LibrarySearch (incl. build)", search)

        val shelf = time {
            MapLayout.tree(games).map { (root, groups) -> root to groups.map { (g, items) -> g to items.sortedWith(compareBy({ -it.playtime }, { it.name })) } }
        }
        report("shelf tree", shelf)
        val sorts = listOf("playtime", "last", "added", "name")
        val groupSortOld = time { sorts.forEach { MapLayout.sortGames(games, it) } }
        report("group sorts x4, old", groupSortOld)
        val groupSort = time { sorts.forEach { com.emotionalleaves.gamelibrary.ui.screens.sortGamesFast(games, it) } }
        report("group sorts x4, sortGamesFast", groupSort)
        report("today's pick (cozy) + rediscovery", time { Logic.pick(games, "cozy", Random(1)); Logic.rediscovery(games, ProgressStore.now()) })

        val state = AppState(ctx, repo, scope)
        val today = time { com.emotionalleaves.gamelibrary.ui.screens.loadToday(state) }
        report("loadToday (warm caches)", today)

        val appid = games.first { it.playtime > 600 }.appid
        val gamePage = time {
            repo.db.userGame(appid); repo.details(appid); repo.dlcFor(appid); repo.card(appid)
            repo.db.long("SELECT COUNT(*) FROM sessions WHERE appid=?", appid)
            repo.gameStory(appid, 0); repo.gameMonthly(appid)
        }
        report("game page reads", gamePage)

        // "On this day" (Today) looks for play in three past weeks; with a year of syncs the history is big.
        db.tx {
            val rnd = Random(9)
            for (k in 0 until 60_000) db.exec("INSERT INTO snapshots(appid,taken_at,playtime_forever) VALUES(?,?,?)",
                10_000 + rnd.nextInt(2000) * 10, ProgressStore.now() - rnd.nextLong(0, 400 * 86400L), rnd.nextInt(0, 20_000))
        }
        val memory = time { repo.onThisDay() }
        db.exec("DROP INDEX snapshots_at"); db.exec("DROP INDEX snapshots_app_play")
        val memoryNoIndex = time { repo.onThisDay() }
        db.exec("CREATE INDEX IF NOT EXISTS snapshots_at ON snapshots(taken_at, appid, playtime_forever)")
        db.exec("CREATE INDEX IF NOT EXISTS snapshots_app_play ON snapshots(appid, taken_at, playtime_forever)")
        report("on this day, 80k snapshots, old indexes", memoryNoIndex)
        report("on this day, with migration 13", memory)

        // Cold start: a fresh Db object over the same file (no settings cache yet), the repository and the app state.
        db.close()
        fun settle(st: AppState) { val until = System.currentTimeMillis() + 5_000; while (!st.cloudLoaded && System.currentTimeMillis() < until) Thread.sleep(1) }
        val cold = time(warm = 1, runs = 5) {
            val d = Db(ctx, "perf.db")
            settle(AppState(ctx, Repo(d), scope))
            d.close()
        }
        report("cold Db+Repo+AppState (all work)", cold)
        // At launch the database is opened and the small settings read on a warm-up thread while the activity is
        // created, and the cloud lists are parsed in the background; what's left for the main thread is this.
        repeat(6) {
            val d = Db(ctx, "perf.db")
            d.prewarm()
            val t0 = System.nanoTime()
            val st = AppState(ctx, Repo(d), scope)
            if (it > 0) mainThread += (System.nanoTime() - t0) / 1e6
            settle(st)
            d.close()
        }
        report("  of which on the main thread", mainThread.sorted()[mainThread.size / 2])
        scope.cancel()

        // Generous: these take a few ms on a desktop JVM; only something pathological (a query per game) trips them.
        assertTrue("loadGames $load ms", load < 5_000)
        assertTrue("search $search ms", search < 5_000)
        assertTrue("loadToday $today ms", today < 5_000)
        assertTrue("cold start $cold ms", cold < 5_000)
    }

    /**
     * "Search everything" on the big library: a full build (first open), what a bump that changes nothing indexed costs
     * now (pinning a game, marking news seen: it used to be a full rebuild), and a rebuild after a note is edited
     * (achievement lists aren't parsed again).
     */
    @Test fun searchIndexRebuilds() {
        val db = seeded("perf-search.db")
        val repo = Repo(db)
        runBlocking { repo.reload() }
        val games = repo.games.value
        val idx = com.emotionalleaves.gamelibrary.data.SearchIndex
        report("search index, full build", time { idx.build(repo, games) })
        idx.clear()
        idx.get(repo, games)
        /** Median time of [get] alone, after [change] (a write, not timed). */
        fun after(change: (Int) -> Unit): Double {
            val t = (0 until 13).map { k -> change(k); val s = System.nanoTime(); com.emotionalleaves.gamelibrary.data.SearchIndex.get(repo, games); (System.nanoTime() - s) / 1e6 }.drop(4).sorted()
            return t[t.size / 2]
        }
        // Pinning a game and marking news seen bump the app's version; the index used to be rebuilt for each.
        val pin = after { k -> db.setInts("up_next", listOf(10_000 + (k % 50) * 10)); repo.news.markSeen(listOf("g$k")) }
        report("search index after a pin", pin)
        val note = after { k -> db.updateUserGame(10_010, notes = "note $k") }
        report("search index after a note edit", note)
        val full = time { idx.build(repo, games) }
        assertTrue("pin $pin ms vs full $full ms", pin < full / 5 + 1)
        assertTrue("note $note ms vs full $full ms", note < full * 2)
    }
}
