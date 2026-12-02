package com.emotionalleaves.gamelibrary.domain

/** The release notes shipped inside the app, for a "what's new since you last looked" sheet. Pure, so it's unit-tested. */
object Changelog {
    data class Entry(val version: String, val title: String, val lines: List<String>)

    fun parse(text: String): List<Entry> = text.split("\n## ").drop(1).mapNotNull { block ->
        val rows = block.lines()
        val v = rows.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        val bullets = rows.drop(1).filter { it.startsWith("- ") }.map { it.removePrefix("- ").trim() }
        if (bullets.isEmpty()) null else Entry(v, bullets.first(), bullets.drop(1))
    }

    /** Numeric, part by part: 2.10.0 is newer than 2.9.3. */
    fun newer(a: String, b: String): Boolean {
        val x = a.split('.', '-').map { it.toIntOrNull() ?: 0 }; val y = b.split('.', '-').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) { val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }; if (d != 0) return d > 0 }
        return false
    }

    /** Entries newer than [seen] (newest first), at most [max]. */
    fun since(entries: List<Entry>, seen: String, max: Int = 12): List<Entry> = entries.filter { seen.isEmpty() || newer(it.version, seen) }.take(max)
}
