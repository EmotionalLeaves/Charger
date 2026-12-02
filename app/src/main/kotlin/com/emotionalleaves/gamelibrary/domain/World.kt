package com.emotionalleaves.gamelibrary.domain

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * The explorable world: every genre is an island, sized by how many games it holds.
 * Fog covers the part you haven't played yet and lifts game by game. Pure geometry, units are dp.
 */
object World {
    data class Island(
        val group: String, val color: Long, val x: Float, val y: Float, val r: Float,
        val total: Int, val tried: Int, val appids: List<Int>, val triedIds: List<Int>, val seed: Int,
    ) {
        val explored: Float get() = if (total == 0) 0f else tried.toFloat() / total
        val discovered: Boolean get() = tried > 0
    }

    data class Map(val islands: List<Island>, val width: Float, val height: Float)

    /** Island radius grows with the square root of its game count, so a 200-game genre isn't 20x a 10-game one. */
    fun radius(n: Int): Float = 46f + 15f * sqrt(n.toFloat())

    const val MARGIN = 70f
    /** Space between coastlines; leaves room for a label under each island. */
    const val GAP = 46f

    fun build(games: List<GameView>): Map {
        val groups = games.filter { it.root != Genres.ROOT_TOOLS && it.root != Genres.ROOT_DEMOS && it.group != Genres.UNSORTED }
            .groupBy { it.group }.entries.sortedWith(compareBy({ -it.value.size }, { it.key }))
        if (groups.isEmpty()) return Map(emptyList(), 600f, 600f)
        // Golden-angle spiral: biggest islands in the middle, smaller ones around, then relax overlaps.
        val golden = PI * (3 - sqrt(5.0))
        val pos = ArrayList<FloatArray>()
        groups.forEachIndexed { i, e ->
            val r = radius(e.value.size)
            val d = if (i == 0) 0.0 else 120.0 * sqrt(i.toDouble()) + 40
            pos += floatArrayOf((d * cos(i * golden)).toFloat(), (d * sin(i * golden)).toFloat(), r)
        }
        repeat(160) {
            for (a in pos.indices) for (b in a + 1 until pos.size) {
                val pa = pos[a]; val pb = pos[b]
                val dx = pb[0] - pa[0]; val dy = pb[1] - pa[1]
                val dist = hypot(dx, dy).coerceAtLeast(0.01f)
                val want = pa[2] + pb[2] + GAP
                if (dist < want) {
                    val push = (want - dist) / 2 / dist
                    pa[0] -= dx * push; pa[1] -= dy * push; pb[0] += dx * push; pb[1] += dy * push
                }
            }
            // A gentle pull to the centre keeps the archipelago compact.
            for (pp in pos) { pp[0] *= 0.995f; pp[1] *= 0.995f }
        }
        val minX = pos.minOf { it[0] - it[2] }; val maxX = pos.maxOf { it[0] + it[2] }
        val minY = pos.minOf { it[1] - it[2] }; val maxY = pos.maxOf { it[1] + it[2] }
        val islands = groups.mapIndexed { i, (group, items) ->
            val sorted = items.sortedWith(compareBy({ -it.playtime }, { it.name }))
            Island(group, Genres.color(group), pos[i][0] - minX + MARGIN, pos[i][1] - minY + MARGIN, pos[i][2], items.size,
                items.count { it.playtime > 0 }, sorted.map { it.appid }, sorted.filter { it.playtime > 0 }.map { it.appid }, group.hashCode())
        }
        return Map(islands, maxX - minX + 2 * MARGIN, maxY - minY + 2 * MARGIN)
    }

    /** Wobbly coastline: [n] points around the island, same shape every time for the same genre. */
    fun coast(island: Island, n: Int = 28): List<Pair<Float, Float>> {
        val rng = Random(island.seed)
        val wobble = List(n) { 0.82f + rng.nextFloat() * 0.3f }
        return List(n) { k ->
            // Smooth the noise with its neighbours so the coast looks like land, not a star.
            val w = (wobble[(k - 1 + n) % n] + 2 * wobble[k] + wobble[(k + 1) % n]) / 4
            val a = 2 * PI * k / n
            Pair(island.x + (cos(a) * island.r * w).toFloat(), island.y + (sin(a) * island.r * w).toFloat())
        }
    }

    /** Where each played game sits on its island (a little settlement). Deterministic per game. */
    fun towns(island: Island): List<Triple<Int, Float, Float>> = island.triedIds.take(40).map { a ->
        val rng = Random(a * 31 + island.seed)
        val ang = rng.nextDouble() * 2 * PI
        val d = sqrt(rng.nextDouble()) * island.r * 0.62
        Triple(a, island.x + (cos(ang) * d).toFloat(), island.y + (sin(ang) * d).toFloat())
    }

    /** Fog puffs that cover the unexplored share of the island. */
    fun fog(island: Island, explored: Float = island.explored): List<Triple<Float, Float, Float>> {
        val unexplored = 1f - explored
        if (unexplored <= 0.02f) return emptyList()
        val rng = Random(island.seed xor 0x5f3759df)
        val count = (6 + island.r / 9f * unexplored).toInt()
        return List(count) {
            val ang = rng.nextDouble() * 2 * PI
            val d = sqrt(rng.nextDouble()) * island.r * 0.85
            Triple(island.x + (cos(ang) * d).toFloat(), island.y + (sin(ang) * d).toFloat(), island.r * (0.28f + rng.nextFloat() * 0.25f) * (0.55f + unexplored * 0.6f))
        }
    }

    fun hit(map: Map, x: Float, y: Float): Island? = map.islands.firstOrNull { hypot(it.x - x, it.y - y) <= it.r * 1.05f }

    /** Regions you've set foot in but haven't been celebrated yet. */
    fun newlyDiscovered(map: Map, known: Set<String>): List<Island> = map.islands.filter { it.discovered && it.group !in known }
}
