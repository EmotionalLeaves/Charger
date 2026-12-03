package com.emotionalleaves.gamelibrary

import com.emotionalleaves.gamelibrary.domain.Prices
import com.emotionalleaves.gamelibrary.domain.Prices.Point
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class PricesTest {
    private val utc = ZoneOffset.UTC
    private val day = 86400L
    private fun t(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d).atStartOfDay(utc).toEpochSecond()
    private val now = t(2026, 12, 2)

    /** Full price $19.99 most of the year, with sales in March (50%: $9.99), June (25%) and September (40%). */
    private val year = listOf(
        Point(t(2026, 1, 5), 1999, 0),
        Point(t(2026, 3, 10), 999, 50), Point(t(2026, 3, 20), 1999, 0),
        Point(t(2026, 6, 25), 1499, 25), Point(t(2026, 7, 8), 1999, 0),
        Point(t(2026, 9, 18), 1199, 40), Point(t(2026, 9, 28), 1999, 0),
    )

    @Test fun recordsOnChangeOrOncePerDay() {
        val last = Point(1000, 1999, 0)
        assertTrue("first sighting", Prices.shouldRecord(null, 1999, 0, 1000))
        assertFalse("same price, same day", Prices.shouldRecord(last, 1999, 0, 1000 + 3600))
        assertTrue("price changed", Prices.shouldRecord(last, 999, 50, 1000 + 60))
        assertTrue("discount changed", Prices.shouldRecord(last, 1999, 10, 1000 + 60))
        assertFalse("a day later, unchanged", Prices.shouldRecord(last, 1999, 0, 1000 + day))
        assertTrue("a week later", Prices.shouldRecord(last, 1999, 0, 1000 + 7 * day))
        assertFalse("free or unknown prices aren't kept", Prices.shouldRecord(null, 0, 0, 1000))
    }

    @Test fun statsFindLowestSalesAndHowOften() {
        val s = Prices.stats(year, now)!!
        assertEquals(999, s.lowest)
        assertEquals(t(2026, 3, 10), s.lowestAt)
        assertEquals(1999, s.regular)
        assertEquals(3, s.sales.size)
        assertEquals(1199, s.typicalSale)
        assertEquals(40, s.typicalDiscount)
        assertEquals(65, s.lastSaleDaysAgo)          // Sept 28 → Dec 2
        assertEquals(331, s.watchedDays)
        assertEquals(3.3, s.salesPerYear!!, 0.1)
        assertEquals("On sale about 3 times a year, usually around 40% off. Last on sale 65 days ago.", Prices.summary(s))
    }

    @Test fun statsWhileOnSaleNowAndRegularFromDiscount() {
        val s = Prices.stats(listOf(Point(now - 20 * day, 1000, 50)), now)!!
        assertNull("on sale right now", s.lastSaleDaysAgo)
        assertEquals("worked out from the discount", 2000, s.regular)
        assertNull("too short to say how often", s.salesPerYear)
        assertEquals("Seen on sale once, usually around 50% off.", Prices.summary(s))
        assertNull(Prices.stats(emptyList(), now))
    }

    @Test fun lowestEverVerdict() {
        val v = Prices.verdict(year, 799, 60, now, utc)!!
        assertEquals(Prices.Kind.LOWEST, v.kind)
        assertEquals("Lowest price we've seen ✨", v.text)
        // Matching the old low counts too.
        assertEquals(Prices.Kind.LOWEST, Prices.verdict(year, 999, 50, now, utc)!!.kind)
    }

    @Test fun goodPriceWhenItsBeenThisLowBefore() {
        val v = Prices.verdict(year, 1099, 45, now, utc)!!
        assertEquals(Prices.Kind.GOOD, v.kind)
        assertEquals("A good price (it's been this low before)", v.text)
    }

    @Test fun usuallyCheaperInSalesNamesTheMonth() {
        val v = Prices.verdict(year, 1999, 0, now, utc)!!
        assertEquals(Prices.Kind.WAIT, v.kind)
        assertEquals("It's been cheaper: $11.99 in September", v.text)
        // A small sale that's still well above earlier sale prices.
        assertEquals(Prices.Kind.WAIT, Prices.verdict(year, 1799, 10, now, utc)!!.kind)
        // Long ago: the year is named.
        val old = listOf(Point(t(2025, 1, 1), 1999, 0), Point(t(2025, 2, 1), 999, 50), Point(t(2025, 2, 10), 1999, 0))
        assertEquals("It's been cheaper: $9.99 in February 2025", Prices.verdict(old, 1999, 0, now, utc)!!.text)
    }

    @Test fun nothingWithoutEnoughHistory() {
        assertNull("no history", Prices.verdict(emptyList(), 999, 50, now, utc))
        assertNull("only a few days", Prices.verdict(listOf(Point(now - 3 * day, 1999, 0)), 999, 50, now, utc))
        assertNull("free", Prices.verdict(year, 0, 100, now, utc))
        // Same full price all along: nothing to say (and never "lowest" for a price that never moved).
        assertNull(Prices.verdict(listOf(Point(now - 60 * day, 1999, 0), Point(now - 30 * day, 1999, 0)), 1999, 0, now, utc))
    }

    @Test fun copyStaysCalm() {
        val texts = listOf(Prices.verdict(year, 799, 60, now, utc), Prices.verdict(year, 1099, 45, now, utc), Prices.verdict(year, 1999, 0, now, utc))
            .map { assertNotNull(it); it!!.text + " " + it.chip }
        for (s in texts) for (bad in listOf("Buy now", "hurry", "don't miss", "last chance", "!")) assertFalse(s, s.contains(bad, ignoreCase = true))
    }

    @Test fun stepsHoldEachPriceUntilTheNext() {
        val pts = listOf(Point(0, 2000, 0), Point(50, 1000, 50), Point(75, 2000, 0))
        val s = Prices.steps(pts, 100)
        assertEquals(listOf(0f to 1f, 0.5f to 1f, 0.5f to 0f, 0.75f to 0f, 0.75f to 1f, 1f to 1f), s)
        assertEquals(listOf(0f to 0.5f, 1f to 0.5f), Prices.steps(listOf(Point(0, 999, 0)), 100))
        assertTrue(Prices.steps(emptyList(), 100).isEmpty())
    }

    @Test fun moneyAndMonths() {
        assertEquals("$4.05", Prices.money(405))
        assertEquals("$19.99", Prices.money(1999))
        assertEquals("March", Prices.monthName(t(2026, 3, 10), now, utc))
        assertEquals("Watching for 9 days", Prices.watchingLine(Prices.stats(listOf(Point(now - 9 * day, 999, 0)), now)!!, now, utc))
        assertEquals("Watching since January 2026", Prices.watchingLine(Prices.stats(year, now)!!, now, utc))
    }
}
