package com.emotionalleaves.gamelibrary

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.emotionalleaves.gamelibrary.data.Db
import com.emotionalleaves.gamelibrary.data.Repo
import com.emotionalleaves.gamelibrary.data.SteamParse
import com.emotionalleaves.gamelibrary.data.loadYearStory
import com.emotionalleaves.gamelibrary.domain.Logic
import com.emotionalleaves.gamelibrary.domain.YearStory
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** "Your year in games" read from a real database: the trimmed-down reads must tell the same story as every snapshot. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class YearDataTest {
    private val utc = ZoneId.of("UTC")
    private fun at(y: Int, m: Int, d: Int, h: Int = 12): Long = LocalDateTime.of(y, m, d, h, 0).atZone(utc).toEpochSecond()

    @Test fun readsTheSameStoryAsEverySnapshotWouldTell() {
        val r = Repo(Db(ApplicationProvider.getApplicationContext(), null))
        r.storeOwned(SteamParse.parse(fixture("owned_games.json")))
        val db = r.db
        db.exec("DELETE FROM snapshots")
        db.exec("UPDATE games SET first_seen=?", at(2024, 3, 1))
        db.exec("UPDATE games SET first_seen=? WHERE appid=730", at(2026, 2, 3))
        runBlocking { r.reload() }
        val tick = 4242   // not in the library: a sync where only something else changed
        val rows = listOf(
            // Stardew: dropped (another account) and back before the year; a long break, then played again.
            Triple(413150, at(2024, 3, 1), 100), Triple(413150, at(2025, 1, 5), 800), Triple(413150, at(2025, 4, 1), 300), Triple(413150, at(2025, 4, 9), 800),
            Triple(413150, at(2026, 2, 3), 950), Triple(413150, at(2026, 12, 20), 1500), Triple(413150, at(2027, 2, 1), 2000),
            // Hades: first played this year, and again over New Year (seen at the first sync of 2027).
            Triple(1145360, at(2024, 3, 1), 0), Triple(1145360, at(2026, 6, 6), 400), Triple(1145360, at(2027, 1, 3), 900),
            // Counter-Strike 2 joined the library this year, already played.
            Triple(730, at(2026, 2, 3), 120),
            Triple(tick, at(2025, 12, 30), 1), Triple(tick, at(2026, 2, 2), 2),
        )
        rows.forEach { (a, t, p) -> db.exec("INSERT INTO snapshots(appid,taken_at,playtime_forever) VALUES(?,?,?)", a, t, p) }
        // Finished in the spring, then set back to Playing: the credits still rolled this year.
        r.progress.log("finished", 1145360, at = at(2026, 4, 4))
        db.updateUserGame(1145360, status = "Playing")
        // Achievement lists: one fetched this year (its unlock counts), one last fetched before it (can't hold one).
        db.exec("INSERT INTO achievements(appid,fetched_at,achieved,total,detail) VALUES(?,?,?,?,?),(?,?,?,?,?)",
            413150, at(2026, 3, 1), 1, 2, """[{"name":"A","achieved":true,"at":${at(2026, 2, 20)},"pct":"5.0"},{"name":"B","achieved":false}]""",
            730, at(2025, 3, 1), 1, 1, """[{"name":"C","achieved":true,"at":${at(2025, 2, 20)}}]""")

        val today = LocalDate.of(2027, 1, 20)
        val story = loadYearStory(r, null, today, utc)
        assertEquals("January still looks back", 2026, story.year)
        assertEquals(listOf(2024, 2025, 2026, 2027), story.years)

        val all = db.query("SELECT appid, taken_at, playtime_forever FROM snapshots") { Logic.Snap(it.getInt(0), it.getLong(1), it.getInt(2)) }
        val full = YearStory.build(YearStory.Inputs(2026, today, utc, r.games.value, all))
        assertTrue(full.minutes > 0)
        assertEquals(full.minutes, story.minutes)
        assertEquals(full.months, story.months)
        assertEquals(full.top, story.top)
        assertEquals(full.played, story.played)
        assertEquals(full.newGames, story.newGames)
        assertEquals(full.comeback, story.comeback)
        assertEquals(full.playDays, story.playDays)
        assertEquals(full.since, story.since)
        assertEquals(413150, story.comeback!!.game.appid)
        assertEquals(listOf(1145360, 730), story.newGames.map { it.appid })

        assertEquals(listOf(1145360), story.finished.map { it.appid })
        assertEquals(1, story.achievements)
        assertEquals("A", story.rarest!!.second.name)

        // Another year from the switch.
        assertEquals(2025, loadYearStory(r, 2025, today, utc).year)
    }
}
