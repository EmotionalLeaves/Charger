package com.emotionalleaves.gamelibrary.domain

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * "Your sky": every game you've played is a star. Brighter, bigger stars are games you've spent longer with, and
 * each genre group forms its own constellation. Positions are stable (seeded by appid), so your sky stays yours.
 *
 * Coordinates are in a unit square-ish world (0..1 horizontally, 0..[HEIGHT] vertically).
 */
object Sky {
    const val HEIGHT = 1.6f

    data class Star(val appid: Int, val name: String, val x: Float, val y: Float, val mag: Float, val hours: Double, val group: String, val recent: Boolean)
    data class Constellation(val group: String, val cx: Float, val cy: Float, val stars: List<Star>, val links: List<Pair<Int, Int>>) {
        /** A short name for the sky: "Roguelikes & Roguelites" → "Roguelikes", "City/Colony & Management" → "City". */
        val label: String get() = group.split(" & ", "/").first().trim()
        val top: Float get() = stars.minOf { it.y }
    }

    /** Size from hours, gently: 1h ≈ 0.35, 10h ≈ 0.65, 100h+ ≈ 1. */
    fun magnitude(hours: Double): Float = (0.2f + 0.4f * kotlin.math.log10(1 + hours).toFloat()).coerceIn(0.2f, 1f)

    private fun hash(i: Int): Float {
        var h = i.toLong() * 2654435761L xor 0x5DEECE66DL
        h = (h xor (h ushr 13)) * 1274126177L
        return ((h ushr 8) and 0xFFFFFF).toFloat() / 0xFFFFFF.toFloat()
    }

    fun build(games: List<GameView>): List<Constellation> {
        val played = games.filter { it.playtime > 0 && it.root != Genres.ROOT_TOOLS && it.root != Genres.ROOT_DEMOS }
        val groups = played.groupBy { it.group }.entries.sortedByDescending { e -> e.value.sumOf { it.playtime } }
        val n = groups.size
        return groups.mapIndexed { gi, (group, gs) ->
            // Constellation centres on a gentle golden-angle spiral, biggest groups near the middle.
            val a = gi * 2.39996f
            val r = if (n <= 1) 0f else 0.14f + 0.36f * sqrt(gi.toFloat() / (n - 1))
            val cx = (0.5f + cos(a) * r * 0.9f).coerceIn(0.14f, 0.86f)
            val cy = (HEIGHT / 2 + sin(a) * r * HEIGHT * 0.95f).coerceIn(0.16f, HEIGHT - 0.12f)
            val spread = (0.05f + 0.02f * sqrt(gs.size.toFloat())).coerceAtMost(0.13f)
            val stars = gs.sortedByDescending { it.playtime }.mapIndexed { i, g ->
                val ang = hash(g.appid) * 2 * PI.toFloat()
                val rad = if (i == 0) 0f else spread * (0.35f + 0.65f * hash(g.appid * 7 + 3))
                Star(g.appid, g.name, cx + cos(ang) * rad, cy + sin(ang) * rad, magnitude(g.hours), g.hours, group, g.recent > 0)
            }
            Constellation(group, cx, cy, stars, links(stars))
        }
    }

    /** Join the stars like a real constellation: a minimum spanning tree, so it's one connected shape with no loops. */
    fun links(stars: List<Star>): List<Pair<Int, Int>> {
        if (stars.size < 2) return emptyList()
        val inTree = BooleanArray(stars.size).also { it[0] = true }
        val out = ArrayList<Pair<Int, Int>>()
        repeat(stars.size - 1) {
            var best = Float.MAX_VALUE; var bi = -1; var bj = -1
            for (i in stars.indices) if (inTree[i]) for (j in stars.indices) if (!inTree[j]) {
                val dx = stars[i].x - stars[j].x; val dy = stars[i].y - stars[j].y
                val d = dx * dx + dy * dy
                if (d < best) { best = d; bi = i; bj = j }
            }
            inTree[bj] = true; out += bi to bj
        }
        return out
    }
}
