package com.emotionalleaves.gamelibrary

import com.emotionalleaves.gamelibrary.domain.NewFeatures
import com.emotionalleaves.gamelibrary.domain.NewFeatures.TipBook
import com.emotionalleaves.gamelibrary.ui.Discovery
import com.emotionalleaves.gamelibrary.ui.Screen
import com.emotionalleaves.gamelibrary.ui.screens.newFeature
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NewFeaturesTest {
    private val N = NewFeatures

    @Test fun everyNewFeatureHasANameEmojiAndAWayIn() {
        N.ALL.forEach { assertNotNull("no feature for ${it.id}", newFeature(it.id)) }
        assertEquals("ids are unique", N.ALL.size, N.ALL.map { it.id }.toSet().size)
        N.ALL.forEach { assertTrue("${it.id}: one sentence", it.pitch.isNotBlank() && it.pitch.length < 140) }
        N.TIPS.forEach { t -> t.feature?.let { assertNotNull(N.pitch(it)) } }
    }

    @Test fun showcaseShowsUnopenedMostHelpfulFirstAtMostSix() {
        val first = N.forShowcase(emptySet(), "", "2.82.0")
        assertEquals(N.MAX, first.size)
        // Most helpful first, among what exists in 2.82.0 (Memories, 2.85.0, waits its turn).
        assertEquals(N.ALL.filter { !com.emotionalleaves.gamelibrary.domain.Changelog.newer(it.addedIn, "2.82.0") }.take(6).map { it.id }, first.map { it.id })
        assertEquals("memories", N.forShowcase(emptySet(), "2.84.0", "2.85.0").first().id)
        val some = N.forShowcase(setOf("ask", "goals", "search"), "", "2.82.0")
        assertFalse(some.any { it.id == "ask" || it.id == "goals" || it.id == "search" })
        assertEquals("session", some.first().id)
        assertEquals(N.MAX, some.size)
    }

    @Test fun featuresFromLaterVersionsWaitTheirTurn() {
        // On 2.78.0, Ask (2.82.0), the gamer card (2.81.0) and session mode (2.79.0) don't exist yet.
        val ids = N.unopened(emptySet(), "2.78.0").map { it.id }
        assertFalse("ask" in ids); assertFalse("card" in ids); assertFalse("session" in ids); assertTrue("smart" in ids)
    }

    @Test fun laterShowcasesOnlyBringWhatsArrivedSince() {
        // Last shown on 2.79.0: only the gamer card is newer.
        assertEquals(listOf("card"), N.forShowcase(emptySet(), "2.79.0", "2.81.0").map { it.id })
        assertTrue(N.forShowcase(setOf("card"), "2.79.0", "2.81.0").isEmpty())
    }

    @Test fun showcaseOnlyAfterAnUpdateOncePerVersion() {
        assertFalse("fresh install", N.showcaseDue("", "2.82.0", "", emptySet()))
        assertTrue(N.showcaseDue("2.80.1", "2.82.0", "", emptySet()))
        assertFalse("same version", N.showcaseDue("2.82.0", "2.82.0", "", emptySet()))
        assertFalse("already shown for it", N.showcaseDue("2.80.1", "2.82.0", "2.82.0", emptySet()))
        assertFalse("everything tried", N.showcaseDue("2.80.1", "2.82.0", "", N.ALL.map { it.id }.toSet()))
        assertFalse("nothing new since the last one", N.showcaseDue("2.81.0", "2.81.1", "2.81.0", emptySet()))
    }

    @Test fun showcaseWaitsForARunningSessionOrLowEnergy() {
        assertEquals(NewFeatures.ShowcaseNow.SHOW, N.showcaseNow("2.80.1", "2.82.0", "", emptySet(), sessionOpen = false, lowEnergy = false))
        assertEquals("a session is running", NewFeatures.ShowcaseNow.HOLD, N.showcaseNow("2.80.1", "2.82.0", "", emptySet(), sessionOpen = true, lowEnergy = false))
        assertEquals("Low-energy: no pop-ups", NewFeatures.ShowcaseNow.HOLD, N.showcaseNow("2.80.1", "2.82.0", "", emptySet(), sessionOpen = false, lowEnergy = true))
        assertEquals("not due: nothing to hold", NewFeatures.ShowcaseNow.NONE, N.showcaseNow("2.82.0", "2.82.0", "", emptySet(), sessionOpen = true, lowEnergy = true))
        assertEquals(NewFeatures.ShowcaseNow.NONE, N.showcaseNow(null, "2.82.0", "", emptySet(), sessionOpen = false, lowEnergy = false))
        assertEquals("everything tried meanwhile", NewFeatures.ShowcaseNow.NONE, N.showcaseNow("2.80.1", "2.82.0", "", N.ALL.map { it.id }.toSet(), false, false))
        // Held on 2.82.0's first launch (seen_version is written anyway): a later ordinary launch still finds it.
        assertEquals("2.80.1", N.showcaseFrom(seenVersion = "2.82.0", current = "2.82.0", pending = "2.80.1"))
        assertEquals(NewFeatures.ShowcaseNow.SHOW, N.showcaseNow(N.showcaseFrom("2.82.0", "2.82.0", "2.80.1"), "2.82.0", "", emptySet(), false, false))
        // Another update since: the held one still covers everything from where you were.
        assertEquals("2.80.1", N.showcaseFrom(seenVersion = "2.82.0", current = "2.83.0", pending = "2.80.1"))
        // Nothing held: only right after an update.
        assertEquals("2.80.1", N.showcaseFrom("2.80.1", "2.82.0", ""))
        assertNull(N.showcaseFrom("2.82.0", "2.82.0", ""))
        assertNull("fresh install", N.showcaseFrom("", "2.82.0", ""))
    }

    @Test fun inferredFromYourOwnThings() {
        assertEquals(setOf("goals", "light"), N.inferOpened(mapOf("goals" to true, "light" to true, "smart" to false, "nonsense" to true)))
    }

    @Test fun openedTrackingFollowsTheScreens() {
        assertEquals("goals", Discovery.featureOf(Screen.Goals))
        assertEquals("ask", Discovery.featureOf(Screen.Ask()))
        assertEquals("session", Discovery.featureOf(Screen.Play(null, 620)))
        assertNull("the wheel isn't session mode", Discovery.featureOf(Screen.Play(null, null)))
        assertEquals("smart", Discovery.featureOf(Screen.SmartCollection("x")))
        assertEquals("search", Discovery.featureOf(Screen.Search("boss")))
        assertEquals("gamepage", Discovery.featureOf(Screen.Game(620)))
        assertEquals("year", Discovery.featureOf(Screen.Wrapped))
        assertNull(Discovery.featureOf(Screen.Packs))
        // Every screen it names is one of the new features.
        listOf(Screen.Goals, Screen.Insights, Screen.GamerCard, Screen.News, Screen.SalePlan, Screen.Discover, Screen.SmartCollections)
            .forEach { assertNotNull(N.pitch(Discovery.featureOf(it)!!)) }
    }

    @Test fun oneTipPerVisitAndThreeADay() {
        val day = 20_000L
        val on = listOf("library_filters", "library_view")
        assertEquals("first in priority order", "library_view", N.pickTip(on, TipBook(), day, false, false)?.id)
        assertNull("already one this visit", N.pickTip(on, TipBook(), day, false, true))
        var b = TipBook().after("library_view", day)
        assertEquals("library_filters", N.pickTip(on, b, day, false, false)?.id)
        b = b.after("library_filters", day).after("today_play", day)
        assertEquals(3, b.shownOn(day))
        assertNull("three today", N.pickTip(listOf("game_tabs"), b, day, false, false))
        assertEquals("a new day", "game_tabs", N.pickTip(listOf("game_tabs"), b, day + 1, false, false)?.id)
        assertEquals(1, b.after("game_tabs", day + 1).shownOn(day + 1))
        assertNull("seen ones never again", N.pickTip(listOf("library_view"), b, day + 1, false, false))
    }

    @Test fun noTipsInLowEnergyOrAfterNoMoreTips() {
        assertNull(N.pickTip(listOf("today_play"), TipBook(), 1, lowEnergy = true, shownThisVisit = false))
        assertNull(N.pickTip(listOf("today_play"), TipBook(off = true), 1, false, false))
        assertNull("not even asked for", N.pickTip(listOf("today_setup"), TipBook(off = true), 1, false, false, requested = "today_setup"))
        assertNull(N.pickTip(emptyList(), TipBook(), 1, false, false))
    }

    @Test fun askedForTipsShowEvenWhenSeenOrPastTheCap() {
        val b = TipBook(seen = setOf("today_setup")).after("a", 5).after("b", 5).after("c", 5)
        assertEquals("today_setup", N.pickTip(listOf("today_play", "today_setup"), b, 5, false, true, requested = "today_setup")?.id)
        assertNull("only once it's on screen", N.pickTip(listOf("today_play"), b, 5, false, true, requested = "today_setup"))
    }
}
