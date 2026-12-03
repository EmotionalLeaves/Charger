package com.emotionalleaves.gamelibrary

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.emotionalleaves.gamelibrary.data.Db
import com.emotionalleaves.gamelibrary.data.NewsStore
import com.emotionalleaves.gamelibrary.data.Repo
import com.emotionalleaves.gamelibrary.data.SteamClient
import com.emotionalleaves.gamelibrary.data.SteamParse
import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.News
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
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Game news: parsing real (trimmed) Steam answers, sorting posts, choosing what to surface, and storage. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class NewsTest {
    // Trimmed from real GetNewsForApp answers (Hades 1145360 without a feed filter, Valheim 892970 with
    // feeds=steam_community_announcements, and one Valheim post without maxlength, so its BBCode is still in).
    private val HADES = """{"appnews": {"appid": 1145360, "newsitems": [{"gid": "1849827110444301", "title": "New Hades Merchandise!", "url": "https://steamstore-a.akamaihd.net/news/externalpost/steam_community_announcements/1849827110444301", "is_external_url": true, "author": "kid_zomb", "contents": "Just in time for the holidays, we have a fresh batch of new Hades and Hades II merchandise available at Fangamer! Here's the latest: Regions of the Underworld Poster {STEAM_CLAN_IMAGE}/43315153/9a34c5cc606f196b2c47bda595f056ef4c26e8f7.png Behold the Underworld", "feedlabel": "Community Announcements", "date": 1795480920, "feedname": "steam_community_announcements", "feed_type": 1, "appid": 1145360}, {"gid": "1835236783574995", "title": "Watch the Hades Orchestral Concert, Live from London!", "url": "https://steamstore-a.akamaihd.net/news/externalpost/steam_community_announcements/1835236783574995", "is_external_url": true, "author": "kid_zomb", "contents": "Update: The full video of this one-time-only performance is now available! On June 27 at London's Royal Festival Hall, our composer and audio director Darren Korb will be joined by his fellow Hades vocalists and conductor Austin Wintory in a one-time-only orch", "feedlabel": "Community Announcements", "date": 1781628906, "feedname": "steam_community_announcements", "feed_type": 1, "appid": 1145360, "tags": ["mod_reviewed", "ModAct_1691520782_1781634192_0", "mod_require_rereview"]}, {"gid": "1832065502812395", "title": "As well as adding all of Hades 1 into Hades 2, the Zagreus' Journey mod now brings new boons, story beats, and more", "url": "https://steamstore-a.akamaihd.net/news/externalpost/rps/1832065502812395", "is_external_url": true, "author": "", "contents": "When Mark wrote about Zagreus' Journey <a href=\"https://www.rockpapershotgun.com/hades-2s-melinoe-can-now-run-through-zagreus-underworld-escape-from-the-original-hades-thanks-to-modders\">back in December</a>, the mod was already well on its way to completing i", "feedlabel": "Rock, Paper, Shotgun", "date": 1778160600, "feedname": "rps", "feed_type": 0, "appid": 1145350}, {"gid": "1811772772248756", "title": "Hades II v1.0 Is Now Available!", "url": "https://steamstore-a.akamaihd.net/news/externalpost/steam_community_announcements/1811772772248756", "is_external_url": true, "author": "kid_zomb", "contents": "We couldn't possibly be more excited to announce that we've completed the Early Access development of Hades II, and officially launched v1.0 of the game!! Whether you've been playing all through Early Access or this will be your very first foray into our take ", "feedlabel": "Community Announcements", "date": 1758816693, "feedname": "steam_community_announcements", "feed_type": 1, "appid": 1145360}, {"gid": "1811138915360357", "title": "Hades: It's the Five-Year Anniversary!", "url": "https://steamstore-a.akamaihd.net/news/externalpost/steam_community_announcements/1811138915360357", "is_external_url": true, "author": "kid_zomb", "contents": "Five years have flown by since the v1.0 launch of Hades, our studio's fourth game! It went on to earn more than 70 Game of the Year awards, exceeding our wildest expectations. We're now just days away from launching our first-ever sequel that we've been workin", "feedlabel": "Community Announcements", "date": 1758118037, "feedname": "steam_community_announcements", "feed_type": 1, "appid": 1145360}], "count": 5}}"""

    private val VALHEIM = """{"appnews": {"appid": 892970, "newsitems": [{"gid": "1850460852999237", "title": "Hotfix 1.0.32", "url": "https://steamstore-a.akamaihd.net/news/externalpost/steam_community_announcements/1850460852999237", "is_external_url": true, "author": "IronMontilyet", "contents": "We've noticed some issues with alt-biomes, where Peaceful Meadows suddenly turned into Dark Meadows. This was obviously not ideal, so this hotfix should put things back the way they were. Please note: This patch is network compatible with 1.0.30 and later, so ", "feedlabel": "Community Announcements", "date": 1796050350, "feedname": "steam_community_announcements", "feed_type": 1, "appid": 892970, "tags": ["patchnotes"]}, {"gid": "1850460852985647", "title": "Hotfix 1.0.31", "url": "https://steamstore-a.akamaihd.net/news/externalpost/steam_community_announcements/1850460852985647", "is_external_url": true, "author": "IronMontilyet", "contents": "Hello vikings! Unfortunately yesterday's patch made two achievements unable to be unlocked, so we have a hotfix for you today to get that sorted. We also just wanted to let you know that we're not done with the adjustments to the Forge of Potential yet, and th", "feedlabel": "Community Announcements", "date": 1795701986, "feedname": "steam_community_announcements", "feed_type": 1, "appid": 892970, "tags": ["patchnotes"]}, {"gid": "1850460852981078", "title": "Vote For Valheim in the Steam Awards!", "url": "https://steamstore-a.akamaihd.net/news/externalpost/steam_community_announcements/1850460852981078", "is_external_url": true, "author": "IronMontilyet", "contents": "We hope you would like to do us the honour of nominating us in this year's Steam Awards! You are, as always, free and encouraged to nominate us for whichever categories you want, but we would like to direct some special attention to the Better With Friends cat", "feedlabel": "Community Announcements", "date": 1795611090, "feedname": "steam_community_announcements", "feed_type": 1, "appid": 892970, "tags": ["steam_award_nomination_request", "mod_hide_library_overview"]}, {"gid": "1850460852980500", "title": "Patch 1.0.30", "url": "https://steamstore-a.akamaihd.net/news/externalpost/steam_community_announcements/1850460852980500", "is_external_url": true, "author": "IronMontilyet", "contents": "It's time for a patch! This one features a bunch of fixes and improvements, including some long-awaited tweaks to the Forge of Potential. Please let us know what you think, and stay safe out there in the tenth world! Please note: This patch will affect crosspl", "feedlabel": "Community Announcements", "date": 1795600170, "feedname": "steam_community_announcements", "feed_type": 1, "appid": 892970, "tags": ["patchnotes"]}], "count": 4}}"""

    private val VALHEIM_RAW = """{"appnews": {"appid": 892970, "newsitems": [{"gid": "1850460852999237", "title": "Hotfix 1.0.32", "url": "https://steamstore-a.akamaihd.net/news/externalpost/steam_community_announcements/1850460852999237", "is_external_url": true, "author": "IronMontilyet", "contents": "We've noticed some issues with alt-biomes, where Peaceful Meadows suddenly turned into Dark Meadows. This was obviously not ideal, so this hotfix should put things back the way they were.\n\n[b]Please note: This patch is network compatible with 1.0.30 and later, so while console platforms might take some additional time to update to 1.0.32, you should still be able to access crossplay.[/b]\n\n\n[h3]Patch Notes:[/h3]\n* Peaceful Meadows and Dark Meadows are back in their previous places\n* (Xbox only) Fixed a crash occurri", "feedlabel": "Community Announcements", "date": 1796050350, "feedname": "steam_community_announcements", "feed_type": 1, "appid": 892970, "tags": ["patchnotes"]}], "count": 1}}"""

    private val NOW = 1796271903L   // 2 Dec 2026
    private val DAY = 86_400L

    private fun game(appid: Int, name: String, status: String? = null, playtime: Int = 600, lastPlayed: Long = NOW - 2 * DAY, root: String = "Games") =
        GameView(appid, name, playtime, lastPlayed, root, "RPGs", status)

    @Test fun keepsOnlyTheDevelopersOwnPostsForThatGame() {
        val items = News.parse(SteamParse.parse(HADES), 1145360)
        // The press article and the post that belongs to Hades II (1145350) are left out.
        assertEquals(listOf("New Hades Merchandise!", "Watch the Hades Orchestral Concert, Live from London!", "Hades II v1.0 Is Now Available!",
            "Hades: It's the Five-Year Anniversary!"), items.map { it.title })
        assertTrue(items.all { it.appid == 1145360 && it.url.startsWith("https://") })
        assertEquals(items.sortedByDescending { it.at }, items)
        assertEquals(1795480920L, items[0].at)
        assertEquals(emptyList<News.Item>(), News.parse(SteamParse.parse(HADES), 1145350))
        assertTrue("no news list is a failed answer", runCatching { News.parse(SteamParse.parse("{}"), 1) }.isFailure)
        assertTrue(runCatching { News.parse(null, 1) }.isFailure)
    }

    @Test fun sortsPostsIntoBigUpdatesEventsAndTheRest() {
        val hades = News.parse(SteamParse.parse(HADES), 1145360).associate { it.title to it.kind }
        assertEquals(News.Kind.OTHER, hades["New Hades Merchandise!"])
        assertEquals(News.Kind.EVENT, hades["Watch the Hades Orchestral Concert, Live from London!"])
        assertEquals(News.Kind.BIG, hades["Hades II v1.0 Is Now Available!"])
        assertEquals(News.Kind.EVENT, hades["Hades: It's the Five-Year Anniversary!"])
        val valheim = News.parse(SteamParse.parse(VALHEIM), 892970).associate { it.title to it.kind }
        assertEquals(News.Kind.BIG, valheim["Patch 1.0.30"])               // tagged patchnotes
        assertEquals(News.Kind.OTHER, valheim["Hotfix 1.0.32"])            // a quick hotfix isn't news to come back for
        assertEquals(News.Kind.OTHER, valheim["Vote For Valheim in the Steam Awards!"])
        assertEquals(News.Kind.BIG, News.classify("The Winter Update is here"))
        assertEquals(News.Kind.BIG, News.classify("Version 1.7 out now"))
        assertEquals(News.Kind.BIG, News.classify("New DLC: Ashes of the Sea"))
        assertEquals("newsletters aren't updates", News.Kind.OTHER, News.classify("Community Update #36"))
        assertEquals(News.Kind.OTHER, News.classify("Dev Diary: the road to 1.0", listOf("patchnotes")))
        assertEquals(News.Kind.OTHER, News.classify("Anniversary Sale – 75% off!"))
        assertEquals(News.Kind.OTHER, News.classify("Summer Sale + Update 1.2"))
        assertEquals(News.Kind.OTHER, News.classify("Limited-time event ends Sunday!"))
        val dropped = game(1, "D", "Dropped", lastPlayed = NOW - 60 * DAY)
        assertFalse("a dropped game is never invited back", News.comeBack(item("d", 1, 1), dropped, NOW))
        assertEquals(News.Kind.BIG, News.classify("Season 3 begins"))
        assertEquals(News.Kind.BIG, News.classify("Free content drop"))
        assertEquals(News.Kind.BIG, News.classify("A quiet note", listOf("patchnotes")))
        assertEquals(News.Kind.EVENT, News.classify("Halloween festival starts today"))
        assertEquals(News.Kind.OTHER, News.classify("Meet the team"))
        assertEquals(News.Kind.OTHER, News.classify("Bugfix for the bridge"))
    }

    @Test fun previewsAreOneOrTwoPlainSentences() {
        val raw = News.parse(SteamParse.parse(VALHEIM_RAW), 892970).single()
        // A long first sentence is enough on its own; the BBCode below it never shows.
        assertEquals("We've noticed some issues with alt-biomes, where Peaceful Meadows suddenly turned into Dark Meadows.", raw.preview)
        val clean = News.cleanText("[b]Please note:[/b]\n\n[h3]Patch Notes:[/h3]\n* Fixed a crash")
        assertEquals("Please note: Patch Notes: Fixed a crash", clean)
        // Images, placeholders, links and HTML all go; link text stays.
        val p = News.preview("Hello vikings! [img]{STEAM_CLAN_IMAGE}/1/a.png[/img] {STEAM_CLAN_IMAGE}/43315153/9a.png The <b>Ashlands</b> are here &amp; " +
            "[url=https://store.steampowered.com/app/1]open now[/url]. See https://example.com/x for more. A third sentence.")
        assertEquals("The Ashlands are here & open now. See for more.", p)
        // Glued sentences (Steam dropped the line breaks) are split again.
        assertEquals("I hope you are all doing well. My team and I are hard at work on the 1.7 update.",
            News.preview("Hi everyone,I hope you are all doing well. My team and I are hard at work on the 1.7 update. And more!"))
        val hades = News.parse(SteamParse.parse(HADES), 1145360)
        assertEquals("Just in time for the holidays, we have a fresh batch of new Hades and Hades II merchandise available at Fangamer!", hades[0].preview)
        assertFalse(hades[0].preview.contains("STEAM_CLAN"))
        // Long text without a sentence end is cut at a word, with an ellipsis.
        val long = News.preview("word ".repeat(80))
        assertTrue(long, long.endsWith("…") && long.length <= 221)
        assertEquals("", News.preview("[img]x[/img]"))
        hades.forEach { assertTrue(it.preview, it.preview.length <= 221 && "[" !in it.preview && "<" !in it.preview) }
    }

    private fun item(gid: String, appid: Int, daysAgo: Long, kind: News.Kind = News.Kind.BIG) =
        News.Item(gid, appid, "Post $gid", "https://example.com/$gid", NOW - daysAgo * DAY, kind, "")

    @Test fun surfacesAFewRecentPostsAtMostOnePerGame() {
        val hades = game(1145360, "Hades", "Playing")
        val valheim = game(892970, "Valheim", null, lastPlayed = NOW - 60 * DAY)
        val parsed = News.parse(SteamParse.parse(HADES), 1145360) + News.parse(SteamParse.parse(VALHEIM), 892970)
        val s = News.surface(parsed, listOf(hades, valheim), emptySet(), NOW)
        // Hades' recent post is only merchandise and its concert is months old; Valheim's patch is new.
        assertEquals(listOf("Patch 1.0.30"), s.map { it.item.title })
        assertTrue("a big update since you stopped playing", s[0].comeBack)
        assertEquals(s[0], News.todayPick(s))
        assertEquals("A good time to come back to Valheim", News.headline(s[0]))
        // Once seen, it no longer asks for a Today card (it's still listed).
        val seen = News.surface(parsed, listOf(hades, valheim), setOf(s[0].item.gid), NOW)
        assertTrue(seen.single().seen); assertNull(News.todayPick(seen))

        val games = (1..8).map { game(it, "Game $it", "Playing") }
        val items = (1..8).flatMap { a -> listOf(item("$a-big", a, a.toLong()), item("$a-event", a, 0, News.Kind.EVENT), item("$a-old", a, 40)) } +
            item("x", 99, 1)   // not a game you watch
        val many = News.surface(items, games, emptySet(), NOW)
        assertEquals(News.MAX_SURFACED, many.size)
        assertEquals(many.map { it.item.appid }.distinct(), many.map { it.item.appid })
        assertTrue("a big update beats a newer event", many.all { it.item.kind == News.Kind.BIG })
        assertEquals(many.sortedByDescending { it.item.at }, many)
        assertTrue(many.none { it.item.gid.endsWith("-old") })
        // Events are listed but never make a Today card; nor does a big update for a game that's only planned.
        val planned = game(5, "Planned", null, lastPlayed = NOW - 3 * DAY)
        assertNull(News.todayPick(News.surface(listOf(item("e", 1, 1, News.Kind.EVENT), item("p", 5, 1)), listOf(games[0], planned), emptySet(), NOW)))
        // A big update from before you last played isn't a reason to come back.
        val paused = game(7, "Paused", null, lastPlayed = NOW - 45 * DAY)
        assertTrue(News.surface(listOf(item("new", 7, 2)), listOf(paused), emptySet(), NOW).single().comeBack)
        val lately = game(7, "Lately", "Dropped", lastPlayed = NOW - 1 * DAY)
        assertFalse(News.surface(listOf(item("new", 7, 2)), listOf(lately), emptySet(), NOW).single().comeBack)
        for (x in many + s) for (bad in listOf("hurry", "don't miss", "missed", "last chance")) assertFalse((News.headline(x) + News.subline(x)).lowercase().contains(bad))
    }

    @Test fun watchesTheGamesYouCareAboutFirst() {
        val playing = game(1, "Playing", "Playing", lastPlayed = NOW - 90 * DAY)
        val planned = game(2, "Planned", null, playtime = 0, lastPlayed = 0)
        val recent = game(3, "Recent", "Finished", lastPlayed = NOW - 3 * DAY)
        val paused = game(4, "Paused", null, lastPlayed = NOW - 50 * DAY)
        val dropped = game(5, "Dropped", "Dropped", lastPlayed = NOW - 400 * DAY)
        val nope = game(6, "Nope", "Not for me", lastPlayed = NOW - DAY)
        val tool = game(7, "Tool", null, lastPlayed = NOW - DAY, root = com.emotionalleaves.gamelibrary.domain.Genres.ROOT_TOOLS)
        val untouched = game(8, "Untouched", null, playtime = 0, lastPlayed = 0)
        val finishedLongAgo = game(9, "Done", "Finished", lastPlayed = NOW - 100 * DAY)
        val all = listOf(untouched, finishedLongAgo, tool, nope, dropped, paused, recent, planned, playing)
        assertEquals(listOf(1, 2, 3, 4, 5), News.gamesToWatch(all, listOf(2, 6), NOW).map { it.appid })
        assertEquals(listOf(1, 2), News.gamesToWatch(all, listOf(2), NOW, cap = 2).map { it.appid })
        val many = (1..60).map { game(100 + it, "G$it", null, lastPlayed = NOW - it * 3600L) }
        assertEquals(News.MAX_GAMES, News.gamesToWatch(many, emptyList(), NOW).size)
        assertEquals(listOf(2, 3), News.due(listOf(playing, planned, recent), mapOf(1 to NOW - 3600, 3 to NOW - 2 * DAY), NOW))
    }

    @Test fun askingForNewsNeverSendsTheKeyOrACookie() {
        val seen = ArrayList<okhttp3.Request>()
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            seen += chain.request()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(VALHEIM.toResponseBody("application/json".toMediaType())).build()
        }.build()
        val items = SteamClient("SECRET-KEY", http).news(892970)
        assertEquals(4, items.size)
        val r = seen.single()
        assertEquals("api.steampowered.com", r.url.host)
        assertEquals("/ISteamNews/GetNewsForApp/v2/", r.url.encodedPath)
        assertNull(r.url.queryParameter("key"))
        assertFalse(r.url.toString().contains("SECRET"))
        assertNull(r.header("Cookie"))
        assertEquals("892970", r.url.queryParameter("appid"))
        assertEquals(News.OFFICIAL_FEED, r.url.queryParameter("feeds"))
    }

    @Test fun storesEachGamesPostsAndWhatYouveSeen() {
        val db = Db(ApplicationProvider.getApplicationContext(), null)
        val store = NewsStore(db)
        val valheim = News.parse(SteamParse.parse(VALHEIM), 892970)
        store.save(892970, valheim, NOW)
        assertEquals(valheim.take(3), store.forGame(892970))
        assertEquals(NOW, store.checkedAt(892970))
        // A fresh answer replaces the old one (a post the developer removed goes too).
        store.save(892970, valheim.drop(1), NOW + 10)
        assertEquals(valheim.drop(1).take(3), store.forGame(892970))
        assertEquals(valheim.drop(1).map { it.gid }.toSet(), store.since(0).map { it.gid }.toSet())
        // A failed check is retried after a few hours, not straight away.
        store.noteTried(1145360, NOW)
        assertTrue(News.due(listOf(game(1145360, "Hades")), store.checkedAt(), NOW).isEmpty())
        assertTrue(News.due(listOf(game(1145360, "Hades")), store.checkedAt(), NOW + 7 * 3600).isNotEmpty())
        store.markSeen(listOf("a", "b")); store.markSeen(listOf("b", "c"))
        assertEquals(setOf("a", "b", "c"), store.seen())
        store.markSeen((1..400).map { "g$it" })
        assertEquals(News.SEEN_MAX, store.seen().size)
        assertTrue("g400" in store.seen())
    }

    @Test fun refreshChecksWatchedGamesOncePerDay() = runBlocking {
        val calls = java.util.concurrent.atomic.AtomicInteger()
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            calls.incrementAndGet()
            val appid = chain.request().url.queryParameter("appid")!!.toInt()
            val body = if (appid == 892970) VALHEIM else """{"appnews":{"appid":$appid,"newsitems":[],"count":0}}"""
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(body.toResponseBody("application/json".toMediaType())).build()
        }.build()
        val db = Db(ApplicationProvider.getApplicationContext(), null)
        val repo = Repo(db, SteamClient("k", http))
        repo.storeOwned(SteamParse.parse(fixture("owned_games.json")))
        db.exec("INSERT INTO games(appid,name,playtime_forever,playtime_2weeks,rtime_last_played,has_stats,first_seen,last_seen) VALUES(?,?,?,?,?,?,?,?)",
            892970, "Valheim", 900, 0, NOW - 60 * DAY, 0, NOW - 400 * DAY, NOW)
        db.updateUserGame(892970, status = "Backlog")
        repo.reload()
        val watched = repo.news.watch(repo.games.value, repo.plans, NOW).size
        assertTrue(watched >= 1)
        assertEquals(watched, repo.refreshNews(NOW))
        assertEquals(watched, calls.get())
        assertEquals("nothing is due again the same day", 0, repo.refreshNews(NOW + 3600))
        assertEquals(watched, calls.get())
        val surfaced = repo.news.surfaced(repo.games.value, repo.plans, NOW)
        assertEquals(listOf("Patch 1.0.30"), surfaced.map { it.item.title })
        assertNotNull(repo.news.todayPick(repo.games.value, repo.plans, NOW))
        repo.news.markSeen(surfaced.map { it.item.gid })
        assertNull(repo.news.todayPick(repo.games.value, repo.plans, NOW))
    }
}
