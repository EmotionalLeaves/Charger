package com.emotionalleaves.gamelibrary

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.ExperimentalGlanceRemoteViewsApi
import androidx.glance.appwidget.GlanceRemoteViews
import androidx.test.core.app.ApplicationProvider
import com.emotionalleaves.gamelibrary.data.Db
import com.emotionalleaves.gamelibrary.data.ProgressStore
import com.emotionalleaves.gamelibrary.data.Repo
import com.emotionalleaves.gamelibrary.domain.Goal
import com.emotionalleaves.gamelibrary.domain.Goals
import com.emotionalleaves.gamelibrary.domain.PlaySession
import com.emotionalleaves.gamelibrary.notify.PlaySessions
import com.emotionalleaves.gamelibrary.widget.NextStepContent
import com.emotionalleaves.gamelibrary.widget.NextStepPick
import com.emotionalleaves.gamelibrary.widget.NextStepWidget
import com.emotionalleaves.gamelibrary.widget.PickContent
import com.emotionalleaves.gamelibrary.widget.PickWidget
import com.emotionalleaves.gamelibrary.widget.SessionContent
import com.emotionalleaves.gamelibrary.widget.SessionWidget
import com.emotionalleaves.gamelibrary.widget.WidgetLook
import com.emotionalleaves.gamelibrary.widget.WidgetPicks
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

/**
 * Widgets 2.0 against a real database: today's pick and its ↻ (agreeing with the app's Today), Next step's tick (XP
 * once, through the app's own path) and Undo, the session card; then every widget actually drawn at its sizes and
 * looks (Glance → RemoteViews → views → pixels), checking the words that matter are there. With -Pgl.screens=<dir>
 * the drawings are saved as PNGs.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w411dp-h891dp-xhdpi")
class WidgetsTest {
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    private fun repo(): Repo = runBlocking {
        val r = Repo(Db(ctx, null))
        r.storeOwned(com.emotionalleaves.gamelibrary.data.SteamParse.parse(fixture("owned_games.json")))
        r.reload()
        r
    }

    // ------------------------------------------------------------------ data

    @Test fun pickLoadsAndRerollAgreesWithTheApp() = runBlocking {
        val r = repo()
        val today = LocalDate.now()
        val c = PickWidget.load(r, today)
        val first = c.pick
        assertNotNull(first); assertNull(c.setup)
        assertTrue(c.reason.isNotBlank())
        assertEquals(r.db.int("session_minutes", 15), c.minutes)
        val before = r.db.int("reroll", 0)
        val next = PickWidget.reroll(r, today)!!
        assertNotEquals(first!!.appid, next.appid)
        // The widget now shows it, and so will Today (same turn of the app's own "Something else").
        assertEquals(next.appid, PickWidget.load(r, today).pick?.appid)
        assertEquals(before + 1, r.db.int("reroll", 0))
        assertEquals(next.appid, WidgetPicks.fromWidget(r.db.str(WidgetPicks.REROLL), today, r.db.int("reroll", 0), null))
        // Again: never back to what was just on screen.
        val third = PickWidget.reroll(r, today)!!
        assertNotEquals(next.appid, third.appid)
    }

    @Test fun aPlannedPickPlaysForItsPlannedLength() = runBlocking {
        val r = repo()
        val today = LocalDate.now()
        val appid = r.games.value.first { com.emotionalleaves.gamelibrary.domain.Logic.eligible(it) }.appid
        r.plans.add(com.emotionalleaves.gamelibrary.domain.Plan.Item(today, appid, 45))
        val c = PickWidget.load(r, today)
        assertEquals(appid, c.pick?.appid)
        assertEquals(45, c.planned); assertEquals(45, c.minutes)
        assertTrue(c.reason.startsWith("📅"))
    }

    @Test fun freshInstallShowsTheSetUpLine() = runBlocking {
        val r = Repo(Db(ctx, null))
        assertNotNull(PickWidget.load(r).setup)
        assertNotNull(NextStepWidget.load(r).setup)
        assertNotNull(SessionWidget.load(r).ready?.setup)
    }

    @Test fun nextStepTicksOnceThroughTheAppsPathAndUndoes() = runBlocking {
        val r = repo()
        val today = LocalDate.now()
        val pick = PickWidget.load(r, today).pick!!.appid
        // No goals yet: ＋ invites one for today's pick.
        NextStepWidget.load(r).let { assertNull(it.goal); assertEquals(pick, it.appid) }
        val a = r.goals.add(pick, "Beat the Hydra", next = true)!!
        val b = r.goals.add(pick, "Try the bow")!!
        assertEquals(a.id, NextStepWidget.load(r).goal?.id)
        val xp0 = r.progress.totalXp()
        assertNotNull(NextStepWidget.tick(r, a.id))
        assertEquals(xp0 + Goals.GOAL_XP, r.progress.totalXp())
        val after = NextStepWidget.load(r)
        assertEquals("the star moved on", b.id, after.goal?.id)
        assertEquals("Beat the Hydra", after.ticked?.text)
        assertEquals(Goals.GOAL_XP, after.ticked?.xp)
        // A second tap on a stale widget: nothing, and no second XP.
        assertNull(NextStepWidget.tick(r, a.id))
        assertEquals(xp0 + Goals.GOAL_XP, r.progress.totalXp())
        // Undo: open again, starred again; the XP stays and can't be earned twice.
        assertTrue(NextStepWidget.undo(r))
        assertNull(r.goals.get(a.id)?.doneAt)
        assertEquals(a.id, NextStepWidget.load(r).goal?.id)
        assertNull(NextStepWidget.load(r).ticked)
        NextStepWidget.tick(r, a.id)
        assertEquals(xp0 + Goals.GOAL_XP, r.progress.totalXp())
        // Long after, the line is gone.
        assertNull(NextStepWidget.load(r, ProgressStore.now() + NextStepPick.UNDO_S + 5).ticked)
    }

    @Test fun nextStepShowsAStepWithItsGoal() = runBlocking {
        val r = repo()
        val pick = PickWidget.load(r).pick!!.appid
        val g = r.goals.add(pick, "Reach the lighthouse")!!
        r.goals.add(pick, "Find the key", parentId = g.id)
        val c = NextStepWidget.load(r)
        assertEquals("Find the key", c.goal?.text)
        assertEquals("Reach the lighthouse", c.partOf)
        assertEquals("Step 1 of 1", c.stepOf)
    }

    @Test fun sessionCardFollowsTheOpenSession() = runBlocking {
        val r = repo()
        val idle = SessionWidget.load(r)
        assertNull(idle.live); assertNotNull(idle.ready?.pick)
        val g = r.games.value.first()
        val now = ProgressStore.now()
        r.goals.add(g.appid, "Beat the Hydra", next = true)
        val sid = r.db.insert("INSERT INTO sessions(appid,started_at,planned_min) VALUES(?,?,?)", g.appid, now - 300, 30)
        val c = SessionWidget.load(r)
        assertEquals(sid, c.live?.id)
        assertEquals(g.name, c.game)
        assertEquals("Beat the Hydra", c.goal)
        // While a session runs, Next step shows that game's step.
        assertEquals(g.appid, NextStepWidget.load(r).appid)
        r.db.exec("UPDATE sessions SET ended_at=? WHERE id=?", now, sid)
        assertNull(SessionWidget.load(r).live)
    }

    // ------------------------------------------------------------------ drawn

    private fun art(): Bitmap {
        val b = Bitmap.createBitmap(600, 450, Bitmap.Config.RGB_565)
        val c = Canvas(b)
        c.drawRect(0f, 0f, 600f, 450f, Paint().apply { shader = LinearGradient(0f, 0f, 600f, 450f, 0xFFFDE68A.toInt(), 0xFF7C3AED.toInt(), Shader.TileMode.CLAMP) })
        c.drawCircle(420f, 160f, 70f, Paint().apply { color = 0xFFFFFFFF.toInt() })
        return b
    }

    @OptIn(ExperimentalGlanceRemoteViewsApi::class)
    private fun draw(name: String, size: DpSize, content: @Composable () -> Unit): Pair<Bitmap, List<String>> {
        val rv = runBlocking { GlanceRemoteViews().compose(ctx, size) { content() }.remoteViews }
        val d = ctx.resources.displayMetrics.density
        val w = (size.width.value * d).toInt(); val h = (size.height.value * d).toInt()
        val parent = FrameLayout(ctx)
        val v = rv.apply(ctx, parent)
        parent.addView(v, FrameLayout.LayoutParams(w, h))
        parent.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        parent.layout(0, 0, w, h)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        // The launcher's own backdrop, so the corners and the light look show.
        bmp.eraseColor(0xFF6B7280.toInt())
        parent.draw(Canvas(bmp))
        System.getProperty("gl.screens")?.let { dir -> File(dir).mkdirs(); File(dir, "widget_$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        val texts = mutableListOf<String>()
        fun walk(x: View) {
            if (x.visibility != View.VISIBLE) return
            if (x is TextView && x.text.isNotEmpty()) texts += x.text.toString()
            if (x is ViewGroup) for (i in 0 until x.childCount) walk(x.getChildAt(i))
        }
        walk(parent)
        return bmp to texts
    }

    /** Average brightness (0..255) of the top half. */
    private fun topLight(b: Bitmap): Int {
        var sum = 0L; var n = 0
        for (y in 0 until b.height / 2 step 4) for (x in 0 until b.width step 4) {
            val p = b.getPixel(x, y); sum += (android.graphics.Color.red(p) + android.graphics.Color.green(p) + android.graphics.Color.blue(p)) / 3; n++
        }
        return (sum / n).toInt()
    }

    private val sizes = mapOf("small" to PickWidget.SMALL, "medium" to PickWidget.MEDIUM, "large" to DpSize(250.dp, 230.dp))
    private val looks = mapOf("dark" to WidgetLook(WidgetLook.Mode.DARK), "light" to WidgetLook(WidgetLook.Mode.LIGHT))

    @Test fun pickDrawsAtEverySize() = runBlocking {
        val r = repo()
        val c = PickWidget.load(r).copy(goal = "Beat the Hydra", packs = 2)
        val name = c.pick!!.name
        for ((s, size) in sizes) {
            val (bmp, texts) = draw("pick_$s", size) { PickContent(ctx, c, art(), looks.getValue("dark")) }
            assertTrue("$s: ▶ Play in $texts", texts.any { it.startsWith("▶") })
            assertTrue("$s: ↻ in $texts", texts.any { it == "↻" })
            if (s != "small") {
                assertTrue("$s: the name in $texts", texts.any { it == name })
                assertTrue("$s: why in $texts", texts.any { it == c.reason })
            } else assertTrue("small is art and Play", texts.none { it == name })
            if (s == "large") assertTrue("large: the next goal in $texts", texts.any { it == "🎯 Next: Beat the Hydra" })
            // The art is really drawn: the top half is far brighter than the dark stage without it.
            val (plain, _) = draw("pick_${s}_noart", size) { PickContent(ctx, c, null, looks.getValue("dark")) }
            assertTrue("$s: art shows", topLight(bmp) > topLight(plain) + 40)
        }
        // No art (no network, or none for the game): the stage's glow, never a crash.
        val (_, texts) = draw("pick_noart", PickWidget.MEDIUM) { PickContent(ctx, c, null, looks.getValue("dark")) }
        assertTrue(texts.any { it == name })
    }

    @Test fun setUpCardFollowsTheLook() {
        for ((l, look) in looks) {
            val (bmp, texts) = draw("setup_$l", PickWidget.MEDIUM) { PickContent(ctx, PickWidget.Card(setup = "Open Game Library to set up"), null, look) }
            assertTrue(texts.contains("Open Game Library to set up"))
            val px = bmp.getPixel(bmp.width / 2, bmp.height - 6)
            val lum = android.graphics.Color.red(px) + android.graphics.Color.green(px) + android.graphics.Color.blue(px)
            if (l == "light") assertTrue("light card: $lum", lum > 600) else assertTrue("dark card: $lum", lum < 200)
        }
    }

    @Test fun nextStepDrawsInEveryLook() {
        val goal = Goal(5, 1145360, 4, "Find the key in the old mill", 0, null, true, 1)
        val c = NextStepWidget.Card(appid = 1145360, game = "Hades", goal = goal, partOf = "Reach the lighthouse", stepOf = "Step 2 of 3",
            ticked = NextStepPick.Ticked(ProgressStore.now(), 1145360, 10, listOf(3L), null, null, "Beat the Hydra"))
        for ((l, look) in looks) for ((s, size) in mapOf("small" to NextStepWidget.SMALL, "medium" to DpSize(250.dp, 110.dp))) {
            val (_, texts) = draw("next_${s}_$l", size) { NextStepContent(ctx, c, look) }
            assertTrue("$s $l: the goal in $texts", texts.contains("Find the key in the old mill"))
            assertTrue("$s $l: ＋ in $texts", texts.contains("＋"))
            assertTrue("$s $l: Undo in $texts", texts.contains("Undo"))
            if (s == "medium") {
                assertTrue("$s $l: the step line in $texts", texts.contains("Hades · Step 2 of 3 · Reach the lighthouse"))
                assertTrue("$s $l: the tick in $texts", texts.contains("✓ Beat the Hydra · +10 XP"))
            }
        }
        val (_, empty) = draw("next_empty", DpSize(250.dp, 110.dp)) { NextStepContent(ctx, NextStepWidget.Card(appid = 1, game = "Hades"), looks.getValue("light")) }
        assertTrue(empty.contains("No next step yet"))
        assertTrue(empty.contains("Tap ＋ to add one for Hades"))
        // The last step just ticked: "All done here", and Undo at every size (2×2 too).
        val done = NextStepWidget.Card(appid = 1145360, game = "Hades", ticked = NextStepPick.Ticked(ProgressStore.now(), 1145360, 10, listOf(3L), null, null, "Beat the Hydra"))
        for ((s, size) in mapOf("small" to NextStepWidget.SMALL, "medium" to DpSize(250.dp, 110.dp))) {
            val (_, texts) = draw("next_done_$s", size) { NextStepContent(ctx, done, looks.getValue("dark")) }
            assertTrue("$s: $texts", texts.contains("All done here ✨"))
            assertTrue("$s: Undo in $texts", texts.contains("Undo"))
        }
    }

    @Test fun gamesWithoutLibraryArtAreRememberedForTheDay() {
        val m = com.emotionalleaves.gamelibrary.widget.NoHeroMemory()
        var stored = 20000L to listOf(620)
        var saves = 0
        val load = { stored }
        val save = { d: Long, ids: List<Int> -> stored = d to ids; saves += 1 }
        assertTrue("read back after a restart (same day)", m.has(620, 20000, load))
        assertFalse(m.has(1145360, 20000, load))
        m.add(1145360, 20000, load, save)
        assertTrue(m.has(1145360, 20000, load))
        assertEquals(20000L to listOf(620, 1145360), stored)
        m.add(1145360, 20000, load, save)
        assertEquals("already known: no write", 1, saves)
        // A new day: art can turn up, so everything is tried again.
        assertFalse(m.has(620, 20001, load)); assertFalse(m.has(1145360, 20001, load))
        m.add(413150, 20001, load, save)
        assertEquals(20001L to listOf(413150), stored)
    }

    @Test fun sessionDrawsRunningAndReady() = runBlocking {
        val now = ProgressStore.now()
        val live = PlaySessions.Live(9, 1145360, PlaySession.Clock(now - 600, 30))
        val c = SessionWidget.Card(live, "Hades", "Beat the Hydra")
        for ((s, size) in sizes) {
            val (_, texts) = draw("session_$s", size) { SessionContent(ctx, c, art(), looks.getValue("dark")) }
            assertTrue("$s: +15 in $texts", texts.contains("+15"))
            assertTrue("$s: Done in $texts", texts.contains(if (s == "small") "✓" else "✓ Done"))
            // The chronometer is there, counting the 10 minutes played.
            assertTrue("$s: the clock in $texts", texts.any { Regex("^1\\d:\\d\\d$").matches(it) })
            if (s != "small") assertTrue("$s: the plan in $texts", texts.any { it.startsWith("until ") })
            if (s == "large") assertTrue("$s: the plan in $texts", texts.contains("30 min planned"))
            if (s == "large") assertTrue("$s: the goal in $texts", texts.contains("🎯 This session: Beat the Hydra"))
        }
        val ready = SessionWidget.load(repo())
        for ((s, size) in sizes) {
            val (_, texts) = draw("session_ready_$s", size) { SessionContent(ctx, ready, art(), looks.getValue("dark")) }
            assertTrue("$s: $texts", texts.any { it.startsWith("⏱️ Ready") })
            assertTrue("$s: $texts", texts.any { it.startsWith("▶") })
        }
    }

    /** The widget picker's previews (Android 12+ previewLayout) inflate as RemoteViews, as a launcher inflates them. */
    @Test fun pickerPreviewsInflate() {
        val d = ctx.resources.displayMetrics.density
        for ((name, id) in listOf("pick" to R.layout.widget_preview_pick, "session" to R.layout.widget_preview_session, "next" to R.layout.widget_preview_next)) {
            val parent = FrameLayout(ctx)
            val v = android.widget.RemoteViews(ctx.packageName, id).apply(ctx, parent)
            val w = (250 * d).toInt(); val h = (110 * d).toInt()
            parent.addView(v, FrameLayout.LayoutParams(w, h))
            parent.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            parent.layout(0, 0, w, h)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            parent.draw(Canvas(bmp))
            assertTrue(name, android.graphics.Color.alpha(bmp.getPixel(w / 2, h / 2)) > 0)
            System.getProperty("gl.screens")?.let { dir -> File(dir).mkdirs(); File(dir, "widget_preview_$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        }
        // Each widget's provider info points at its preview.
        for (x in listOf(R.xml.pick_widget_info, R.xml.session_widget_info, R.xml.next_step_widget_info)) {
            val text = ctx.resources.getXml(x).let { p -> buildString { while (p.next() != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) if (p.eventType == org.xmlpull.v1.XmlPullParser.START_TAG)
                for (a in 0 until p.attributeCount) append(p.getAttributeName(a)).append(' ') } }
            assertTrue(text, "previewLayout" in text && "previewImage" in text)
        }
    }
}
