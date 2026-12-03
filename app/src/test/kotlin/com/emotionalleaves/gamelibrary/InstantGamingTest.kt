package com.emotionalleaves.gamelibrary

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.emotionalleaves.gamelibrary.data.Backup
import com.emotionalleaves.gamelibrary.data.Db
import com.emotionalleaves.gamelibrary.data.InstantGamingStore
import com.emotionalleaves.gamelibrary.domain.InstantGaming
import com.emotionalleaves.gamelibrary.domain.InstantGaming.Status
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Instant Gaming: reading real search pages (trimmed copies of instant-gaming.com answers saved Dec 2026, see
 * test resources ig_search_*.html), matching the right listing to a Steam game, prices and currencies, Cloudflare's
 * challenge page, and that requests carry nothing but the game's name.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class InstantGamingTest {
    private val NOW = 1796271903L
    private fun page(name: String) = (InstantGaming.parse(fixture(name)) as InstantGaming.Parsed.Ok).page
    private val hades by lazy { page("ig_search_hades.html") }
    private val souls by lazy { page("ig_search_darksouls3.html") }
    private val hogwarts by lazy { page("ig_search_hogwarts.html") }

    /** What Cloudflare sends instead of results when it wants a browser check (trimmed). */
    private val CHALLENGE = """<!DOCTYPE html><html lang="en-US"><head><title>Just a moment...</title><meta http-equiv="refresh" content="390">
        <script>(function(){window._cf_chl_opt={cvId: '3',cZone: "www.instant-gaming.com",cType: 'managed'};}());</script></head>
        <body><div class="main-wrapper" role="main"><h1>www.instant-gaming.com</h1><p>Verifying you are human. This may take a few seconds.</p></div></body></html>"""
    private val BLOCK = """<!DOCTYPE html><html lang="en-US"><head><title>Attention Required! | Cloudflare</title></head>
        <body><div id="cf-wrapper"><div id="cf-error-details"><h1>Sorry, you have been blocked</h1></div></div></body></html>"""

    @Before fun reset() = InstantGamingStore.resetForTests()

    @Test fun readsTheSearchPage() {
        assertEquals(7, hades.hits.size)
        assertEquals("USD", hades.currency)
        assertEquals("US", hades.country)
        val h = hades.hits.first()
        assertEquals(5972, h.prodId); assertEquals("Hades", h.name); assertEquals("Steam", h.platform)
        assertEquals(listOf("worldwide"), h.countries)
        assertFalse("has_stock 0 is out of stock", h.inStock)
        assertEquals(20.94, h.amount, 0.001); assertEquals("$20.94", h.priceText)
        assertEquals("hades-pc-mac-game-steam", h.seoName); assertEquals(1670573156L, h.updatedAt)
        assertTrue(hades.hits.first { it.prodId == 1156 }.isDlc)
        assertTrue(hades.hits.first { it.prodId == 14938 }.inStock)
        val us = hogwarts.hits.first { it.prodId == 17865 }
        assertEquals(listOf("US", "CA"), us.countries); assertEquals("US & CA", us.region)
        assertEquals(18, souls.hits.size)
    }

    @Test fun cloudflarePagesAreCouldntCheckNotNothingFound() {
        assertEquals(InstantGaming.Parsed.Blocked, InstantGaming.parse(CHALLENGE, 403))
        assertEquals(InstantGaming.Parsed.Blocked, InstantGaming.parse(CHALLENGE, 200))
        assertEquals(InstantGaming.Parsed.Blocked, InstantGaming.parse(BLOCK, 200))
        assertEquals(InstantGaming.Parsed.Blocked, InstantGaming.parse("", 503))
        assertEquals(InstantGaming.Parsed.Unreadable, InstantGaming.parse("<html><body>Maintenance</body></html>", 200))
        assertEquals(InstantGaming.Parsed.Unreadable, InstantGaming.parse(fixture("ig_search_hades.html").take(1200), 200))
        // A normal page also loads Cloudflare's script: it still reads as results.
        val normal = fixture("ig_search_hades.html").replace("</head>", "<script src=\"/cdn-cgi/challenge-platform/scripts/jsd/main.js\"></script></head>")
        assertTrue(InstantGaming.parse(normal) is InstantGaming.Parsed.Ok)
        // Another script naming the results first doesn't confuse it.
        val mentioned = fixture("ig_search_hades.html").replace("<head>", "<head><script>if (window.searchResults && window.searchResults.hits) {}</script>")
        assertEquals(7, (InstantGaming.parse(mentioned) as InstantGaming.Parsed.Ok).page.hits.size)
        val r = InstantGaming.result(InstantGaming.parse(BLOCK), "Hades", false, NOW)
        assertEquals(Status.BLOCKED, r.status); assertNull(InstantGaming.line(r, 2499))
    }

    @Test fun foldsTitlesForComparing() {
        assertEquals("dark souls 3", InstantGaming.normalize("DARK SOULS™ III"))
        assertEquals(InstantGaming.normalize("Dark Souls 3: The Ringed City"), InstantGaming.normalize("DARK SOULS™ III - The Ringed City™"))
        assertEquals(InstantGaming.normalize("Pokemon Legends"), InstantGaming.normalize("Pokémon® Legends"))
        assertEquals(InstantGaming.normalize("Witcher 3 Wild Hunt"), InstantGaming.normalize("The Witcher® 3: Wild Hunt"))
        assertEquals(InstantGaming.normalize("Baldur's Gate 3"), InstantGaming.normalize("Baldurs Gate III"))
        assertEquals(InstantGaming.normalize("Might and Magic"), InstantGaming.normalize("Might & Magic"))
        assertEquals(InstantGaming.normalize("Cyberpunk 2077"), InstantGaming.normalize("Cyberpunk 2077 Standard Edition"))
        assertEquals(InstantGaming.normalize("Fallout 4 GOTY"), InstantGaming.normalize("Fallout 4: Game of the Year Edition").removeSuffix(" edition"))
        assertFalse(InstantGaming.normalize("Hades") == InstantGaming.normalize("Hades II"))
        assertFalse(InstantGaming.normalize("Hogwarts Legacy") == InstantGaming.normalize("Hogwarts Legacy Deluxe Edition"))
        assertEquals("DARK SOULS III", InstantGaming.searchTerm("DARK SOULS™ III"))
    }

    @Test fun matchesTheSameSteamGameOnly() {
        // Hades: the Steam listing, out of stock; never Hades II or Hadean Tactics.
        val h = InstantGaming.match(hades.hits, "Hades", false)!!
        assertEquals(5972, h.prodId); assertFalse(h.inStock)
        // Hades II: the Steam key, not the Microsoft Store one.
        assertEquals(13290, InstantGaming.match(hades.hits, "Hades II", false)!!.prodId)
        assertNull("not sold there", InstantGaming.match(hades.hits, "Hades III", false))
        // ™ and roman numerals; the cheapest usable in-stock key (worldwide $24.83 beats US-only $28.74); not Deluxe, Remastered or the season pass.
        assertEquals(857, InstantGaming.match(souls.hits, "DARK SOULS™ III", false)!!.prodId)
        assertEquals(857, InstantGaming.match(souls.hits, "DARK SOULS™ III", null)!!.prodId)
        assertEquals(2060, InstantGaming.match(souls.hits, "DARK SOULS™ III Deluxe Edition", false)!!.prodId)
        // DLC only when the Steam item is DLC.
        assertEquals(4386, InstantGaming.match(souls.hits, "DARK SOULS™ III - The Ringed City™", true)!!.prodId)
        assertNull(InstantGaming.match(souls.hits, "DARK SOULS™ III - The Ringed City™", false))
        assertEquals("not known: the name decides", 1304, InstantGaming.match(souls.hits, "DARK SOULS™ III: Season Pass", null)!!.prodId)
        assertNull("Ubisoft Connect, not Steam", InstantGaming.match(hades.hits, "Might & Magic: Heroes VI - Shades of Darkness", true))
    }

    @Test fun regionalKeysOnlyWhereTheyWork() {
        // "Europe & US & Canada" lists US: the cheapest in-stock key for a US visitor.
        assertEquals(7072, InstantGaming.match(hogwarts.hits, "Hogwarts Legacy", false)!!.prodId)
        assertEquals(7072, InstantGaming.match(hogwarts.hits, "Hogwarts Legacy", false, "CA")!!.prodId)
        // That key isn't for the UK (GB isn't on its list), the US & CA ones neither, and the Xbox keys don't count.
        assertNull(InstantGaming.match(hogwarts.hits, "Hogwarts Legacy", false, "GB"))
        assertNull(InstantGaming.match(hogwarts.hits, "Hogwarts Legacy", false, "JP"))
        // Deluxe: the in-stock US & CA key, not the out-of-stock one; and never the sequel.
        assertEquals(17866, InstantGaming.match(hogwarts.hits, "Hogwarts Legacy Deluxe Edition", false)!!.prodId)
        assertNull(InstantGaming.match(hogwarts.hits, "Hogwarts Legacy 3", false))
        assertEquals(17566, InstantGaming.match(hogwarts.hits, "Hogwarts Legacy 2", false)!!.prodId)
        // Listings with only a region name.
        val base = hades.hits.first()
        assertFalse(InstantGaming.usableIn(base.copy(countries = emptyList(), region = "EU"), "US"))
        assertFalse(InstantGaming.usableIn(base.copy(countries = emptyList(), region = "Europe"), "US"))
        assertTrue(InstantGaming.usableIn(base.copy(countries = emptyList(), region = "North America"), "US"))
        assertTrue(InstantGaming.usableIn(base.copy(countries = emptyList(), region = "Worldwide"), "US"))
        assertTrue(InstantGaming.usableIn(base.copy(countries = listOf("us")), "US"))
        assertFalse(InstantGaming.usableIn(base.copy(countries = listOf("DE", "FR")), "US"))
        // Gift cards never.
        assertNull(InstantGaming.match(listOf(base.copy(isPrepaid = true)), "Hades", false))
    }

    @Test fun pricesSavingsAndCurrencies() {
        val ds = InstantGaming.result(InstantGaming.Parsed.Ok(souls), "DARK SOULS™ III", false, NOW)
        assertEquals(Status.FOUND, ds.status)
        val o = ds.offer!!
        assertEquals(2483, o.cents); assertEquals("$24.83", o.priceText); assertTrue(o.inStock)
        assertEquals("https://www.instant-gaming.com/en/857-buy-${o.seoName}/", InstantGaming.productUrl(o))
        assertEquals(InstantGaming.Compare(1516, 38), InstantGaming.compare(o, 3999))
        assertEquals("🔑 Instant Gaming: $24.83 · saves $15.16", InstantGaming.line(ds, 3999))
        assertEquals("🔑 Instant Gaming: $24.83 · Steam is cheaper", InstantGaming.line(ds, 1999))
        assertEquals("🔑 Instant Gaming: $24.83 · about the same as Steam", InstantGaming.line(ds, 2490))
        assertEquals("unknown Steam price: no comparison", "🔑 Instant Gaming: $24.83", InstantGaming.line(ds, 0))
        // Out of stock says so, and claims nothing.
        val hd = InstantGaming.result(InstantGaming.Parsed.Ok(hades), "Hades", false, NOW)
        assertFalse(hd.offer!!.inStock); assertNull(InstantGaming.compare(hd.offer!!, 2499))
        assertEquals("🔑 Instant Gaming: out of stock", InstantGaming.line(hd, 2499))
        // A euro page: the price shows as it is, never compared with Steam's dollars.
        val eur = page("ig_search_hades_eur.html")
        assertEquals("EUR", eur.currency)
        val tactics = InstantGaming.result(InstantGaming.Parsed.Ok(eur), "Hadean Tactics", false, NOW)
        assertNull(tactics.offer!!.cents); assertEquals("2.39 €", tactics.offer!!.priceText)
        assertEquals("🔑 Instant Gaming: 2.39 €", InstantGaming.line(tactics, 1999))
        // A page that doesn't say its currency isn't compared either ("$" is also Canada's and Australia's).
        val unsure = InstantGaming.result(InstantGaming.Parsed.Ok(souls.copy(currency = null)), "DARK SOULS™ III", false, NOW)
        assertEquals("🔑 Instant Gaming: $24.83", InstantGaming.line(unsure, 3999))
        // Not found: nothing to say on a card.
        val none = InstantGaming.result(InstantGaming.Parsed.Ok(hades), "Celeste", false, NOW)
        assertEquals(Status.NOT_FOUND, none.status); assertNull(InstantGaming.line(none, 1999))
        assertTrue(InstantGaming.fresh(none, NOW + 23 * 3600)); assertFalse(InstantGaming.fresh(none, NOW + 25 * 3600))
        assertFalse(InstantGaming.fresh(InstantGaming.Result(Status.BLOCKED, null, NOW), NOW + 4 * 3600))
    }

    @Test fun onlyOpensInstantGamingWebPages() {
        assertTrue(InstantGaming.safeUrl("https://www.instant-gaming.com/en/857-buy-dark-souls-3/"))
        assertTrue(InstantGaming.safeUrl(InstantGaming.searchUrl("DARK SOULS™ III")))
        assertEquals("https://www.instant-gaming.com/en/search/?q=DARK+SOULS+III&currency=USD", InstantGaming.searchUrl("DARK SOULS™ III"))
        assertFalse(InstantGaming.safeUrl("javascript:alert(1)"))
        assertFalse(InstantGaming.safeUrl("intent://www.instant-gaming.com/#Intent;end"))
        assertFalse(InstantGaming.safeUrl("https://instant-gaming.com.evil.example/"))
        assertFalse(InstantGaming.safeUrl("https://evil.example/?www.instant-gaming.com"))
    }

    // ------------------------------------------------------------------ the store, with a fake network

    private class Fake(var body: String = "", var code: Int = 200, val delayMs: Long = 0) {
        val seen = java.util.Collections.synchronizedList(ArrayList<okhttp3.Request>())
        val running = java.util.concurrent.atomic.AtomicInteger()
        val most = java.util.concurrent.atomic.AtomicInteger()
        val http: OkHttpClient = OkHttpClient.Builder().addInterceptor { chain ->
            seen += chain.request()
            val n = running.incrementAndGet(); most.accumulateAndGet(n) { a, b -> maxOf(a, b) }
            try { if (delayMs > 0) Thread.sleep(delayMs) } finally { running.decrementAndGet() }
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("OK")
                .body(body.toResponseBody("text/html; charset=utf-8".toMediaType())).build()
        }.build()
    }

    private fun db() = Db(ApplicationProvider.getApplicationContext(), null)

    @Test fun askingNeverSendsTheSteamKeyOrACookie() = runBlocking {
        val db = db()
        db.set("steam_key", "SECRET-KEY"); db.set("store_connected", true)
        val fake = Fake(fixture("ig_search_darksouls3.html"))
        val r = InstantGamingStore(db, fake.http).lookup(374320, "DARK SOULS™ III", NOW)!!
        assertEquals(Status.FOUND, r.status); assertEquals(857, r.offer!!.prodId)
        val req = fake.seen.single()
        assertEquals("www.instant-gaming.com", req.url.host); assertEquals("https", req.url.scheme)
        assertEquals("/en/search/", req.url.encodedPath)
        assertEquals("DARK SOULS III", req.url.queryParameter("q")); assertEquals("USD", req.url.queryParameter("currency"))
        assertEquals(setOf("q", "currency"), req.url.queryParameterNames)
        assertNull(req.header("Cookie")); assertNull(req.header("Authorization"))
        assertTrue(req.header("User-Agent")!!.contains("Mobile"))
        assertFalse(req.url.toString().contains("SECRET")); assertFalse(req.headers.toString().contains("SECRET"))
        assertFalse(req.url.toString().contains("374320"))
    }

    @Test fun remembersForADayAndStopsWhenTurnedOff() = runBlocking {
        val db = db()
        val fake = Fake(fixture("ig_search_hades.html"))
        val store = InstantGamingStore(db, fake.http)
        assertTrue("on by default", store.enabled)
        assertEquals(Status.FOUND, store.lookup(1145360, "Hades", NOW)!!.status)
        assertEquals(Status.FOUND, store.lookup(1145360, "Hades", NOW + 3600)!!.status)
        assertEquals("a fresh answer is reused", 1, fake.seen.size)
        assertEquals(5972, InstantGamingStore(db).cached(1145360)!!.offer!!.prodId)
        store.lookup(1145360, "Hades", NOW + 25 * 3600)
        assertEquals("a day later it looks again", 2, fake.seen.size)
        // Not sold there: remembered too (no asking again on every visit).
        assertEquals(Status.NOT_FOUND, store.lookup(504230, "Celeste", NOW)!!.status)
        store.lookup(504230, "Celeste", NOW + 60); assertEquals(3, fake.seen.size)
        // The backup never carries the price cache.
        assertFalse(Backup.export(db).contains(InstantGamingStore.CACHE))
        store.enabled = false
        assertNull(store.lookup(292030, "The Witcher 3", NOW)); assertEquals("off: nothing is asked", 3, fake.seen.size)
        assertNull("off: the remembered prices go", store.cached(1145360))
    }

    @Test fun cloudflareMeansCouldntCheckAndAPause() = runBlocking {
        val db = db()
        val fake = Fake(CHALLENGE, 403)
        val store = InstantGamingStore(db, fake.http)
        assertEquals(Status.BLOCKED, store.lookup(1145360, "Hades", NOW)!!.status)
        assertEquals("other games wait out the pause", Status.BLOCKED, store.lookup(374320, "DARK SOULS™ III", NOW)!!.status)
        assertEquals(1, fake.seen.size)
        assertEquals(Status.BLOCKED, store.cached(1145360)!!.status)
        InstantGamingStore.resetForTests()
        fake.body = fixture("ig_search_hades.html"); fake.code = 200
        assertEquals("tried again after a few hours", Status.FOUND, store.lookup(1145360, "Hades", NOW + 4 * 3600)!!.status)
    }

    @Test fun twoAtATimeAndOneLookPerGame() = runBlocking {
        val db = db()
        val fake = Fake(fixture("ig_search_hades.html"), delayMs = 150)
        val store = InstantGamingStore(db, fake.http)
        val ids = listOf(1, 2, 3, 4, 5)
        (ids + ids).map { id -> async(Dispatchers.IO) { store.lookup(id, "Game $id", NOW) } }.awaitAll().forEach { assertNotNull(it) }
        assertTrue("at most two at once (was ${fake.most.get()})", fake.most.get() <= 2)
        assertEquals("each game asked once", ids.size, fake.seen.size)
    }
}
