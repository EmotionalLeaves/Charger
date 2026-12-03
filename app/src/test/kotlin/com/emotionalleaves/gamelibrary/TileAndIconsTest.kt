package com.emotionalleaves.gamelibrary

import android.app.Application
import android.app.StatusBarManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Looper
import android.service.quicksettings.Tile
import androidx.test.core.app.ApplicationProvider
import com.emotionalleaves.gamelibrary.data.Db
import com.emotionalleaves.gamelibrary.data.Repo
import com.emotionalleaves.gamelibrary.data.SteamParse
import com.emotionalleaves.gamelibrary.notify.EXTRA_PLAY_MINUTES
import com.emotionalleaves.gamelibrary.tile.PlayTileService
import com.emotionalleaves.gamelibrary.tile.TilePick
import com.emotionalleaves.gamelibrary.ui.AppIcons
import com.emotionalleaves.gamelibrary.widget.EXTRA_PLAY_APPID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Pure helpers: no Android needed. */
class TilePickTest {
    @Test fun subtitleShowsNameAndMinutes() {
        assertEquals("Hollow Knight · 15 min", TilePick.subtitle(TilePick(367520, "Hollow Knight", 15)))
    }

    @Test fun longNamesAreShortenedSoMinutesStillShow() {
        val s = TilePick.subtitle(TilePick(1, "The Elder Scrolls V: Skyrim Special Edition", 30))
        assertTrue(s, s.endsWith("… · 30 min"))
        assertTrue(s, s.substringBefore(" · ").length <= 22)
        assertEquals("Exactly twenty-two ch. · 5 min", TilePick.subtitle(TilePick(1, "Exactly twenty-two ch.", 5)))
    }

    @Test fun noPickAndBlankNamesStillReadWell() {
        assertEquals("Open Game Library", TilePick.subtitle(null))
        assertEquals("Today's pick · 60 min", TilePick.subtitle(TilePick(1, "  ", 60)))
    }

    @Test fun addResultsHaveFriendlyWords() {
        assertTrue(TilePick.addResultMessage(StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED).startsWith("Added"))
        assertTrue(TilePick.addResultMessage(StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED).contains("already"))
        assertTrue(TilePick.addResultMessage(StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED).contains("any time"))
        assertTrue("errors explain the manual way", TilePick.addResultMessage(1004).contains(TilePick.HOW_TO))
    }

    @Test fun iconStatesResolveToOneChoice() {
        val D = PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
        assertEquals("fresh install: the manifest default (Classic)", 0, AppIcons.activeIndex(AppIcons.ALL.map { D }))
        assertEquals(0, AppIcons.activeIndex(emptyList()))
        AppIcons.ALL.indices.forEach { i ->
            val states = AppIcons.statesFor(i)
            assertEquals(1, states.count { it == PackageManager.COMPONENT_ENABLED_STATE_ENABLED })
            assertEquals(i, AppIcons.activeIndex(states))
        }
        // A switch cut short after the new one went on: the one you picked wins.
        assertEquals(2, AppIcons.activeIndex(listOf(D, D, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, D, D)))
        assertEquals(1, AppIcons.ALL.count { it.enabledByDefault })
    }

    @Test fun seasonalIconsOnlyInSeasonUnlessInUse() {
        val winter = AppIcons.ALL.first { it.id == "winter" }
        val classic = AppIcons.ALL.first()
        assertTrue(winter in AppIcons.offered(12, classic))
        assertFalse(winter in AppIcons.offered(7, classic))
        assertTrue("kept while you use it", winter in AppIcons.offered(7, winter))
        assertEquals(AppIcons.ALL.size - 1, AppIcons.offered(7, classic).size)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AppIconSwitchTest {
    private val ctx: Application get() = ApplicationProvider.getApplicationContext()

    private fun enabledAliases(): List<String> {
        val pm = ctx.packageManager
        return AppIcons.ALL.filter {
            when (pm.getComponentEnabledSetting(AppIcons.component(ctx, it))) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> it.enabledByDefault
                else -> false
            }
        }.map { it.id }
    }

    @Test fun manifestDeclaresEveryAliasWithClassicOn() {
        val pm = ctx.packageManager
        AppIcons.ALL.forEach { c ->
            val info = pm.getActivityInfo(AppIcons.component(ctx, c), PackageManager.MATCH_DISABLED_COMPONENTS)
            assertEquals("${c.id} opens MainActivity", MainActivity::class.java.name, info.targetActivity)
        }
        assertEquals(listOf("classic"), enabledAliases())
        assertEquals("classic", AppIcons.current(ctx).id)
    }

    @Test fun switchingEnablesExactlyOneAlias() {
        AppIcons.ALL.reversed().forEach { c ->
            assertTrue(AppIcons.apply(ctx, c))
            assertEquals(listOf(c.id), enabledAliases())
            assertEquals(c, AppIcons.current(ctx))
        }
        // MainActivity itself (what widgets, shortcuts and notifications open) is never touched.
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
            ctx.packageManager.getComponentEnabledSetting(android.content.ComponentName(ctx, MainActivity::class.java)))
    }

    @Test fun iconPreviewsRender() {
        AppIcons.ALL.forEach { c -> assertNotNull(c.id, AppIcons.preview(ctx, c.icon, 96)) }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PlayTileServiceTest {
    private fun idleUntil(timeoutMs: Long = 5000, done: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (!done() && System.currentTimeMillis() < end) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(10) }
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test fun tileLoadsWithoutAnAccountAndJustOpensTheApp() {
        val ctl = Robolectric.buildService(PlayTileService::class.java).create()
        val svc = ctl.get()
        svc.onStartListening()
        val tile = svc.qsTile
        assertEquals("Play a game", tile.label)
        idleUntil { tile.subtitle != null }
        assertEquals("Open Game Library", tile.subtitle)
        assertEquals(Tile.STATE_INACTIVE, tile.state)
        svc.onClick()
        val started = shadowOf(ApplicationProvider.getApplicationContext<Application>()).nextStartedActivity
        assertEquals(MainActivity::class.java.name, started.component?.className)
        assertFalse("no pick: just open the app", started.hasExtra(EXTRA_PLAY_APPID))
        svc.onStopListening()
        // (No ctl.destroy(): Robolectric 4.14's ShadowTileService can't run Service.onDestroy.)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class TilePickLoadTest {
    private fun repo() = Repo(Db(ApplicationProvider.getApplicationContext(), null))

    @Test fun noAccountMeansNoPick() {
        val r = repo()
        r.storeOwned(SteamParse.parse(fixture("owned_games.json")))
        assertNull(TilePick.load(r))
    }

    @Test fun pickMatchesTheWidgetAndUsesYourSessionLength() {
        val r = repo()
        r.db.set("steam_key", "k"); r.db.set("steamid", "1")
        r.storeOwned(SteamParse.parse(fixture("owned_games.json")))
        runBlocking { r.reload() }
        r.db.set("session_minutes", 30)
        val pick = TilePick.load(r)
        assertNotNull(pick)
        val expected = com.emotionalleaves.gamelibrary.widget.PickWidget.todaysPick(r, r.games.value)!!
        assertEquals(expected.appid, pick!!.appid)
        assertEquals(expected.name, pick.name)
        assertEquals(30, pick.minutes)
        val i = TilePick.intent(ApplicationProvider.getApplicationContext(), pick)
        assertEquals(pick.appid, i.getIntExtra(EXTRA_PLAY_APPID, 0))
        assertEquals(30, i.getIntExtra(EXTRA_PLAY_MINUTES, 0))
        assertTrue(i.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }
}
