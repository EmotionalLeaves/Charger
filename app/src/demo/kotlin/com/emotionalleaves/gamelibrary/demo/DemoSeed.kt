package com.emotionalleaves.gamelibrary.demo

import android.app.Activity
import android.content.Intent
import com.emotionalleaves.gamelibrary.BuildConfig
import com.emotionalleaves.gamelibrary.GameLibraryApp
import com.emotionalleaves.gamelibrary.data.ProgressStore
import com.emotionalleaves.gamelibrary.domain.News
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.random.Random

/**
 * DEBUG / BENCHMARK BUILDS ONLY (this file lives in src/demo, which only those build types compile; release builds get a
 * no-op from src/release). Fills the database with a realistic 800-game library so the app can be measured on an
 * emulator without a Steam account or any network:
 *
 *   adb shell am start -n com.emotionalleaves.gamelibrary/.MainActivity --ez gl_demo true
 *
 * Runs once (`--ez gl_demo_reset true` wipes and seeds again). Real Steam app ids and names (SteamSpy's most-owned games),
 * so covers load from Steam's CDN when there is a network, and fall back to the name when there isn't.
 */
object DemoSeed {
    const val EXTRA = "gl_demo"
    const val EXTRA_RESET = "gl_demo_reset"

    private val TAGS = listOf("Action", "Adventure", "RPG", "Indie", "Strategy", "Simulation", "Casual", "Puzzle", "Platformer", "Roguelike",
        "Roguelite", "Open World", "Story Rich", "Pixel Graphics", "Cozy", "Relaxing", "Farming Sim", "Horror", "Survival", "Co-op",
        "Multiplayer", "FPS", "Shooter", "Sci-fi", "Fantasy", "Card Game", "Deckbuilding", "Metroidvania", "Souls-like", "City Builder",
        "Automation", "Sandbox", "Exploration", "Atmospheric", "Great Soundtrack", "Difficult", "Anime", "Visual Novel", "Racing", "Sports",
        "Action Roguelike", "Turn-Based Combat", "Hack and Slash", "Dark Fantasy", "Mystery", "Base Building", "Grand Strategy", "Free to Play")
    private val CATEGORIES = listOf("Single-player", "Multi-player", "Co-op", "Online Co-op", "Full controller support", "Steam Achievements",
        "Remote Play on Phone", "Remote Play on TV", "Remote Play Together", "Shared/Split Screen")

    fun handle(activity: Activity, intent: Intent?) {
        if (intent == null || !intent.getBooleanExtra(EXTRA, false)) return
        val app = activity.application as GameLibraryApp
        val reset = intent.getBooleanExtra(EXTRA_RESET, false)
        if (!app.repo.db.bool("demo_seeded") || reset) {
            val t0 = System.nanoTime()
            seed(app, reset)
            android.util.Log.i("GLDemo", "seeded demo library in ${(System.nanoTime() - t0) / 1_000_000} ms")
        }
        // Settings for an A/B measurement, e.g. --es gl_set calm_visuals=true,simple_mode=false
        intent.getStringExtra(EXTRA_SET)?.let { applySettings(app, it) }
        // Measurement switches (see PerfKnobs), e.g. --es gl_off nebula
        intent.getStringExtra(EXTRA_OFF)?.let { com.emotionalleaves.gamelibrary.ui.PerfKnobs.off = it.split(',').map(String::trim).filter(String::isNotEmpty).toSet() }
    }

    const val EXTRA_SET = "gl_set"
    const val EXTRA_OFF = "gl_off"

    fun applySettings(app: GameLibraryApp, spec: String) {
        for (kv in spec.split(',').map { it.trim() }.filter { '=' in it }) {
            val (k, v) = kv.split('=', limit = 2)
            when {
                v == "true" || v == "false" -> app.repo.db.set(k, v == "true")
                v.toLongOrNull() != null -> app.repo.db.set(k, v.toLong())
                else -> app.repo.db.set(k, v)
            }
            android.util.Log.i("GLDemo", "set $k=$v")
        }
    }

    /** Public for the unit test. */
    fun seed(app: GameLibraryApp, reset: Boolean = false) = runBlocking {
        val db = app.repo.db
        if (reset) db.tx {
            for (t in listOf("games", "appdetails", "user_game", "snapshots", "sessions", "achievements", "store_tags", "xp_events", "activity",
                "badges", "cards", "pack_log", "game_length", "prices", "news", "news_checked")) db.exec("DELETE FROM $t")
        }
        val rows = app.assets.open("demo_library.tsv").bufferedReader().readLines().mapNotNull { l ->
            val p = l.split('\t'); if (p.size < 3) null else Triple(p[0].toInt(), p[1], p[2].toIntOrNull() ?: 0)
        }
        val now = ProgressStore.now()
        val rnd = Random(42)
        db.set("steam_key", "demo"); db.set("steamid", "76561197960287930"); db.set("persona", "Demo")
        // "Synced" a day ahead, so no sync (which would fail without a real key) starts during a measurement.
        db.set("last_sync", now + 86400); db.set("auto_update", false); db.set("sound", false); db.set("onboarded", true)
        db.set("game_lengths", false); db.set("show_friends", false); db.set("seen_version", BuildConfig.VERSION_NAME)
        db.set("asked_notif", true)
        val played = ArrayList<Int>()
        db.tx {
            rows.forEachIndexed { i, (appid, name, median) ->
                val r = Random(appid)
                // Most-owned first: the top of the list is what people actually play.
                val isPlayed = r.nextInt(100) < (if (i < 150) 85 else 55)
                val play = if (!isPlayed) 0 else (median.coerceAtLeast(30) * (0.2 + r.nextDouble() * 2.0)).toInt().coerceIn(5, 40_000)
                val recent = if (isPlayed && i < 60 && r.nextInt(4) == 0) r.nextInt(30, 600) else 0
                val last = if (play > 0) now - (if (recent > 0) r.nextLong(0, 13) else r.nextLong(14, 900)) * 86400 else 0L
                val firstSeen = now - r.nextLong(31, 2500) * 86400
                db.exec("INSERT OR REPLACE INTO games(appid,name,playtime_forever,playtime_2weeks,rtime_last_played,has_stats,first_seen,last_seen) VALUES(?,?,?,?,?,?,?,?)",
                    appid, name, play, recent, last, 1, if (i % 61 == 7) now - r.nextLong(1, 25) * 86400 else firstSeen, now)
                val tags = TAGS.shuffled(r).take(r.nextInt(5, 16))
                db.exec("INSERT OR REPLACE INTO store_tags(appid,fetched_at,type,is_free,tags) VALUES(?,?,?,?,?)", appid, now, "game",
                    if ("Free to Play" in tags) 1 else 0, JsonArray(tags.map { JsonPrimitive(it) }).toString())
                val cats = CATEGORIES.shuffled(r).take(r.nextInt(1, 7))
                db.exec("INSERT OR REPLACE INTO appdetails(appid,fetched_at,ok,type,is_free,short_description,genres,categories,tags,dlc) VALUES(?,?,?,?,?,?,?,?,?,?)",
                    appid, now, 1, "game", 0, "A game you own.", JsonArray(tags.take(2).map { JsonPrimitive(it) }).toString(),
                    JsonArray(cats.map { JsonPrimitive(it) }).toString(), "[]", "[]")
                if (median > 0) db.exec("INSERT OR REPLACE INTO game_length(appid, median, average, fetched_at) VALUES(?,?,?,?)", appid, median, median, now)
                if (r.nextInt(10) == 0) db.exec("INSERT OR REPLACE INTO user_game(appid,status,notes) VALUES(?,?,?)", appid,
                    listOf("Playing", "Finished", "Dropped", "Finished")[r.nextInt(4)], if (r.nextInt(3) == 0) "Left off at chapter ${r.nextInt(2, 9)}" else "")
                if (play > 0) {
                    played += appid
                    // Steam playtime history: a snapshot at the syncs where the game moved (a couple of years, denser lately).
                    var p = (play * (0.3 + r.nextDouble() * 0.4)).toInt()
                    val n = r.nextInt(2, 14)
                    for (k in 0 until n) {
                        val daysAgo = ((n - k) * r.nextInt(5, 50)).toLong() + if (recent > 0) 0 else 14
                        p = (p + (play - p) / (n - k).coerceAtLeast(1)).coerceAtMost(play)
                        db.exec("INSERT INTO snapshots(appid,taken_at,playtime_forever) VALUES(?,?,?)", appid, now - daysAgo * 86400 - 3600, p)
                    }
                    db.exec("INSERT INTO snapshots(appid,taken_at,playtime_forever) VALUES(?,?,?)", appid, now - 1800, play)
                    if (play > 300 && r.nextInt(3) == 0) {
                        val total = r.nextInt(10, 70); val got = (total * (0.2 + r.nextDouble() * 0.8)).toInt().coerceAtMost(total)
                        val det = (1..total).joinToString(",", "[", "]") { k ->
                            "{\"name\":\"Achievement $k\",\"achieved\":${k <= got},\"icon\":\"\",\"at\":${now - k * 86400L},\"desc\":\"Do thing $k\",\"pct\":${(97 - k).coerceAtLeast(1)},\"api\":\"A$k\"}"
                        }
                        db.exec("INSERT OR REPLACE INTO achievements(appid,fetched_at,achieved,total,best_seen_pct,detail) VALUES(?,?,?,?,?,?)", appid, now, got, total, got * 100 / total, det)
                    }
                    if (r.nextInt(3) == 0) db.exec("INSERT OR REPLACE INTO cards(appid,copies,foil,first_at,last_at) VALUES(?,?,?,?,?)", appid, r.nextInt(1, 4), if (r.nextInt(12) == 0) 1 else 0, now - 86400 * 30, now)
                }
            }
            // A year of sessions (the play journal, moods, Insights' calendar and clock).
            for (k in 0 until 320) {
                val appid = played[rnd.nextInt(played.size.coerceAtMost(120))]
                val at = now - rnd.nextLong(0, 360) * 86400 - rnd.nextLong(0, 86400)
                val len = rnd.nextLong(10, 180) * 60
                db.exec("INSERT INTO sessions(appid,started_at,planned_min,mood_before,mood_after,ended_at,note) VALUES(?,?,?,?,?,?,?)",
                    appid, at, listOf(15, 30, 60)[rnd.nextInt(3)], rnd.nextInt(1, 6), rnd.nextInt(1, 6), at + len, if (rnd.nextInt(3) == 0) "Session note $k" else null)
                db.exec("INSERT INTO activity(kind,appid,at,meta) VALUES(?,?,?,?)", "session_start", appid, at, null)
                db.exec("INSERT OR IGNORE INTO xp_events(kind,ref,amount,appid,label,at) VALUES(?,?,?,?,?,?)", "session_done", "demo:s$k", 25, appid, "Played", at + len)
            }
        }
        // Cloud lists and suggestions, so nothing waits on the network.
        db.setJson("cloud_gfn", JsonObject(played.take(60).associate { it.toString() to JsonPrimitive(100000000L + it) }))
        db.setInts("cloud_boost", played.drop(20).take(30)); db.set("cloud_at", now)
        db.setJson("recs", JsonArray(listOf(
            JsonObject(mapOf("appid" to JsonPrimitive(2379780), "name" to JsonPrimitive("Balatro"), "tags" to JsonPrimitive(""), "pct" to JsonPrimitive(97),
                "reviews" to JsonPrimitive(120000), "cents" to JsonPrimitive(1199), "discount" to JsonPrimitive(20), "price" to JsonPrimitive("$11.99"),
                "released" to JsonPrimitive("Feb 20, 2024"), "score" to JsonPrimitive(2.4), "because" to JsonPrimitive("Roguelike|Card Game"))),
            JsonObject(mapOf("appid" to JsonPrimitive(1942280), "name" to JsonPrimitive("Brotato"), "tags" to JsonPrimitive(""), "pct" to JsonPrimitive(96),
                "reviews" to JsonPrimitive(80000), "cents" to JsonPrimitive(499), "discount" to JsonPrimitive(0), "price" to JsonPrimitive("$4.99"),
                "released" to JsonPrimitive("Jun 23, 2023"), "score" to JsonPrimitive(2.1), "because" to JsonPrimitive("Bullet Heaven|Roguelite"))))))
        db.set("recs_at", now)
        db.setInts("up_next", played.drop(5).take(4))
        // News: a few posts, and every game already checked today (so the background worker doesn't fetch 800 games mid-run).
        val posts = played.take(6).mapIndexed { k, a ->
            News.Item("demo$k", a, "Patch notes $k: smoother and a new mode", "https://store.steampowered.com/news/app/$a", now - (k + 1) * 86400L,
                if (k % 2 == 0) News.Kind.BIG else News.Kind.EVENT, "A short preview of the post.")
        }
        val byApp = posts.groupBy { it.appid }
        db.tx { rows.forEach { (a, _, _) -> app.repo.news.save(a, byApp[a].orEmpty(), now) } }
        app.repo.reload()
        app.repo.createCollection("Rainy day", played[3]); app.repo.toggleInCollection("Rainy day", played[8]); app.repo.toggleInCollection("Rainy day", played[13])
        app.repo.createCollection("With friends", played[1]); app.repo.toggleInCollection("With friends", played[2])
        // Every one-time reward and the welcome bonus are settled now, so the measured launches never stop on a pop-up.
        app.repo.starterPacks()
        app.repo.welcomeBonus()
        app.repo.progress.evaluate(app.repo.gameMap())
        db.set("demo_seeded", true)
        app.repo.bump()
    }
}
