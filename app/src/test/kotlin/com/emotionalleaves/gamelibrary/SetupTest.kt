package com.emotionalleaves.gamelibrary

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.emotionalleaves.gamelibrary.data.Db
import com.emotionalleaves.gamelibrary.data.Repo
import com.emotionalleaves.gamelibrary.data.SteamParse
import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.Setup
import com.emotionalleaves.gamelibrary.domain.Setup.Fit
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** "How are you playing?": which games suit the sofa, a phone or playing with someone, from Steam's own categories. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SetupTest {
    /** Real store answers (appdetails?filters=categories), cut into a fixture. */
    private val real by lazy { Json.parseToJsonElement(fixture("real_appdetails_categories.json")) }
    private fun cats(appid: Int): List<String>? = SteamParse.appDetails(appid, real).takeIf { it.ok }?.categories

    @Test fun realCategoriesMatchTheRightSetups() {
        // Hades: full controller support, made for phones too, single-player only.
        assertEquals(Fit.Full, Setup.matches(cats(1145360), Setup.SOFA))
        assertEquals(Fit.Full, Setup.matches(cats(1145360), Setup.PHONE))
        assertEquals(Fit.No, Setup.matches(cats(1145360), Setup.TOGETHER))
        // Stardew Valley: couch co-op, online co-op and Remote Play Together.
        assertEquals(Fit.Full, Setup.matches(cats(413150), Setup.TOGETHER))
        assertEquals(Fit.Full, Setup.matches(cats(413150), Setup.SOFA))
        // Monster Hunter: World (892970): a controller, but Steam doesn't mark it for phones: only with a paired controller.
        assertEquals(Fit.Partial, Setup.matches(cats(892970), Setup.PHONE))
        assertEquals(Fit.Full, Setup.matches(cats(892970), Setup.TOGETHER))
        // RimWorld: "Partial Controller Support" (Steam's capitals differ from "Full controller support").
        assertEquals(Fit.Partial, Setup.matches(cats(294100), Setup.SOFA))
        assertEquals(Fit.No, Setup.matches(cats(294100), Setup.PHONE))
        // Bloons TD 6: phones by touch, no controller.
        assertEquals(Fit.Full, Setup.matches(cats(960090), Setup.PHONE))
        assertEquals(Fit.No, Setup.matches(cats(960090), Setup.SOFA))
        // Slay the Spire: "Touch Only Option".
        assertEquals(Fit.Full, Setup.matches(cats(646570), Setup.PHONE))
        // Civilization VI: split-screen versus and Remote Play Together count; online play alone would be softer.
        assertEquals(Fit.Full, Setup.matches(cats(289070), Setup.TOGETHER))
        assertEquals(Fit.No, Setup.matches(cats(289070), Setup.SOFA))
        // Cities: Skylines: none of these.
        for (m in listOf(Setup.SOFA, Setup.PHONE, Setup.TOGETHER)) assertEquals(m, Fit.No, Setup.matches(cats(255710), m))
        // The store had nothing (or hasn't answered yet): unknown, never "no".
        assertEquals(null, cats(999999999))
        for (m in listOf(Setup.SOFA, Setup.PHONE, Setup.TOGETHER)) assertEquals(Fit.Unknown, Setup.matches(null, m))
        // At the desk everything fits, known or not.
        assertEquals(Fit.Full, Setup.matches(cats(255710), Setup.DESK)); assertEquals(Fit.Full, Setup.matches(null, Setup.DESK))
    }

    @Test fun onlineOnlyPlayIsASofterMatchForTogether() {
        assertEquals(Fit.Partial, Setup.matches(listOf("Single-player", "Multi-player", "PvP", "Online PvP"), Setup.TOGETHER))
        assertEquals(Fit.Full, Setup.matches(listOf("Remote Play Together"), Setup.TOGETHER))
        assertEquals(Fit.Full, Setup.matches(listOf("LAN Co-op"), Setup.TOGETHER))
        assertEquals(Fit.No, Setup.matches(emptyList(), Setup.TOGETHER))
        // An old or unknown saved setting is the desk.
        assertEquals(Setup.DESK, Setup.mode("bath").key); assertEquals(Setup.DESK, Setup.mode(null).key)
        assertEquals(Fit.Full, Setup.matches(emptyList(), "bath"))
    }

    @Test fun librarySearchFindsIt() {
        val F = com.emotionalleaves.gamelibrary.ui.screens.FEATURES
        for (q in listOf("controller", "couch", "co-op", "coop", "phone", "sofa", "link", "split"))
            assertTrue(q, "How are you playing?" in F.filter { it.matches(q) }.map { it.name })
    }

    private fun g(id: Int, cats: List<String>?, playtime: Int = 0, status: String? = null) =
        GameView(id, "Game $id", playtime, 0, "Games", "RPGs", status = status, setup = Setup.flags(cats))

    @Test fun filterRanksKnownMatchesFirstAndNeverHidesUnknownGames() {
        val pad = listOf("Full controller support")
        val games = listOf(g(1, null), g(2, listOf("Partial Controller Support")), g(3, pad), g(4, emptyList()), g(5, pad))
        assertEquals(listOf(3, 5, 2, 1), Setup.filter(games, Setup.SOFA).map { it.appid })
        assertEquals(games, Setup.filter(games, Setup.DESK))
        // Today's pick: a few full matches are enough on their own…
        val many = games + g(6, pad)
        assertEquals(listOf(3, 5, 6), Setup.pickPool(many, Setup.SOFA).map { it.appid })
        // …fewer, and partial support counts too; unknown games wait until nothing known fits.
        assertEquals(listOf(3, 5, 2), Setup.pickPool(games, Setup.SOFA).map { it.appid })
        assertEquals(listOf(1), Setup.pickPool(listOf(g(1, null), g(4, emptyList())), Setup.SOFA).map { it.appid })
        // Finished games don't count as something to play: their setup-mates still do.
        val done = listOf(g(3, pad, status = "Finished"), g(1, null))
        assertEquals(listOf(1), Setup.pickPool(done, Setup.SOFA).map { it.appid })
        // Nothing fits at all: empty (Today says so kindly, with one way out).
        assertTrue(Setup.pickPool(listOf(g(4, emptyList())), Setup.TOGETHER).isEmpty())
    }

    @Test fun libraryGetsSetupFlagsFromStoredCategoriesAndKeepsThemCached() {
        val db = Db(ApplicationProvider.getApplicationContext(), null)
        val repo = Repo(db)
        repo.storeOwned(SteamParse.parse(fixture("owned_games.json")))
        val before = repo.loadGames()
        // No store details yet: every game is unknown.
        assertTrue(before.all { it.setup == Setup.UNKNOWN })
        val a = before[0].appid; val b = before[1].appid
        repo.saveDetails(SteamParse.appDetails(1145360, real).copy(appid = a))
        repo.saveDetails(SteamParse.appDetails(255710, real).copy(appid = b))
        val after = repo.loadGames()
        assertEquals(Fit.Full, Setup.fit(after.first { it.appid == a }.setup, Setup.SOFA))
        assertEquals(Fit.No, Setup.fit(after.first { it.appid == b }.setup, Setup.SOFA))
        // The same answer a fresh load (no cache) gives, and a failed store answer is unknown again.
        assertEquals(Repo(db).loadGames(), after)
        repo.saveDetails(SteamParse.appDetails(999999999, real).copy(appid = a))
        assertEquals(Fit.Unknown, Setup.fit(repo.loadGames().first { it.appid == a }.setup, Setup.SOFA))
    }
}
