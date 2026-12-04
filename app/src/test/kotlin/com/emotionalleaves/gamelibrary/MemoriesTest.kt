package com.emotionalleaves.gamelibrary

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.test.core.app.ApplicationProvider
import com.emotionalleaves.gamelibrary.data.Backup
import com.emotionalleaves.gamelibrary.data.Db
import com.emotionalleaves.gamelibrary.data.ProgressStore
import com.emotionalleaves.gamelibrary.data.Repo
import com.emotionalleaves.gamelibrary.data.SearchIndex
import com.emotionalleaves.gamelibrary.domain.Everything
import com.emotionalleaves.gamelibrary.domain.Everything.Kind
import com.emotionalleaves.gamelibrary.domain.Memories
import com.emotionalleaves.gamelibrary.domain.Memory
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** 📸 Memories: picture sizes, "on this day", and the table and files (add, delete and Undo, a missing picture, backup, search). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class MemoriesTest {
    private val zone: ZoneId = ZoneId.of("America/Chicago")

    // ------------------------------------------------------------------ picture sizes

    @Test fun scalingKeepsTheShapeAndNeverEnlarges() {
        assertEquals(2048 to 1536, Memories.fit(4032, 3024, 2048))
        assertEquals(1536 to 2048, Memories.fit(3024, 4032, 2048))
        assertEquals(2048 to 1152, Memories.fit(3840, 2160, 2048))   // a 4K screenshot
        assertEquals(1920 to 1080, Memories.fit(1920, 1080, 2048))   // already small: unchanged
        assertEquals(400 to 225, Memories.fit(2048, 1152, 400))      // its thumbnail
        assertEquals(2048 to 1, Memories.fit(20000, 3, 2048))        // a sliver still has a pixel
        assertEquals(0 to 0, Memories.fit(0, 100, 2048))
        // The decoder halves while the long edge stays at least the target...
        assertEquals(1, Memories.sampleSize(1920, 1080, 2048))
        assertEquals(2, Memories.sampleSize(4096, 3000, 2048))
        assertEquals(4, Memories.sampleSize(8192, 6144, 2048))
        assertEquals(1, Memories.sampleSize(0, 0, 2048))
        // ...and further while it would take more than the memory budget: a 12 MP photo whole is 48 MB in full colour.
        assertEquals(2, Memories.sampleSize(4000, 3000, 2048))
        assertEquals(1, Memories.sampleSize(4000, 3000, 2048, bytesPerPixel = 2))
        assertEquals(8, Memories.sampleSize(20000, 3, 2048))   // a sliver: 2500 px long, a few KB
    }

    @Test fun decodingStaysWithinTheMemoryBudget() {
        fun check(w: Int, h: Int, opaque: Boolean) {
            val p = Memories.decodePlan(w, h, opaque)
            val long = maxOf(w, h)
            assertTrue("$w×$h within budget", Memories.decodedBytes(w, h, p.sample, if (p.rgb565) 2 else 4) <= Memories.DECODE_BUDGET)
            assertTrue("$w×$h at most twice the saved size", (long + p.sample - 1) / p.sample <= 2 * Memories.MAX_EDGE)
            assertTrue("$w×$h only 2 bytes a pixel without transparency", opaque || !p.rgb565)
        }
        for ((w, h) in listOf(640 to 480, 1920 to 1080, 4000 to 3000, 4032 to 3024, 4096 to 3072, 6000 to 4000, 8000 to 6000, 8192 to 6144,
                12000 to 9000, 20000 to 3, 3 to 20000)) { check(w, h, true); check(w, h, false) }
        // A 12 MP JPEG keeps its detail at 2 bytes a pixel rather than being halved below the saved size.
        assertEquals(Memories.DecodePlan(1, true), Memories.decodePlan(4032, 3024, opaque = true))
        // A 12 MP PNG (it may be transparent) is halved instead: 2016 px, 16 MB.
        assertEquals(Memories.DecodePlan(2, false), Memories.decodePlan(4032, 3024, opaque = false))
        // Small enough already: full colour, untouched.
        assertEquals(Memories.DecodePlan(1, false), Memories.decodePlan(1920, 1080, opaque = true))
        assertEquals(Memories.DecodePlan(2, false), Memories.decodePlan(4096, 3072, opaque = true))
    }

    @Test fun exifOrientationTurnsAndMirrors() {
        assertEquals(listOf(0, 0, 180, 180, 90, 90, 270, 270), (1..8).map { Memories.rotation(it) })
        assertEquals(listOf(false, true, false, true, true, false, true, false), (1..8).map { Memories.mirrored(it) })
        assertEquals(3000 to 4000, Memories.oriented(4000, 3000, 6))
        assertEquals(4000 to 3000, Memories.oriented(4000, 3000, 3))
        assertEquals(0, Memories.rotation(0))   // unknown: as it is
    }

    @Test fun captionsAndExifDates() {
        assertEquals("Finally beat the Hydra", Memories.cleanCaption("  Finally   beat\nthe Hydra "))
        assertEquals("", Memories.cleanCaption("   "))
        assertEquals(Memories.CAPTION_MAX, Memories.cleanCaption("a".repeat(500)).length)
        val now = LocalDateTime.of(2026, 12, 3, 12, 0).atZone(zone).toEpochSecond()
        assertEquals(LocalDateTime.of(2025, 3, 5, 14, 22, 1).atZone(zone).toEpochSecond(), Memories.exifTime("2025:03:05 14:22:01", zone, now))
        assertNull(Memories.exifTime("0000:00:00 00:00:00", zone, now))
        assertNull(Memories.exifTime("1970:01:01 00:00:00", zone, now))
        assertNull("the future", Memories.exifTime("2030:01:01 10:00:00", zone, now))
        assertNull(Memories.exifTime("", zone, now)); assertNull(Memories.exifTime(null, zone, now)); assertNull(Memories.exifTime("yesterday-ish", zone, now))
    }

    // ------------------------------------------------------------------ on this day

    private fun m(id: Long, date: LocalDate, appid: Int = 1) = Memory(id, appid, "$appid/$id.jpg", "$appid/${id}_thumb.jpg", "", date.atTime(15, 0).atZone(zone).toEpochSecond(), 0L)

    @Test fun onThisDayPicksAPastMonthOrYear() {
        val today = LocalDate.of(2026, 12, 3)
        assertNull(Memories.onThisDay(emptyList(), today, zone))
        // Today itself, another day, or the future: nothing.
        assertNull(Memories.onThisDay(listOf(m(1, today), m(2, LocalDate.of(2026, 11, 4)), m(3, LocalDate.of(2027, 1, 3))), today, zone))
        // A month ago.
        assertEquals("A month ago today", Memories.onThisDay(listOf(m(1, LocalDate.of(2026, 11, 3))), today, zone)!!.label)
        assertEquals("5 months ago today", Memories.onThisDay(listOf(m(1, LocalDate.of(2026, 7, 3))), today, zone)!!.label)
        // Years beat months, and the longest ago of those leads.
        val pick = Memories.onThisDay(listOf(m(1, LocalDate.of(2026, 11, 3)), m(2, LocalDate.of(2025, 12, 3)), m(3, LocalDate.of(2023, 12, 3)), m(4, LocalDate.of(2024, 6, 3))), today, zone)!!
        assertEquals(3L, pick.memory.id); assertEquals("3 years ago today", pick.label)
        assertEquals("A year ago today", Memories.onThisDay(listOf(m(2, LocalDate.of(2025, 12, 3)), m(5, LocalDate.of(2026, 1, 3))), today, zone)!!.label)
        // Several from the same day take turns, one a day.
        val two = listOf(m(7, LocalDate.of(2025, 12, 3)), m(8, LocalDate.of(2025, 12, 3)))
        val ids = (0..1L).map { d -> Memories.onThisDay(two.map { it.copy(takenAt = it.takenAt - d * 86400) }, today.minusDays(d), zone)!!.memory.id }.toSet()
        assertEquals("both get a turn", setOf(7L, 8L), ids)
    }

    @Test fun theLastDayOfAShortMonthRemembersTheDaysItLacks() {
        val feb28 = LocalDate.of(2026, 2, 28)
        assertEquals(1L, Memories.onThisDay(listOf(m(1, LocalDate.of(2026, 1, 31))), feb28, zone)!!.memory.id)
        assertEquals(2L, Memories.onThisDay(listOf(m(2, LocalDate.of(2025, 12, 30))), feb28, zone)!!.memory.id)
        // Not on an ordinary day.
        assertNull(Memories.onThisDay(listOf(m(1, LocalDate.of(2026, 1, 31))), LocalDate.of(2026, 2, 27), zone))
        // March 31st doesn't bring back February 28th (that was remembered on the 28th).
        assertNull(Memories.onThisDay(listOf(m(1, LocalDate.of(2026, 2, 28))), LocalDate.of(2026, 3, 31), zone))
    }

    @Test fun monthsNewestFirst() {
        val l = listOf(m(1, LocalDate.of(2026, 3, 2)), m(2, LocalDate.of(2026, 11, 20)), m(3, LocalDate.of(2026, 3, 28)), m(4, LocalDate.of(2025, 12, 1)))
        val g = Memories.byMonth(l, zone)
        assertEquals(listOf("November 2026", "March 2026", "December 2025"), g.map { Memories.monthTitle(it.first) })
        assertEquals(listOf(3L, 1L), g[1].second.map { it.id })
    }

    // ------------------------------------------------------------------ the table and the files

    private fun repo(): Repo = runBlocking {
        val db = Db(ApplicationProvider.getApplicationContext(), null)
        val now = ProgressStore.now()
        listOf(1145360 to "Hades", 413150 to "Stardew Valley").forEach { (a, n) ->
            db.exec("INSERT INTO games(appid,name,playtime_forever,playtime_2weeks,rtime_last_played,has_stats,first_seen,last_seen) VALUES(?,?,?,?,?,?,?,?)",
                a, n, 100, 0, now - 86400, 1, now - 400 * 86400, now)
        }
        Repo(db).also { it.reload() }
    }

    private fun png(w: Int, h: Int): ByteArray {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(b).apply { drawColor(0xFF336699.toInt()); drawRect(0f, 0f, w / 2f, h / 2f, android.graphics.Paint().apply { color = 0xFFFFCC00.toInt() }) }
        return ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    private fun size(f: File): Pair<Int, Int> = BitmapFactory.Options().apply { inJustDecodeBounds = true }.let { BitmapFactory.decodeFile(f.path, it); it.outWidth to it.outHeight }

    @Test fun addDeleteUndoAndAMissingPicture() {
        val r = repo(); val s = r.memories
        val bytes = png(3000, 1500)
        val a = s.add(1145360, { bytes.inputStream() }, caption = "  Beat the   Hydra ", now = 1_700_000_000L)!!
        assertEquals("Beat the Hydra", a.caption)
        assertEquals(1_700_000_000L, a.takenAt)   // a PNG has no EXIF date: when it was added
        assertEquals(2048 to 1024, a.w to a.h)
        assertTrue(a.file.matches(Regex("1145360/[0-9a-f-]+\\.jpg")))
        assertEquals(2048 to 1024, size(s.file(a.file)))
        assertEquals(400 to 200, size(s.file(a.thumb)))
        assertTrue(s.file(a.file).path.contains("/memories/1145360/"))
        val small = s.add(413150, { png(640, 360).inputStream() }, takenAt = 1_600_000_000L)!!
        assertEquals(640 to 360, small.w to small.h)   // never enlarged
        assertEquals(1_600_000_000L, small.takenAt)
        assertEquals(listOf(a.id, small.id), s.all().map { it.id })   // newest moment first
        assertEquals(listOf(a.id), s.all(1145360).map { it.id })
        // Not a picture: nothing saved, nothing left behind.
        assertNull(s.add(1145360, { "hello".toByteArray().inputStream() }))
        assertNull(s.add(1145360, { null }))
        assertEquals(2L, s.count())
        assertEquals(2, File(s.dir, "1145360").listFiles()!!.size)

        // Delete, then Undo: the same memory comes back, picture and all.
        val gone = s.delete(a.id)!!
        assertFalse(s.file(a.file).exists())
        assertEquals(listOf(small.id), s.all().map { it.id })
        s.restore(gone)
        assertEquals(a, s.get(a.id))
        assertTrue(s.file(a.file).isFile && s.file(a.thumb).isFile)
        // A deleted picture really goes once its day in the trash is over.
        s.delete(small.id, now = ProgressStore.now() - 2 * 86400)
        s.emptyTrash()
        assertTrue(File(s.dir, ".trash").listFiles().orEmpty().isEmpty())

        // A row whose picture isn't on this phone is quietly left out.
        s.file(a.file).delete()
        assertTrue(s.all().isEmpty())
        assertNotNull(s.get(a.id))
        assertNull(s.onThisDay())
    }

    @Test fun exifOrientationIsAppliedWhenSaving() {
        val r = repo(); val s = r.memories
        // A landscape JPEG that says "turn me a quarter clockwise", with a date.
        val tmp = File.createTempFile("exif", ".jpg")
        tmp.outputStream().use { Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }
        android.media.ExifInterface(tmp.path).apply {
            setAttribute(android.media.ExifInterface.TAG_ORIENTATION, "6")
            setAttribute(android.media.ExifInterface.TAG_DATETIME_ORIGINAL, "2025:03:05 14:22:01")
            saveAttributes()
        }
        val m = s.add(1145360, { tmp.inputStream() })!!
        assertEquals(300 to 400, m.w to m.h)
        assertEquals(300 to 400, size(s.file(m.file)))
        assertEquals(LocalDateTime.of(2025, 3, 5, 14, 22, 1).atZone(ZoneId.systemDefault()).toEpochSecond(), m.takenAt)
        tmp.delete()
    }

    @Test fun backupCarriesTheRowsNotThePictures() {
        val r = repo(); val s = r.memories
        val a = s.add(1145360, { png(800, 600).inputStream() }, caption = "The Hydra, finally")!!
        val text = Backup.export(r.db)
        assertTrue("memories" in Backup.TABLES)
        assertTrue(text.contains("The Hydra, finally"))
        assertFalse("no picture data in a backup", text.length > 20_000)
        // Back on this phone: the same memory is updated, not doubled.
        s.setCaption(a.id, "changed")
        assertNotNull(Backup.import(r.db, text))
        assertEquals(listOf("The Hydra, finally"), s.all().map { it.caption })
        // On a new phone: the row comes in, but its picture isn't there, so it stays out of sight.
        s.file(a.file).delete(); s.file(a.thumb).delete()   // (one test app shares one files folder: the "new phone" hasn't got them)
        val other = repo()
        assertNotNull(Backup.import(other.db, text))
        assertEquals(1L, other.memories.count())
        assertTrue(other.memories.all().isEmpty())
        // A backup can't point a row outside the memories folder.
        val evil = text.replace(a.file, "../../databases/gamelibrary.db")
        val third = repo(); Backup.import(third.db, evil)
        assertEquals(0L, third.memories.count())
    }

    @Test fun onThisDayIsNarrowedByTheDatabase() {
        assertEquals(setOf(2, 3, 4), Memories.onThisDayDays(LocalDate.of(2026, 12, 3)))
        assertEquals(setOf(28, 29, 30, 31, 1, 2), Memories.onThisDayDays(LocalDate.of(2026, 12, 1)))
        assertEquals(setOf(27, 28, 29, 30, 31, 1), Memories.onThisDayDays(LocalDate.of(2026, 2, 28)))
        val r = repo(); val s = r.memories
        val z = ZoneId.systemDefault()
        fun at(d: LocalDate) = d.atTime(15, 0).atZone(z).toEpochSecond()
        fun add(d: LocalDate) = s.add(1145360, { png(64, 48).inputStream() }, takenAt = at(d))!!
        val today = LocalDate.of(2026, 12, 3)
        val yearAgo = add(LocalDate.of(2025, 12, 3))
        val otherDay = add(LocalDate.of(2025, 12, 17))
        add(today)
        val rows = s.onThisDayRows(today, z).map { it.id }
        assertTrue(yearAgo.id in rows); assertFalse("another day isn't even read", otherDay.id in rows)
        assertEquals(yearAgo.id, s.onThisDay(today, z)!!.memory.id)
        assertEquals("A year ago today", s.onThisDay(today, z)!!.label)
        // The last day of a short month still finds the days it lacks.
        val jan31 = add(LocalDate.of(2026, 1, 31))
        assertEquals(jan31.id, s.onThisDay(LocalDate.of(2026, 2, 28), z)!!.memory.id)
        // Its picture gone: not shown.
        s.file(yearAgo.file).delete()
        assertNull(s.onThisDay(today, z))
        // The journal asks for just the days it shows.
        val byDay = s.onDays(setOf(LocalDate.of(2025, 12, 17), LocalDate.of(2026, 1, 31), LocalDate.of(2026, 5, 5)), z)
        assertEquals(mapOf(LocalDate.of(2025, 12, 17) to listOf(otherDay.id), LocalDate.of(2026, 1, 31) to listOf(jan31.id)), byDay.mapValues { (_, l) -> l.map { it.id } })
        assertTrue(s.onDays(emptySet(), z).isEmpty())
    }

    @Test fun aBackupWithoutACaptionKeepsTheOneWrittenSince() {
        val r = repo(); val s = r.memories
        val a = s.add(1145360, { png(400, 300).inputStream() })!!
        val text = Backup.export(r.db)   // no caption yet
        s.setCaption(a.id, "Written after the backup")
        assertNotNull(Backup.import(r.db, text))
        assertEquals("Written after the backup", s.get(a.id)!!.caption)
        assertEquals(1L, s.count())
    }

    @Test fun undoingARestoreKeepsPicturesAddedSince() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val r = repo(); val s = r.memories
        val before = s.add(1145360, { png(400, 300).inputStream() }, caption = "Before")!!
        Backup.saveBeforeRestore(ctx, r.db)
        assertNotNull(Backup.import(r.db, Backup.export(repo().db)))
        val since = s.add(413150, { png(400, 300).inputStream() }, caption = "Since")!!
        assertTrue(Backup.undoRestore(ctx, r.db))
        // The picture added after the restore keeps its row (no orphaned file), and nothing is doubled.
        assertEquals(setOf(before.id, since.id), s.all().map { it.id }.toSet())
        assertEquals(2L, s.count())
        assertEquals("Since", s.get(since.id)!!.caption)
        assertTrue(s.file(since.file).isFile)
    }

    @Test fun searchFindsCaptions() {
        val r = repo(); val s = r.memories
        SearchIndex.clear()
        val stamp = r.db.indexStamp
        val a = s.add(1145360, { png(400, 300).inputStream() }, caption = "Beat the Bone Hydra with the bow")!!
        s.add(1145360, { png(400, 300).inputStream() })   // no caption: nothing to find
        assertTrue("a memory write moves the index stamp", r.db.indexStamp > stamp)
        val idx = SearchIndex.get(r, r.games.value).index
        val hit = Everything.search(idx, "hydra").first { it.kind == Kind.MEMORY }.hits.single().doc
        assertEquals("memory:${a.id}", hit.ref)
        assertEquals(1145360, hit.appid)
        assertTrue(hit.sub, "Hades" in hit.sub)
        assertTrue(File(hit.image).isFile)
        assertEquals(listOf(Kind.MEMORY), Everything.search(idx, "photos: bow").map { it.kind })
        // Gone from the phone: gone from search.
        s.delete(a.id)
        assertTrue(Everything.search(SearchIndex.get(r, r.games.value).index, "hydra").none { it.kind == Kind.MEMORY })
    }

    @Test fun migrationKeepsEverythingElse() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val name = "memories-migration-test.db"
        ctx.deleteDatabase(name)
        val old = object : android.database.sqlite.SQLiteOpenHelper(ctx, name, null, Db.MIGRATIONS.size - 1) {
            override fun onCreate(db: android.database.sqlite.SQLiteDatabase) {
                for (mg in Db.MIGRATIONS.dropLast(1)) mg.split(';').map { it.trim() }.filter { it.isNotEmpty() }.forEach { db.execSQL(it) }
            }
            override fun onUpgrade(db: android.database.sqlite.SQLiteDatabase, o: Int, n: Int) {}
        }
        old.writableDatabase.execSQL("INSERT INTO goals(appid, text, created_at) VALUES(620, 'kept', 1)")
        old.close()
        val db = Db(ctx, name)
        assertEquals(16, Db.MIGRATIONS.size)
        assertEquals("kept", db.one("SELECT text FROM goals") { it.getString(0) })
        assertEquals(0L, db.long("SELECT COUNT(*) FROM memories"))
        db.close(); ctx.deleteDatabase(name)
    }
}
