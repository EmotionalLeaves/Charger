package com.emotionalleaves.gamelibrary

import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.emotionalleaves.gamelibrary.demo.DemoSeed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The debug-only demo library the jank workflow measures with (src/demo): it fills a whole library without a network. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DemoSeedTest {
    private val app get() = ApplicationProvider.getApplicationContext<GameLibraryApp>()

    @Test fun seedsARealisticLibraryOnce() {
        DemoSeed.seed(app)
        val db = app.repo.db
        assertEquals(800L, db.long("SELECT COUNT(*) FROM games"))
        assertTrue(db.long("SELECT COUNT(*) FROM games WHERE playtime_forever > 0") > 300)
        assertTrue(db.long("SELECT COUNT(*) FROM snapshots") > 1000)
        assertTrue(db.long("SELECT COUNT(*) FROM achievements") > 20)
        assertEquals(320L, db.long("SELECT COUNT(*) FROM sessions"))
        assertTrue(app.repo.hasAccount)
        assertEquals(800, app.repo.games.value.size)
        // A reset seeds the same library again rather than adding to it.
        DemoSeed.seed(app, reset = true)
        assertEquals(800L, db.long("SELECT COUNT(*) FROM games"))
        assertEquals(320L, db.long("SELECT COUNT(*) FROM sessions"))
    }

    @Test fun onlyAnExplicitExtraSeeds() {
        val act = Robolectric.buildActivity(android.app.Activity::class.java).get()
        DemoSeed.handle(act, Intent())
        DemoSeed.handle(act, null)
        assertFalse(app.repo.db.bool("demo_seeded"))
        assertEquals(0L, app.repo.db.long("SELECT COUNT(*) FROM games"))
    }
}
