package com.emotionalleaves.gamelibrary

import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasScrollToIndexAction
import android.graphics.Bitmap
import coil3.request.allowHardware
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.emotionalleaves.gamelibrary.data.ProgressStore
import com.emotionalleaves.gamelibrary.domain.InstantGaming
import com.emotionalleaves.gamelibrary.domain.News
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Opens every screen with a realistic library. In normal CI it is a smoke test (a screen that crashes while drawing
 * fails the build). With -Pgl.screens=<dir> it also saves a PNG of each screen for visual review.
 * Other screen sizes and text sizes: -Pgl.qualifiers=w360dp-h640dp-xhdpi and/or -Pgl.fontScale=1.3.
 * Light or black mode: -Pgl.brightness=light (or amoled).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xhdpi")
class ScreenTour {
    @get:Rule val rule = createEmptyComposeRule()
    private val out: String? = System.getProperty("gl.screens")
    private var scenario: ActivityScenario<MainActivity>? = null

    private fun settle() {
        repeat(14) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            runCatching { rule.mainClock.advanceTimeBy(160) }
            Thread.sleep(60)
        }
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
    }

    private fun shot(name: String) {
        settle()
        if (out == null) return
        repeat(2) {
            scenario!!.onActivity { act -> act.window.decorView.let { v -> v.invalidate(); v.draw(android.graphics.Canvas(Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888))) } }
            settle()
        }
        capture(name)
    }

    /**
     * A frame from the middle of a transition: the clock is held, [action] runs, the clock moves on [ms], and that frame
     * is saved; then time runs again and everything settles (so the tour carries on from the finished screen).
     */
    private fun midShot(name: String, ms: Long, action: () -> Unit) {
        settle()
        rule.mainClock.autoAdvance = false
        try {
            action()
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            rule.mainClock.advanceTimeByFrame()
            rule.mainClock.advanceTimeBy(ms)
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            if (out != null) captureHardware(name)
        } finally {
            rule.mainClock.autoAdvance = true
        }
        settle()
    }

    /** Through PixelCopy (hardware rendering), which can draw what's mid-flight (a plain software canvas can't). */
    private fun captureHardware(name: String) {
        val dir = out ?: return
        var bmp: Bitmap? = null
        scenario!!.onActivity { act ->
            val v = act.window.decorView
            // Re-record every view's drawing first (nothing has drawn since the clock was held).
            fun dirty(x: android.view.View) { x.invalidate(); if (x is android.view.ViewGroup) for (i in 0 until x.childCount) dirty(x.getChildAt(i)) }
            dirty(v)
            val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            android.view.PixelCopy.request(act.window, b, { }, android.os.Handler(android.os.Looper.getMainLooper()))
            bmp = b
        }
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        File(dir).mkdirs()
        File(dir, "$name.png").outputStream().use { bmp!!.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun capture(name: String) {
        val dir = out ?: return
        var bmp: Bitmap? = null
        scenario!!.onActivity { act ->
            val v = act.window.decorView
            val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(b)
            v.draw(canvas)
            for (root in allRootViews().filter { it !== v && it.isShown }) {
                canvas.drawColor(0x66000000)
                val x = (v.width - root.width) / 2; val y = (v.height - root.height) / 2
                canvas.save(); canvas.translate(x.toFloat(), y.toFloat()); root.draw(canvas); canvas.restore()
            }
            bmp = b
        }
        File(dir).mkdirs()
        File(dir, "$name.png").outputStream().use { bmp!!.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Suppress("UNCHECKED_CAST")
    private fun allRootViews(): List<android.view.View> = runCatching {
        val cls = Class.forName("android.view.WindowManagerGlobal")
        val g = cls.getMethod("getInstance").invoke(null)
        val f = cls.getDeclaredField("mViews").apply { isAccessible = true }
        (f.get(g) as List<android.view.View>).toList()
    }.getOrDefault(emptyList())

    /** Closes any celebration that popped up by itself (level-ups and the like arrive on their own timing). */
    private fun dismissPopups() {
        repeat(3) {
            runCatching {
                val n = rule.onAllNodes((hasText("Yay", substring = true) or hasText("Nice", substring = true) or hasText("Lovely", substring = true) or
                    hasText("Got it", substring = true) or hasText("Woohoo", substring = true)) and hasClickAction())
                if (n.fetchSemanticsNodes().isNotEmpty()) { n[0].performSemanticsAction(SemanticsActions.OnClick); settle() }
            }
        }
    }

    private fun tap(text: String, last: Boolean = false) {
        settle()
        if (rule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isEmpty()) dismissPopups()
        // On a short screen (or with large text) it may be further down a list that hasn't drawn it yet.
        if (rule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isEmpty()) runCatching {
            rule.onAllNodes(hasScrollToIndexAction())[0].performScrollToNode(hasText(text, substring = true)); settle()
        }
        val clickable = rule.onAllNodes(hasText(text, substring = true) and hasClickAction())
        val n = clickable.fetchSemanticsNodes().size
        if (n > 0) clickable[if (last) n - 1 else 0].performSemanticsAction(SemanticsActions.OnClick)
        else rule.onAllNodesWithText(text, substring = true)[0].performClick()
        settle()
    }

    /** Taps the control a screen reader calls [desc] (round picture buttons). */
    private fun tapDesc(desc: String) {
        settle()
        rule.onAllNodes(hasContentDescription(desc, substring = true) and hasClickAction())[0].performSemanticsAction(SemanticsActions.OnClick)
        settle()
    }

    /** The Library's View menu: Shelves, Grid, Cases or Map. */
    private fun libView(name: String) { tapDesc("View:"); tap(name, last = true) }

    private fun back() {
        val n = rule.onAllNodes(hasContentDescription("Back"))
        if (n.fetchSemanticsNodes().isNotEmpty()) n[0].performClick() else scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        settle()
    }

    /** Real Steam app ids (so cover art loads when there's a network) with the tags the store gives them. */
    private val LIBRARY = listOf(
        Triple(413150, "Stardew Valley", listOf("Farming Sim", "Life Sim", "Pixel Graphics", "Cozy", "Relaxing")) to 9100,
        Triple(1145360, "Hades", listOf("Action Roguelike", "Roguelike", "Hack and Slash", "Mythology")) to 3200,
        Triple(1091500, "Cyberpunk 2077", listOf("Open World", "RPG", "Cyberpunk", "Sci-fi", "FPS")) to 5400,
        Triple(292030, "The Witcher 3: Wild Hunt", listOf("Open World", "RPG", "Story Rich", "Fantasy")) to 12500,
        Triple(105600, "Terraria", listOf("Open World Survival Craft", "Sandbox", "Survival", "2D")) to 4100,
        Triple(367520, "Hollow Knight", listOf("Metroidvania", "Souls-like", "Platformer", "2D")) to 0,
        Triple(504230, "Celeste", listOf("Precision Platformer", "Platformer", "Pixel Graphics", "Difficult")) to 260,
        Triple(646570, "Slay the Spire", listOf("Card Game", "Deckbuilding", "Roguelike", "Strategy")) to 2200,
        Triple(1086940, "Baldur's Gate 3", listOf("RPG", "Choices Matter", "Turn-Based Combat", "Fantasy")) to 0,
        Triple(427520, "Factorio", listOf("Automation", "Base Building", "Resource Management", "Simulation")) to 600,
        Triple(588650, "Dead Cells", listOf("Action Roguelike", "Metroidvania", "Roguelite", "Pixel Graphics")) to 0,
        Triple(1794680, "Vampire Survivors", listOf("Bullet Heaven", "Roguelite", "Pixel Graphics", "Casual")) to 1500,
        Triple(620, "Portal 2", listOf("Puzzle", "Puzzle Platformer", "First-Person", "Co-op")) to 900,
        Triple(322330, "Don't Starve Together", listOf("Survival", "Open World Survival Craft", "Co-op", "Crafting")) to 0,
        Triple(1245620, "ELDEN RING", listOf("Souls-like", "Open World", "Dark Fantasy", "RPG")) to 7000,
        Triple(268910, "Cuphead", listOf("Bullet Hell", "Difficult", "Platformer", "Hand-drawn")) to 0,
        Triple(374320, "DARK SOULS III", listOf("Souls-like", "Dark Fantasy", "RPG", "Difficult")) to 0,
        Triple(394360, "Hearts of Iron IV", listOf("Grand Strategy", "Strategy", "War", "Historical")) to 0,
        Triple(255710, "Cities: Skylines", listOf("City Builder", "Simulation", "Building", "Management")) to 1300,
        Triple(1599340, "Lost Ark", listOf("MMORPG", "Action RPG", "Free to Play", "Multiplayer")) to 0,
        Triple(1172470, "Apex Legends", listOf("Battle Royale", "FPS", "Free to Play", "Multiplayer", "Shooter")) to 150,
        Triple(899770, "Last Epoch", listOf("Action RPG", "Loot", "Hack and Slash", "Dungeon Crawler")) to 0,
        Triple(1145350, "Hades II", listOf("Action Roguelike", "Roguelike", "Mythology", "Hack and Slash")) to 0,
        Triple(753640, "Outer Wilds", listOf("Exploration", "Space", "Mystery", "Story Rich")) to 0,
        Triple(1426210, "It Takes Two", listOf("Co-op", "Platformer", "Adventure", "Split Screen")) to 400,
    )

    /**
     * Steam's store categories for some of the games (the real spellings, from appdetails), for "How are you playing?".
     * The rest have none; two have no store details at all yet (unknown, so they're ranked last rather than hidden).
     */
    private val CATEGORIES = mapOf(
        1145360 to listOf("Single-player", "Full controller support", "Remote Play on Phone", "Remote Play on Tablet", "Remote Play on TV"),
        413150 to listOf("Single-player", "Multi-player", "Co-op", "Online Co-op", "LAN Co-op", "Shared/Split Screen Co-op", "Shared/Split Screen",
            "Full controller support", "Remote Play on Phone", "Remote Play on Tablet", "Remote Play Together"),
        1086940 to listOf("Single-player", "Multi-player", "Co-op", "Online Co-op", "LAN Co-op", "Full controller support", "Remote Play on TV", "Remote Play Together"),
        105600 to listOf("Single-player", "Multi-player", "PvP", "Online PvP", "Co-op", "Online Co-op", "Full controller support", "Remote Play on Phone"),
        367520 to listOf("Single-player", "Full controller support", "Remote Play on Phone", "Remote Play on Tablet", "Remote Play on TV"),
        620 to listOf("Single-player", "Multi-player", "Co-op", "Online Co-op", "Shared/Split Screen Co-op", "Full controller support", "Remote Play on Phone", "Remote Play Together"),
        1426210 to listOf("Multi-player", "Co-op", "Online Co-op", "Shared/Split Screen Co-op", "Shared/Split Screen", "Full controller support", "Remote Play Together"),
        1794680 to listOf("Single-player", "Multi-player", "Co-op", "Online Co-op", "Full controller support", "Remote Play Together"),
        268910 to listOf("Single-player", "Multi-player", "Co-op", "Shared/Split Screen Co-op", "Full controller support", "Remote Play on Phone", "Remote Play Together"),
        646570 to listOf("Single-player", "Full controller support", "Touch Only Option", "Remote Play on Phone"),
        1091500 to listOf("Single-player", "Full controller support"),
        255710 to listOf("Single-player", "Steam Workshop", "Remote Play on Tablet"),
        427520 to listOf("Single-player", "Multi-player", "Online Co-op", "Partial Controller Support"),
    )
    private val NO_DETAILS = setOf(1599340, 899770)

    private fun seedCategories(db: com.emotionalleaves.gamelibrary.data.Db) = LIBRARY.forEach { (g, _) ->
        db.exec("UPDATE appdetails SET ok=?, categories=? WHERE appid=?", if (g.first in NO_DETAILS) 0 else 1,
            JsonArray(CATEGORIES[g.first].orEmpty().map { JsonPrimitive(it) }).toString(), g.first)
    }

    private fun seed() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<GameLibraryApp>()
        val db = app.repo.db
        val now = ProgressStore.now()
        db.set("steam_key", "test"); db.set("steamid", "76561197960287930"); db.set("persona", "DaffyDerp")
        db.set("last_sync", now); db.set("auto_update", false); db.set("sound", false); db.set("onboarded", true)
        // The tour's quiet default: no spotlight tips over the screens (newForYou turns them on).
        db.set(com.emotionalleaves.gamelibrary.domain.NewFeatures.KEY_TIPS_OFF, true)
        System.getProperty("gl.brightness")?.takeIf { it.isNotBlank() }?.let { db.set(com.emotionalleaves.gamelibrary.ui.Brightness.SETTING, it) }
        // Some achievements, so the achievements screen and game pages have something to show.
        val det = (1..12).joinToString(",", "[", "]") { i -> "{\"name\":\"Trophy $i\",\"achieved\":${i <= 7},\"icon\":\"\",\"at\":${now - i * 3600},\"desc\":\"Do thing $i\",\"pct\":${(95 - i * 7).coerceAtLeast(1)},\"api\":\"T$i\"}" }
        db.exec("INSERT OR REPLACE INTO achievements(appid,fetched_at,achieved,total,best_seen_pct,detail) VALUES(?,?,?,?,?,?)", 1145360, now, 7, 12, 58, det)
        // No real network from tests: seed a few game lengths instead of asking SteamSpy, and skip friends.
        db.set("game_lengths", false); db.set("show_friends", false)
        listOf(413150 to 1680, 1145360 to 1320, 367520 to 1800, 620 to 480).forEach { (a, m) ->
            db.exec("INSERT OR REPLACE INTO game_length(appid, median, average, fetched_at) VALUES(?,?,?,?)", a, m, m, now)
        }
        LIBRARY.forEachIndexed { i, (g, play) ->
            val (appid, name, tags) = g
            val last = if (play > 0) now - (i * 5L + 1) * 86400 else 0
            db.exec("INSERT INTO games(appid,name,playtime_forever,playtime_2weeks,rtime_last_played,has_stats,first_seen,last_seen) VALUES(?,?,?,?,?,?,?,?)",
                appid, name, play, if (i < 3) 120 else 0, last, 1, now - 400 * 86400, now)
            db.exec("INSERT INTO store_tags(appid,fetched_at,type,is_free,tags) VALUES(?,?,?,?,?)", appid, now, "game",
                if ("Free to Play" in tags) 1 else 0, JsonArray(tags.map { JsonPrimitive(it) }).toString())
            db.exec("INSERT INTO appdetails(appid,fetched_at,ok,type,is_free,short_description,genres,categories,tags,dlc) VALUES(?,?,?,?,?,?,?,?,?,?)",
                appid, now, 1, "game", 0, "A game you own.", "[]", "[]", "[]", if (appid == 413150) "[1001,1002]" else "[]")
        }
        seedCategories(db)
        db.exec("INSERT INTO dlc_names(appid,parent,name) VALUES(1001,413150,'Stardew Valley Soundtrack')")
        // Steam playtime over the last two weeks (for "Your week"): a rise between two syncs is play.
        listOf(413150 to listOf(13 to 8800, 11 to 8890, 9 to 8950, 6 to 8990, 4 to 9030, 2 to 9060, 0 to 9100),
            1145360 to listOf(12 to 3050, 8 to 3110, 3 to 3160, 1 to 3200), 504230 to listOf(10 to 200, 5 to 230, 1 to 260)).forEach { (a, pts) ->
            pts.forEach { (d, m) -> db.exec("INSERT INTO snapshots(appid,taken_at,playtime_forever) VALUES(?,?,?)", a, now - d * 86400L - 3600, m) }
        }
        // A year of history before that (for "Your year in games"), ending where the two weeks above begin so the week is unchanged:
        // steady favourites, a game finished in spring, one started this year and one picked up again after a long break.
        listOf(413150 to listOf(350 to 5000, 280 to 5600, 220 to 6100, 150 to 7000, 90 to 7900, 40 to 8500, 20 to 8800),
            1145360 to listOf(300 to 1000, 250 to 1800, 200 to 2500, 60 to 3050), 292030 to listOf(345 to 9000, 300 to 10500, 260 to 12500),
            1245620 to listOf(330 to 0, 180 to 2500, 100 to 7000), 620 to listOf(350 to 600, 120 to 900)).forEach { (a, pts) ->
            pts.forEach { (d, m) -> db.exec("INSERT INTO snapshots(appid,taken_at,playtime_forever) VALUES(?,?,?)", a, now - d * 86400L - 7200, m) }
        }
        // Cloud lists and suggestions are seeded so the tour never waits on the network.
        db.setJson("cloud_gfn", kotlinx.serialization.json.JsonObject(listOf(1091500, 292030, 1245620, 1145360).associate { it.toString() to JsonPrimitive(100000000L + it) }))
        db.setInts("cloud_boost", listOf(1091500, 1245620, 105600)); db.set("cloud_at", now)
        db.setJson("recs", JsonArray(listOf(
            kotlinx.serialization.json.JsonObject(mapOf("appid" to JsonPrimitive(2379780), "name" to JsonPrimitive("Balatro"), "tags" to JsonPrimitive(""), "pct" to JsonPrimitive(97),
                "reviews" to JsonPrimitive(120000), "cents" to JsonPrimitive(1199), "discount" to JsonPrimitive(20), "price" to JsonPrimitive("$11.99"), "released" to JsonPrimitive("Feb 20, 2024"),
                "score" to JsonPrimitive(2.4), "because" to JsonPrimitive("Roguelike|Card Game"))),
            kotlinx.serialization.json.JsonObject(mapOf("appid" to JsonPrimitive(1942280), "name" to JsonPrimitive("Brotato"), "tags" to JsonPrimitive(""), "pct" to JsonPrimitive(96),
                "reviews" to JsonPrimitive(80000), "cents" to JsonPrimitive(499), "discount" to JsonPrimitive(0), "price" to JsonPrimitive("$4.99"), "released" to JsonPrimitive("Jun 23, 2023"),
                "score" to JsonPrimitive(2.1), "because" to JsonPrimitive("Bullet Heaven|Roguelite"))))))
        db.set("recs_at", now)
        // Instant Gaming answers, already remembered (the tour never asks the site): Balatro and DAVE THE DIVER for less,
        // Black Myth out of stock, Crusader Kings III not sold there.
        com.emotionalleaves.gamelibrary.data.InstantGamingStore(db).apply {
            fun found(id: Int, name: String, cents: Int, stock: Boolean = true) = save(id, InstantGaming.Result(InstantGaming.Status.FOUND,
                InstantGaming.Offer(id, name, name.lowercase().replace(' ', '-') + "-pc-steam", cents, "$%d.%02d".format(cents / 100, cents % 100), "USD", stock), now))
            found(2379780, "Balatro", 904); found(1868140, "DAVE THE DIVER", 1421); found(2358720, "Black Myth: Wukong", 3790, stock = false)
            save(1158310, InstantGaming.Result(InstantGaming.Status.NOT_FOUND, null, now))
            save(1942280, InstantGaming.Result(InstantGaming.Status.NOT_FOUND, null, now))
        }
        // Price history for the suggestions: Balatro is on a good sale now, Brotato is usually cheaper in sales.
        listOf(2379780 to listOf(300 to (1499 to 0), 240 to (1199 to 20), 230 to (1499 to 0), 150 to (1049 to 30), 140 to (1499 to 0), 3 to (1199 to 20)),
            1942280 to listOf(280 to (499 to 0), 60 to (349 to 30), 50 to (499 to 0))).forEach { (a, pts) ->
            pts.forEach { (d, pr) -> db.exec("INSERT INTO prices(appid, at, price, discount) VALUES(?,?,?,?)", a, now - d * 86400L, pr.first, pr.second) }
        }
        db.updateUserGame(1145360, status = "Playing")
        db.updateUserGame(292030, status = "Finished")
        db.setInts("up_next", listOf(367520))
        // Game news: a few developer posts, already checked today (so the tour never waits on Steam): a big update for
        // Hades (Playing), a free update for Cities: Skylines (not played for months), and a few more.
        fun post(gid: String, appid: Int, days: Double, title: String, kind: News.Kind, preview: String) =
            News.Item(gid, appid, title, "https://store.steampowered.com/news/app/$appid", now - (days * 86400).toLong(), kind, preview)
        val posts = listOf(
            post("t1", 1145360, 2.0, "Patch 1.0.38: smoother runs and a new Keepsake", News.Kind.BIG, "This patch smooths out a few rough edges in the Underworld and adds a new Keepsake. Thank you for all your reports!"),
            post("t2", 413150, 4.0, "Stardew Valley 1.7 update: a first look", News.Kind.BIG, "My team and I are hard at work on the 1.7 update. Here is a small peek at what's coming to the valley."),
            post("t3", 413150, 9.0, "Stardew Valley Merchandise Spotlight", News.Kind.OTHER, "With the Feast of the Winter Star coming soon, here are some cosy new things from our merchandise partner."),
            post("t4", 413150, 20.0, "Stardew Valley 10-year Anniversary", News.Kind.EVENT, "Today is the 10-year Anniversary of Stardew Valley. Thank you all for playing."),
            post("t5", 292030, 6.0, "Ten years of Blood and Wine: a celebration stream", News.Kind.EVENT, "Join us for a cosy anniversary stream with the team behind Toussaint."),
            post("t6", 255710, 3.0, "Free content update: Parks and Plazas", News.Kind.BIG, "A free update with new parks, plazas and quality-of-life fixes is out now."),
        )
        posts.groupBy { it.appid }.forEach { (a, l) -> app.repo.news.save(a, l, now) }
        LIBRARY.forEach { (g, _) -> if (g.first !in posts.map { it.appid }) app.repo.news.save(g.first, emptyList(), now) }
        app.repo.reload()
        app.repo.starterPacks()
        val p = app.repo.progress
        p.award("session_done", "seed:1", appid = 413150, label = "Played Stardew Valley", at = now - 86400)
        p.award("discovery", "seed:2", appid = 504230, label = "Discovered Celeste", at = now - 3 * 86400)
        p.award("quest", "seed:3", amount = 60, label = "Quest: Try something new", at = now - 2 * 86400)
        p.log("ach_unlock", 1145360, mapOf("n" to 2), at = now - 86400)
        db.exec("INSERT INTO sessions(appid,started_at,planned_min,mood_before,mood_after,ended_at,note) VALUES(?,?,?,?,?,?,?)", 413150, now - 86400, 15, 3, 4, now - 85000, "Day 12, finishing the bridge")
        db.exec("INSERT INTO sessions(appid,started_at,planned_min,mood_before,mood_after,ended_at) VALUES(?,?,?,?,?,?)", 1145360, now - 2 * 86400, 15, 2, 4, now - 2 * 86000)
        // Earlier sessions on the same day of the week (a rhythm for "Your year in games").
        (1..4).forEach { k -> db.exec("INSERT INTO sessions(appid,started_at,planned_min,ended_at) VALUES(?,?,?,?)", 413150, now - (7L * k + 1) * 86400, 15, now - (7L * k + 1) * 86400 + 900) }
        p.evaluate(app.repo.gameMap())
        app.repo.openPack(kotlin.random.Random(3))
        app.repo.bump()
    }

    /** Insights: every chart, a day opened from the play calendar, and the closer three-month look. Opened from Progress. */
    // Motion: a cover flies from its shelf into the game page (a frame mid-flight), a back drag shrinks the page a
    // little under the thumb (then settles back when let go), and going back flies the art home again.
    private fun flightShots() = runCatching {
        tap("Library", last = true)
        fun stardew() = rule.onAllNodes(hasText("Stardew Valley") and hasClickAction())
        if (stardew().fetchSemanticsNodes().isEmpty()) runCatching { rule.onAllNodes(hasScrollToIndexAction())[0].performScrollToNode(hasText("Stardew Valley")); settle() }
        midShot("08m_flight_open_mid", 100) { stardew()[0].performSemanticsAction(SemanticsActions.OnClick) }
        shot("08n_flight_landed")
        runCatching {
            midShot("08o_back_drag", 200) {
                scenario!!.onActivity { a ->
                    val d = a.onBackPressedDispatcher
                    d.dispatchOnBackStarted(androidx.activity.BackEventCompat(10f, 900f, 0f, androidx.activity.BackEventCompat.EDGE_LEFT))
                    d.dispatchOnBackProgressed(androidx.activity.BackEventCompat(260f, 900f, 0.65f, androidx.activity.BackEventCompat.EDGE_LEFT))
                }
            }
            scenario!!.onActivity { it.onBackPressedDispatcher.dispatchOnBackCancelled() }
            shot("08p_back_drag_cancelled")
        }
        midShot("08q_flight_back_mid", 100) { scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() } }
        shot("08r_flight_back_landed")
    }.onFailure { it.printStackTrace() }

    private fun insights() {
        dismissPopups(); tap("Progress", last = true); tap("Insights"); dismissPopups(); shot("06y_insights")
        fun to(i: Int) = runCatching { rule.onAllNodes(hasScrollToIndexAction()).let { n -> n[n.fetchSemanticsNodes().size - 1] }.performScrollToIndex(i) }
        to(2); shot("06y_insights_2_calendar")
        runCatching {
            rule.onNode(hasContentDescription("Play calendar for", substring = true)).performTouchInput { click(androidx.compose.ui.geometry.Offset(right - 70f, centerY + 12f)) }
            shot("06y_insights_3_day"); tap("Close", last = true)
        }
        to(3); shot("06y_insights_4_river")
        runCatching { rule.onNode(hasContentDescription("Hours per genre", substring = true)).performTouchInput { click(center) }; shot("06y_insights_5_river_tap") }
        to(4); shot("06y_insights_6_flow")
        to(5); shot("06y_insights_7_clock")
        to(6); shot("06y_insights_8_top")
        runCatching { tap("All time"); shot("06y_insights_9_top_all") }
        runCatching {
            to(0); tap("3 months"); shot("06y_insights_10_quarter")
            to(2); shot("06y_insights_11_quarter_calendar")
            to(3); shot("06y_insights_12_quarter_river")
        }
        back()
    }

    /** Seeds a few goals: Hades with a starred goal that has steps, one done; Hollow Knight (Up next, so Today's pick) with one. */
    private fun seedGoals() {
        val app = ApplicationProvider.getApplicationContext<GameLibraryApp>()
        val s = app.repo.goals
        s.add(1145360, "Beat the Bone Hydra")
        val key = s.add(1145360, "Find the 3rd key in Elysium", next = true)!!
        s.add(1145360, "Get the map from the Wretched Shade", parentId = key.id)
        s.add(1145360, "Open the vault behind the waterfall", parentId = key.id)
        s.add(1145360, "Try the bow")
        val done = s.add(1145360, "Escape Tartarus")!!
        s.complete(done.id, app.repo.gameMap())
        s.add(367520, "Find the Mantis Lords", next = true)
        s.add(413150, "Finish the community center bundles")
        // A session that ended a little while ago, so Today asks how it went (with "Anything to remember for next time?").
        val now = ProgressStore.now()
        app.repo.db.exec("INSERT INTO sessions(appid,started_at,planned_min) VALUES(?,?,?)", 413150, now - 3600, 15)
        app.repo.bump()
    }

    /** 🎯 Goals: Today's pick and check-in, the Goals screen, a game's goals (folded and open, the menu, a tick), Overview and search. */
    @Test fun goals() {
        System.getProperty("gl.qualifiers")?.takeIf { it.isNotBlank() }?.let { org.robolectric.RuntimeEnvironment.setQualifiers(it) }
        System.getProperty("gl.fontScale")?.toFloatOrNull()?.let { org.robolectric.RuntimeEnvironment.setFontScale(it) }
        seed(); seedGoals()
        ActivityScenario.launch(MainActivity::class.java).use {
            scenario = it
            settle(); dismissPopups()
            shot("20a_goals_today_pick")
            runCatching { rule.onAllNodes(hasScrollToIndexAction())[0].performScrollToNode(hasText("Your next step", substring = true))
                rule.onAllNodes(hasScrollToIndexAction())[0].performTouchInput { swipeUp(startY = bottom * 0.7f, endY = bottom * 0.4f) }; shot("20b_goals_today_next") }
            runCatching { rule.onAllNodes(hasScrollToIndexAction())[0].performScrollToIndex(0) }
            runCatching { tap("Progress", last = true); tap("Explore all"); shot("20c_goals_explore"); tap("Goals"); shot("20d_goals_screen") }
            runCatching { tap("Hades"); shot("20e_goals_game_tab") }
            runCatching { tap("Try the bow"); shot("20g_goals_menu"); tap("Add a step"); shot("20h_goals_add_step")
                rule.onAllNodes(androidx.compose.ui.test.hasSetTextAction())[0].performTextReplacement("Pick it up in the armory"); settle()
                rule.onAllNodes(hasContentDescription("Add step") and hasClickAction())[0].performSemanticsAction(SemanticsActions.OnClick); shot("20i_goals_step_added") }
            runCatching {
                rule.onAllNodes(hasContentDescription("Beat the Bone Hydra") and hasClickAction())[0].performSemanticsAction(SemanticsActions.OnClick)
                shot("20j_goals_ticked"); dismissPopups()
            }
            // Further down: the step field, the add field, ideas from achievements, and what's done (folded, then open).
            runCatching {
                repeat(2) { rule.onAllNodes(androidx.compose.ui.test.isRoot())[0].performTouchInput { swipeUp(startY = bottom * 0.85f, endY = bottom * 0.2f) }; settle() }
                shot("20m_goals_bottom")
                tap("Done ("); shot("20f_goals_done_open")
            }
            runCatching {
                rule.onAllNodes(hasText("Overview") and hasClickAction())[0].performSemanticsAction(SemanticsActions.OnClick)
                shot("20k_goals_overview")
            }
            runCatching { back(); back(); back(); tap("Today", last = true)
                rule.onAllNodes(hasContentDescription("Search everything") and hasClickAction())[0].performSemanticsAction(SemanticsActions.OnClick); settle()
                rule.onAllNodes(androidx.compose.ui.test.hasSetTextAction())[0].performTextReplacement("key"); shot("20l_goals_search") }
        }
    }

    /** A picture to stand in for a screenshot or a photo of the TV: soft bands of colour, a sun and some hills. */
    private fun fakePhoto(w: Int, h: Int, sky: Int, ground: Int): ByteArray {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(b)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        paint.shader = android.graphics.LinearGradient(0f, 0f, 0f, h.toFloat(), sky, 0xFFF7D9A8.toInt(), android.graphics.Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        paint.shader = null; paint.color = 0xFFFFF1C4.toInt(); c.drawCircle(w * 0.7f, h * 0.35f, h * 0.12f, paint)
        paint.color = ground; c.drawOval(-w * 0.2f, h * 0.62f, w * 0.7f, h * 1.3f, paint)
        paint.color = (ground and 0x00FFFFFF) or 0xCC000000.toInt(); c.drawOval(w * 0.35f, h * 0.7f, w * 1.3f, h * 1.4f, paint)
        return java.io.ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    /** 📸 A few memories: screenshots and a photo of the TV across three games, one from exactly a year ago today. */
    private fun seedMemories() {
        val app = ApplicationProvider.getApplicationContext<GameLibraryApp>()
        val s = app.repo.memories
        val now = ProgressStore.now()
        val zone = java.time.ZoneId.systemDefault()
        val yearAgo = java.time.LocalDate.now().minusYears(1).atTime(20, 15).atZone(zone).toEpochSecond()
        fun add(appid: Int, w: Int, h: Int, sky: Int, ground: Int, caption: String, at: Long) {
            val bytes = fakePhoto(w, h, sky, ground)
            s.add(appid, { bytes.inputStream() }, caption = caption, takenAt = at)
        }
        add(413150, 1600, 900, 0xFF7FB2E5.toInt(), 0xFF6FAE5B.toInt(), "Our first winter on the farm", yearAgo)
        add(1145360, 1920, 1080, 0xFF3B1F4A.toInt(), 0xFFB23A48.toInt(), "Beat the Bone Hydra with the bow", now - 2 * 86400)
        add(1145360, 900, 1200, 0xFF2A2340.toInt(), 0xFF8C3B3B.toInt(), "", now - 2 * 86400 + 600)
        add(1145360, 1920, 1080, 0xFF552244.toInt(), 0xFFE0A040.toInt(), "Elysium at last", now - 40 * 86400)
        add(413150, 1200, 1200, 0xFFA6D1F2.toInt(), 0xFF89C26C.toInt(), "Ancient fruit everywhere", now - 9 * 86400)
        add(367520, 1920, 1080, 0xFF1C2A44.toInt(), 0xFF2F4D6B.toInt(), "The Mantis Lords!", now - 75 * 86400)
        app.repo.bump()
    }

    /** 📸 Memories: Today's "a year ago today", the viewer, the gallery (all, then one game), a caption, and a game's strip. */
    @Test fun memories() {
        System.getProperty("gl.qualifiers")?.takeIf { it.isNotBlank() }?.let { org.robolectric.RuntimeEnvironment.setQualifiers(it) }
        System.getProperty("gl.fontScale")?.toFloatOrNull()?.let { org.robolectric.RuntimeEnvironment.setFontScale(it) }
        seed(); seedMemories()
        // Robolectric can't run ImageDecoder (Coil's usual decoder for files): BitmapFactory draws the pictures here instead.
        val ctx = ApplicationProvider.getApplicationContext<GameLibraryApp>()
        coil3.SingletonImageLoader.setUnsafe(coil3.ImageLoader.Builder(ctx).components { add(coil3.decode.BitmapFactoryDecoder.Factory()) }
            .allowHardware(false).build())
        fun hubTab(label: String) = rule.onAllNodes(hasText(label) and hasClickAction() and
            androidx.compose.ui.test.SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Tab))[0]
            .performSemanticsAction(SemanticsActions.OnClick)
        ActivityScenario.launch(MainActivity::class.java).use {
            scenario = it
            settle(); dismissPopups()
            runCatching {
                tap("More for today")
                rule.onAllNodes(hasScrollToIndexAction())[0].performScrollToNode(hasText("A year ago today", substring = true))
                shot("24a_memories_today")
            }.onFailure { it.printStackTrace() }
            runCatching { tap("A year ago today"); shot("24b_memories_viewer") }.onFailure { it.printStackTrace() }
            runCatching { back(); rule.onAllNodes(hasScrollToIndexAction())[0].performScrollToIndex(0); settle() }
            runCatching { tap("Progress", last = true); tap("Explore all"); tap("Memories"); shot("24c_memories_gallery") }.onFailure { it.printStackTrace() }
            runCatching { tap("Hades"); shot("24d_memories_gallery_game") }.onFailure { it.printStackTrace() }
            runCatching { tap("Beat the Bone Hydra"); shot("24e_memories_viewer_game") }.onFailure { it.printStackTrace() }
            runCatching { tap("Beat the Bone Hydra"); shot("24f_memories_caption") }.onFailure { it.printStackTrace() }
            runCatching {
                rule.onAllNodes(hasText("Hades") and hasClickAction())[0].performSemanticsAction(SemanticsActions.OnClick); settle()
                hubTab("Goals & notes"); settle()
                val lists = rule.onAllNodes(hasScrollToIndexAction())
                for (i in 0 until lists.fetchSemanticsNodes().size) if (runCatching { lists[i].performScrollToNode(hasText("📸 Memories")) }.isSuccess) break
                settle(); shot("24g_memories_game_strip")
            }.onFailure { it.printStackTrace() }
        }
    }

    /**
     * 🌤️ A dozen check-ins (with the two from [seed]): Stardew Valley lifts you on low days, Slay the Spire on short
     * evenings, Factorio keeps you about the same, and mornings are flatter than evenings.
     */
    private fun seedFeel() {
        val app = ApplicationProvider.getApplicationContext<GameLibraryApp>()
        val zone = java.time.ZoneId.systemDefault()
        fun at(daysAgo: Long, hour: Int) = java.time.LocalDate.now().minusDays(daysAgo).atTime(hour, 10).atZone(zone).toEpochSecond()
        listOf(
            Triple(413150, 2 to 4, Triple(3L, 20, 35)), Triple(413150, 1 to 3, Triple(5L, 21, 40)), Triple(413150, 2 to 4, Triple(8L, 19, 30)),
            Triple(413150, 3 to 4, Triple(10L, 9, 25)), Triple(413150, 4 to 4, Triple(12L, 20, 30)),
            Triple(646570, 3 to 4, Triple(4L, 20, 25)), Triple(646570, 2 to 4, Triple(6L, 21, 30)), Triple(646570, 3 to 5, Triple(9L, 18, 20)),
            Triple(427520, 3 to 3, Triple(7L, 9, 120)), Triple(427520, 4 to 3, Triple(11L, 8, 150)), Triple(427520, 3 to 3, Triple(13L, 10, 100)),
            Triple(1145360, 3 to 4, Triple(14L, 9, 50)),
        ).forEach { (appid, faces, w) ->
            val start = at(w.first, w.second)
            app.repo.db.exec("INSERT INTO sessions(appid,started_at,planned_min,mood_before,mood_after,ended_at) VALUES(?,?,?,?,?,?)",
                appid, start, 30, faces.first, faces.second, start + w.third * 60L)
        }
        app.repo.bump()
    }

    /** 🌤️ What lifts you: Today on a low day, the page (its note, words, chart and comfort games), Insights' link, Ask, and the empty page. */
    @Test fun feel() {
        System.getProperty("gl.qualifiers")?.takeIf { it.isNotBlank() }?.let { org.robolectric.RuntimeEnvironment.setQualifiers(it) }
        System.getProperty("gl.fontScale")?.toFloatOrNull()?.let { org.robolectric.RuntimeEnvironment.setFontScale(it) }
        seed(); seedFeel()
        val app = ApplicationProvider.getApplicationContext<GameLibraryApp>()
        ActivityScenario.launch(MainActivity::class.java).use {
            scenario = it
            settle(); dismissPopups()
            runCatching { tap("Feeling low"); shot("25a_feel_today_low") }.onFailure { it.printStackTrace() }
            runCatching { tap("Feeling low") }
            runCatching { tap("Progress", last = true); tap("Explore all"); tap("What lifts you"); shot("25b_feel_page") }.onFailure { it.printStackTrace() }
            runCatching {
                rule.onAllNodes(hasScrollToIndexAction())[0].performScrollToNode(hasText("Comfort games for low days")); settle()
                rule.onAllNodes(androidx.compose.ui.test.isRoot())[0].performTouchInput { swipeUp(startY = bottom * 0.7f, endY = bottom * 0.3f) }
                shot("25c_feel_comfort")
                rule.onAllNodes(hasScrollToIndexAction())[0].performScrollToIndex(0); settle()
            }.onFailure { it.printStackTrace() }
            runCatching { tap("Okay"); shot("25d_feel_note_read") }.onFailure { it.printStackTrace() }
            runCatching {
                runCatching { rule.onAllNodes(hasScrollToIndexAction())[0].performScrollToNode(hasContentDescription("Play Stardew Valley", substring = true)); settle() }
                rule.onAllNodes(hasContentDescription("Play Stardew Valley", substring = true) and hasClickAction())[0].performSemanticsAction(SemanticsActions.OnClick)
                shot("25e_feel_play"); back()
            }.onFailure { it.printStackTrace() }
            runCatching {
                back(); tap("Insights")
                rule.onAllNodes(hasScrollToIndexAction()).let { n -> n[n.fetchSemanticsNodes().size - 1] }.performScrollToNode(hasText("What lifts you")); settle()
                shot("25f_feel_insights_link"); back()
            }.onFailure { it.printStackTrace() }
            runCatching {
                back(); tap("Today", last = true); tapDesc("Ask for a game")
                rule.onAllNodes(androidx.compose.ui.test.hasSetTextAction())[0].performTextReplacement("I'm sad"); settle()
                rule.onAllNodes(hasContentDescription("Ask") and hasClickAction())[0].performSemanticsAction(SemanticsActions.OnClick)
                shot("25g_feel_ask_sad"); back()
            }.onFailure { it.printStackTrace() }
            runCatching {
                app.repo.db.exec("UPDATE sessions SET mood_after=NULL"); app.repo.bump(); settle()
                tap("Progress", last = true); tap("Explore all"); tap("What lifts you"); shot("25h_feel_empty")
            }.onFailure { it.printStackTrace() }
        }
    }

    /** Moves the open session's start back to [minAgo] minutes ago (to show its later moments), and tells the screens. */
    private fun sessionStartedAgo(minAgo: Int) {
        val app = ApplicationProvider.getApplicationContext<GameLibraryApp>()
        app.repo.db.exec("UPDATE sessions SET started_at=? WHERE ended_at IS NULL", ProgressStore.now() - minAgo * 60L)
        app.repo.bump(); settle()
    }

    /**
     * ⏱️ Session mode: starting one (the kind notification question first), the full-screen session with its goal,
     * jotting, +15 min, the gentle care moments (time's up, water and a stretch, "I'm still happily playing"), the night
     * look and the end-of-session summary.
     */
    @Test fun session() {
        System.getProperty("gl.qualifiers")?.takeIf { it.isNotBlank() }?.let { org.robolectric.RuntimeEnvironment.setQualifiers(it) }
        System.getProperty("gl.fontScale")?.toFloatOrNull()?.let { org.robolectric.RuntimeEnvironment.setFontScale(it) }
        seed()
        val app = ApplicationProvider.getApplicationContext<GameLibraryApp>()
        app.repo.goals.add(1145360, "Beat the Bone Hydra", next = true)
        app.repo.goals.add(1145360, "Try the bow")
        app.repo.bump()
        val intent = android.content.Intent(app, MainActivity::class.java)
            .putExtra(com.emotionalleaves.gamelibrary.widget.EXTRA_PLAY_APPID, 1145360)
            .putExtra(com.emotionalleaves.gamelibrary.notify.EXTRA_PLAY_MINUTES, 45)
        try {
            ActivityScenario.launch<MainActivity>(intent).use {
                scenario = it
                settle(); dismissPopups()
                runCatching { shot("21a_session_pick") }
                // The first session asks, kindly, about notifications; "Skip for now" starts it all the same.
                runCatching { tap("Play for 45"); shot("21b_session_ask"); tap("Skip for now") }
                runCatching { sessionStartedAgo(12); shot("21c_session") }
                runCatching { tap("Jot something"); shot("21d_session_jot")
                    rule.onAllNodes(androidx.compose.ui.test.hasSetTextAction())[0].performTextReplacement("The door behind the waterfall needs a key"); settle()
                    tap("Save as note"); shot("21e_session_jotted") }
                runCatching { rule.onAllNodes(hasContentDescription("This session:", substring = true) and hasClickAction())[0].performSemanticsAction(SemanticsActions.OnClick)
                    shot("21f_session_ticked") }
                runCatching { tap("+15 min"); shot("21g_session_extended") }
                // Its plan (now an hour) ended a few minutes ago: time's up, gently.
                runCatching { sessionStartedAgo(64); shot("21h_session_timeup") }
                // Still going long after: one water-and-stretch moment.
                runCatching { sessionStartedAgo(150); shot("21i_session_stretch") }
                runCatching { tap("I'm still happily playing"); shot("21j_session_snoozed") }
                runCatching { com.emotionalleaves.gamelibrary.ui.screens.SessionNav.night = true; tap("Keep screen on"); shot("21k_session_night") }
                runCatching { tap("I'm done"); shot("21l_session_summary")
                    repeat(2) { rule.onAllNodes(androidx.compose.ui.test.isRoot())[0].performTouchInput { swipeUp(startY = bottom * 0.85f, endY = bottom * 0.25f) }; settle() }
                    shot("21m_session_summary_bottom") }
                com.emotionalleaves.gamelibrary.ui.screens.SessionNav.night = null
                runCatching { tap("Collect", last = true); dismissPopups(); shot("21n_session_collected") }
            }
        } finally { com.emotionalleaves.gamelibrary.ui.screens.SessionNav.night = null }
    }

    /** 💬 Ask: the empty page (from Today's 💬), a typed question with its chips and the pick, Another, a chip taken away, and "?" in search. */
    @Test fun ask() {
        System.getProperty("gl.qualifiers")?.takeIf { it.isNotBlank() }?.let { org.robolectric.RuntimeEnvironment.setQualifiers(it) }
        System.getProperty("gl.fontScale")?.toFloatOrNull()?.let { org.robolectric.RuntimeEnvironment.setFontScale(it) }
        seed()
        ActivityScenario.launch(MainActivity::class.java).use {
            scenario = it
            settle(); dismissPopups()
            shot("23_ask_today_button")
            runCatching { tapDesc("Ask for a game"); shot("23a_ask_empty") }.onFailure { it.printStackTrace() }
            runCatching {
                rule.onAllNodes(androidx.compose.ui.test.hasSetTextAction())[0].performTextReplacement("something cozy for 30 minutes on the sofa, not horror"); settle()
                rule.onAllNodes(hasContentDescription("Ask") and hasClickAction())[0].performSemanticsAction(SemanticsActions.OnClick)
                shot("23b_ask_result")
            }.onFailure { it.printStackTrace() }
            runCatching {
                rule.onAllNodes(hasScrollToIndexAction())[0].performScrollToNode(hasText("Or maybe")); settle()
                rule.onAllNodes(androidx.compose.ui.test.isRoot())[0].performTouchInput { swipeUp(startY = bottom * 0.7f, endY = bottom * 0.35f) }
                shot("23c_ask_alternates")
                rule.onAllNodes(hasScrollToIndexAction())[0].performScrollToIndex(0); settle()
            }.onFailure { it.printStackTrace() }
            runCatching { tap("Another"); shot("23d_ask_another") }.onFailure { it.printStackTrace() }
            runCatching { tapDesc("🛋 sofa. Tap to remove"); shot("23e_ask_chip_removed") }.onFailure { it.printStackTrace() }
            runCatching {
                back()
                rule.onAllNodes(hasContentDescription("Search everything") and hasClickAction())[0].performSemanticsAction(SemanticsActions.OnClick); settle()
                rule.onAllNodes(androidx.compose.ui.test.hasSetTextAction())[0].performTextReplacement("?quick roguelike run"); shot("23f_ask_from_search")
                tap("Ask: ")
                shot("23g_ask_roguelike")
            }.onFailure { it.printStackTrace() }
            runCatching { back(); back(); tap("Library", last = true); shot("23h_ask_library_header") }.onFailure { it.printStackTrace() }
        }
    }

    /** 🪪 Your gamer card: opened with a long-press on Today's level, each card style, the editor, Progress and search. */
    @Test fun gamerCard() {
        System.getProperty("gl.qualifiers")?.takeIf { it.isNotBlank() }?.let { org.robolectric.RuntimeEnvironment.setQualifiers(it) }
        System.getProperty("gl.fontScale")?.toFloatOrNull()?.let { org.robolectric.RuntimeEnvironment.setFontScale(it) }
        seed()
        val app = ApplicationProvider.getApplicationContext<GameLibraryApp>()
        app.repo.db.exec("UPDATE achievements SET detail=? WHERE appid=?", (1..12).joinToString(",", "[", "]") { i ->
            "{\"name\":\"${if (i == 1) "Escaped the Underworld" else "Trophy $i"}\",\"achieved\":${i <= 7},\"icon\":\"\",\"at\":${ProgressStore.now() - i * 3600},\"desc\":\"\",\"pct\":${if (i == 1) 0.8 else 90.0 - i},\"api\":\"T$i\"}"
        }, 1145360)
        app.repo.bump()
        ActivityScenario.launch(MainActivity::class.java).use {
            scenario = it
            settle(); dismissPopups()
            runCatching {
                rule.onAllNodes(hasContentDescription("Open Progress", substring = true))[0].performSemanticsAction(SemanticsActions.OnLongClick)
                settle()
            }
            if (rule.onAllNodes(hasText("Copy text")).fetchSemanticsNodes().isEmpty()) runCatching { tap("Progress", last = true); tap("Your gamer card") }
            shot("22a_card_holo")
            // The shared picture (1080 × 1500). Robolectric can't render a layer snapshot (it falls back to sharing text), so this
            // saves it only where that works.
            runCatching {
                if (out != null) { captureHardware("22y_card_gpu"); tap("Share", last = false)
                    val png = File(app.cacheDir, "share/gamer-card.png")
                    repeat(20) { if (!png.exists()) { Thread.sleep(150); settle() } }
                    png.takeIf { it.exists() }?.copyTo(File(out, "22z_card_share.png"), overwrite = true) }
            }
            runCatching { rule.onAllNodes(androidx.compose.ui.test.isRoot())[0].performTouchInput { swipeUp(startY = bottom * 0.85f, endY = bottom * 0.2f) }; shot("22b_card_profile_more") }
            runCatching { rule.onAllNodes(androidx.compose.ui.test.isRoot())[0].performTouchInput { swipeDown(startY = bottom * 0.2f, endY = bottom * 0.9f) }; settle() }
            runCatching { tap("Paper"); shot("22c_card_paper") }
            runCatching { tap("Midnight"); shot("22d_card_midnight") }
            runCatching { tap("Holo") }
            runCatching {
                tap("Edit card"); shot("22e_card_editor")
                rule.onAllNodes(androidx.compose.ui.test.hasSetTextAction())[0].performTextReplacement("Cozy games and big bosses"); settle()
                tapDesc("Sakura"); tap("Cards collected")
                rule.onAllNodes(androidx.compose.ui.test.isRoot())[0].performTouchInput { swipeUp(startY = bottom * 0.85f, endY = bottom * 0.25f) }; shot("22f_card_editor_more")
                rule.onAllNodes(androidx.compose.ui.test.isRoot())[0].performTouchInput { swipeUp(startY = bottom * 0.85f, endY = bottom * 0.25f) }; shot("22g_card_editor_bottom")
                tapDesc("Game 1:"); shot("22h_card_game_picker"); tap("Hades", last = true)
                tap("Done"); shot("22i_card_edited")
            }
            runCatching { back(); tap("Progress", last = true); shot("22j_card_progress_tile") }
            runCatching {
                rule.onAllNodes(hasContentDescription("Search everything") and hasClickAction()).let { n -> if (n.fetchSemanticsNodes().isEmpty()) { tap("Today", last = true) } }
                rule.onAllNodes(hasContentDescription("Search everything") and hasClickAction())[0].performSemanticsAction(SemanticsActions.OnClick); settle()
                rule.onAllNodes(androidx.compose.ui.test.hasSetTextAction())[0].performTextReplacement("gamer"); shot("22k_card_search")
            }
        }
    }

    /**
     * ✨ New for you: the showcase after an update (swiped, then "Try it"), one spotlight tip each on Today, the Library
     * and a game page ("No more tips" on the last), and Discover features from Settings (the list, then a card).
     */
    @Test fun newForYou() {
        System.getProperty("gl.qualifiers")?.takeIf { it.isNotBlank() }?.let { org.robolectric.RuntimeEnvironment.setQualifiers(it) }
        System.getProperty("gl.fontScale")?.toFloatOrNull()?.let { org.robolectric.RuntimeEnvironment.setFontScale(it) }
        seed()
        val app = ApplicationProvider.getApplicationContext<GameLibraryApp>()
        val db = app.repo.db
        db.set("seen_version", "2.60.0")
        db.set(com.emotionalleaves.gamelibrary.domain.NewFeatures.KEY_TIPS_OFF, false)
        fun swipe(left: Boolean) = runCatching {
            rule.onAllNodes(androidx.compose.ui.test.isRoot())[0].performTouchInput { if (left) swipeLeft() else swipeRight() }
            settle()
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            scenario = it
            settle()
            runCatching { shot("23a_new_showcase") }
            swipe(true); runCatching { shot("23b_new_showcase_2") }
            swipe(true); swipe(true); runCatching { shot("23c_new_showcase_4") }
            swipe(false); swipe(false); swipe(false)
            runCatching { tap("Try it"); shot("23d_new_tried") }
            runCatching { back(); dismissPopups(); settle(); shot("23e_tip_today"); tap("Got it") }
            runCatching { tap("Library", last = true); settle(); shot("23f_tip_library"); tap("Got it") }
            runCatching {
                fun stardew() = rule.onAllNodes(hasText("Stardew Valley") and hasClickAction())
                if (stardew().fetchSemanticsNodes().isEmpty()) runCatching { rule.onAllNodes(hasScrollToIndexAction())[0].performScrollToNode(hasText("Stardew Valley")); settle() }
                stardew()[0].performSemanticsAction(SemanticsActions.OnClick); settle()
                shot("23g_tip_game"); tap("No more tips"); back()
            }
            runCatching { tap("Settings", last = true); tap("Discover features"); shot("23h_discover_list") }
            runCatching { tap("Smart collections"); shot("23i_discover_card"); tap("Close") }
        }
    }

    /** The 📡 Deal radar's wishlist: every chip, a target, a cheaper key, a game too new to judge, and Instant Gaming answers remembered. */
    private fun seedDeals() {
        val app = ApplicationProvider.getApplicationContext<GameLibraryApp>()
        val db = app.repo.db; val now = ProgressStore.now()
        fun wish(id: Int, name: String, cents: Int, off: Int) = kotlinx.serialization.json.JsonObject(mapOf("appid" to JsonPrimitive(id), "name" to JsonPrimitive(name),
            "pct" to JsonPrimitive(95), "reviews" to JsonPrimitive(50000), "cents" to JsonPrimitive(cents), "discount" to JsonPrimitive(off), "price" to JsonPrimitive("$%d.%02d".format(cents / 100, cents % 100))))
        db.setJson("wishlist_items", JsonArray(listOf(wish(1868140, "DAVE THE DIVER", 1299, 35), wish(2358720, "Black Myth: Wukong", 4799, 20),
            wish(1158310, "Crusader Kings III", 2499, 50), wish(2379780, "Balatro", 1199, 20), wish(1942280, "Brotato", 499, 0), wish(1030300, "Hollow Knight: Silksong", 1999, 0))))
        db.setInts("store_wishlist", listOf(1868140, 2358720, 1158310, 2379780, 1942280, 1030300)); db.set("wishlist_at", now)
        // Balatro and Brotato already have history from seed(); the rest get theirs here.
        listOf(1868140 to listOf(200 to (1999 to 0), 150 to (1499 to 25), 140 to (1999 to 0)),
            2358720 to listOf(300 to (5999 to 0), 160 to (3599 to 40), 150 to (5999 to 0)),
            1158310 to listOf(300 to (4999 to 0), 180 to (2399 to 52), 170 to (4999 to 0))).forEach { (a, pts) ->
            pts.forEach { (d, pr) -> db.exec("INSERT INTO prices(appid, at, price, discount) VALUES(?,?,?,?)", a, now - d * 86400L, pr.first, pr.second) }
        }
        com.emotionalleaves.gamelibrary.data.InstantGamingStore(db).save(1030300, InstantGaming.Result(InstantGaming.Status.NOT_FOUND, null, now))
        com.emotionalleaves.gamelibrary.data.DealStore(db).setTarget(2379780, 1200)
        com.emotionalleaves.gamelibrary.data.DealStore(db).setTarget(2358720, 3999)
        app.repo.bump()
    }

    /**
     * 📡 Deal radar: opened from Explore, its three sorts, a game's price sheet with the 🎯 editor (a suggestion picked,
     * then saved), one tap onto the sale shortlist, the link to the Sale plan, and the Sale plan while the sale is on.
     */
    @Test fun dealRadar() {
        System.getProperty("gl.qualifiers")?.takeIf { it.isNotBlank() }?.let { org.robolectric.RuntimeEnvironment.setQualifiers(it) }
        System.getProperty("gl.fontScale")?.toFloatOrNull()?.let { org.robolectric.RuntimeEnvironment.setFontScale(it) }
        seed(); seedDeals()
        ActivityScenario.launch(MainActivity::class.java).use {
            scenario = it
            settle(); dismissPopups()
            try {
                runCatching { tap("Progress", last = true); tap("Explore all"); tap("Deal radar"); shot("30a_deals_radar") }
                runCatching {
                    rule.onAllNodes(hasScrollToIndexAction())[0].performTouchInput { swipeUp(startY = bottom * 0.85f, endY = bottom * 0.2f) }; shot("30b_deals_radar_2")
                    rule.onAllNodes(hasScrollToIndexAction())[0].performTouchInput { swipeUp(startY = bottom * 0.85f, endY = bottom * 0.2f) }; shot("30c_deals_radar_3")
                    rule.onAllNodes(hasScrollToIndexAction())[0].performScrollToIndex(0); settle()
                }
                runCatching { tap("Biggest discount"); shot("30d_deals_discount") }
                runCatching { tap("Closest to target"); shot("30e_deals_target"); tap("Best deal") }
                runCatching {
                    tap("DAVE THE DIVER"); shot("30f_deals_sheet")
                    tap("Tell me under"); shot("30g_deals_target_editor")
                    tap("25% off"); tap("Save", last = true); shot("30h_deals_target_saved")
                    tap("Close", last = true)
                }
                runCatching { tap("Shortlist"); shot("30i_deals_shortlisted") }
                runCatching { rule.onAllNodes(hasScrollToIndexAction())[0].performScrollToIndex(0); tap("Your Sale plan"); shot("30j_deals_to_sale_plan"); back() }
                // The Winter Sale is on: the Sale plan's wishlist section is the radar's "what's on sale".
                com.emotionalleaves.gamelibrary.data.SaleClock.testNow = java.time.Instant.parse("2026-12-20T18:00:00Z")
                runCatching {
                    back(); tap("Sale plan")
                    rule.onAllNodes(hasScrollToIndexAction())[0].performScrollToNode(hasText("What's on sale from your wishlist", substring = true)); shot("30k_sale_plan_live")
                    rule.onAllNodes(hasScrollToIndexAction())[0].performTouchInput { swipeUp(startY = bottom * 0.85f, endY = bottom * 0.2f) }; shot("30l_sale_plan_live_2")
                    back()
                }
                runCatching { tap("Deal radar"); shot("30m_deals_radar_live"); back() }
                runCatching {
                    tap("Games you might like"); dismissPopups()
                    rule.onAllNodes(hasScrollToIndexAction())[0].performScrollToNode(hasText("Deal radar", substring = true)); shot("30n_discover_link"); back()
                }
            } finally {
                com.emotionalleaves.gamelibrary.data.SaleClock.testNow = null
            }
        }
    }

    @Test fun tour() {
        System.getProperty("gl.qualifiers")?.takeIf { it.isNotBlank() }?.let { org.robolectric.RuntimeEnvironment.setQualifiers(it) }
        System.getProperty("gl.fontScale")?.toFloatOrNull()?.let { org.robolectric.RuntimeEnvironment.setFontScale(it) }
        seed()
        ActivityScenario.launch(MainActivity::class.java).use {
            scenario = it
            settle()
            // Clear any welcome celebration.
            repeat(4) { runCatching { val n = rule.onAllNodes((hasText("Yay", substring = true) or hasText("Nice", substring = true) or hasText("Lovely", substring = true) or hasText("Got it", substring = true)) and hasClickAction()); if (n.fetchSemanticsNodes().isNotEmpty()) n[0].performSemanticsAction(SemanticsActions.OnClick) }; settle() }
            shot("01_today")
            // Below the pick: the greeting, moods, Up next and today's few cards.
            runCatching { rule.onAllNodes(hasScrollToIndexAction())[0].performTouchInput { swipeUp(startY = bottom * 0.85f, endY = bottom * 0.3f) }; shot("01_today_2")
                rule.onAllNodes(hasScrollToIndexAction())[0].performTouchInput { swipeUp(startY = bottom * 0.85f, endY = bottom * 0.3f) }; shot("01_today_3")
                rule.onAllNodes(hasScrollToIndexAction())[0].performScrollToIndex(0) }
            // 🔎 Search everything: opened from Today's small icon; the start page, grouped results, a typo, an operator,
            // then back clears the search before leaving.
            runCatching {
                val app = ApplicationProvider.getApplicationContext<GameLibraryApp>()
                app.repo.db.updateUserGame(1145360, notes = "Stuck on the Bone Hydra boss in Asphodel. Try the spear and keep the shield cast for the heads.")
                app.repo.db.setStrs("search_recent", listOf("hollow", "notes: boss", "theme"))
                app.repo.createCollection("Rainy day", 413150); app.repo.toggleInCollection("Rainy day", 504230)
                app.repo.bump(); settle()
                rule.onAllNodes(hasContentDescription("Search everything") and hasClickAction())[0].performSemanticsAction(SemanticsActions.OnClick)
                settle(); shot("01s_search_start")
                val field = rule.onAllNodes(androidx.compose.ui.test.hasSetTextAction())[0]
                field.performTextReplacement("st"); shot("01t_search_st")
                runCatching { tap("more games"); shot("01v_search_more") }
                field.performTextReplacement("hades"); shot("01u_search_hades")
                field.performTextReplacement("stardw"); shot("01w_search_typo")
                field.performTextReplacement("notes: boss"); shot("01x_search_notes")
                field.performTextReplacement("trophy"); shot("01y_search_ach")
                field.performTextReplacement("rainy"); tap("Rainy day"); shot("01z_search_collection")
                field.performTextReplacement("sound"); shot("01za_search_settings")
                field.performTextReplacement("zzqx"); shot("01zb_search_none")
                scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }; settle(); shot("01zc_search_cleared")
                back()
            }
            // The little things waiting (draw, door, packs…) open in place under one card.
            runCatching { tap("little thing"); shot("01i_today_little")
                runCatching { rule.onAllNodes(hasScrollToIndexAction())[0].performScrollToNode(hasText("Advent calendar")); tap("Advent calendar"); settle(); tap("1"); settle(); shot("01c_advent"); back() }
                runCatching { rule.onAllNodes(hasScrollToIndexAction())[0].performScrollToIndex(0) }
                tap("little thing") }
            // Long-press a card: "Hide this card", then undo it from the toast.
            runCatching {
                rule.onAllNodes(hasText("little thing", substring = true))[0].performTouchInput { longClick() }; settle(); shot("01k_today_hide_menu")
                tap("Hide this card"); shot("01l_today_hidden"); tap("Undo"); settle()
            }
            // Everything else waits behind "More for today".
            runCatching { tap("More for today"); shot("01m_today_more") }
            // Game news: one quiet card under "More for today" for a big update to a game you're playing.
            runCatching { rule.onAllNodes(hasScrollToIndexAction())[0].performScrollToNode(hasText("big update", substring = true)); shot("01n_today_news")
                rule.onAllNodes(hasScrollToIndexAction())[0].performScrollToIndex(0) }
            // Sale season's card only shows from two weeks before a big Steam sale until it ends.
            runCatching { rule.onAllNodes(hasScrollToIndexAction())[0].performScrollToNode(hasText(" Sale", substring = true)); shot("01h_today_sale")
                rule.onAllNodes(hasScrollToIndexAction())[0].performScrollToIndex(0) }
            runCatching { rule.onAllNodes(hasScrollToIndexAction())[0].performScrollToNode(hasText("tap for a pat", substring = true)); shot("01a_pet") }
            runCatching { tap("Star Catch"); shot("01d_starcatch"); tap("Start"); settle(); settle(); shot("01e_starcatch_play"); back() }
            runCatching {
                rule.onAllNodes(hasScrollToIndexAction())[0].performScrollToNode(hasText("Their room", substring = true))
                tap("Their room"); shot("01f_room")
                tap("Decorate"); shot("01g_room_decorate")
                tap("Done"); back()
            }
            runCatching { rule.onAllNodes(hasScrollToIndexAction())[0].performScrollToNode(hasText("Weekly Bingo", substring = true)) }
            runCatching { rule.onAllNodes(hasScrollToIndexAction())[0].performTouchInput { swipeUp(startY = bottom * 0.8f, endY = bottom * 0.35f) } }
            shot("01b_today_bingo")
            runCatching { rule.onAllNodes(hasScrollToIndexAction())[0].performScrollToIndex(0) }
            // "How are you playing?": a setup narrows the pick, folds into a quiet pill, and says so kindly when nothing fits.
            runCatching {
                shot("01s_today_setup_row")
                tap("🛋️ Sofa"); shot("01t_today_sofa")
                tap("🛋️ Sofa"); shot("01u_today_setup_open")
                tap("📱 Phone"); shot("01v_today_phone")
                runCatching { tapDesc("Low-energy"); shot("01w_today_phone_low_energy"); tapDesc("Low-energy") }
                tap("📱 Phone"); tap("👥 Together"); shot("01x_today_together")
                val app = ApplicationProvider.getApplicationContext<GameLibraryApp>()
                app.repo.db.exec("UPDATE appdetails SET ok=1, categories='[]'"); runBlocking { app.repo.reload() }; settle()
                shot("01y_today_setup_empty")
                tap("Library", last = true); shot("02v_library_setup_empty")
                tap("Show everything"); tap("Today", last = true); settle()
                seedCategories(app.repo.db); runBlocking { app.repo.reload() }; settle()
                shot("01z_today_setup_cleared")
            }
            tap("Library", last = true); shot("02_library_shelf")
            runCatching { rule.onAllNodes(hasScrollToIndexAction())[0].performTouchInput { swipeUp(startY = bottom * 0.85f, endY = bottom * 0.25f) }; shot("02_library_shelf_2")
                rule.onAllNodes(hasScrollToIndexAction())[0].performTouchInput { swipeUp(startY = bottom * 0.85f, endY = bottom * 0.25f) }; shot("02_library_shelf_3")
                rule.onAllNodes(hasScrollToIndexAction())[0].performScrollToIndex(0) }
            // ✨ Smart collections: the list with the ready-made ones, two added in a tap, the rule editor (a rule's sheet, the
            // sentence with its live preview), the new collection's page, its Library shelf and its Search everything result.
            runCatching {
                tap("Make a shelf that fills itself"); shot("02w_smart_list")
                tap("Cozy corner"); tap("Sofa night"); shot("02x_smart_added")
                tap("Make your own"); shot("02y_smart_new")
                tap("add a rule"); shot("02z_smart_rule_kinds")
                tap("Store tag"); tap("Roguelike"); shot("02za_smart_rule_tag"); tap("Done")
                tap("add a rule"); tap("Hours played"); tap("Done")
                rule.onAllNodes(androidx.compose.ui.test.hasSetTextAction())[0].performTextReplacement("Roguelikes to try")
                shot("02zb_smart_editor")
                tap("Save"); shot("02zc_smart_page")
                back(); back()
                runCatching { rule.onAllNodes(hasScrollToIndexAction())[0].performScrollToNode(hasText("Cozy corner", substring = true)); settle() }
                shot("02zd_library_smart_shelf")
                runCatching {
                    rule.onAllNodes(hasContentDescription("Search everything") and hasClickAction())[0].performSemanticsAction(SemanticsActions.OnClick); settle()
                    rule.onAllNodes(androidx.compose.ui.test.hasSetTextAction())[0].performTextReplacement("cozy corner"); settle()
                    tap("Smart collection ·"); shot("02ze_search_smart")
                    scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }; settle(); back()
                }
                runCatching { rule.onAllNodes(hasScrollToIndexAction())[0].performScrollToIndex(0); settle() }
            }
            runCatching { tap("Library", last = true) }
            runCatching {
                tapDesc("Filters"); shot("02t_library_setup_menu")
                tap("Sofa + controller"); libView("Grid"); shot("02u_library_sofa")
                tapDesc("Filters"); tap("At my desk"); libView("Shelves")
            }
            runCatching { tapDesc("More places"); shot("02r_library_places"); tap("Showdown"); shot("02s_showdown"); back() }
            libView("Map"); shot("03_library_map")
            libView("Grid"); shot("04_library_grid")
            // The wall scrolled: the big title folds away, search and filters stay.
            runCatching { rule.onAllNodes(hasScrollToIndexAction())[0].performTouchInput { swipeUp(startY = bottom * 0.8f, endY = bottom * 0.3f) }; shot("04a_library_grid_scrolled") }
            // Cases: the games as boxes on shelves; take one out, then go back to the usual shelf view.
            runCatching {
                libView("Cases"); shot("04b_library_cases")
                runCatching { tap("Status"); tap("Wood"); shot("04d_cases_glass_status"); tap("Glass"); tap("Genre") }
                rule.onAllNodes(hasContentDescription(" case", substring = true) and hasClickAction())[0].performSemanticsAction(SemanticsActions.OnClick)
                settle(); shot("04c_case_open")
            }
            libView("Shelves")
            tap("Cards", last = true); shot("05_binder")
            tap("Sets"); shot("05b_sets"); tap("All")
            runCatching { tap("🤺 Duel"); settle(); shot("05c_duel_lobby"); tap("🤺 Quick duel"); settle(); shot("05c_duel"); runCatching { tap("⚡ Power") }; settle(); shot("05d_duel_reveal"); back(); back() }
            tap("Progress", last = true); shot("06_progress")
            runCatching {
                tap("Your year"); shot("06b_wrapped")
                // Tap through the story to the poster at the end.
                for (k in 2..18) {
                    if (rule.onAllNodes(hasText("Share your year", substring = true)).fetchSemanticsNodes().isNotEmpty()) break
                    runCatching { rule.onNode(hasContentDescription("Next slide")).performClick() }
                    shot("06b_wrapped_$k")
                }
                back()
            }
            runCatching { tap("Your DNA"); shot("06e_dna"); back() }
            runCatching { tap("Your sky"); shot("06f_sky"); back() }
            runCatching { tap("Explore all"); shot("06s_explore"); back() }
            runCatching {
                tap("Explore all"); tap("Game news"); shot("06w_news")
                runCatching { tap("Mark all as seen"); shot("06x_news_seen") }
                back(); back()
            }
            runCatching {
                // Sale plan: first as a new user sees it (no store sign-in, nothing shortlisted), then with a wishlist and a small list.
                tap("Explore all"); tap("Sale plan"); shot("06t_sale_plan_empty")
                val app = ApplicationProvider.getApplicationContext<GameLibraryApp>()
                val db = app.repo.db; val now = ProgressStore.now()
                fun wish(id: Int, name: String, cents: Int, off: Int) = kotlinx.serialization.json.JsonObject(mapOf("appid" to JsonPrimitive(id), "name" to JsonPrimitive(name),
                    "pct" to JsonPrimitive(95), "reviews" to JsonPrimitive(50000), "cents" to JsonPrimitive(cents), "discount" to JsonPrimitive(off), "price" to JsonPrimitive("$%d.%02d".format(cents / 100, cents % 100))))
                db.setJson("wishlist_items", JsonArray(listOf(wish(1868140, "DAVE THE DIVER", 1999, 0), wish(1158310, "Crusader Kings III", 4999, 0), wish(2358720, "Black Myth: Wukong", 4799, 20))))
                listOf(200 to (1999 to 0), 150 to (1299 to 35), 140 to (1999 to 0), 2 to (1999 to 0)).forEach { (d, pr) ->
                    db.exec("INSERT INTO prices(appid, at, price, discount) VALUES(?,?,?,?)", 1868140, now - d * 86400L, pr.first, pr.second)
                }
                val store = com.emotionalleaves.gamelibrary.data.SaleStore(db)
                store.toggle(app.repo.wishlist().first(), emptyList())
                store.toggle(app.repo.recs().first { it.hit.appid == 2379780 }.hit, listOf("Roguelike", "Card Game"))
                store.budgetCents = 4000
                app.repo.bump(); settle()
                shot("06u_sale_plan")
                runCatching { tap("Add from suggestions"); rule.onAllNodes(hasScrollToIndexAction())[0].performScrollToNode(hasText("Brotato")); shot("06v_sale_plan_suggestions") }
                back(); back()
                store.clear(); db.remove("wishlist_items"); app.repo.bump()
            }
            runCatching {
                tap("Your week"); shot("06g_week")
                repeat(4) { k -> runCatching { rule.onNode(hasContentDescription("Next slide")).performClick() }; shot("06g_week_${k + 2}") }
                tap("This week"); shot("06h_week_now")
                repeat(7) { k -> runCatching { rule.onNode(hasContentDescription("Next slide")).performClick() }; shot("06h_week_now_${k + 2}") }
                back()
            }
            runCatching {
                // A good week of play this month, so the Journey has tiers reached and a reward waiting.
                ApplicationProvider.getApplicationContext<GameLibraryApp>().repo.progress.award("quest", "seed:journey", amount = 1150, label = "Quest: Journey", at = ProgressStore.now())
                tap("Journey"); shot("06h_journey")
                tap("Claim all"); shot("06i_journey_claimed"); tap("Lovely"); shot("06j_journey_after")
                runCatching { rule.onAllNodes(androidx.compose.ui.test.hasScrollAction())[0].performScrollToNode(hasText("Season star")); shot("06k_journey_finale") }
                back()
            }
            runCatching {
                // A season star and a Showdown champion, so every wing of the Trophy room has something in it.
                val app = ApplicationProvider.getApplicationContext<GameLibraryApp>()
                app.repo.db.setStrs("journey_stamps", listOf("2026-11")); app.repo.progress.log("showdown", 1145360); app.repo.bump()
                tap("Trophy room"); shot("06p_trophy_room")
                runCatching { rule.onAllNodes(hasScrollToIndexAction())[0].performTouchInput { swipeUp(startY = bottom * 0.85f, endY = bottom * 0.2f) } }
                shot("06q_trophy_room_2")
                rule.onAllNodes(hasScrollToIndexAction())[0].performScrollToNode(hasContentDescription("The Witcher 3: Wild Hunt exhibit"))
                rule.onAllNodes(hasContentDescription("The Witcher 3: Wild Hunt exhibit") and hasClickAction())[0].performSemanticsAction(SemanticsActions.OnClick)
                shot("06r_trophy_spotlight")
                runCatching { tap("Close", last = true) }
                back()
            }
            runCatching { tap("Play plan"); shot("06l_plan"); tap("Plan my week for me"); shot("06m_plan_filled"); back()
                runCatching { tap("Today", last = true); shot("06n_today_planned")
                    rule.onAllNodes(hasScrollToIndexAction())[0].performScrollToNode(hasText("Winter Journey", substring = true))
                    runCatching { rule.onAllNodes(hasScrollToIndexAction())[0].performTouchInput { swipeUp(startY = bottom * 0.8f, endY = bottom * 0.45f) } }; shot("06o_today_plan_card")
                    rule.onAllNodes(hasScrollToIndexAction())[0].performScrollToIndex(0); tap("Progress", last = true) } }
            runCatching { tap("Journal"); shot("06c_journal"); back() }
            runCatching { tap("Achievements"); shot("06d_achievements"); back() }
            runCatching { insights() }
            tap("Settings", last = true); shot("07_settings")
            runCatching { rule.onAllNodes(androidx.compose.ui.test.hasScrollAction())[0].performScrollToNode(hasText("Sale-season heads-up")); shot("07d_settings_notifications") }
            runCatching { rule.onAllNodes(androidx.compose.ui.test.hasScrollAction())[0].performScrollToNode(hasText("Restore")); tap("Restore"); shot("07e_restore_confirm"); tap("Not now") }
            runCatching { rule.onAllNodes(hasScrollToIndexAction())[0].performScrollToNode(hasText("Choose Today", substring = true)) }
            runCatching { tap("Choose Today"); shot("07b_today_cards"); tap("Done") }
            runCatching { tap("What's new lately"); shot("07c_whatsnew"); tap("Nice") }
            tap("Library", last = true); libView("Shelves")
            tap("Stardew Valley"); shot("08_game")
            // The game hub: swipeable tabs under a hero that folds away as you scroll.
            fun hubTab(label: String) = rule.onAllNodes(hasText(label) and hasClickAction() and
                androidx.compose.ui.test.SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Tab))[0]
                .performSemanticsAction(SemanticsActions.OnClick)
            runCatching {
                // Scrolled: the art folds under a compact bar with the game's name and a small Play.
                rule.onAllNodes(androidx.compose.ui.test.isRoot())[0].performTouchInput { swipeUp(startY = bottom * 0.85f, endY = bottom * 0.15f) }
                shot("08h_game_scrolled")
            }
            runCatching { hubTab("News"); shot("08f_game_news") }
            runCatching { hubTab("Goals & notes"); shot("08i_game_notes") }
            runCatching { hubTab("Achievements"); shot("08j_game_achievements_none") }
            runCatching { hubTab("Overview"); hubTab("Overview"); settle() }
            runCatching { tap("Invite someone"); shot("08e_invite"); tap("Not now") }
            // Theme from a game: preview (art never loads here, so it falls back to the genre colour), apply, then go back to Nebula.
            tap("Theme from this game"); shot("08b_theme_preview")
            tap("Use this theme"); shot("08c_themed_game")
            back()
            tap("Settings", last = true); shot("08d_settings_game_theme")
            tap("Nebula")
            runCatching {
                tap("Library", last = true); tap("Hades")
                shot("08k_game_hades")
                rule.onAllNodes(hasText("Achievements") and hasClickAction() and
                    androidx.compose.ui.test.SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Tab))[0]
                    .performSemanticsAction(SemanticsActions.OnClick)
                shot("08l_game_achievements")
                back()
            }
            flightShots()
            tap("Cards", last = true); tap("Open packs")
            shot("09_pack_sealed")
            tap("Tap the pack")
            runCatching { rule.onAllNodes(hasText("GAME LIBRARY"))[0].performClick() }
            settle(); shot("10_pack_reveal")
            runCatching { tap("Flip all") }; shot("11_pack_flipped")
            back()
            tap("Library", last = true)
            runCatching { tapDesc("More places"); tap("Your world") }
            settle(); shot("12_world")
            back()
            runCatching { tapDesc("More places"); tap("Games you might like") }
            settle(); dismissPopups(); shot("14_discover")
            runCatching { tap("A good price"); dismissPopups(); shot("14b_price_sheet"); tap("Close", last = true) }
            runCatching {
                // The wishlist row with Instant Gaming prices under Steam's, then one game's price sheet.
                val app = ApplicationProvider.getApplicationContext<GameLibraryApp>()
                fun wish(id: Int, name: String, cents: Int, off: Int) = kotlinx.serialization.json.JsonObject(mapOf("appid" to JsonPrimitive(id), "name" to JsonPrimitive(name),
                    "pct" to JsonPrimitive(95), "reviews" to JsonPrimitive(50000), "cents" to JsonPrimitive(cents), "discount" to JsonPrimitive(off), "price" to JsonPrimitive("$%d.%02d".format(cents / 100, cents % 100))))
                app.repo.db.setJson("wishlist_items", JsonArray(listOf(wish(1868140, "DAVE THE DIVER", 1999, 0), wish(2358720, "Black Myth: Wukong", 4799, 20), wish(1158310, "Crusader Kings III", 4999, 0))))
                app.repo.bump(); settle(); shot("14c_discover_wishlist_ig")
                tap("DAVE THE DIVER"); shot("14d_price_sheet_ig")
                runCatching { tap("Okay") }; shot("14e_price_sheet_ig_after")
                tap("Close", last = true)
                app.repo.db.remove("wishlist_items"); app.repo.bump(); settle()
            }
            back()
            runCatching { tapDesc("Filters"); tap("GeForce NOW") }
            settle(); shot("15_library_gfn")
            runCatching { rule.onAllNodes(hasText("🎲"))[0].performClick() }
            settle(); shot("13_wheel")
        }
    }
}
