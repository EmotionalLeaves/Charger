package com.emotionalleaves.gamelibrary.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Your own data as one JSON file: statuses, notes, feelings, sessions, XP, trophies, cards and settings.
 * Never includes the Steam key or the store sign-in (those are secrets and easy to set up again).
 * 📸 Memories come as their rows (caption, game, moment), never the pictures: those stay on this phone.
 */
object Backup {
    const val FORMAT = "game-library-backup"
    /** Tables that hold things only you made. Steam data (games, tags, details) comes back by itself on sync. */
    val TABLES = listOf("user_game", "sessions", "xp_events", "activity", "badges", "cards", "pack_log", "world", "dlc_names", "goals", "memories")
    private val SECRET_SETTINGS = setOf("steam_key", "store_owned", "store_connected", "store_owned_at")

    fun export(db: Db): String {
        val out = LinkedHashMap<String, JsonElement>()
        out["format"] = JsonPrimitive(FORMAT)
        out["version"] = JsonPrimitive(2)
        out["exported_at"] = JsonPrimitive(System.currentTimeMillis() / 1000)
        for (t in TABLES) out[t] = JsonArray(rows(db, "SELECT * FROM $t"))
        out["settings"] = JsonArray(rows(db, "SELECT key, value FROM settings").filter {
            val k = it.jsonObject["key"]?.jsonPrimitive?.content ?: ""
            k !in SECRET_SETTINGS && !k.startsWith("packref:") && k != InstantGamingStore.CACHE   // a day-old price cache isn't worth keeping
        })
        return JsonObject(out).toString()
    }

    private fun rows(db: Db, sql: String): List<JsonObject> = db.query(sql) { c ->
        JsonObject((0 until c.columnCount).associate { i ->
            c.getColumnName(i) to when (c.getType(i)) {
                android.database.Cursor.FIELD_TYPE_NULL -> JsonNull
                android.database.Cursor.FIELD_TYPE_INTEGER -> JsonPrimitive(c.getLong(i))
                android.database.Cursor.FIELD_TYPE_FLOAT -> JsonPrimitive(c.getDouble(i))
                else -> JsonPrimitive(c.getString(i))
            }
        })
    }

    /** Merges a backup in (rows with the same key are replaced). Returns the number of rows restored, or null if it isn't a backup. */
    fun import(db: Db, text: String): Int? {
        val root = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return null
        if (root["format"]?.jsonPrimitive?.content != FORMAT) return null
        var n = 0
        val goalIds = HashMap<Long, Long>()   // backup id → id here, for steps whose goal moved
        try { db.tx {
            for (t in TABLES + "settings") {
                val arr = root[t] as? JsonArray ?: continue
                for (row in arr) {
                    val o = row.jsonObject
                    if (t == "settings" && o["key"]?.jsonPrimitive?.content in SECRET_SETTINGS) continue
                    val cols = o.keys.toList()
                    if (cols.any { !it.matches(Regex("[a-z_0-9]+")) }) continue
                    val vals = cols.map { k -> o[k].let { v -> if (v == null || v is JsonNull) null else (v as JsonPrimitive).let { p -> if (p.isString) p.content else p.content.toLongOrNull() ?: p.content.toDoubleOrNull() ?: p.content } } }
                    runCatching {
                        // Goals are written by you, and a fresh install reuses their ids: a merge never replaces a different goal
                        // you have here. The same goal (same id, game and text) is updated; anything else comes in under a new id.
                        if (t == "goals") AutoBackup.importGoal(db, cols, vals, goalIds)
                        // 📸 Rows only (the pictures stay on the phone they were taken on): a different memory is never replaced.
                        else if (t == "memories") MemoryStore(db) { java.io.File(db.appContext.filesDir, MemoryStore.FOLDER) }.importRow(cols, vals)
                        else db.exec("INSERT OR REPLACE INTO $t(${cols.joinToString(",")}) VALUES(${cols.joinToString(",") { "?" }})", *vals.toTypedArray())
                        n++
                    }
                }
            }
        } } finally { db.clearSettingsCache() }
        return n
    }

    /** True when [text] is a Game Library backup (checked before anything is changed or copied). */
    fun isBackup(text: String): Boolean =
        runCatching { Json.parseToJsonElement(text).jsonObject["format"]?.jsonPrimitive?.content == FORMAT }.getOrDefault(false)

    /**
     * Puts your own data back exactly as [text] had it (to undo a restore, which only ever adds): your rows are cleared
     * first, then [text] goes in. Steam data, secrets and pack receipts are left alone. Null if [text] isn't a backup.
     * 📸 Memories aren't cleared: a picture added since the restore keeps its row (clearing it would leave the picture
     * orphaned on the phone), and [text]'s own rows merge back in by picture file without doubling up.
     */
    fun replaceWith(db: Db, text: String): Int? {
        if (!isBackup(text)) return null
        var n: Int? = null
        try {
            db.tx {
                for (t in TABLES) if (t != "memories") db.exec("DELETE FROM $t")
                db.exec("DELETE FROM settings WHERE key NOT IN (${SECRET_SETTINGS.joinToString(",") { "?" }}) AND key NOT LIKE 'packref:%'", *SECRET_SETTINGS.toTypedArray())
                // What was already sent stays sent: undoing never brings back a nudge or a sale alert you've had.
                val kept = KEEP_ON_UNDO.associateWith { k -> db.one("SELECT value FROM settings WHERE key=?", k) { it.getStringOrNull(0) } }
                n = import(db, text) ?: error("not a backup")
                for ((k, v) in kept) if (v == null) db.exec("DELETE FROM settings WHERE key=?", k)
                    else db.exec("INSERT OR REPLACE INTO settings(key, value) VALUES(?,?)", k, v)
            }
        } finally { db.clearSettingsCache() }
        return n
    }

    /** The copy of how things were, saved on the phone just before a restore. */
    const val BEFORE_RESTORE = "before-restore.json"
    /** "Undo the last restore" is offered for this long. */
    // A day: undoing puts back the exact earlier state, so play logged after the restore would go too. Keep that window short.
    const val UNDO_RESTORE_SECONDS = 86400L

    private fun beforeFile(ctx: android.content.Context) = java.io.File(ctx.filesDir, BEFORE_RESTORE)

    /** Notification bookkeeping that an undo keeps as it is now. */
    val KEEP_ON_UNDO = listOf("remind_sent", "remind_day", "sale_season_told", "sale_alerted", "free_alerted", "remind_last_appid", DealStore.TOLD)

    /**
     * The copy of how things are now, written to a side file first. It only becomes the undo point ([commitBeforeRestore])
     * once the restore has actually worked, so a failed restore never replaces an earlier undo point.
     */
    fun stageBeforeRestore(ctx: android.content.Context, db: Db): java.io.File =
        java.io.File(ctx.filesDir, "$BEFORE_RESTORE.tmp").apply { writeText(export(db)) }

    fun commitBeforeRestore(ctx: android.content.Context, staged: java.io.File) { if (!staged.renameTo(beforeFile(ctx))) { staged.copyTo(beforeFile(ctx), overwrite = true); staged.delete() } }

    fun saveBeforeRestore(ctx: android.content.Context, db: Db) = beforeFile(ctx).writeText(export(db))

    fun hasBeforeRestore(ctx: android.content.Context): Boolean = beforeFile(ctx).let { it.exists() && System.currentTimeMillis() - it.lastModified() < UNDO_RESTORE_SECONDS * 1000 }

    /** Back to just before the last restore. False when there's nothing to undo. */
    fun undoRestore(ctx: android.content.Context, db: Db): Boolean {
        val f = beforeFile(ctx)
        if (!hasBeforeRestore(ctx)) return false
        val ok = replaceWith(db, f.readText()) != null
        if (ok) f.delete()
        return ok
    }
}

/**
 * Weekly safety copy in Downloads/Game Library (no Steam key inside), so an uninstall or a new phone never loses
 * your progress. It stays on the phone; restore it from Settings → Backup → Restore.
 */
/** Your library as CSV (opens in Sheets/Excel): name, genre, hours, status, last played, typical length, achievements, collections. */
fun Backup.csv(repo: Repo): String {
    fun q(s: String) = "\"" + s.replace("\"", "\"\"") + "\""
    val len = repo.lengths()
    val ach = repo.db.query("SELECT appid, achieved, total FROM achievements WHERE total>0") { it.getInt(0) to "${it.getInt(1)}/${it.getInt(2)}" }.toMap()
    val colls = repo.collections()
    val zone = java.time.ZoneId.systemDefault()
    val rows = repo.games.value.ifEmpty { repo.loadGames() }.sortedBy { it.name.lowercase() }.map { g ->
        listOf(q(g.name), "${g.appid}", q(g.group), "%.1f".format(java.util.Locale.US, g.playtime / 60.0), q(g.status ?: ""),
            if (g.lastPlayed > 0) java.time.Instant.ofEpochSecond(g.lastPlayed).atZone(zone).toLocalDate().toString() else "",
            len[g.appid]?.let { "%.1f".format(java.util.Locale.US, it / 60.0) } ?: "", ach[g.appid] ?: "",
            q(colls.filterValues { g.appid in it }.keys.joinToString("; "))).joinToString(",")
    }
    return (listOf("Name,App ID,Genre,Hours played,Status,Last played,Typical hours,Achievements,Collections") + rows).joinToString("\n")
}

object AutoBackup {
    const val FILE = "game-library-backup.json"
    const val EVERY_SECONDS = 7 * 86400L

    fun due(db: Db, now: Long = ProgressStore.now()): Boolean = db.bool("auto_backup", true) && now - db.lng("auto_backup_at") >= EVERY_SECONDS

    /** Writes (or overwrites) the backup. Returns true on success. */
    fun write(context: android.content.Context, db: Db): Boolean = android.os.Build.VERSION.SDK_INT >= 29 && runCatching {
        val text = Backup.export(db).toByteArray()
        val resolver = context.contentResolver
        val collection = android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val existing = db.str("auto_backup_uri").takeIf { it.isNotEmpty() }?.let { android.net.Uri.parse(it) }
        val ok = existing?.let { uri -> runCatching { resolver.openOutputStream(uri, "wt")!!.use { it.write(text) }; true }.getOrDefault(false) } ?: false
        if (!ok) {
            val values = android.content.ContentValues().apply {
                put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, FILE)
                put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "application/json")
                put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS + "/Game Library")
            }
            val uri = resolver.insert(collection, values)!!
            resolver.openOutputStream(uri, "wt")!!.use { it.write(text) }
            db.set("auto_backup_uri", uri.toString())
        }
        db.set("auto_backup_at", ProgressStore.now())
        true
    }.getOrDefault(false)

    internal fun importGoal(db: Db, cols: List<String>, vals: List<Any?>, ids: HashMap<Long, Long>) {
        val row = cols.zip(vals).toMap().toMutableMap()
        val id = (row["id"] as? Number)?.toLong()
        (row["parent_id"] as? Number)?.toLong()?.let { p -> ids[p]?.let { row["parent_id"] = it } }
        val same = id != null && db.one("SELECT 1 FROM goals WHERE id=? AND appid=? AND text=?", id, row["appid"], row["text"]) { true } == true
        val taken = id != null && db.one("SELECT 1 FROM goals WHERE id=?", id) { true } == true
        if (id == null || same || !taken) {
            val c = row.keys.toList()
            db.exec("INSERT OR REPLACE INTO goals(${c.joinToString(",")}) VALUES(${c.joinToString(",") { "?" }})", *c.map { row[it] }.toTypedArray())
        } else {
            row.remove("id")
            val c = row.keys.toList()
            db.exec("INSERT INTO goals(${c.joinToString(",")}) VALUES(${c.joinToString(",") { "?" }})", *c.map { row[it] }.toTypedArray())
            db.one("SELECT last_insert_rowid()") { it.getLong(0) }?.let { ids[id] = it }
        }
    }
}
