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
 */
object Backup {
    const val FORMAT = "game-library-backup"
    /** Tables that hold things only you made. Steam data (games, tags, details) comes back by itself on sync. */
    val TABLES = listOf("user_game", "sessions", "xp_events", "activity", "badges", "cards", "pack_log", "world", "dlc_names")
    private val SECRET_SETTINGS = setOf("steam_key", "store_owned", "store_connected", "store_owned_at")

    fun export(db: Db): String {
        val out = LinkedHashMap<String, JsonElement>()
        out["format"] = JsonPrimitive(FORMAT)
        out["version"] = JsonPrimitive(2)
        out["exported_at"] = JsonPrimitive(System.currentTimeMillis() / 1000)
        for (t in TABLES) out[t] = JsonArray(rows(db, "SELECT * FROM $t"))
        out["settings"] = JsonArray(rows(db, "SELECT key, value FROM settings").filter {
            val k = it.jsonObject["key"]?.jsonPrimitive?.content ?: ""
            k !in SECRET_SETTINGS && !k.startsWith("packref:")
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
                        db.exec("INSERT OR REPLACE INTO $t(${cols.joinToString(",")}) VALUES(${cols.joinToString(",") { "?" }})", *vals.toTypedArray())
                        n++
                    }
                }
            }
        } } finally { db.clearSettingsCache() }
        return n
    }
}

/**
 * Weekly safety copy in Downloads/Game Library (no Steam key inside), so an uninstall or a new phone never loses
 * your progress. It stays on the phone; restore it from Settings → Backup → Restore.
 */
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
}
