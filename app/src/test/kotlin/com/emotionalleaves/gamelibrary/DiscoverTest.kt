package com.emotionalleaves.gamelibrary

import com.emotionalleaves.gamelibrary.data.CloudParse
import com.emotionalleaves.gamelibrary.data.RecsParse
import com.emotionalleaves.gamelibrary.data.StoreHit
import com.emotionalleaves.gamelibrary.data.Taste
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Fixtures are real responses captured on 2 Dec 2026 (NVIDIA list, Steam curator page, Steam store search). */
class DiscoverTest {
    @Test fun geforceNowListMapsSteamIds() {
        val m = CloudParse.geforceNow(fixture("gfn_sample.json"))
        assertTrue(m.size >= 20)
        assertEquals(1358020, m.keys.first())               // "41 Hours" -> store.steampowered.com/app/1358020
        assertTrue(m.values.all { it > 0 })
        assertTrue(CloudParse.geforceNow("not json").isEmpty())
    }

    @Test fun boosteroidCuratorPage() {
        val html = fixture("curator_sample.html")
        val json = kotlinx.serialization.json.JsonObject(mapOf("success" to kotlinx.serialization.json.JsonPrimitive(1),
            "results_html" to kotlinx.serialization.json.JsonPrimitive(html), "total_count" to kotlinx.serialization.json.JsonPrimitive(731))).toString()
        val (ids, total) = CloudParse.curator(json)
        assertEquals(731, total)
        assertTrue(ids.size >= 10)
        assertEquals(2457220, ids.first())
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test fun storeSearchRows() {
        val hits = RecsParse.search(fixture("search_sample.html"))
        assertTrue(hits.size >= 15)
        val vs = hits.first()
        assertEquals(1794680, vs.appid); assertEquals("Vampire Survivors", vs.name)
        assertEquals(98, vs.reviewPct); assertEquals(129292, vs.reviews)
        assertEquals(499, vs.priceCents); assertEquals("$4.99", vs.priceText)
        assertEquals(listOf(42804, 4885, 3959, 3964, 12686, 3871, 492), vs.tagIds)
    }

    @Test fun tasteRanksMatchesAndSkipsOwnedHiddenAndPoor() {
        val w = Taste.weights(listOf(
            Taste.Owned(listOf("Roguelike", "Pixel Graphics", "Action"), 3000, 5, "Finished"),
            Taste.Owned(listOf("Horror", "Survival Horror"), 600, null, "Not for me"),
        ))
        assertTrue(w.getValue("Roguelike") > 0); assertTrue(w.getValue("Horror") < 0)
        assertEquals(listOf("Roguelike", "Pixel Graphics"), Taste.topTags(w))
        val names = mapOf(1 to "Roguelike", 2 to "Pixel Graphics", 3 to "Horror")
        fun hit(id: Int, tags: List<Int>, pct: Int = 95, n: Int = 5000) = StoreHit(id, "G$id", tags, pct, n, 999, 0, "$9.99", "")
        val ranked = Taste.rank(listOf(hit(10, listOf(1, 2)), hit(11, listOf(3)), hit(12, listOf(1), pct = 50), hit(13, listOf(1, 2)), hit(14, listOf(1), n = 20)),
            w, names, owned = setOf(13), hidden = emptySet())
        assertEquals(listOf(10), ranked.map { it.hit.appid })
        assertEquals(listOf("Roguelike", "Pixel Graphics"), ranked.first().because)
        assertFalse(Taste.rank(listOf(hit(10, listOf(1))), w, names, emptySet(), hidden = setOf(10)).any())
    }

    @Test fun storePricesAndWishlist() {
        val items = RecsParse.storeItemsDetailed(fixture("getitems_prices.json"))
        assertEquals(listOf(1942280, 2379780, 1145360), items.map { it.appid })
        assertEquals("$4.99", items[0].priceText); assertEquals(499, items[0].priceCents)
        assertTrue(items[0].reviews > 1000 && items[0].reviewPct > 80)
        assertEquals(listOf(10, 20), com.emotionalleaves.gamelibrary.data.StoreParse.wishlist("""{"rgWishlist":[10,20],"rgOwnedApps":[1]}"""))
        assertEquals(listOf(30), com.emotionalleaves.gamelibrary.data.StoreParse.wishlist("""{"rgWishlist":[{"appid":30,"priority":1}]}"""))
    }

    @Test fun screenshotsAndTrailers() {
        val m = com.emotionalleaves.gamelibrary.data.SteamParse.media(1145360, com.emotionalleaves.gamelibrary.data.SteamParse.parse(fixture("appdetails_hades_full.json")))
        assertEquals(11, m.shots.size)
        assertTrue(m.shots[0].second.contains("1920x1080"))
        assertEquals(3, m.trailers.size)
        assertTrue(m.trailers[0].third.endsWith(".m3u8") || m.trailers[0].third.contains("hls"))
    }

    @Test fun achievementRarity() {
        val p = com.emotionalleaves.gamelibrary.data.SteamParse.globalPercents(com.emotionalleaves.gamelibrary.data.SteamParse.parse(fixture("global_ach_hades.json")))
        assertTrue(p.size > 30)
        assertTrue(p.getValue("AchClearTartarus") in 50f..100f)
    }

    @Test fun friendsListAndWhoIsPlaying() {
        val list = com.emotionalleaves.gamelibrary.data.SteamParse.parse("""{"friendslist":{"friends":[
            {"steamid":"76561190000000001","relationship":"friend","friend_since":1500000000},
            {"steamid":"76561190000000002","relationship":"friend","friend_since":1600000000}]}}""")
        assertEquals(listOf("76561190000000001", "76561190000000002"), com.emotionalleaves.gamelibrary.data.SteamParse.friendIds(list))
        val sum = com.emotionalleaves.gamelibrary.data.SteamParse.parse("""{"response":{"players":[
            {"steamid":"76561190000000001","personaname":"Ari","avatarfull":"https://a/1.jpg","personastate":1,"gameid":"1145360","gameextrainfo":"Hades","lastlogoff":1700000000},
            {"steamid":"76561190000000002","personaname":"Bo","avatarfull":"https://a/2.jpg","personastate":0,"lastlogoff":1700000001}]}}""")
        val fr = com.emotionalleaves.gamelibrary.data.SteamParse.friends(sum)
        assertEquals(2, fr.size)
        assertTrue(fr[0].playing); assertEquals(1145360, fr[0].gameId); assertEquals("Hades", fr[0].gameName)
        assertFalse(fr[1].playing); assertFalse(fr[1].online)
        assertTrue(com.emotionalleaves.gamelibrary.data.SteamParse.friendIds(com.emotionalleaves.gamelibrary.data.SteamParse.parse("{}")).isEmpty())
    }

    @Test fun steamSpyGameLength() {
        val SP = com.emotionalleaves.gamelibrary.data.SteamParse
        assertEquals(3243 to 5279, SP.spyLength(SP.parse(javaClass.classLoader!!.getResource("real_steamspy_1091500.json")!!.readText())))
        assertEquals(null, SP.spyLength(SP.parse("""{"appid":1,"median_forever":0,"average_forever":0}""")))
        val g = com.emotionalleaves.gamelibrary.domain.GameView(5, "Long", 0, 0, "Games", "Arcade & Casual")
        com.emotionalleaves.gamelibrary.domain.Logic.lengthHints = mapOf(5 to 3000)
        assertFalse("known long games aren't short, whatever the genre", com.emotionalleaves.gamelibrary.domain.Logic.isShort(g))
        com.emotionalleaves.gamelibrary.domain.Logic.lengthHints = mapOf(5 to 120)
        assertTrue(com.emotionalleaves.gamelibrary.domain.Logic.isShort(g))
        com.emotionalleaves.gamelibrary.domain.Logic.lengthHints = emptyMap()
    }
}
