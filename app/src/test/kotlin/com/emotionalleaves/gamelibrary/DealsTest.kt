package com.emotionalleaves.gamelibrary

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.emotionalleaves.gamelibrary.data.Backup
import com.emotionalleaves.gamelibrary.data.Db
import com.emotionalleaves.gamelibrary.data.DealStore
import com.emotionalleaves.gamelibrary.data.InstantGamingStore
import com.emotionalleaves.gamelibrary.data.ProgressStore
import com.emotionalleaves.gamelibrary.data.Repo
import com.emotionalleaves.gamelibrary.data.loadDealRadar
import com.emotionalleaves.gamelibrary.domain.Deals
import com.emotionalleaves.gamelibrary.domain.InstantGaming
import com.emotionalleaves.gamelibrary.domain.Prices.Point
import com.emotionalleaves.gamelibrary.notify.SaleWorker
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneOffset

/** 📡 Deal radar and 🎯 price targets: ranking, verdict chips, target suggestions and the "never twice" rule. */
class DealsTest {
    private val utc = ZoneOffset.UTC
    private fun t(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d).atStartOfDay(utc).toEpochSecond()
    private val now = t(2026, 12, 2)

    /** Full price $19.99, with sales in March ($9.99), June ($14.99) and September ($11.99). */
    private val year = listOf(
        Point(t(2026, 1, 5), 1999, 0),
        Point(t(2026, 3, 10), 999, 50), Point(t(2026, 3, 20), 1999, 0),
        Point(t(2026, 6, 25), 1499, 25), Point(t(2026, 7, 8), 1999, 0),
        Point(t(2026, 9, 18), 1199, 40), Point(t(2026, 9, 28), 1999, 0),
    )

    private fun input(id: Int, cents: Int, off: Int, history: List<Point> = year, target: Int? = null, key: Int? = null) =
        Deals.Input(id, "Game $id", cents, off, if (cents > 0) "$%d.%02d".format(cents / 100, cents % 100) else "Free", history, target, key)

    private val inputs = listOf(
        input(1, 1499, 25, target = 1500),          // under your target
        input(2, 899, 55, target = 500),            // lowest ever
        input(3, 1099, 45),                         // a good sale price
        input(4, 1499, 25, target = 1200),          // it's been cheaper
        input(5, 1999, 0),                          // full price, it's been cheaper
        input(6, 2499, 0, history = emptyList()),   // nothing known yet
        input(7, 0, 0),                             // free
    )
    private val deals = inputs.map { Deals.deal(it, now) }
    private fun d(id: Int) = deals.first { it.appid == id }

    @Test fun chipsSayTargetLowestGoodOrWait() {
        assertEquals(Deals.TARGET_MET, d(1).chip); assertTrue(d(1).targetMet); assertEquals(0, d(1).toTarget)
        assertEquals(Deals.LOWEST, d(2).chip); assertEquals(899, d(2).lowest); assertEquals(1999, d(2).regular)
        assertEquals(Deals.GOOD, d(3).chip)
        assertEquals(Deals.WAIT, d(4).chip); assertEquals(299, d(4).toTarget)
        assertEquals(Deals.WAIT, d(5).chip)
        assertNull("too new to say", d(6).chip)
        assertNull(d(7).chip)
        assertEquals(listOf("Target met 🎯", "Lowest we've seen", "Good deal", "Wait — it's been cheaper"),
            listOf(Deals.TARGET_MET, Deals.LOWEST, Deals.GOOD, Deals.WAIT).map { it.text })
    }

    @Test fun targetBeatsEveryOtherChipAndCountsOnlyARealPrice() {
        // At the lowest ever AND under the target: the target is the news.
        assertEquals(Deals.TARGET_MET, Deals.deal(input(9, 899, 55, target = 900), now).chip)
        assertTrue(Deals.targetMet(1500, 1500)); assertFalse(Deals.targetMet(1500, 1501))
        assertFalse("unknown price", Deals.targetMet(1500, 0)); assertFalse(Deals.targetMet(null, 100)); assertFalse(Deals.targetMet(0, 100))
    }

    @Test fun bestDealFirstThenTheRest() {
        assertEquals(listOf(1, 2, 3, 4, 6, 5, 7), Deals.rank(deals, Deals.Sort.BEST).map { it.appid })
        // Order never depends on the order they came in.
        assertEquals(Deals.rank(deals).map { it.appid }, Deals.rank(deals.shuffled(kotlin.random.Random(3))).map { it.appid })
    }

    @Test fun biggestDiscountAndClosestToTarget() {
        assertEquals(listOf(2, 3, 1, 4, 6, 5, 7), Deals.rank(deals, Deals.Sort.DISCOUNT).map { it.appid })
        // With a target: met first, then by how far above it (4 is 25% above, 2 is 80% above); then the best deals.
        assertEquals(listOf(1, 4, 2, 3, 6, 5, 7), Deals.rank(deals, Deals.Sort.TARGET).map { it.appid })
    }

    @Test fun aCheaperKeyHelpsOnlyWhenItIsCheaper() {
        val plain = Deals.deal(input(8, 1999, 0, history = emptyList()), now)
        val key = Deals.deal(input(8, 1999, 0, history = emptyList(), key = 1421), now)
        val dearer = Deals.deal(input(8, 1999, 0, history = emptyList(), key = 2100), now)
        assertEquals(1421, key.keyCents); assertNull(dearer.keyCents)
        assertTrue(key.score > plain.score); assertEquals(plain.score, dearer.score, 0.0)
    }

    @Test fun targetLines() {
        assertEquals("🎯 Under your $15.00", Deals.targetLine(d(1)))
        assertEquals("🎯 $2.99 above your $12.00", Deals.targetLine(d(4)))
        assertNull(Deals.targetLine(d(3)))
    }

    @Test fun friendlyTargetSuggestions() {
        val p = Deals.presets(1499, lowest = 999, regular = 1999)
        assertEquals(listOf(1500, 1000, 999), p.map { it.cents })
        assertEquals(listOf("25% off · $15.00", "$10", "Lowest seen · $9.99"), p.map { it.label })
        // Nothing known but today's price: 25% off and a round number.
        assertEquals(listOf(4000, 3600), Deals.presets(4799, null, null).map { it.cents })
        assertEquals(4000, Deals.roundBelow(4799)); assertEquals(800, Deals.roundBelow(999)); assertEquals(1500, Deals.roundBelow(1999)); assertEquals(0, Deals.roundBelow(100))
        assertEquals(emptyList<Deals.Preset>(), Deals.presets(0, null, null))
        assertTrue(Deals.presets(1999, 999, 1999).all { it.cents in 1 until 1999 })
        // The slider: 25-cent steps, from $1 to the usual price; it starts at your target, else the first suggestion.
        assertEquals(1500, Deals.snap(1490)); assertEquals(1475, Deals.snap(1480)); assertEquals(1999, Deals.sliderMax(1499, 1999, null))
        assertEquals(1200, Deals.startAt(1499, 999, 1999, 1200)); assertEquals(1500, Deals.startAt(1499, 999, 1999, null))
    }

    @Test fun eachDropIsToldOnce() {
        val targets = mapOf(1 to 1500, 2 to 1500, 3 to 1000)
        val first = Deals.check(mapOf(1 to 1499, 2 to 2000, 3 to 900), targets, emptyMap())
        assertEquals(listOf(1, 3), first.news)
        assertEquals(mapOf(1 to 1499, 3 to 900), first.told)
        assertEquals(emptyMap<Int, Int>(), first.keep)
        // The same prices again: nothing new.
        assertEquals(emptyList<Int>(), Deals.check(mapOf(1 to 1499, 2 to 2000, 3 to 900), targets, first.told).news)
        // A little lower is the same drop; 10% lower is news.
        assertEquals(emptyList<Int>(), Deals.check(mapOf(1 to 1400), targets, first.told).news)
        assertEquals(listOf(1), Deals.check(mapOf(1 to 1300), targets, first.told).news)
        // Back above the target: forgotten, so the next drop is told.
        val above = Deals.check(mapOf(1 to 1600, 3 to 900), targets, first.told)
        assertEquals(mapOf(3 to 900), above.keep); assertTrue(above.news.isEmpty())
        assertEquals(listOf(1), Deals.check(mapOf(1 to 1499, 3 to 900), targets, above.keep).news)
        // A price we couldn't read this time: left as it was (no re-alert after a hiccup).
        val hiccup = Deals.check(emptyMap(), targets, first.told)
        assertEquals(first.told, hiccup.keep); assertTrue(hiccup.news.isEmpty())
        // A removed target is forgotten.
        assertEquals(mapOf(3 to 900), Deals.check(mapOf(1 to 1499, 3 to 900), mapOf(3 to 1000), first.told).keep)
    }

    @Test fun newForYouIntroducesItIn2_87() {
        val N = com.emotionalleaves.gamelibrary.domain.NewFeatures
        assertEquals(listOf("deals"), N.forShowcase(emptySet(), "2.86.0", "2.87.0").map { it.id })
        assertFalse("deals" in N.unopened(emptySet(), "2.86.0").map { it.id })
    }

    @Test fun theOneNoteLeadsWithYourPriceAndStaysCalm() {
        val W = SaleWorker.Companion
        val (t, x) = W.alertCopy(SaleWorker.Companion.Sale("Celeste", 50, "$9.99", false), 2, listOf("Portal"), listOf(SaleWorker.Companion.Met("Hades", "$12.49", "$15.00")))
        assertEquals("🎯 Hades is $12.49", t)
        assertTrue(x, "Under the $15.00 you set." in x && "Celeste, 50% off, and 1 more from your wishlist" in x && "Portal is free to keep" in x)
        val (t2, x2) = W.alertCopy(null, 0, emptyList(), listOf(SaleWorker.Companion.Met("Hades", "$12.49", "$15.00"), SaleWorker.Companion.Met("Celeste", "$4.99", "$5.00")))
        assertEquals("🎯 Hades is $12.49", t2)
        assertTrue(x2, "Celeste reached your price too." in x2)
        // Without targets it's the note it always was.
        assertEquals("Hades is 50% off", W.alertCopy(SaleWorker.Companion.Sale("Hades", 50, "$12.49", true), 1, emptyList()).first)
        for (s in listOf(t, x, t2, x2)) for (bad in listOf("hurry", "last chance", "don't miss", "buy now", "!", "ends", "left")) assertFalse(s, s.lowercase().contains(bad))
    }
}

/** Targets in the settings store: kept per game, in backups, and with what was told surviving an undo. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class DealStoreTest {
    private fun repo() = Repo(Db(ApplicationProvider.getApplicationContext(), null))

    private fun wish(id: Int, name: String, cents: Int, off: Int) = JsonObject(mapOf("appid" to JsonPrimitive(id), "name" to JsonPrimitive(name),
        "pct" to JsonPrimitive(95), "reviews" to JsonPrimitive(1000), "cents" to JsonPrimitive(cents), "discount" to JsonPrimitive(off),
        "price" to JsonPrimitive("$%d.%02d".format(cents / 100, cents % 100))))

    @Test fun targetsAreKeptAndANewTargetStartsFresh() {
        val s = DealStore(repo().db)
        assertTrue(s.targets().isEmpty())
        s.setTarget(620, 1500); s.setTarget(400, 500)
        assertEquals(mapOf(400 to 500, 620 to 1500), s.targets())
        s.saveTold(mapOf(620 to 1499))
        s.setTarget(620, 1200)
        assertEquals(1200, s.target(620)); assertTrue("a new target can be told about again", s.told().isEmpty())
        s.setTarget(400, null)
        assertEquals(mapOf(620 to 1200), s.targets())
    }

    @Test fun targetsAreInBackupsAndToldSurvivesAnUndo() {
        val a = repo(); DealStore(a.db).setTarget(620, 1500)
        val text = Backup.export(a.db)
        assertTrue(text, DealStore.KEY in text)
        val b = repo(); Backup.import(b.db, text)
        assertEquals(1500, DealStore(b.db).target(620))
        assertTrue(DealStore.TOLD in Backup.KEEP_ON_UNDO)
    }

    @Test fun radarRanksTheWishlistWithKeysAndTargets() {
        val r = repo(); val db = r.db; val now = ProgressStore.now()
        db.setJson("wishlist_items", JsonArray(listOf(wish(10, "Full price", 1999, 0), wish(20, "On sale", 1199, 40), wish(30, "Targeted", 1499, 25))))
        listOf(10, 20, 30).forEach { a ->
            listOf(200 to (1999 to 0), 120 to (999 to 50), 110 to (1999 to 0)).forEach { (d, p) ->
                db.exec("INSERT INTO prices(appid, at, price, discount) VALUES(?,?,?,?)", a, now - d * 86400L, p.first, p.second)
            }
        }
        DealStore(db).setTarget(30, 1500)
        InstantGamingStore(db).save(10, InstantGaming.Result(InstantGaming.Status.FOUND, InstantGaming.Offer(10, "Full price", "full-price", 1421, "$14.21", "USD", true), now))
        val d = loadDealRadar(r)
        assertEquals(listOf(30, 20, 10), d.deals.map { it.appid })
        assertEquals(Deals.TARGET_MET, d.deals[0].chip)
        assertEquals(1421, d.deals.first { it.appid == 10 }.keyCents)
        assertEquals(listOf(20, 30, 10), loadDealRadar(r, Deals.Sort.DISCOUNT).deals.map { it.appid })
        // Nothing for games you already own.
        db.setInts("store_owned", listOf(20))
        assertFalse(loadDealRadar(r).deals.any { it.appid == 20 })
    }
}
