package com.emotionalleaves.gamelibrary.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import com.emotionalleaves.gamelibrary.domain.Memories
import com.emotionalleaves.gamelibrary.domain.Memory
import java.io.File
import java.io.InputStream
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/**
 * Database and files of 📸 Memories. Each picture is copied into the app's own storage ([dir]/<appid>/<uuid>.jpg,
 * at most [Memories.MAX_EDGE] px, turned the right way up) with a small thumbnail beside it; the `memories` table
 * holds the row (caption, moment, size). Nothing keeps a link to where a picture came from, and nothing here ever
 * sends one anywhere: a picture only leaves the phone when you share it yourself.
 *
 * A row whose picture isn't on this phone (a backup restored on a new phone carries the rows, not the pictures) is
 * simply left out of every list. Deleting moves the files aside for a day, so Undo can put them back.
 * Every write goes through [Db.exec]/[Db.insert], so Search everything notices captions. Call it all off the main thread.
 */
class MemoryStore(private val db: Db, private val root: () -> File) {
    /** The memories folder (filesDir/memories). Found once, by the first read (which is always off the main thread). */
    val dir: File by lazy(root)
    private val trash: File get() = File(dir, TRASH)

    /** Where a memory's picture (or thumbnail, [rel]) lives. */
    fun file(rel: String): File = File(dir, rel)

    private val COLS = "id, appid, file, thumb, caption, taken_at, added_at, w, h"
    private fun row(c: android.database.Cursor) = Memory(c.getLong(0), c.getInt(1), c.getString(2), c.getString(3), c.getStringOrNull(4) ?: "",
        c.getLong(5), c.getLong(6), c.getInt(7), c.getInt(8))

    /** True when its picture is on this phone. */
    fun present(m: Memory): Boolean = file(m.file).isFile

    /** Every memory (or one game's), newest moment first; rows without their picture are left out. */
    fun all(appid: Int? = null): List<Memory> =
        (if (appid == null) db.query("SELECT $COLS FROM memories ORDER BY taken_at DESC, id DESC", row = ::row)
        else db.query("SELECT $COLS FROM memories WHERE appid=? ORDER BY taken_at DESC, id DESC", appid, row = ::row)).filter(::present)

    /** Memories from [from] (inclusive) to [to] (exclusive), epoch seconds: for the play journal's days. */
    fun between(from: Long, to: Long): List<Memory> =
        db.query("SELECT $COLS FROM memories WHERE taken_at >= ? AND taken_at < ? ORDER BY taken_at DESC, id DESC", from, to, row = ::row).filter(::present)

    fun get(id: Long): Memory? = db.one("SELECT $COLS FROM memories WHERE id=?", id, row = ::row)

    /** How many there are (rows; the pictures aren't checked). */
    fun count(): Long = db.long("SELECT COUNT(*) FROM memories")

    /**
     * Today's "on this day" memory, if there's one. The database finds the few rows from about this day of the month
     * (in local time); only those are checked exactly, and only theirs have their picture looked for.
     */
    fun onThisDay(today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): Memories.Pick? =
        Memories.onThisDay(onThisDayRows(today, zone).filter { Memories.monthsAgoToday(it, today, zone) != null }.filter(::present), today, zone)

    /** Rows from about this day of the month, before today (pictures not checked): see [onThisDay]. */
    internal fun onThisDayRows(today: LocalDate, zone: ZoneId): List<Memory> {
        val days = Memories.onThisDayDays(today).joinToString(",")
        val before = today.plusDays(1).atStartOfDay(zone).toEpochSecond()
        return db.query("SELECT $COLS FROM memories WHERE taken_at < ? AND " +
            "CAST(strftime('%d', taken_at, 'unixepoch', 'localtime') AS INTEGER) IN ($days) ORDER BY taken_at DESC, id DESC", before, row = ::row)
    }

    /** The memories from [days] (local dates), by day; only those days' pictures are looked for (the play journal). */
    fun onDays(days: Set<LocalDate>, zone: ZoneId = ZoneId.systemDefault()): Map<LocalDate, List<Memory>> {
        if (days.isEmpty()) return emptyMap()
        val from = days.min().atStartOfDay(zone).toEpochSecond()
        val to = days.max().plusDays(1).atStartOfDay(zone).toEpochSecond()
        return db.query("SELECT $COLS FROM memories WHERE taken_at >= ? AND taken_at < ? ORDER BY taken_at DESC, id DESC", from, to, row = ::row)
            .groupBy { java.time.Instant.ofEpochSecond(it.takenAt).atZone(zone).toLocalDate() }
            .filterKeys { it in days }
            .mapValues { (_, l) -> l.filter(::present) }
            .filterValues { it.isNotEmpty() }
    }

    /**
     * Copies a picture in for [appid]. [open] opens the picked picture afresh each time it's called (it's read three
     * times: its size, its EXIF, the picture). [takenAt]: the moment (null: the photo's own date, else [now]).
     * Returns the new memory, or null when it isn't a picture this phone can read (nothing is left behind then).
     */
    fun add(appid: Int, open: () -> InputStream?, caption: String = "", takenAt: Long? = null, now: Long = ProgressStore.now(),
            zone: ZoneId = ZoneId.systemDefault()): Memory? {
        val name = UUID.randomUUID().toString()
        val rel = "$appid/$name.jpg"
        val relThumb = "$appid/${name}_thumb.jpg"
        val full = file(rel); val small = file(relThumb)
        val saved = runCatching { MemoryImages.save(open, full, small, zone, now) }.getOrNull()
        if (saved == null) { full.delete(); small.delete(); return null }
        val id = synchronized(this) {
            db.insert("INSERT INTO memories(appid, file, thumb, caption, taken_at, added_at, w, h) VALUES(?,?,?,?,?,?,?,?)",
                appid, rel, relThumb, Memories.cleanCaption(caption).ifEmpty { null }, takenAt ?: saved.takenAt ?: now, now, saved.w, saved.h)
        }
        return get(id)
    }

    fun setCaption(id: Long, text: String) {
        db.exec("UPDATE memories SET caption=? WHERE id=?", Memories.cleanCaption(text).ifEmpty { null }, id)
    }

    fun setTakenAt(id: Long, at: Long) { db.exec("UPDATE memories SET taken_at=? WHERE id=?", at, id) }

    /** Deletes a memory; its files wait a day in the trash. Returns it, for [restore] (Undo). */
    @Synchronized
    fun delete(id: Long, now: Long = ProgressStore.now()): Memory? {
        val m = get(id) ?: return null
        db.exec("DELETE FROM memories WHERE id=?", id)
        trash.mkdirs()
        for (rel in listOf(m.file, m.thumb)) {
            val f = file(rel)
            val t = File(trash, f.name)
            if (f.isFile && (f.renameTo(t) || runCatching { f.copyTo(t, overwrite = true); f.delete() }.isSuccess)) t.setLastModified(now * 1000)
        }
        return m
    }

    /** Puts back what [delete] took, exactly as it was (same id). */
    @Synchronized
    fun restore(m: Memory) {
        for (rel in listOf(m.file, m.thumb)) {
            val f = file(rel); val t = File(trash, f.name)
            if (t.isFile && !f.exists()) { f.parentFile?.mkdirs(); if (!t.renameTo(f)) runCatching { t.copyTo(f); t.delete() } }
        }
        db.exec("INSERT OR REPLACE INTO memories(id, appid, file, thumb, caption, taken_at, added_at, w, h) VALUES(?,?,?,?,?,?,?,?,?)",
            m.id, m.appid, m.file, m.thumb, m.caption.ifEmpty { null }, m.takenAt, m.addedAt, m.w, m.h)
    }

    /** Lets go of deleted pictures older than [TRASH_SECONDS] (their Undo is long gone). */
    fun emptyTrash(now: Long = ProgressStore.now()) {
        trash.listFiles()?.forEach { if (now * 1000 - it.lastModified() > TRASH_SECONDS * 1000) it.delete() }
    }

    /** A copy of the picture in the share folder (the only place the app's file provider can hand out), for sharing. */
    fun shareCopy(m: Memory, cacheDir: File): File? {
        val src = file(m.file).takeIf { it.isFile } ?: return null
        val dir = File(cacheDir, "share").apply { mkdirs() }
        // One at a time: an older shared copy isn't kept around.
        dir.listFiles()?.filter { it.name.startsWith("memory-") }?.forEach { it.delete() }
        return File(dir, "memory-${m.id}.jpg").also { src.copyTo(it, overwrite = true) }
    }

    /**
     * A backup's row: the same memory (same picture file) is updated; anything else comes in under a new id, so it
     * never replaces a different memory here. Its picture may not be on this phone; then it stays hidden.
     * A backup without a caption never wipes the one written here since.
     */
    internal fun importRow(cols: List<String>, vals: List<Any?>) {
        val row = cols.zip(vals).toMap().toMutableMap()
        val f = row["file"]?.toString() ?: return
        if (!SAFE_PATH.matches(f) || row["thumb"]?.toString()?.let { SAFE_PATH.matches(it) } == false) return
        val same = db.one("SELECT id FROM memories WHERE file=?", f) { it.getLong(0) }
        row.remove("id")
        if (same != null) {
            db.exec("UPDATE memories SET caption=COALESCE(NULLIF(?, ''), caption), taken_at=COALESCE(?, taken_at) WHERE id=?", row["caption"], row["taken_at"], same)
        } else {
            val c = row.keys.filter { it in IMPORT_COLS }
            db.exec("INSERT INTO memories(${c.joinToString(",")}) VALUES(${c.joinToString(",") { "?" }})", *c.map { row[it] }.toTypedArray())
        }
    }

    companion object {
        const val FOLDER = "memories"
        private const val TRASH = ".trash"
        /** How long a deleted picture waits before it's really gone. */
        const val TRASH_SECONDS = 86400L
        private val IMPORT_COLS = setOf("appid", "file", "thumb", "caption", "taken_at", "added_at", "w", "h")
        /** "<appid>/<uuid>(_thumb).jpg": a backup can never point a row anywhere else. */
        private val SAFE_PATH = Regex("\\d+/[0-9a-fA-F-]+(_thumb)?\\.jpg")
    }
}

/** Reading a picked picture and saving it small, upright and as a JPEG (no metadata carried over). */
internal object MemoryImages {
    class Saved(val w: Int, val h: Int, val takenAt: Long?)

    fun save(open: () -> InputStream?, full: File, thumb: File, zone: ZoneId, now: Long): Saved? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        (open() ?: return null).use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val exif = runCatching { open()?.use { ExifInterface(it) } }.getOrNull()
        val orientation = exif?.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) ?: ExifInterface.ORIENTATION_NORMAL
        val taken = Memories.exifTime(exif?.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL), zone, now)
            ?: Memories.exifTime(exif?.getAttribute(ExifInterface.TAG_DATETIME), zone, now)
        val bytes = if (android.os.Build.VERSION.SDK_INT >= 28) readUpTo(open, Memories.DECODE_BUDGET) else null
        val big = (if (bytes != null && android.os.Build.VERSION.SDK_INT >= 28) decodeFitted(bytes) else null)
            ?: decodeSampled(open, bounds, orientation) ?: return null
        val small = transform(big, ExifInterface.ORIENTATION_NORMAL, Memories.THUMB_EDGE)
        try {
            write(big, full); write(small, thumb)
            return Saved(big.width, big.height, taken)
        } finally {
            if (small !== big) small.recycle()
            big.recycle()
        }
    }

    /** The picture's file as it is (still compressed), or null when it's bigger than [max] bytes (or can't be read). */
    private fun readUpTo(open: () -> InputStream?, max: Long): ByteArray? = runCatching {
        (open() ?: return null).use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
                if (out.size() > max) return null
            }
            out.toByteArray()
        }
    }.getOrNull()

    /**
     * Android 9+: decoded straight to its saved size ([Memories.MAX_EDGE] on the long edge, never larger), so a big
     * photo is never held whole (only its compressed file, a few MB). ImageDecoder turns it upright for its EXIF
     * orientation itself, so there's no turning afterwards.
     */
    @androidx.annotation.RequiresApi(28)
    private fun decodeFitted(bytes: ByteArray): Bitmap? = runCatching {
        android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(java.nio.ByteBuffer.wrap(bytes))) { dec, info, _ ->
            dec.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
            val (tw, th) = Memories.fit(info.size.width, info.size.height, Memories.MAX_EDGE)
            if (tw > 0 && th > 0 && (tw != info.size.width || th != info.size.height)) dec.setTargetSize(tw, th)
        }
    }.getOrNull()

    /** Android 8 (or a file too big to hold): the decoder can only halve, within [Memories.DECODE_BUDGET] (see [Memories.decodePlan]); turned upright and shrunk after. */
    private fun decodeSampled(open: () -> InputStream?, bounds: BitmapFactory.Options, orientation: Int): Bitmap? {
        val plan = Memories.decodePlan(bounds.outWidth, bounds.outHeight, opaque = bounds.outMimeType == "image/jpeg")
        val opts = BitmapFactory.Options().apply {
            inSampleSize = plan.sample
            inPreferredConfig = if (plan.rgb565) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
        }
        val raw = (open() ?: return null).use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
        val big = transform(raw, orientation, Memories.MAX_EDGE)
        if (big !== raw) raw.recycle()
        return big
    }

    /** [src] turned upright for its EXIF [orientation] and shrunk so its long edge is at most [max]. */
    fun transform(src: Bitmap, orientation: Int, max: Int): Bitmap {
        val (ow, oh) = Memories.oriented(src.width, src.height, orientation)
        val (tw, _) = Memories.fit(ow, oh, max)
        val rot = Memories.rotation(orientation)
        val flip = Memories.mirrored(orientation)
        if (rot == 0 && !flip && tw == ow) return src
        val s = tw.toFloat() / ow
        val m = Matrix()
        if (flip) m.postScale(-1f, 1f)
        if (rot != 0) m.postRotate(rot.toFloat())
        m.postScale(s, s)
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
    }

    private fun write(b: Bitmap, f: File) {
        f.parentFile?.mkdirs()
        val tmp = File(f.parentFile, f.name + ".tmp")
        // Transparent parts (a PNG screenshot) become a dark ground instead of JPEG's black-or-garbage.
        val opaque = if (b.hasAlpha()) Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888).also {
            android.graphics.Canvas(it).apply { drawColor(0xFF15131F.toInt()); drawBitmap(b, 0f, 0f, null) }
        } else b
        try {
            tmp.outputStream().buffered().use { opaque.compress(Bitmap.CompressFormat.JPEG, Memories.QUALITY, it) }
        } finally { if (opaque !== b) opaque.recycle() }
        if (!tmp.renameTo(f)) { tmp.copyTo(f, overwrite = true); tmp.delete() }
    }
}
