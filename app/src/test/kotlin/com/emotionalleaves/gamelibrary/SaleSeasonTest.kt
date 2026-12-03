package com.emotionalleaves.gamelibrary

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.emotionalleaves.gamelibrary.data.Db
import com.emotionalleaves.gamelibrary.data.Repo
import com.emotionalleaves.gamelibrary.data.SaleStore
import com.emotionalleaves.gamelibrary.data.StoreHit
import com.emotionalleaves.gamelibrary.data.Taste
import com.emotionalleaves.gamelibrary.data.loadSalePlan
import com.emotionalleaves.gamelibrary.data.saleCard
import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.SaleSeason
import com.emotionalleaves.gamelibrary.domain.SaleSeason.Phase
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** Sale season: dates, wording, shortlist rules, the budget line, "before you buy" and the one morning heads-up. */
class SaleSeasonTest {
    private val lincoln = ZoneId.of("America/Chicago")
    private val london = ZoneId.of("Europe/London")
    private val tokyo = ZoneId.of("Asia/Tokyo")
    private val india = ZoneId.of("Asia/Kolkata")
    private val winter = SaleSeason.SALES.first { it.id == "winter-2026" }
    private fun at(zone: ZoneId, y: Int, m: Int, d: Int, h: Int = 12, min: Int = 0): Instant = LocalDateTime.of(y, m, d, h, min).atZone(zone).toInstant()

    @Test fun officialDatesAreTenAmPacific() {
        // 10:00 PST is 18:00 UTC in winter; the Summer Sale is in daylight time (17:00 UTC).
        assertEquals(Instant.parse("2026-12-17T18:00:00Z"), winter.start)
        assertEquals(Instant.parse("2027-01-04T18:00:00Z"), winter.end)
        val spring = SaleSeason.SALES.first { it.id == "spring-2027" }
        assertEquals(Instant.parse("2027-03-18T17:00:00Z"), spring.start)   // US daylight time starts March 14, 2027
        assertEquals(Instant.parse("2027-03-25T17:00:00Z"), spring.end)
        val summer = SaleSeason.SALES.first { it.id == "summer-2027" }
        assertEquals(Instant.parse("2027-06-24T17:00:00Z"), summer.start)
        assertEquals(Instant.parse("2027-07-08T17:00:00Z"), summer.end)
        assertEquals(SaleSeason.SALES.sortedBy { it.start }, SaleSeason.SALES)
    }

    @Test fun currentAndPhase() {
        val before = at(lincoln, 2026, 12, 2)
        assertEquals(winter, SaleSeason.current(before))
        assertEquals(Phase.BEFORE, SaleSeason.phase(winter, before))
        val live = at(lincoln, 2026, 12, 29)
        assertEquals(winter, SaleSeason.current(live))
        assertEquals(Phase.LIVE, SaleSeason.phase(winter, live))
        // The minute it ends, the next sale is the current one; the old one is "after".
        assertEquals("spring-2027", SaleSeason.current(winter.end)?.id)
        assertEquals(Phase.AFTER, SaleSeason.phase(winter, winter.end))
        assertEquals(Phase.LIVE, SaleSeason.phase(winter, winter.start))
        // When the list runs out, everything just hides.
        assertNull(SaleSeason.current(Instant.parse("2027-07-09T00:00:00Z")))
        assertNull(SaleSeason.current(before, emptyList()))
    }

    @Test fun countdownWording() {
        assertEquals("Winter Sale starts in 15 days", SaleSeason.countdown(winter, at(lincoln, 2026, 12, 2), lincoln))
        assertEquals("Winter Sale starts tomorrow at 12 pm", SaleSeason.countdown(winter, at(lincoln, 2026, 12, 16, 20), lincoln))
        assertEquals("Winter Sale starts tomorrow at 6 pm", SaleSeason.countdown(winter, at(london, 2026, 12, 16, 9), london))
        assertEquals("Winter Sale starts today at 12 pm", SaleSeason.countdown(winter, at(lincoln, 2026, 12, 17, 8), lincoln))
        assertEquals("Winter Sale starts today at 11:30 pm", SaleSeason.countdown(winter, at(india, 2026, 12, 17, 8), india))
        // In Tokyo it starts in the small hours of the 18th.
        assertEquals("Winter Sale starts tomorrow at 3 am", SaleSeason.countdown(winter, at(tokyo, 2026, 12, 17, 10), tokyo))
        assertEquals("Winter Sale: 6 days left", SaleSeason.countdown(winter, at(lincoln, 2026, 12, 29), lincoln))
        assertEquals("Winter Sale: ends tomorrow at 12 pm", SaleSeason.countdown(winter, at(lincoln, 2027, 1, 3), lincoln))
        assertEquals("Winter Sale: ends today at 12 pm", SaleSeason.countdown(winter, at(lincoln, 2027, 1, 4, 9), lincoln))
        val spring = SaleSeason.SALES.first { it.id == "spring-2027" }
        assertEquals("far off: a date, not a big number", "Spring Sale starts March 18", SaleSeason.countdown(spring, at(lincoln, 2027, 1, 5), lincoln))
        assertEquals("Winter Sale has ended", SaleSeason.countdown(winter, at(lincoln, 2027, 1, 5), lincoln))
        assertEquals("Dec 17 – Jan 4", SaleSeason.span(winter, lincoln))
    }

    @Test fun cardShowsTwoWeeksAheadUntilTheEnd() {
        assertFalse("15 days out", SaleSeason.showCard(winter, at(lincoln, 2026, 12, 2), lincoln))
        assertTrue("14 days out", SaleSeason.showCard(winter, at(lincoln, 2026, 12, 3), lincoln))
        assertTrue(SaleSeason.showCard(winter, at(lincoln, 2027, 1, 4, 11), lincoln))
        assertFalse(SaleSeason.showCard(winter, winter.end, lincoln))
    }

    @Test fun shortlistTogglesAndStaysSmall() {
        val t = SaleSeason.toggle(listOf(1, 2), 3)
        assertEquals(listOf(1, 2, 3), t.list); assertTrue(t.added); assertFalse(t.full)
        val off = SaleSeason.toggle(t.list, 2)
        assertEquals(listOf(1, 3), off.list); assertFalse(off.added)
        val full = (1..SaleSeason.MAX_SHORTLIST).toList()
        val tried = SaleSeason.toggle(full, 99)
        assertTrue(tried.full); assertEquals(full, tried.list)
        assertEquals("taking one off a full list still works", SaleSeason.MAX_SHORTLIST - 1, SaleSeason.toggle(full, 4).list.size)
    }

    @Test fun budgetLineJustAddsUp() {
        assertEquals("$23.47 of your $40", SaleSeason.budgetLine(listOf(1499, 848), 4000))
        assertEquals("$40 of your $40", SaleSeason.budgetLine(listOf(2000, 2000), 4000))
        assertEquals("$52 so far, your budget is $40", SaleSeason.budgetLine(listOf(3000, 2200), 4000))
        assertEquals("$23.47 at today's prices", SaleSeason.budgetLine(listOf(1499, 848), 0))
        assertEquals("$14.99 of your $40 (1 price not known yet)", SaleSeason.budgetLine(listOf(1499, null), 4000))
        assertEquals("$0 of your $40 (2 prices not known yet)", SaleSeason.budgetLine(listOf(0, null, null), 4000))
        assertNull(SaleSeason.budgetLine(listOf(null), 4000))
        assertNull(SaleSeason.budgetLine(emptyList(), 4000))
    }

    private fun g(id: Int, tags: List<String>, minutes: Int = 0, status: String? = null, root: String = "Games") =
        GameView(id, "G$id", minutes, 0, root, "Puzzle & Platformers", status, tags = tags)

    @Test fun beforeYouBuyIsInformationNotGuilt() {
        val lib = listOf(
            g(1, listOf("Puzzle", "Relaxing")), g(2, listOf("Puzzle Platformer", "Puzzle")), g(3, listOf("Puzzle")),
            g(4, listOf("Puzzle"), minutes = 300),                       // played: doesn't count
            g(5, listOf("Puzzle"), status = "Finished"),                  // finished: doesn't count
            g(6, listOf("FPS", "Shooter")),
        )
        assertEquals("You also have 3 unplayed puzzle games, if you'd like something now", SaleSeason.beforeYouBuy(listOf("Puzzle", "Indie"), lib))
        assertEquals("You also have an unplayed FPS game, if you'd like something now", SaleSeason.beforeYouBuy(listOf("FPS"), lib))
        assertEquals("the tag most unplayed games share wins", "You also have 3 unplayed puzzle games, if you'd like something now",
            SaleSeason.beforeYouBuy(listOf("Relaxing", "Puzzle"), lib))
        assertNull("generic tags say nothing", SaleSeason.beforeYouBuy(listOf("Indie", "Singleplayer"), lib, Taste.GENERIC))
        assertNull("nothing shared", SaleSeason.beforeYouBuy(listOf("Racing"), lib))
        assertNull("no tags known", SaleSeason.beforeYouBuy(emptyList(), lib))
        assertEquals("action roguelike", SaleSeason.tagWords("Action Roguelike"))
        assertEquals("JRPG", SaleSeason.tagWords("JRPG"))
    }

    @Test fun oneMorningHeadsUp() {
        val none = emptySet<String>()
        assertEquals(at(lincoln, 2026, 12, 17, 9), SaleSeason.morningOf(winter, lincoln))
        assertFalse("too early", SaleSeason.notifyDue(winter, at(lincoln, 2026, 12, 17, 8), lincoln, none))
        assertTrue(SaleSeason.notifyDue(winter, at(lincoln, 2026, 12, 17, 9, 5), lincoln, none))
        assertFalse("never twice", SaleSeason.notifyDue(winter, at(lincoln, 2026, 12, 17, 9, 5), lincoln, setOf(winter.id)))
        assertFalse("a very late worker stays quiet", SaleSeason.notifyDue(winter, at(lincoln, 2026, 12, 17, 21), lincoln, none))
        assertFalse("not the next day", SaleSeason.notifyDue(winter, at(lincoln, 2026, 12, 18, 9, 5), lincoln, none))
        // Tokyo: the sale starts at 3 am on the 18th, so the heads-up is that morning, with the sale already on.
        assertEquals(at(tokyo, 2026, 12, 18, 9), SaleSeason.morningOf(winter, tokyo))

        assertEquals(at(lincoln, 2026, 12, 17, 9), SaleSeason.nextCheck(at(lincoln, 2026, 12, 2), lincoln, none))
        val inWindow = at(lincoln, 2026, 12, 17, 10)
        assertEquals("due now", inWindow, SaleSeason.nextCheck(inWindow, lincoln, none))
        assertEquals("told: on to the spring", at(lincoln, 2027, 3, 18, 9), SaleSeason.nextCheck(inWindow, lincoln, setOf(winter.id)))
        assertNull("list ran out", SaleSeason.nextCheck(Instant.parse("2027-07-09T00:00:00Z"), lincoln, none))

        val (t1, x1) = SaleSeason.morningCopy(winter, at(lincoln, 2026, 12, 17, 9), lincoln, 4)
        assertEquals("🏷️ The Winter Sale starts today at 12 pm", t1)
        assertEquals("Your shortlist of 4 is ready. No rush, it runs until January 4.", x1)
        val (t2, x2) = SaleSeason.morningCopy(winter, at(tokyo, 2026, 12, 18, 9), tokyo, 1)
        assertEquals("🏷️ The Winter Sale is on", t2)
        assertEquals("Your shortlisted game is ready whenever you are. It runs until January 5.", x2)
    }
}

/** The settings-backed side: the shortlist, budget, the plan's one-pass load and Today's card. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SaleStoreTest {
    private fun repo() = Repo(Db(ApplicationProvider.getApplicationContext(), null))
    private fun hit(id: Int, name: String, cents: Int, discount: Int = 0) = StoreHit(id, name, emptyList(), 90, 1000, cents, discount, SaleSeason.dollars(cents), "")

    @Test fun shortlistKeepsGamesAndStaysSmall() {
        val r = repo()
        val s = SaleStore(r.db)
        assertTrue(s.toggle(hit(10, "Ten", 1999), listOf("Puzzle")).added)
        assertEquals(listOf(10), s.ids())
        assertEquals(listOf("Puzzle"), s.entries().single().tags)
        assertFalse(s.toggle(hit(10, "Ten", 1999), emptyList()).added)
        assertTrue(s.ids().isEmpty())
        (1..SaleSeason.MAX_SHORTLIST).forEach { s.toggle(hit(it, "G$it", 500), emptyList()) }
        assertTrue(s.toggle(hit(99, "Too many", 500), emptyList()).full)
        assertEquals(SaleSeason.MAX_SHORTLIST, s.ids().size)
        assertEquals(0, s.budgetCents); s.budgetCents = 4000; assertEquals(4000, s.budgetCents)
        assertTrue("heads-up is on unless turned off", s.notifyOn)
        s.markTold("winter-2026"); s.markTold("winter-2026")
        assertEquals(setOf("winter-2026"), s.told())
    }

    @Test fun planUsesFreshPricesAndLeavesOwnedOutOfTheTotal() {
        val r = repo()
        // The wishlist now has game 10 on sale; game 20 was added from suggestions that have since moved on.
        r.db.setJson("wishlist_items", JsonArray(listOf(JsonObject(mapOf("appid" to JsonPrimitive(10), "name" to JsonPrimitive("Ten"),
            "pct" to JsonPrimitive(90), "reviews" to JsonPrimitive(100), "cents" to JsonPrimitive(999), "discount" to JsonPrimitive(50), "price" to JsonPrimitive("$9.99"))))))
        val s = SaleStore(r.db)
        s.toggle(hit(10, "Ten", 1999), emptyList())
        s.toggle(hit(20, "Twenty", 1500), listOf("Puzzle"))
        s.budgetCents = 4000
        val plan = loadSalePlan(r)
        assertEquals(listOf(10, 20), plan.items.map { it.hit.appid })
        assertEquals("the wishlist's sale price", 50, plan.items[0].hit.discount)
        assertEquals("$24.99 of your $40", plan.budgetLine)
        assertTrue(plan.wishlist.any { it.appid == 10 })
        // Bought game 20 (it's in the library now): shown as yours, not counted.
        r.db.exec("INSERT INTO games(appid,name,playtime_forever,playtime_2weeks,rtime_last_played,has_stats,first_seen,last_seen) VALUES(20,'Twenty',0,0,0,0,0,0)")
        kotlinx.coroutines.runBlocking { r.reload() }
        val after = loadSalePlan(r)
        assertTrue(after.items.first { it.hit.appid == 20 }.owned)
        assertEquals("$9.99 of your $40", after.budgetLine)
    }

    @Test fun todayCardOnlyNearASale() {
        val r = repo()
        val zone = ZoneId.of("America/Chicago")
        assertNull(saleCard(r, Instant.parse("2026-12-01T18:00:00Z"), zone))
        val c = saleCard(r, Instant.parse("2026-12-10T18:00:00Z"), zone)
        assertNotNull(c)
        assertEquals("Winter Sale starts in 7 days", c!!.line)
        assertEquals(0, c.shortlisted)
        assertNull("list ran out", saleCard(r, Instant.parse("2027-08-01T00:00:00Z"), zone))
    }
}
