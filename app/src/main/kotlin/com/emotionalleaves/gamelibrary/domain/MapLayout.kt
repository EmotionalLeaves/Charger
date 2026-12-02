package com.emotionalleaves.gamelibrary.domain

/** Pure geometry for the Map (mind-map tree). Units are dp. */
object MapLayout {
    data class Node(
        val id: String, val kind: String, val label: String, val x: Float, val y: Float, val w: Float, val h: Float,
        val color: Long, val count: Int = 0, val root: String = "", val group: String = "", val appid: Int = 0, val appids: List<Int> = emptyList(),
    )

    data class Edge(val a: String, val b: String, val colorA: Long, val colorB: Long, val drop: Boolean = false)

    data class Layout(val nodes: List<Node>, val edges: List<Edge>, val width: Float, val height: Float) {
        val byId = nodes.associateBy { it.id }
    }

    // Sized so the collapsed tree is about 600 dp wide: on a phone it opens at ~0.65x and stays readable.
    const val PILL_W = 250f; const val PILL_H = 56f
    const val GAME_W = 220f; const val GAME_H = 44f
    const val BRANCH_W = 170f; const val BRANCH_H = 50f
    const val X_ROOT = 12f; const val X_BRANCH = 96f; const val X_GROUP = 316f; const val X_GAME = 346f
    const val GAP_GROUP = 18f; const val GAP_GAME = 8f; const val GAP_BRANCH = 36f
    const val ROOT_COLOR = 0xFF8B5CF6

    /** root -> group -> games (only non-empty roots, groups sorted by size). */
    fun tree(games: List<GameView>): LinkedHashMap<String, LinkedHashMap<String, List<GameView>>> {
        val out = LinkedHashMap<String, LinkedHashMap<String, List<GameView>>>()
        for (r in Genres.ROOTS) {
            val inRoot = games.filter { it.root == r }
            if (inRoot.isEmpty()) continue
            val groups = inRoot.groupBy { it.group }.entries.sortedWith(compareBy({ -it.value.size }, { it.key }))
            out[r] = LinkedHashMap<String, List<GameView>>().apply { groups.forEach { put(it.key, it.value) } }
        }
        return out
    }

    fun groupId(root: String, group: String) = "g:$root:$group"

    fun layout(games: List<GameView>, expanded: Set<String>): Layout {
        val t = tree(games)
        val nodes = ArrayList<Node>()
        val edges = ArrayList<Edge>()
        val branches = ArrayList<Node>()
        var y = 40f
        for ((root, groups) in t) {
            val top = y
            for ((group, items) in groups) {
                val gid = groupId(root, group)
                val color = Genres.color(group)
                val pillY = y
                nodes += Node(gid, "group", group, X_GROUP, y, PILL_W, PILL_H, color, items.size, root, group,
                    appids = items.sortedByDescending { it.playtime }.take(3).map { it.appid })
                y += PILL_H + GAP_GROUP
                if (gid in expanded) {
                    // Games hang *under* their genre, indented, so a phone never has to scroll sideways.
                    var gy = pillY + PILL_H + GAP_GAME
                    for (g in items.sortedWith(compareBy({ -it.playtime }, { it.name.lowercase() }))) {
                        val id = "a:${g.appid}:$gid"
                        nodes += Node(id, "game", g.name, X_GAME, gy, GAME_W, GAME_H, color, root = root, group = group, appid = g.appid)
                        edges += Edge(gid, id, color, color, drop = true)
                        gy += GAME_H + GAP_GAME
                    }
                    y = gy + GAP_GROUP
                }
            }
            val bid = "b:$root"
            val color = Genres.color(root)
            val bn = Node(bid, "branch", root, X_BRANCH, top + (PILL_H - BRANCH_H) / 2, BRANCH_W, BRANCH_H, color, groups.values.sumOf { it.size }, root)
            branches += bn
            for (group in groups.keys) edges += Edge(bid, groupId(root, group), color, Genres.color(group))
            y += GAP_BRANCH
        }
        val rootN = Node("root", "root", "", X_ROOT, 40f + (PILL_H - 64f) / 2, 64f, 64f, ROOT_COLOR)
        branches.forEach { edges += Edge("root", it.id, ROOT_COLOR, it.color) }
        return Layout(listOf(rootN) + branches + nodes, edges, X_GROUP + PILL_W + 12f, maxOf(y, 300f))
    }

    /** Initial zoom so the content's width fits the screen. */
    fun fitScale(contentW: Float, viewportW: Float, lo: Float = 0.3f, hi: Float = 1f): Float =
        if (contentW <= 0 || viewportW <= 0) 1f else ((viewportW - 8) / contentW).coerceIn(lo, hi)

    /** Path ops for a tidy elbow connector; each op is (kind, coords). */
    sealed interface Op { data class M(val x: Float, val y: Float) : Op; data class L(val x: Float, val y: Float) : Op
        data class Q(val cx: Float, val cy: Float, val x: Float, val y: Float) : Op; data class C(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val x: Float, val y: Float) : Op }

    fun elbow(a: Node, b: Node, radius: Float = 14f): List<Op> {
        val x1 = a.x + a.w; val y1 = a.y + a.h / 2
        val x2 = b.x; val y2 = b.y + b.h / 2
        val trunk = x1 + minOf(28f, (x2 - x1) / 2)
        val dy = y2 - y1
        if (kotlin.math.abs(dy) < 2 * radius) {
            val dx = (x2 - x1) / 2
            return listOf(Op.M(x1, y1), Op.C(x1 + dx, y1, x2 - dx, y2, x2, y2))
        }
        val s = if (dy > 0) 1 else -1
        return listOf(Op.M(x1, y1), Op.L(trunk - radius, y1), Op.Q(trunk, y1, trunk, y1 + s * radius),
            Op.L(trunk, y2 - s * radius), Op.Q(trunk, y2, trunk + radius, y2), Op.L(x2, y2))
    }

    /** Connector from the bottom-left of a genre pill down into an indented game row. */
    fun drop(a: Node, b: Node, radius: Float = 10f): List<Op> {
        val x1 = a.x + 16; val y1 = a.y + a.h
        val x2 = b.x; val y2 = b.y + b.h / 2
        return listOf(Op.M(x1, y1), Op.L(x1, y2 - radius), Op.Q(x1, y2, x1 + radius, y2), Op.L(x2, y2))
    }

    // ------------------------------------------------------------------ list helpers (Group screen)
    val SORTS = linkedMapOf("name" to "Name", "playtime" to "Playtime", "last" to "Last played", "added" to "Recently added", "length" to "⏱️ Shortest")
    val FILTERS = linkedMapOf("all" to "All", "played" to "Played", "unplayed" to "Not started", "Playing" to "Playing",
        "Finished" to "Finished", "Dropped" to "Dropped", "Not for me" to "Not for me")

    fun sortGames(games: List<GameView>, key: String): List<GameView> = when (key) {
        "playtime" -> games.sortedWith(compareBy({ -it.playtime }, { it.name.lowercase() }))
        "last" -> games.sortedWith(compareBy({ -it.lastPlayed }, { it.name.lowercase() }))
        "added" -> games.sortedWith(compareBy({ -it.firstSeen }, { it.name.lowercase() }))
        // Shortest typical playthrough first; games with no known length go last.
        "length" -> games.sortedWith(compareBy({ Logic.lengthHints[it.appid]?.takeIf { l -> l > 0 } ?: Int.MAX_VALUE }, { it.name.lowercase() }))
        else -> games.sortedBy { it.name.lowercase() }
    }

    fun filterGames(games: List<GameView>, played: String): List<GameView> = when (played) {
        "played" -> games.filter { it.playtime > 0 }
        "unplayed" -> games.filter { it.playtime == 0 }
        "all" -> games
        else -> games.filter { (it.status ?: "Backlog") == played }
    }
}
