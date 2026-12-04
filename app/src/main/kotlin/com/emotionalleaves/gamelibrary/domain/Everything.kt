package com.emotionalleaves.gamelibrary.domain

import androidx.compose.runtime.Immutable

/**
 * "Search everything": one search over the whole app (games, features, your notes and goals, journal entries, achievements,
 * game news, collections, wishlist and suggestions, settings). Pure logic only: folding, ranking, operators, grouping,
 * highlighting. The index is built from the database in data/SearchIndex; the screen is ui/screens/SearchEverything.
 *
 * Ranking, best first: the whole name, the start of the name, every word starting a word of the name, inside the name,
 * starting a word of the other text (tags, descriptions…), inside it, and last a typo-tolerant match (one edit, for
 * words of [FUZZY_MIN] letters or more). Accents, case and apostrophes don't matter ("pokemon" finds "Pokémon",
 * "baldurs" finds "Baldur's Gate 3").
 */
object Everything {
    /** Words this long or longer forgive one typo (a missing, extra, wrong or swapped letter). */
    const val FUZZY_MIN = 5
    /** Each group shows this many before "Show more". */
    const val FIRST_SHOWN = 3
    /** A group never lists more than this many (a hint to type more instead). */
    const val GROUP_MAX = 60
    /** Recent searches remembered. */
    const val RECENT_MAX = 8

    /** What a result is. [ops]: the prefixes that restrict a search to this kind ("notes: boss"). In display order. */
    enum class Kind(val title: String, val emoji: String, val ops: List<String>) {
        GAME("Games", "🎮", listOf("game", "games")),
        FEATURE("In the app", "✨", listOf("app", "feature", "features")),
        SETTING("Settings", "⚙️", listOf("settings", "setting")),
        NOTE("Your notes", "📝", listOf("notes", "note")),
        GOAL("Goals", "🎯", listOf("goals", "goal", "todo")),
        MEMORY("Memories", "📸", listOf("memories", "memory", "photos", "photo")),
        JOURNAL("Play journal", "📔", listOf("journal", "diary", "session", "sessions")),
        ACH("Achievements", "🏅", listOf("ach", "achievement", "achievements")),
        NEWS("Game news", "📰", listOf("news")),
        COLLECTION("Collections", "📁", listOf("collection", "collections", "coll")),
        STORE("Wishlist & suggestions", "🛒", listOf("wish", "wishlist", "store", "suggestions")),
        ;
        /** The prefix shown on chips and in hints ("notes:"). */
        val op: String get() = ops.first()
    }

    /**
     * One searchable thing. [title] is what's shown big (and matched first), [sub] a small line under it (shown, not
     * searched), [body] more text that's searched but not shown (tags, a description, the game's name…).
     * [weight]: higher comes first among equally good matches (playtime, recency). [ref]: the kind's own id
     * (a feature id, a news url, a collection name…). [image]: a picture to show instead of the game's cover (an
     * achievement's icon). [detail]: a longer line shown under the title and searched too (an achievement's
     * description, a post's first sentences). The folded text is worked out once, when the index is built.
     */
    @Immutable
    class Doc(val kind: Kind, val title: String, val sub: String = "", val body: String = "", val appid: Int = 0, val weight: Long = 0,
              val ref: String = "", val image: String = "", val detail: String = "") {
        /** " " + the folded title, then (after a space) the folded detail and body. One string per doc keeps big indexes small. */
        internal val hay: String
        /** How long the folded title is (it's hay[1 .. titleLen]). */
        internal val titleLen: Int
        init {
            val ft = fold(title)
            titleLen = ft.length
            val rest = if (body.isEmpty() && detail.isEmpty()) "" else fold("$detail $body")
            hay = if (rest.isEmpty()) " $ft" else " $ft $rest"
        }
        val key: String get() = "${kind.name}:$appid:$ref:$title"
    }

    /** A parsed search: an optional kind ("notes:"), and the folded words. */
    data class Query(val kind: Kind?, val words: List<String>) {
        val phrase: String = words.joinToString(" ")
        val isEmpty: Boolean get() = kind == null && words.isEmpty()
        internal val spaced: Array<String> = words.map { " $it" }.toTypedArray()
    }

    @Immutable class Hit(val doc: Doc, val rank: Int)
    /** One kind's results: the best [hits] (at most [GROUP_MAX]) and how many matched in all. */
    @Immutable class Group(val kind: Kind, val hits: List<Hit>, val total: Int)

    /** Everything searchable, split by kind once so a "notes:" search only looks at notes. */
    class Index(docs: List<Doc>, val suggestions: List<String> = emptyList()) {
        internal val byKind: Map<Kind, Array<Doc>> = docs.groupBy { it.kind }.mapValues { it.value.toTypedArray() }
        val size: Int = docs.size
        fun count(kind: Kind): Int = byKind[kind]?.size ?: 0
    }

    // ------------------------------------------------------------------ operators
    private val OP = Regex("^\\s*([A-Za-z]+)\\s*:(.*)$", RegexOption.DOT_MATCHES_ALL)

    /** "notes: boss" → only your notes, for "boss". An unknown prefix ("re:zero") is just text. */
    fun parse(raw: String): Query {
        var kind: Kind? = null
        var rest = raw
        OP.find(raw)?.let { m ->
            val k = m.groupValues[1].lowercase()
            Kind.entries.firstOrNull { k in it.ops }?.let { kind = it; rest = m.groupValues[2] }
        }
        return Query(kind, fold(rest).split(' ').filter { it.isNotEmpty() }.distinct())
    }

    /** [raw] restricted to [kind] ("notes: boss"), or with any prefix taken off when [kind] is null ("boss"). */
    fun withKind(raw: String, kind: Kind?): String {
        val m = OP.find(raw)
        val rest = (if (m != null && Kind.entries.any { m.groupValues[1].lowercase() in it.ops }) m.groupValues[2] else raw).trimStart()
        return if (kind == null) rest else "${kind.op}: $rest"
    }

    // ------------------------------------------------------------------ ranking
    // Per word, best first (doc ranks add 2: 0 is the whole name, 1 the start of the name).
    private const val T_TITLE_WORD = 0
    private const val T_TITLE_IN = 1
    private const val T_BODY_WORD = 2
    private const val T_BODY_IN = 3
    private const val T_FUZZY_TITLE = 4
    private const val T_FUZZY_BODY = 5
    /** Ranks at or past this are typo matches (the screen says "Close matches"). */
    const val FUZZY_RANK = T_FUZZY_TITLE + 2

    /**
     * How well one doc matches, lower is better; -1 when it doesn't. A kind-only search ("notes:") matches every doc of
     * that kind. [typos] false: only real matches (cheaper; [search] looks for typos only where real matches are few).
     */
    fun rank(d: Doc, q: Query, typos: Boolean = true): Int {
        if (q.words.isEmpty()) return if (q.kind == null) -1 else 2
        val pl = q.phrase.length
        if (pl <= d.titleLen && d.hay.startsWith(q.phrase, 1)) return if (pl == d.titleLen) 0 else 1
        var worst = 0
        for (i in q.words.indices) {
            val t = wordTier(d, q.words[i], q.spaced[i], typos)
            if (t < 0) return -1
            if (t > worst) worst = t
        }
        return worst + 2
    }

    private fun wordTier(d: Doc, w: String, sw: String, typos: Boolean): Int {
        val h = d.hay; val end = d.titleLen + 1   // the title is h[1 until end]; words never cross the space after it
        // The first place a word starts with it: in the title if it's there at all (the title comes first).
        val at = h.indexOf(sw)
        if (at >= 0 && at + sw.length <= end) return T_TITLE_WORD
        // One or two letters inside a word are too vague ("s" is in nearly everything): those must start a word.
        if (w.length >= 2) { val i = h.indexOf(w, 1); if (i >= 0 && i + w.length <= end) return T_TITLE_IN }
        if (at >= 0) return T_BODY_WORD
        if (w.length >= 3 && h.indexOf(w, end) >= 0) return T_BODY_IN
        if (!typos || w.length < FUZZY_MIN) return -1
        if (fuzzyToken(h, w, end) >= 0) return T_FUZZY_TITLE
        if (h.length > end && fuzzyToken(h, w, h.length, end) >= 0) return T_FUZZY_BODY
        return -1
    }

    /** A kind with fewer real matches than this also lists close (typo) matches; with more, typos would only be noise. */
    const val TYPOS_IF_FEWER = 8

    /** Searches [index], best groups first. Groups are ordered by their best match, then by [Kind] order. */
    fun search(index: Index, raw: String): List<Group> = search(index, parse(raw))

    fun search(index: Index, q: Query): List<Group> {
        if (q.isEmpty) return emptyList()
        val out = ArrayList<Group>()
        for (kind in Kind.entries) {
            if (q.kind != null && q.kind != kind) continue
            val docs = index.byKind[kind] ?: continue
            val hits = ArrayList<Hit>()
            val ranks = IntArray(docs.size)
            for (i in docs.indices) { val r = rank(docs[i], q, typos = false); ranks[i] = r; if (r >= 0) hits += Hit(docs[i], r) }
            // A second, slower look for typos only when real matches are few (and some word is long enough to have one).
            if (hits.size < TYPOS_IF_FEWER && q.words.any { it.length >= FUZZY_MIN })
                for (i in docs.indices) if (ranks[i] < 0) { val r = rank(docs[i], q); if (r >= 0) hits += Hit(docs[i], r) }
            if (hits.isEmpty()) continue
            hits.sortWith(HIT_ORDER)
            out += Group(kind, if (hits.size > GROUP_MAX) hits.subList(0, GROUP_MAX).toList() else hits, hits.size)
        }
        out.sortWith(compareBy({ it.hits.first().rank }, { it.kind.ordinal }))
        return out
    }

    private val HIT_ORDER = Comparator<Hit> { a, b ->
        var c = a.rank.compareTo(b.rank)
        if (c == 0) c = b.doc.weight.compareTo(a.doc.weight)
        if (c == 0) c = a.doc.title.compareTo(b.doc.title, ignoreCase = true)
        c
    }

    // ------------------------------------------------------------------ folding
    /** Lower case, no accents, no apostrophes, anything that isn't a letter or digit becomes one space, trimmed. */
    fun fold(s: String): String = foldInto(s, null)

    /** [fold], and for each folded character the index of the character it came from in [s]. */
    fun foldMapped(s: String): Pair<String, IntArray> {
        val map = IntArrayBuilder()
        val f = foldInto(s, map)
        return f to map.toArray()
    }

    private class IntArrayBuilder { var a = IntArray(32); var n = 0
        fun add(v: Int) { if (n == a.size) a = a.copyOf(n * 2); a[n++] = v }
        fun drop() { n-- }
        fun toArray() = a.copyOf(n) }

    private fun foldInto(s: String, map: IntArrayBuilder?): String {
        val sb = StringBuilder(s.length)
        // Where the run of separators waiting to become one space started (-1: none), so the space maps back to it.
        var space = -1
        fun put(c: Char, from: Int) {
            if (space >= 0 && sb.isNotEmpty()) { sb.append(' '); map?.add(space) }
            space = -1
            sb.append(c); map?.add(from)
        }
        for (i in s.indices) {
            val ch = s[i]
            when {
                ch in 'a'..'z' || ch in '0'..'9' -> put(ch, i)
                ch in 'A'..'Z' -> put(ch + 32, i)
                ch == '\'' || ch == '’' || ch == 'ʼ' || ch == '`' || ch == '‘' -> {}
                ch.code < 128 -> { if (space < 0) space = i }
                else -> {
                    val special = SPECIAL[ch]
                    if (special != null) { for (c in special) put(c, i); continue }
                    if (!Character.isLetterOrDigit(ch)) { if (Character.getType(ch) != Character.NON_SPACING_MARK.toInt() && space < 0) space = i; continue }
                    val lower = Character.toLowerCase(ch)
                    val dec = java.text.Normalizer.normalize(lower.toString(), java.text.Normalizer.Form.NFD)
                    var any = false
                    for (c in dec) if (Character.isLetterOrDigit(c)) { put(c, i); any = true }
                    if (!any) put(lower, i)
                }
            }
        }
        return sb.toString()
    }

    private val SPECIAL = mapOf('ß' to "ss", 'æ' to "ae", 'Æ' to "ae", 'œ' to "oe", 'Œ' to "oe", 'ø' to "o", 'Ø' to "o", 'ł' to "l", 'Ł' to "l",
        'đ' to "d", 'Đ' to "d", 'ı' to "i", 'þ' to "th", 'Þ' to "th", '™' to "", '®' to "", '©' to "")

    // ------------------------------------------------------------------ typos
    /** True if [a] and [b] (b's characters [bs, be)) differ by at most one insert, delete, change or swap of neighbours. */
    fun oneEdit(a: String, b: CharSequence, bs: Int = 0, be: Int = b.length): Boolean {
        val la = a.length; val lb = be - bs
        if (la - lb > 1 || lb - la > 1) return false
        var i = 0
        while (i < la && i < lb && a[i] == b[bs + i]) i++
        if (i == la && i == lb) return true
        return when {
            la == lb -> same(a, i + 1, b, bs + i + 1, la - i - 1) ||
                (i + 1 < la && a[i] == b[bs + i + 1] && a[i + 1] == b[bs + i] && same(a, i + 2, b, bs + i + 2, la - i - 2))
            la == lb + 1 -> same(a, i + 1, b, bs + i, lb - i)
            else -> same(a, i, b, bs + i + 1, la - i)
        }
    }

    private fun same(a: String, ai: Int, b: CharSequence, bi: Int, n: Int): Boolean {
        for (k in 0 until n) if (a[ai + k] != b[bi + k]) return false
        return true
    }

    /**
     * Where the first word of [hay] (folded, words split by single spaces) between [from] and [n] is [w] with one typo,
     * or starts with [w] with one typo (still typing); -1 if none.
     */
    private fun fuzzyToken(hay: String, w: String, n: Int = hay.length, from: Int = 0): Int {
        val lw = w.length
        var s = from
        while (s < n) {
            while (s < n && hay[s] == ' ') s++
            if (s >= n) break
            var e = s
            while (e < n && hay[e] != ' ') e++
            val len = e - s
            // A cheap first look (one of the first two letters lines up) before the real check; typos anywhere still match.
            if (len >= lw - 1 && (hay[s] == w[0] || hay[s] == w[1] || (len > 1 && (hay[s + 1] == w[1] || hay[s + 1] == w[0])))) {
                // A whole word only when it's long enough itself ("starf" isn't a typo of "star").
                if (len >= FUZZY_MIN && oneEdit(w, hay, s, e)) return s
                if (len > lw && oneEdit(w, hay, s, s + lw)) return s
                if (len > lw + 1 && oneEdit(w, hay, s, s + lw + 1)) return s
            }
            s = e
        }
        return -1
    }

    // ------------------------------------------------------------------ showing results
    /** The parts of [text] to highlight for [query]: where each word starts a word, else where it appears, else its typo match. */
    fun highlight(text: String, query: String): List<IntRange> = highlight(text, parse(query))

    fun highlight(text: String, q: Query): List<IntRange> {
        if (q.words.isEmpty() || text.isEmpty()) return emptyList()
        val (f, map) = foldMapped(text)
        val ranges = ArrayList<IntRange>()
        fun add(start: Int, len: Int) { if (len > 0 && start + len <= map.size) ranges += map[start]..map[start + len - 1] }
        for (w in q.words) {
            var found = false
            var at = f.indexOf(w)
            while (at >= 0) {
                if (at == 0 || f[at - 1] == ' ') { add(at, w.length); found = true }
                at = f.indexOf(w, at + 1)
            }
            if (found) continue
            if (w.length >= 2) { at = f.indexOf(w); if (at >= 0) { add(at, w.length); continue } }
            if (w.length >= FUZZY_MIN) {
                val s = fuzzyToken(f, w)
                if (s >= 0) { var e = s; while (e < f.length && f[e] != ' ') e++; add(s, e - s) }
            }
        }
        if (ranges.isEmpty()) return ranges
        ranges.sortBy { it.first }
        val merged = ArrayList<IntRange>()
        for (r in ranges) {
            val last = merged.lastOrNull()
            if (last != null && r.first <= last.last + 1) merged[merged.lastIndex] = last.first..maxOf(last.last, r.last) else merged += r
        }
        return merged
    }

    /**
     * A short piece of a long text (a note, a post) around its first match, on one line: "…the boss in the second
     * area was…". Short texts come back whole (with line breaks made spaces).
     */
    fun excerpt(text: String, q: Query, max: Int = 110): String {
        val flat = text.replace(Regex("\\s+"), " ").trim()
        if (flat.length <= max) return flat
        val first = highlight(flat, q).firstOrNull()?.first ?: 0
        var start = (first - max / 4).coerceAtLeast(0)
        if (start > 0) { val sp = flat.indexOf(' ', start); start = if (sp in start until first) sp + 1 else start }
        var end = (start + max).coerceAtMost(flat.length)
        if (end < flat.length) { val sp = flat.lastIndexOf(' ', end); if (sp > start + max / 2) end = sp }
        return (if (start > 0) "…" else "") + flat.substring(start, end).trim() + (if (end < flat.length) "…" else "")
    }

    // ------------------------------------------------------------------ empty-state ideas
    /** Tags worth suggesting, in this order of niceness (generic ones like "Indie" or "Action" say little). */
    private val NICE_TAGS = listOf("Cozy", "Co-op", "Relaxing", "Roguelike", "Story Rich", "Puzzle", "Farming Sim", "Metroidvania", "Open World",
        "Deckbuilding", "City Builder", "Exploration", "Horror", "Platformer", "Survival", "Strategy", "RPG")
    private val STOP = setOf("this", "that", "with", "from", "have", "just", "then", "than", "they", "them", "what", "when", "were", "will",
        "into", "your", "about", "there", "their", "after", "before", "again", "still", "really", "maybe", "very", "some", "next", "time",
        "played", "playing", "play", "game", "left", "off", "where", "need", "back", "start", "started", "going")

    /**
     * Up to four things to try, from your own library: two tags you have the most of (from a friendly list), the word
     * your notes mention most ("notes: boss"), and "news: update" when there's news. Falls back to "cozy" and "co-op".
     */
    fun suggestions(tagCounts: Map<String, Int>, notes: List<String>, hasNews: Boolean): List<String> {
        val out = ArrayList<String>()
        NICE_TAGS.filter { (tagCounts[it] ?: 0) > 0 }.sortedByDescending { tagCounts[it] ?: 0 }.take(2).forEach { out += it.lowercase() }
        if (out.isEmpty()) out += listOf("cozy", "co-op")
        val words = HashMap<String, Int>()
        for (n in notes) for (w in fold(n).split(' ').toSet()) if (w.length >= 4 && w !in STOP && w.any { it.isLetter() }) words[w] = (words[w] ?: 0) + 1
        words.entries.sortedWith(compareBy({ -it.value }, { it.key })).firstOrNull()?.let { out += "notes: ${it.key}" }
        if (hasNews) out += "news: update"
        return out.take(4)
    }

    // ------------------------------------------------------------------ settings
    /** A row of Settings, findable by name ("theme", "backup", "sound"). [id] is what the screen opens or flips. */
    data class SettingRow(val id: String, val emoji: String, val title: String, val section: String, val words: String)

    val SETTINGS = listOf(
        SettingRow("simple_mode", "🧘", "Low-energy mode", "🧘 Calm & Today", "simple just my pick quiet minimal focus"),
        SettingRow("calm_visuals", "🌙", "Calm visuals", "🧘 Calm & Today", "animation motion effects battery reduce still"),
        SettingRow("today_cards", "🧩", "Choose Today's cards", "🧘 Calm & Today", "hide cards today layout customise customize"),
        SettingRow("pet", "🐣", "Companion", "🧘 Calm & Today", "pet creature buddy hide"),
        SettingRow("notifications", "🔔", "Notifications", "🔔 Notifications", "reminders alerts nudge invitation sale season wishlist"),
        SettingRow("account", "🎮", "Steam account", "🎮 Steam account", "sync key api profile change login steamid"),
        SettingRow("dlc", "🧩", "DLC you own", "🧩 DLC you own", "store sign in wishlist connect"),
        SettingRow("theme", "🎨", "Theme", "🎨 Theme", "colours colors look appearance unlock"),
        SettingRow("icon", "🖼️", "App icon", "🖼️ App icon", "launcher home screen icon"),
        SettingRow("tile", "⚡", "Quick Settings tile", "⚡ Quick Settings tile", "tile shade quick"),
        SettingRow("session", "⏱️", "Default session length", "⏱️ Play", "minutes timer duration session"),
        SettingRow("sound", "🔊", "Sound effects", "⏱️ Play", "audio mute chime volume sfx"),
        SettingRow("whatsnew", "📜", "What's new lately", "⏱️ Play", "changelog version changes"),
        SettingRow("friends", "👥", "Friends", "⏱️ Play", "social friends list privacy"),
        SettingRow("updates", "⬇️", "Updates", "⬇️ Updates", "update version wifi automatic install download"),
        SettingRow("backup", "💾", "Backup & restore", "💾 Backup", "save export import restore csv spreadsheet file"),
        SettingRow("report", "🛟", "Something not working?", "🛟 Something not working?", "bug help report support problem"),
        SettingRow("privacy", "🔒", "Privacy", "🔒 Privacy", "data lengths steamspy"),
    )
}
