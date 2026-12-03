package com.emotionalleaves.gamelibrary

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.emotionalleaves.gamelibrary.data.Backup
import com.emotionalleaves.gamelibrary.data.csv
import com.emotionalleaves.gamelibrary.data.Db
import com.emotionalleaves.gamelibrary.data.Repo
import com.emotionalleaves.gamelibrary.data.SteamParse
import com.emotionalleaves.gamelibrary.domain.Plan
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.emotionalleaves.gamelibrary.domain.Room
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class DataTest {
    private fun repo(): Repo {
        val db = Db(ApplicationProvider.getApplicationContext(), null)
        return Repo(db)
    }

    private fun Repo.withLibrary(): Repo {
        storeOwned(SteamParse.parse(fixture("owned_games.json")))
        runBlocking { reload() }
        return this
    }

    @Test fun storeOwnedLoadsGamesAndSnapshots() {
        val r = repo().withLibrary()
        assertEquals(4, r.games.value.size)
        assertEquals(4L, r.db.long("SELECT COUNT(*) FROM snapshots"))
        // Same data again: no duplicate snapshot rows.
        r.storeOwned(SteamParse.parse(fixture("owned_games.json")))
        assertEquals(4L, r.db.long("SELECT COUNT(*) FROM snapshots"))
    }

    @Test fun companionFindsItsFormOnceAndCanSwitch() {
        val P = com.emotionalleaves.gamelibrary.domain.Pet
        val empty = repo()
        assertEquals("library still loading: nothing decided", P.CLASSIC, empty.petForm(3))
        assertEquals("", empty.db.str("pet_form"))
        val r = repo().withLibrary()
        assertEquals("a Sprout hasn't found its form yet", P.CLASSIC, r.petForm(1))
        assertEquals("", r.db.str("pet_form"))
        assertFalse(r.takePetFormNews())
        val f = r.petForm(2)
        assertEquals(P.formFor(r.games.value), f)
        assertEquals(f, r.db.str("pet_form"))
        assertTrue("announced once", r.takePetFormNews()); assertFalse(r.takePetFormNews())
        assertEquals("kept from then on", f, r.petForm(4))
        assertEquals(f, r.pet().form)
        assertTrue(f in r.pet().earnedForms)
        r.renamePet("Bean", 0, "none", "snug")
        assertEquals("snug", r.petForm(2))
        r.renamePet("Bean", 0, "none", "bogus")
        assertEquals("unknown forms are ignored", "snug", r.petForm(2))
        r.renamePet("Bean", 0, "none")
        assertEquals("snug", r.petForm(2))
    }

    @Test fun xpAwardedOncePerRefAndOrganizeCapped() {
        val p = repo().progress
        assertTrue(p.award("session_done", "s:1") > 0)
        assertEquals(0, p.award("session_done", "s:1"))
        var organize = 0
        repeat(20) { organize += p.award("organize", "o:$it") }
        assertTrue(organize <= com.emotionalleaves.gamelibrary.domain.Gamify.ORGANIZE_DAILY_CAP)
    }

    @Test fun userGameUpdateReturnsPreviousForUndo() {
        val db = repo().db
        db.updateUserGame(1, status = "Playing")
        val before = db.updateUserGame(1, status = "Finished")
        assertEquals("Playing", before.status)
        assertEquals("Finished", db.userGame(1).status)
        db.updateUserGame(1, notes = "left off at boss")
        assertEquals("Finished", db.userGame(1).status)
    }

    @Test fun packsOpenIntoBinderAndThreeCopiesMakeFoil() {
        val r = repo().withLibrary()
        assertNull("no packs yet", r.openPack())
        assertEquals(3, r.starterPacks())
        assertEquals(0, r.starterPacks())
        repeat(3) { assertNotNull(r.openPack(Random(it))) }
        assertNull(r.openPack())
        val cards = r.cards()
        assertTrue(cards.isNotEmpty())
        cards.values.forEach { if (it.copies >= 3) assertTrue(it.foil) }
    }

    @Test fun eachPackCountsOnceAndEmptyLibraryKeepsThePack() {
        val empty = repo()
        empty.db.set("packs_available", 1)
        assertNull(empty.openPack())
        assertEquals("pack kept for later", 1, empty.progress.packsAvailable())
        val r = repo().withLibrary()
        r.db.set("packs_available", 2)
        repeat(2) { assertNotNull(r.openPack(Random(it))) }
        // The Packs screen records each opening (with its rewards); the repo must not log it a second time.
        assertEquals(0, r.db.query("SELECT COUNT(*) FROM activity WHERE kind='pack'") { it.getInt(0) }.first())
    }

    @Test fun friendsWhoOwnAGame() {
        val db = repo().db
        val r = repo()
        r.db.exec("INSERT INTO friends(steamid, name, avatar, synced_at) VALUES('1','Ari','a',0),('2','Bo','b',0),('3','Cy','c',0)")
        r.db.exec("INSERT INTO friend_games(steamid, appid, minutes) VALUES('1',10,30),('2',10,9000),('3',10,0),('1',20,5)")
        val owners = r.friendsWhoOwn(10)
        assertEquals(listOf("Bo", "Ari", "Cy"), owners.map { it.name })
        assertEquals(mapOf(10 to 3, 20 to 1), r.friendOwnCounts(listOf(10, 20, 30)))
        assertEquals("Bo has played 150 h. Ari and 1 more friend own it too.", com.emotionalleaves.gamelibrary.ui.screens.friendOwnersLine(owners))
        assertTrue(db.query("SELECT COUNT(*) FROM friend_games") { it.getInt(0) }.first() >= 0)
    }

    @Test fun bingoPaysEachLineOnce() {
        val r = repo().withLibrary()
        val gm = r.gameMap()
        val b0 = r.progress.bingo(gm)
        assertEquals(9, b0.cells.size)
        assertTrue(b0.done[4])
        val packs0 = r.progress.packsAvailable()
        assertEquals(0, r.progress.claimBingo(gm).packs)
        assertEquals(packs0, r.progress.packsAvailable())
    }

    @Test fun easyWinsAreUnearnedCommonAchievements() {
        val r = repo().withLibrary()
        val appid = r.gameMap().keys.first()
        val detail = """[{"name":"A","achieved":"true","icon":"","at":"1","desc":"","pct":"90"},
            {"name":"B","achieved":"false","icon":"","at":"0","desc":"do b","pct":"70"},
            {"name":"C","achieved":"false","icon":"","at":"0","desc":"","pct":"5"}]"""
        r.db.exec("INSERT INTO achievements(appid,fetched_at,achieved,total,best_seen_pct,detail) VALUES(?,?,?,?,?,?)", appid, 1, 1, 3, 33, detail)
        val w = r.easyWins()
        assertEquals(listOf("B"), w.map { it.ach.name })
        assertEquals(70f, w[0].ach.pct)
        val s = r.achSummary()
        assertEquals(1, s.got); assertEquals(3, s.total); assertEquals(1, s.games); assertEquals(0, s.perfect)
    }

    @Test fun newSteamAchievementsCountOnce() {
        val r = repo().withLibrary()
        val gm = r.gameMap()
        assertEquals(30, r.progress.achievementsUnlocked(413150, 3, 12, "Stardew"))
        assertEquals("same level again pays nothing", 0, r.progress.achievementsUnlocked(413150, 3, 12, "Stardew"))
        assertEquals(100, r.progress.achievementsUnlocked(413150, 40, 52, "Stardew"))
        assertEquals("a repeat is not counted twice", 43, r.progress.totals(gm).achUnlocks)
    }

    @Test fun playCalendarFromSteamSnapshots() {
        val r = repo()
        val z = java.time.ZoneId.systemDefault()
        val today = java.time.LocalDate.of(2026, 12, 2)
        fun at(d: java.time.LocalDate) = d.atTime(20, 0).atZone(z).toEpochSecond()
        r.db.exec("INSERT INTO snapshots(appid,taken_at,playtime_forever) VALUES(1,?,100),(1,?,160),(1,?,190),(2,?,0),(2,?,45)",
            at(today.minusDays(3)), at(today.minusDays(2)), at(today), at(today.minusDays(9)), at(today))
        val cal = r.playCalendar(today = today)
        assertEquals(60, cal[today.minusDays(2)])
        assertEquals(30 + 45, cal[today])
        assertNull("the first snapshot is a baseline", cal[today.minusDays(3)])
    }

    @Test fun adventDoorsOpenOnceAndOnlyWhenUnlocked() {
        val r = repo()
        val d5 = java.time.LocalDate.of(2026, 12, 5)
        assertNull("future door", r.progress.openAdvent(6, d5))
        assertNull("not December", r.progress.openAdvent(1, java.time.LocalDate.of(2026, 11, 30)))
        val packs = r.progress.packsAvailable()
        assertEquals(com.emotionalleaves.gamelibrary.domain.Advent.Gift.Xp(22), r.progress.openAdvent(1, d5))
        assertNull("already open", r.progress.openAdvent(1, d5))
        assertEquals(com.emotionalleaves.gamelibrary.domain.Advent.Gift.Shards(3), r.progress.openAdvent(5, d5))
        assertEquals(3, r.shards())
        r.progress.openAdvent(24, java.time.LocalDate.of(2026, 12, 31))
        assertEquals(packs + 3, r.progress.packsAvailable())
        assertEquals(setOf(1, 5), r.progress.adventOpened(2026) - 24)
        assertEquals(24, com.emotionalleaves.gamelibrary.domain.Advent.LAYOUT.toSet().size)
        assertEquals((1..24).toSet(), com.emotionalleaves.gamelibrary.domain.Advent.LAYOUT.toSet())
    }

    @Test fun lowestPriceNeedsTwoWeeksOfWatching() {
        val r = repo()
        fun hit(c: Int, d: Int) = com.emotionalleaves.gamelibrary.data.StoreHit(7, "X", emptyList(), 90, 1000, c, d, "$", "")
        val t0 = com.emotionalleaves.gamelibrary.data.ProgressStore.now()
        r.db.setJson("price_low", kotlinx.serialization.json.JsonObject(mapOf("7" to kotlinx.serialization.json.JsonPrimitive("1999:${t0 - 20 * 86400}"))))
        assertTrue(r.isLowestSeen(hit(999, 50)))
        assertFalse("not on sale", r.isLowestSeen(hit(999, 0)))
        r.db.setJson("price_low", kotlinx.serialization.json.JsonObject(mapOf("7" to kotlinx.serialization.json.JsonPrimitive("499:${t0 - 20 * 86400}"))))
        assertFalse("seen cheaper before", r.isLowestSeen(hit(999, 50)))
        r.db.setJson("price_low", kotlinx.serialization.json.JsonObject(mapOf("7" to kotlinx.serialization.json.JsonPrimitive("999:${t0 - 3 * 86400}"))))
        assertFalse("not watched long enough", r.isLowestSeen(hit(999, 50)))
    }

    @Test fun priceHistoryRecordsChangesWeeklyAndPrunesOldPoints() {
        val r = repo().withLibrary()
        fun hit(id: Int, c: Int, d: Int) = com.emotionalleaves.gamelibrary.data.StoreHit(id, "X$id", emptyList(), 90, 1000, c, d, "$", "")
        val day = 86400L
        val t0 = com.emotionalleaves.gamelibrary.data.ProgressStore.now() - 40 * day
        fun count(id: Int) = r.db.long("SELECT COUNT(*) FROM prices WHERE appid=?", id)
        r.recordPrices(listOf(hit(7, 1999, 0), hit(8, 0, 0)), t0)
        assertEquals(1L, count(7)); assertEquals("free games aren't kept", 0L, count(8))
        r.recordPrices(listOf(hit(7, 1999, 0)), t0 + 3600)
        assertEquals("same price the same day: nothing new", 1L, count(7))
        r.recordPrices(listOf(hit(7, 999, 50)), t0 + 7200)
        assertEquals("price changed", 2L, count(7))
        r.recordPrices(listOf(hit(7, 999, 50)), t0 + 7200 + day)
        assertEquals("a day later, unchanged: nothing new", 2L, count(7))
        r.recordPrices(listOf(hit(7, 999, 50)), t0 + 7200 + 7 * day)
        assertEquals("a week later", 3L, count(7))
        r.recordPrices(listOf(hit(7, 1999, 0)), t0 + 10 * day)
        assertEquals(listOf(1999, 999, 999, 1999), r.priceHistory(7).map { it.cents })

        // The history now feeds "lowest we've seen" (watched > 2 weeks) and the verdicts.
        val now = t0 + 30 * day
        assertTrue(r.isLowestSeen(hit(7, 899, 55), now))
        assertFalse(r.isLowestSeen(hit(7, 1499, 25), now))
        assertEquals(com.emotionalleaves.gamelibrary.domain.Prices.Kind.WAIT, r.priceVerdicts(listOf(hit(7, 1999, 0)), now)[7]?.kind)
        assertTrue("unknown game: no verdict", r.priceVerdicts(listOf(hit(99, 1999, 0)), now).isEmpty())

        // Points older than ~2 years are forgotten (checked at most once a day).
        r.db.exec("INSERT INTO prices(appid, at, price, discount) VALUES(?,?,?,?)", 7, t0 - 800 * day, 499, 75)
        r.db.set("prices_pruned_at", 0L)
        r.recordPrices(listOf(hit(9, 2999, 0)), t0 + 31 * day)
        assertEquals(4L, count(7)); assertEquals(1L, count(9))
    }

    @Test fun inviteNamesSomethingReal() {
        val r = repo().withLibrary()
        val nov = java.time.LocalDate.of(2026, 11, 20)
        val a = r.gameMap().keys.first()
        r.db.set("today_pick", "$nov:$a")
        r.db.set("packs_available", 0)
        assertTrue(com.emotionalleaves.gamelibrary.notify.Notifier.inviteText(r, nov).first.contains(r.gameMap()[a]!!.name))
        // Waiting packs stay quiet here (the Cards tab counts them): the invitation still names the pick.
        r.db.set("packs_available", 2)
        assertTrue(com.emotionalleaves.gamelibrary.notify.Notifier.inviteText(r, nov).first.contains(r.gameMap()[a]!!.name))
        assertFalse(com.emotionalleaves.gamelibrary.notify.Notifier.inviteText(r, nov).toList().joinToString().contains("waiting"))
        val dec = java.time.LocalDate.of(2026, 12, 4)
        assertTrue(com.emotionalleaves.gamelibrary.notify.Notifier.inviteText(r, dec).first.contains("Door 4"))
    }

    @Test fun achievementTargetToggles() {
        val r = repo()
        val a = com.emotionalleaves.gamelibrary.data.Achievement("Bridge", false, "i", 0, "Fix it", 55f, "BRIDGE")
        assertTrue(r.toggleTarget(10, a))
        assertEquals("BRIDGE", r.target()?.api); assertEquals(55f, r.target()?.pct)
        assertFalse("tapping it again clears it", r.toggleTarget(10, a))
        assertNull(r.target())
        assertNull(r.takeTargetNews())
    }

    @Test fun worldTreasureOncePerDay() {
        val r = repo().withLibrary()
        val d = java.time.LocalDate.of(2026, 12, 9)
        assertNotNull(r.claimTreasure(d))
        assertNull(r.claimTreasure(d))
        assertTrue(r.treasureFound(d))
        assertFalse(r.treasureFound(d.plusDays(1)))
    }

    @Test fun compareWithAFriend() {
        val r = repo().withLibrary()
        val ids = r.gameMap().keys.take(2)
        r.db.exec("INSERT INTO friends(steamid, name, avatar, synced_at) VALUES('9','Ari','a',0)")
        r.db.exec("INSERT INTO friend_games(steamid, appid, minutes) VALUES('9',?,900),('9',?,10),('9',99999,5)", ids[0], ids[1])
        val fl = r.friendList()
        assertEquals(1, fl.size); assertEquals(2, fl[0].shared)
        val c = r.compareWith("9")
        assertEquals(2, c.size)
        assertTrue(c.any { it.first.appid == ids[0] && it.third == 900 })
    }

    @Test fun collectionsKeepOrderAndToggle() {
        val r = repo()
        assertTrue(r.createCollection(" Couch co-op ", 5))
        r.createCollection("Rainy day", null)
        assertEquals(listOf("Couch co-op", "Rainy day"), r.collections().keys.toList())
        assertTrue(r.toggleInCollection("Rainy day", 7))
        assertFalse(r.toggleInCollection("Couch co-op", 5))
        assertEquals(emptyList<Int>(), r.collections()["Couch co-op"])
        r.deleteCollection("Couch co-op")
        assertEquals(listOf(7), r.collections()["Rainy day"])
        assertFalse(r.createCollection("   ", 1))
    }

    @Test fun friendDeckUsesTheirHours() {
        val r = repo().withLibrary()
        val a = r.gameMap().values.first { it.root != com.emotionalleaves.gamelibrary.domain.Genres.ROOT_TOOLS }
        r.db.exec("INSERT INTO friend_games(steamid, appid, minutes) VALUES('9',?,18000),('9',424242,50)", a.appid)
        val f = r.friendFighters("9")
        assertEquals(1, f.size)
        assertEquals(100, f[0][com.emotionalleaves.gamelibrary.domain.Duel.Stat.POWER])
    }

    @Test fun libraryCsvExport() {
        val r = repo().withLibrary()
        r.createCollection("Cosy, \"winter\"", r.gameMap().keys.first())
        val csv = Backup.csv(r)
        val lines = csv.lines()
        assertTrue(lines[0].startsWith("Name,App ID,Genre"))
        assertEquals(r.gameMap().size + 1, lines.size)
        assertTrue(csv.contains("\"Cosy, \"\"winter\"\"\""))
    }

    @Test fun feelGoodHintsNeedTwoCheckIns() {
        val r = repo()
        r.db.exec("INSERT INTO sessions(appid, started_at, planned_min, mood_before, mood_after) VALUES(1,1,15,2,4),(1,2,15,3,4),(2,3,15,2,5),(3,4,15,4,2),(3,5,15,4,3)")
        r.refreshFeelHints()
        assertEquals(1.5f, com.emotionalleaves.gamelibrary.domain.Logic.feelHints[1])
        assertNull("one check-in isn't enough", com.emotionalleaves.gamelibrary.domain.Logic.feelHints[2])
        assertNull("only games that lift your mood", com.emotionalleaves.gamelibrary.domain.Logic.feelHints[3])
        com.emotionalleaves.gamelibrary.domain.Logic.feelHints = emptyMap()
    }

    @Test fun shardsTradeForPacks() {
        val r = repo()
        assertFalse(r.tradeShardsForPack())
        r.db.set("shards_spent", -12)   // 12 spare shards
        val packs = r.progress.packsAvailable()
        assertTrue(r.tradeShardsForPack())
        assertEquals(packs + 1, r.progress.packsAvailable())
        assertEquals(2, r.shards())
        assertFalse(r.tradeShardsForPack())
    }

    @Test fun snoozeLastsAWeek() {
        val r = repo()
        val d = java.time.LocalDate.of(2026, 12, 2)
        r.snooze(5, today = d)
        assertEquals(setOf(5), r.snoozed(d.plusDays(6)))
        assertTrue(r.snoozed(d.plusDays(7)).isEmpty())
        r.unsnooze(5)
        assertTrue(r.snoozed(d).isEmpty())
    }

    @Test fun onThisDayFindsLastMonthsGame() {
        val r = repo().withLibrary()
        val a = r.gameMap().keys.first()
        val today = java.time.LocalDate.of(2026, 12, 2)
        val z = java.time.ZoneId.systemDefault()
        fun at(d: java.time.LocalDate) = d.atTime(20, 0).atZone(z).toEpochSecond()
        r.db.exec("INSERT INTO snapshots(appid,taken_at,playtime_forever) VALUES(?,?,1000),(?,?,1090)", a, at(today.minusMonths(1).minusDays(10)), a, at(today.minusMonths(1)))
        val m = r.onThisDay(today)!!
        assertEquals("A month ago", m.first); assertEquals(a, m.second.appid); assertEquals(90, m.third)
    }

    @Test fun settingsCacheFollowsWritesAndRestores() {
        val db = repo().db
        db.set("x", 1); assertEquals(1, db.int("x"))
        db.set("x", 2); assertEquals(2, db.int("x"))
        db.remove("x"); assertEquals(0, db.int("x"))
    }

    @Test fun backupNeverContainsSecretsAndRestores() {
        val a = repo().withLibrary()
        a.db.set("steam_key", "SECRETKEY123")
        a.db.setInts("store_owned", listOf(1, 2, 3))
        a.db.updateUserGame(413150, status = "Playing", notes = "farm")
        a.progress.award("session_done", "s:9")
        val text = Backup.export(a.db)
        assertFalse("SECRETKEY123" in text)
        assertFalse("store_owned" in text)

        val b = repo()
        val n = Backup.import(b.db, text)
        assertNotNull(n)
        assertEquals("farm", b.db.userGame(413150).notes)
        assertEquals(a.progress.totalXp(), b.progress.totalXp())
        assertEquals("", b.db.str("steam_key"))
        assertNull(Backup.import(b.db, "{\"hello\":1}"))
        assertNull(Backup.import(b.db, "not json"))
    }

    @Test fun restoreCanBeUndoneExactly() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val r = repo().withLibrary()
        r.db.set("steam_key", "KEEPME")
        r.db.updateUserGame(413150, status = "Playing", notes = "mine")
        r.progress.award("session_done", "s:1")
        val xp = r.progress.totalXp()
        // A backup from somewhere else: a different note, another game, more XP.
        val other = repo().withLibrary()
        other.db.updateUserGame(413150, notes = "theirs"); other.db.updateUserGame(620, status = "Finished")
        other.progress.award("finished", "f:1", amount = 500)
        val file = Backup.export(other.db)
        assertTrue(Backup.isBackup(file)); assertFalse(Backup.isBackup("{}")); assertFalse(Backup.isBackup("nope"))

        Backup.saveBeforeRestore(ctx, r.db)
        assertTrue(Backup.hasBeforeRestore(ctx))
        Backup.import(r.db, file)
        assertEquals("theirs", r.db.userGame(413150).notes)
        assertEquals("Finished", r.db.userGame(620).status)

        assertTrue(Backup.undoRestore(ctx, r.db))
        assertEquals("mine", r.db.userGame(413150).notes)
        assertEquals("Playing", r.db.userGame(413150).status)
        assertNull("what only the backup had is gone again", r.db.userGame(620).status)
        assertEquals(xp, r.progress.totalXp())
        assertEquals("secrets are never touched", "KEEPME", r.db.str("steam_key"))
        assertFalse("only once", Backup.hasBeforeRestore(ctx))
        assertFalse(Backup.undoRestore(ctx, r.db))
    }

    @Test fun ownedDlcComesFromTheStoreList() {
        val r = repo().withLibrary()
        r.saveDetails(SteamParse.appDetails(413150, SteamParse.parse(fixture("appdetails_stardew.json"))))
        assertTrue(r.dlcFor(413150).all { it.owned == null })
        r.db.setInts("store_owned", listOf(413150, 456)); r.db.set("store_connected", true)
        val dlc = r.dlcFor(413150)
        assertEquals(listOf(456, 123), dlc.map { it.appid })
        assertEquals(listOf(true, false), dlc.map { it.owned })
        assertEquals(1, r.ownedDlcCount())
        r.disconnectStore()
        assertFalse(r.storeConnected); assertTrue(r.ownedApps().isEmpty())
    }

    @Test fun dailyDrawOncePerDay() {
        val r = repo().withLibrary()
        val day = java.time.LocalDate.of(2026, 12, 1)
        val first = r.dailyDraw(day, Random(1))
        assertNotNull(first); assertTrue(first!!.second)
        assertNull(r.dailyDraw(day))
        assertNotNull(r.dailyDraw(day.plusDays(1)))
        assertTrue(r.cards().isNotEmpty())
    }

    @Test fun ownedDlcListForBinder() {
        val r = repo().withLibrary()
        r.saveDetails(SteamParse.appDetails(413150, SteamParse.parse(fixture("appdetails_stardew.json"))))
        assertTrue(r.ownedDlc().isEmpty())
        r.db.setInts("store_owned", listOf(123)); r.db.set("store_connected", true)
        assertEquals(listOf(413150 to 123), r.ownedDlc().map { it.first to it.second.appid })
    }

    @Test fun completedSetPaysOnce() {
        val r = repo().withLibrary()
        val before = r.progress.packsAvailable()
        r.games.value.forEach { g -> r.db.exec("INSERT INTO cards(appid,copies,foil,first_at,last_at) VALUES(?,1,0,0,0)", g.appid) }
        val first = r.claimSets()
        assertEquals(before + first.size * com.emotionalleaves.gamelibrary.domain.Cards.SET_PACKS, r.progress.packsAvailable())
        assertTrue(r.claimSets().isEmpty())
    }

    @Test fun cardsEvolveWithPlaytime() {
        val r = repo().withLibrary()
        val g = r.games.value.minBy { it.playtime }
        r.db.exec("INSERT INTO cards(appid,copies,foil,first_at,last_at) VALUES(?,1,0,0,0)", g.appid)
        assertTrue("first call only remembers", r.evolvedCards().isEmpty())
        r.db.exec("UPDATE games SET playtime_forever=? WHERE appid=?", 60 * 60, g.appid)
        runBlocking { r.reload() }
        val ev = r.evolvedCards()
        assertEquals(listOf(g.appid), ev.map { it.first.appid })
        assertTrue(r.evolvedCards().isEmpty())
    }

    @Test fun spareCopiesCraftMissingCards() {
        val r = repo().withLibrary()
        val (a, b) = r.games.value.sortedBy { it.playtime }
        r.db.exec("INSERT INTO cards(appid,copies,foil,first_at,last_at) VALUES(?,4,1,0,0)", a.appid)
        assertEquals(3, r.shards())
        assertTrue(com.emotionalleaves.gamelibrary.domain.Cards.craftCost(com.emotionalleaves.gamelibrary.domain.Cards.rarity(b)) <= 3 || !r.craft(b.appid))
        if (com.emotionalleaves.gamelibrary.domain.Cards.rarity(b) == com.emotionalleaves.gamelibrary.domain.Cards.Rarity.COMMON) {
            assertTrue(r.craft(b.appid)); assertEquals(0, r.shards()); assertFalse(r.craft(b.appid))
        }
        assertFalse("can't craft what you own", r.craft(a.appid))
    }

    @Test fun finishedSessionEarnsTheGamesCardOnce() {
        val r = repo().withLibrary()
        assertEquals(true, r.sessionCard(413150, 1))
        assertNull(r.sessionCard(413150, 1))
        assertEquals(false, r.sessionCard(413150, 2))
        assertEquals(2, r.cards().getValue(413150).copies)
    }

    @Test fun nearlyThereFindsGamesCloseTo100() {
        val r = repo().withLibrary()
        r.db.exec("INSERT INTO achievements(appid,fetched_at,achieved,total,best_seen_pct,detail) VALUES(413150,0,38,40,95,'[]')")
        r.db.exec("INSERT INTO achievements(appid,fetched_at,achieved,total,best_seen_pct,detail) VALUES(730,0,5,40,12,'[]')")
        r.db.exec("INSERT INTO achievements(appid,fetched_at,achieved,total,best_seen_pct,detail) VALUES(1145360,0,49,49,100,'[]')")
        assertEquals(listOf(413150), r.nearlyThere().map { it.first.appid })
    }

    @Test fun showdownPinsChampionPaysOncePerDayAndRemembersIt() {
        val r = repo().withLibrary()
        val ids = r.games.value.map { it.appid }
        val d = java.time.LocalDate.of(2026, 12, 2)
        val first = r.showdownWon(ids[0], d)
        assertTrue(first != null && first.xp > 0)
        assertEquals(ids[0], r.db.intList("up_next").first())
        assertEquals(null, r.showdownWon(ids[1], d))           // second one that day: no more XP
        assertEquals(ids[1], r.db.intList("up_next").first())  // but still pinned
        assertEquals(listOf(ids[1], ids[0]).toSet(), r.pastChampions().map { it.first }.toSet())
        // Pet basics: a name appears, one pat a day pays.
        val pet = r.pet(d)
        assertTrue(pet.name.isNotEmpty())
        assertTrue(r.patPet(d) != null); assertEquals(null, r.patPet(d))
        r.renamePet("  ", 2, "none"); assertEquals(pet.name, r.pet(d).name)   // blank keeps the old name
    }

    @Test fun gameStoryTellsTheTimeline() {
        val r = repo()
        r.db.exec("INSERT INTO snapshots(appid,taken_at,playtime_forever) VALUES(7,100,0),(7,200,30),(7,300,200),(7,400,210)")
        r.db.exec("INSERT INTO sessions(appid, started_at, planned_min, note) VALUES(7,350,15,'Beat the first boss')")
        val m = r.gameStory(7, 50)
        // No games table rows → "joined" would just be the first sync date, so it's left out.
        assertEquals(listOf("🎮", "🔥", "📝"), m.map { it.emoji })
        assertEquals(200L, m[0].at); assertEquals(300L, m[1].at)
        assertEquals("Beat the first boss", m.last().text)
    }

    // ------------------------------------------------------------------ "Your week" story
    @Test fun weekStoryAddsUpTheWeek() {
        val r = repo().withLibrary()
        val z = java.time.ZoneId.systemDefault()
        val mon = java.time.LocalDate.of(2025, 3, 10)
        fun at(d: java.time.LocalDate, h: Int = 20) = d.atTime(h, 0).atZone(z).toEpochSecond()
        // Stardew: baseline last week, +60 last week, +120 Tuesday, +30 Thursday, and +90 next week (not counted).
        r.db.exec("INSERT INTO snapshots(appid,taken_at,playtime_forever) VALUES(413150,?,1000),(413150,?,1060),(413150,?,1180),(413150,?,1210),(413150,?,1300)",
            at(mon.minusDays(8)), at(mon.minusDays(5)), at(mon.plusDays(1)), at(mon.plusDays(3)), at(mon.plusDays(8)))
        r.db.exec("INSERT INTO snapshots(appid,taken_at,playtime_forever) VALUES(1145360,?,0),(1145360,?,45)", at(mon.minusDays(9)), at(mon.plusDays(2)))
        r.db.exec("INSERT INTO sessions(appid,started_at,planned_min,mood_before,mood_after) VALUES(413150,?,15,2,4),(1145360,?,15,3,3),(413150,?,15,1,5)",
            at(mon.plusDays(1)), at(mon.plusDays(2)), at(mon.minusDays(1)))
        r.db.exec("INSERT INTO pack_log(opened_at,cards) VALUES(?,'1,2,3,4,5'),(?,'1,2,3,4,5')", at(mon.plusDays(4)), at(mon.minusDays(2)))
        r.db.exec("INSERT INTO cards(appid,copies,foil,first_at,last_at) VALUES(1,1,0,?,?),(2,1,0,?,?),(3,1,0,?,?)",
            at(mon.plusDays(4)), at(mon.plusDays(4)), at(mon.plusDays(4)), at(mon.plusDays(4)), at(mon.minusDays(3)), at(mon.minusDays(3)))
        r.progress.log("daily_draw", at = at(mon.plusDays(5)))
        r.progress.log("ach_unlock", 413150, mapOf("n" to 3), at = at(mon.plusDays(3)))
        r.progress.log("ach_unlock", 1145360, mapOf("n" to 1), at = at(mon.plusDays(6)))
        r.progress.log("ach_unlock", 1145360, mapOf("n" to 9), at = at(mon.minusDays(1)))
        r.progress.award("quest", "w:1", amount = 100, at = at(mon.minusDays(3)))
        r.progress.award("quest", "w:2", amount = 250, at = at(mon.plusDays(2)))

        val w = com.emotionalleaves.gamelibrary.data.WeekStory.of(r, mon.plusDays(3), now = at(mon.plusDays(10)))
        assertEquals(mon, w.start)
        assertFalse(w.current)
        assertEquals(195, w.minutes)
        assertEquals(60, w.prevMinutes)
        assertEquals(listOf(0, 120, 45, 30, 0, 0, 0), w.days)
        assertEquals(3, w.playDays)
        assertEquals(413150, w.top!!.first.appid)
        assertEquals(150, w.top!!.second)
        assertEquals(2, w.sessions)
        assertEquals(2, w.sessionGames)
        assertEquals(4, w.moodChecks)
        assertEquals(1.0, w.moodLift!!, 0.001)
        assertEquals(1, w.packs)
        assertEquals(5, w.cardsPulled)
        assertEquals(2, w.newCards)
        assertEquals(1, w.draws)
        assertEquals(250, w.xp)
        assertEquals(com.emotionalleaves.gamelibrary.domain.Gamify.levelFor(100), w.levelBefore)
        assertEquals(com.emotionalleaves.gamelibrary.domain.Gamify.levelFor(350), w.levelAfter)
        assertEquals(4, w.achievements)
        assertEquals(413150, w.achTop?.appid)
        assertEquals("keeps going with the game of the week", 413150, w.next?.appid)
        assertFalse(w.quiet)
        assertTrue(w.hoursLine(), w.hoursLine().contains("more than"))
    }

    @Test fun weekStoryIsKindAboutQuietWeeksAndComparesSoFarFairly() {
        val r = repo().withLibrary()
        val z = java.time.ZoneId.systemDefault()
        val mon = java.time.LocalDate.of(2025, 3, 10)
        fun at(d: java.time.LocalDate, h: Int = 20) = d.atTime(h, 0).atZone(z).toEpochSecond()
        val quiet = com.emotionalleaves.gamelibrary.data.WeekStory.of(r, mon, now = at(mon.plusDays(10)))
        assertTrue(quiet.quiet)
        assertEquals(0, quiet.minutes)
        assertEquals("A restful week 🌙", quiet.hoursLine())
        assertNotNull("always a suggestion for next week", quiet.next)

        // Last week: +30 on Tuesday, +60 on Friday. This week so far (Wednesday noon): +40 on Monday.
        r.db.exec("INSERT INTO snapshots(appid,taken_at,playtime_forever) VALUES(730,?,100),(730,?,130),(730,?,190),(730,?,230)",
            at(mon.minusDays(10)), at(mon.minusDays(6)), at(mon.minusDays(3)), at(mon))
        val soFar = com.emotionalleaves.gamelibrary.data.WeekStory.of(r, mon, now = at(mon.plusDays(2), 12))
        assertTrue(soFar.current)
        assertEquals(40, soFar.minutes)
        assertEquals("only last week up to the same point", 30, soFar.prevMinutes)

        // Every comparison is framed kindly.
        assertTrue(soFar.copy(minutes = 50, prevMinutes = 200).hoursLine().contains("gentler"))
        assertTrue(soFar.copy(minutes = 100, prevMinutes = 100).hoursLine().contains("Steady"))
        assertTrue(soFar.copy(minutes = 100, prevMinutes = 0).hoursLine().contains("came back"))
        listOf(0 to 600, 10 to 600, 600 to 10).forEach { (m, p) ->
            val line = soFar.copy(minutes = m, prevMinutes = p).hoursLine().lowercase()
            listOf("only", "less", "fewer", "down", "missed").forEach { bad -> assertFalse(line, line.contains(bad)) }
        }

        assertEquals(java.time.LocalDate.of(2025, 3, 3), com.emotionalleaves.gamelibrary.data.WeekStory.lastCompleted(java.time.LocalDate.of(2025, 3, 12)))
        assertEquals(java.time.LocalDate.of(2025, 3, 3), com.emotionalleaves.gamelibrary.data.WeekStory.lastCompleted(mon))
        assertEquals(mon, com.emotionalleaves.gamelibrary.data.WeekStory.monday(java.time.LocalDate.of(2025, 3, 16)))
    }

    // ------------------------------------------------------------------ Journey
    private val dec = java.time.LocalDate.of(2026, 12, 10)
    private fun Repo.xpOn(date: java.time.LocalDate, amount: Int, ref: String) =
        progress.award("quest", ref, amount, at = com.emotionalleaves.gamelibrary.domain.Logic.dayStart(date) + 3600)

    @Test fun journeyPointsAreThisMonthsXp() {
        val r = repo().withLibrary()
        r.xpOn(dec.withDayOfMonth(1), 450, "j:a")
        r.xpOn(dec.withDayOfMonth(9), 300, "j:b")
        r.xpOn(java.time.LocalDate.of(2026, 11, 30), 999, "j:nov")   // last month doesn't count
        r.xpOn(java.time.LocalDate.of(2027, 1, 1), 999, "j:jan")     // nor next month
        val s = r.journey.state(dec)
        assertEquals(750, s.points); assertEquals(7, s.tier); assertEquals(50, s.into); assertEquals(22, s.daysLeft)
        assertEquals("Winter Journey", s.season.name)
        assertEquals((1..7).toList(), s.claimable)
    }

    @Test fun journeyClaimsOnceEach() {
        val r = repo().withLibrary()
        r.xpOn(dec, 850, "j:a")   // tier 8 (the card back)
        val packs0 = r.progress.packsAvailable()
        val shards0 = r.db.int("shards_spent")
        assertNull("not reached yet", r.journey.claim(9, dec))
        val one = r.journey.claim(1, dec)!!
        assertEquals(1, one.packs)
        assertNull("claimed once only", r.journey.claim(1, dec))
        assertEquals(packs0 + 1, r.progress.packsAvailable())
        val all = r.journey.claimAll(dec)
        // Tiers 2–8: packs on 2,4,6,7 (1 each) and 5 (2) = 6; shards on 3; the Winter card back on 8.
        assertEquals(6, all.packs)
        assertEquals(shards0 - 5, r.db.int("shards_spent"))
        assertTrue("journey_12" in r.journey.ownedBacks())
        assertTrue(all.note.contains("card back"))
        assertTrue(r.journey.claimAll(dec).isEmpty)               // nothing twice
        assertEquals(packs0 + 7, r.progress.packsAvailable())
        assertEquals((1..8).toSet(), r.journey.state(dec).claimed)
        assertEquals("no XP from the Journey itself", 850, r.journey.points(java.time.YearMonth.from(dec)))
    }

    @Test fun journeyHatStaysForeverAndTier30IsSpecial() {
        val r = repo().withLibrary()
        r.xpOn(dec, 3100, "j:a")
        val res = r.journey.claimAll(dec)
        assertTrue(res.note.contains("Golden laurel"))
        assertEquals(setOf("j_earmuffs", "j_laurel"), r.journey.ownedHats())
        assertEquals(listOf("2026-12"), r.journey.stamps())
        r.renamePet("Pip", 0, "j_earmuffs")
        assertEquals("j_earmuffs", r.pet(java.time.LocalDate.of(2027, 6, 1)).hat)   // still yours next summer
        assertTrue(r.journey.claimAll(dec).isEmpty)
    }

    @Test fun journeyGivesUnclaimedRewardsAfterTheMonthEnds() {
        val r = repo().withLibrary()
        val nov = java.time.LocalDate.of(2026, 11, 20)
        r.journey.state(nov)                                     // the Journey first appeared in November
        r.xpOn(nov, 520, "j:nov")                                // tier 5
        assertNotNull(r.journey.claim(2, nov))                   // one claimed during the month
        assertNull("nothing to settle mid-season", r.journey.settlePast(nov))
        val packs0 = r.progress.packsAvailable()
        val (m, got) = r.journey.settlePast(java.time.LocalDate.of(2026, 12, 2))!!
        assertEquals(java.time.YearMonth.of(2026, 11), m)
        // Tiers 1, 4 (1 pack each) and 5 (2 packs) plus shards on 3.
        assertEquals(4, got.packs)
        assertEquals(packs0 + 4, r.progress.packsAvailable())
        assertEquals((1..5).toSet(), r.journey.claimed(java.time.YearMonth.of(2026, 11)))
        assertNull("only once", r.journey.settlePast(java.time.LocalDate.of(2026, 12, 3)))
        assertNull("can't claim a past month again", r.journey.claim(1, nov))
    }

    // ------------------------------------------------------------------ Play plan
    private val planDay = java.time.LocalDate.of(2031, 3, 5)   // far from the fixture's play dates

    @Test fun planStoresEditsAndPrunes() {
        val r = repo().withLibrary()
        val P = com.emotionalleaves.gamelibrary.domain.Plan
        val d = planDay
        assertTrue(r.plans.add(Plan.Item(d, 413150, 30, "evening")))
        assertTrue(r.plans.add(Plan.Item(d, 1145360, 15)))
        assertFalse("a day holds two", r.plans.add(Plan.Item(d, 730)))
        assertEquals(listOf(413150, 1145360), r.plans.items().map { it.appid })
        assertTrue(r.plans.update(Plan.Item(d, 1145360), 60, "morning"))
        assertEquals(Plan.Item(d, 1145360, 60, "morning"), r.plans.items().first().copy(madeAt = 0))
        assertTrue("new plans remember when they were made", r.plans.items().all { it.madeAt > 0 })   // stored in time-of-day order
        assertTrue(r.plans.move(Plan.Item(d, 413150), d.plusDays(1)))
        assertEquals(d.plusDays(1), r.plans.items().first { it.appid == 413150 }.date)
        r.db.clearSettingsCache()                                                    // really in the database
        assertEquals(2, r.plans.items().size)
        r.plans.save(r.plans.items() + Plan.Item(java.time.LocalDate.now().minusDays(40), 730))
        assertTrue("old plans are forgotten", r.plans.items().none { it.appid == 730 })
        assertTrue(r.plans.remove(Plan.Item(d, 1145360)))
        assertEquals(listOf(413150), r.plans.items().map { it.appid })
    }

    @Test fun keptPlanPaysOnceAndLeavesToday() {
        val r = repo().withLibrary()
        val P = com.emotionalleaves.gamelibrary.domain.Plan
        val d = planDay
        val t0 = com.emotionalleaves.gamelibrary.domain.Logic.dayStart(d)
        r.plans.add(Plan.Item(d, 1145360, 30, "evening")); r.plans.add(Plan.Item(d, 730, 15, "morning"))
        assertEquals(listOf(730, 1145360), r.plans.openToday(d).map { it.appid })
        assertTrue(r.plans.claimKept(r.gameMap(), d).isEmpty)
        // A session started for it that day: it's played.
        r.progress.log("session_start", 1145360, at = t0 + 19 * 3600)
        assertEquals(listOf(730), r.plans.openToday(d).map { it.appid })
        val got = r.plans.claimKept(r.gameMap(), d)
        assertEquals(P.KEPT_XP, got.xp); assertEquals("📅 Plan kept", got.note)
        assertTrue("only once", r.plans.claimKept(r.gameMap(), d).isEmpty)
        assertEquals(1L, r.db.long("SELECT COUNT(*) FROM xp_events WHERE ref=?", "plan:$d:1145360"))
        // Steam playtime going up that day counts too.
        r.db.exec("INSERT INTO snapshots(appid,taken_at,playtime_forever) VALUES(?,?,?)", 730, t0 + 3600, 500)
        r.db.exec("INSERT INTO snapshots(appid,taken_at,playtime_forever) VALUES(?,?,?)", 730, t0 + 7200, 530)
        assertTrue(r.plans.openToday(d).isEmpty())
        assertEquals(P.KEPT_XP, r.plans.claimKept(r.gameMap(), d).xp)
        val v = r.plans.view(P.weekStart(d), d)
        assertEquals(2, v.week.kept); assertEquals("Planned 2, played 2 🎯", v.line)
    }

    @Test fun autoPlanUndoAndTheSoftMoveOffer() {
        val r = repo().withLibrary()
        val P = com.emotionalleaves.gamelibrary.domain.Plan
        val mon = P.weekStart(planDay)
        val added = r.plans.autoPlan(mon, r.games.value, emptySet(), mon)
        assertEquals(5, added.size)
        assertEquals(added.toSet(), r.plans.items().toSet())
        assertTrue("nothing left to fill", r.plans.autoPlan(mon, r.games.value, emptySet(), mon).isEmpty())
        r.plans.undo(added)
        assertTrue(r.plans.items().isEmpty())
        // Snoozed games are left out.
        val all = r.games.value.map { it.appid }.toSet()
        val keep = r.games.value.first { com.emotionalleaves.gamelibrary.domain.Logic.eligible(it) }.appid
        assertTrue(r.plans.autoPlan(mon, r.games.value, all - keep, mon).all { it.appid == keep })
        r.plans.save(emptyList())
        // Yesterday's plan didn't happen: offered once, softly; "let it go" means it isn't asked again.
        val slip = Plan.Item(mon, 413150, 30, "evening")
        r.plans.add(slip)
        assertEquals(slip, r.plans.slipped(mon.plusDays(1))?.copy(madeAt = 0))
        r.plans.letGo(slip)
        assertNull(r.plans.slipped(mon.plusDays(1)))
        // Or it moves to the first free day.
        val other = Plan.Item(mon, 730)
        r.plans.add(other)
        assertEquals(other, r.plans.slipped(mon.plusDays(1))?.copy(madeAt = 0))
        assertEquals(mon.plusDays(1), r.plans.reschedule(other, mon.plusDays(1)))
        assertEquals(mon.plusDays(1), r.plans.items().first { it.appid == 730 }.date)
        assertNull(r.plans.slipped(mon.plusDays(1)))
    }

    @Test fun roomDecorSavesAndUnlocksStick() {
        val r = repo().withLibrary()
        val store = com.emotionalleaves.gamelibrary.data.RoomStore(r)
        val march = java.time.LocalDate.of(2026, 3, 10)
        val v = store.view(march)
        Room.DEFAULT_LAYOUT.forEach { (slot, id) -> assertEquals(id, v.layout[slot]) }
        store.markSeen()
        assertTrue(store.view(march).fresh.isEmpty())
        // Something earned the ordinary way (a few sessions) unlocks the beanbag; no free big slot, so it waits in Decorate.
        repeat(3) { r.progress.log("session_done", 1) }
        val v2 = store.view(march)
        assertTrue("beanbag" in v2.owned)
        assertTrue("beanbag" in v2.fresh)
        assertFalse("beanbag" in v2.layout.values)
        store.place(Room.Slot.Right, "beanbag")
        store.place(Room.Slot.WallLeft, null)
        store.place(Room.Slot.FloorRight, null)
        store.place(Room.Slot.Ceiling, "lights")          // not owned yet: ignored
        val v3 = store.view(march)
        assertEquals("beanbag", v3.layout[Room.Slot.Right])
        assertNull(v3.layout[Room.Slot.WallLeft])
        assertNull(v3.layout[Room.Slot.Ceiling])
        store.markSeen()
        assertTrue(store.view(march).fresh.isEmpty())
        // Palettes and the lamp.
        store.setWall(3); store.setFloor(99); store.setLamp(false)
        val v4 = store.view(march)
        assertEquals(3, v4.wall); assertEquals(Room.FLOORS.lastIndex, v4.floor); assertFalse(v4.lampOn)
        // December's tree moves in by itself (there's a free small spot) and stays after December.
        val dec = store.view(java.time.LocalDate.of(2026, 12, 5))
        assertEquals("tree", dec.layout[Room.Slot.FloorRight])
        assertTrue("tree" in store.view(java.time.LocalDate.of(2027, 2, 1)).layout.values)
        // A fresh store over the same database sees the same room.
        assertEquals(store.view(march).layout, com.emotionalleaves.gamelibrary.data.RoomStore(r).view(march).layout)
    }

    @Test fun planReminderDecisionPath() {
        val R = com.emotionalleaves.gamelibrary.notify.Reminders
        val zone = java.time.ZoneId.systemDefault()
        val d = planDay
        fun at(h: Int, m: Int = 0) = d.atTime(h, m).atZone(zone).toInstant()
        val item = Plan.Item(d, 1145360, 30, "evening")
        fun fresh() = repo().withLibrary().also { it.plans.add(item) }
        R.inApp = false

        val r = fresh()
        assertNull("not its time yet", R.check(r, at(19), zone).item)
        assertNull("notifications blocked: nothing sent or remembered", R.check(r, at(19, 40), zone, send = false).item)
        assertFalse(R.sentToday(r.db, d))
        val got = R.check(r, at(19, 40), zone)
        assertEquals(1145360, got.item?.appid)
        assertTrue(R.sentToday(r.db, d))
        assertNull("only once", R.check(r, at(20), zone).item)
        // The notification itself: warm words, Play and Not today.
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        r.db.set("pet_name", "Bean")
        R.post(ctx, r, got.item!!)
        val n = ctx.getSystemService(android.app.NotificationManager::class.java).activeNotifications.single { it.id == R.ID }.notification
        assertEquals("🌙 Hades tonight?", n.extras.getString(android.app.Notification.EXTRA_TITLE))
        assertEquals(listOf("▶ Play", "Not today"), n.actions.map { it.title.toString() })

        val played = fresh()
        played.progress.log("session_start", 1145360, at = at(18).epochSecond)
        assertNull("already played today", R.check(played, at(19, 40), zone).item)

        val snoozed = fresh(); snoozed.snooze(1145360, 7, d)
        assertNull("snoozed", R.check(snoozed, at(19, 40), zone).item)

        val letGo = fresh(); letGo.plans.letGo(item)
        assertNull("let go", letGo.let { R.check(it, at(19, 40), zone).item })

        val here = fresh(); R.seen(here.db, at(19).epochSecond)
        val wait = R.check(here, at(19, 40), zone)
        assertNull("you're in the app", wait.item)
        assertEquals(at(21), wait.next)
        assertNotNull(R.check(here, at(21, 5), zone).item)

        val removed = fresh(); removed.plans.remove(item)
        assertNull("removed", R.check(removed, at(19, 40), zone).item)
    }
}
