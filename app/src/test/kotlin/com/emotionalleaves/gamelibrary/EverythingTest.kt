package com.emotionalleaves.gamelibrary

import com.emotionalleaves.gamelibrary.domain.Everything
import com.emotionalleaves.gamelibrary.domain.Everything.Doc
import com.emotionalleaves.gamelibrary.domain.Everything.Kind
import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.ui.screens.LibrarySearch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** "Search everything": folding, ranking, typos, operators, grouping, highlighting, and speed on a big library. */
class EverythingTest {
    private val E = Everything

    private fun game(name: String, playtime: Long = 0, body: String = "") = Doc(Kind.GAME, name, body = body, appid = name.hashCode(), weight = playtime)
    private fun index(vararg docs: Doc) = Everything.Index(docs.toList())
    private fun titles(idx: Everything.Index, q: String, kind: Kind = Kind.GAME) = E.search(idx, q).firstOrNull { it.kind == kind }?.hits?.map { it.doc.title }.orEmpty()

    @Test fun foldingIgnoresCaseAccentsAndPunctuation() {
        assertEquals("pokemon", E.fold("Pokémon"))
        assertEquals("baldurs gate 3", E.fold("Baldur's Gate 3"))
        assertEquals("tom clancys the division", E.fold("Tom Clancy’s The Division™"))
        assertEquals("half life 2", E.fold("Half-Life®  2"))
        assertEquals("strasse", E.fold("Straße"))
        assertEquals("ostergotland", E.fold("Östergötland"))
        assertEquals("cafe", E.fold("  CAFÉ!! "))
        assertEquals("", E.fold("✨ 🎮"))
        // The map points every folded character back at the character it came from.
        val (f, map) = E.foldMapped("Café Noir")
        assertEquals("cafe noir", f)
        assertEquals(listOf(0, 1, 2, 3, 4, 5, 6, 7, 8), map.toList())
        val (f2, map2) = E.foldMapped("Baldur's  Gate")
        assertEquals("baldurs gate", f2)
        assertEquals(7, map2[6])   // "s" is after the apostrophe
        assertEquals(8, map2[7])   // the space is the first of the two
        assertEquals(10, map2[8])  // "g" after the double space
    }

    @Test fun exactAndPrefixNamesComeFirstThenWordPrefixThenInsideThenOtherText() {
        val idx = index(
            game("Hades", 10), game("Hades II", 500), game("Shades of Doom", 9000), game("The Hades Run", 3),
            game("Cozy Grove", 1, body = "hades fan game"),
        )
        assertEquals(listOf("Hades", "Hades II", "The Hades Run", "Shades of Doom", "Cozy Grove"), titles(idx, "hades"))
        // Equal matches: more played first.
        val idx2 = index(game("Star Dew", 5), game("Star Fox", 50), game("Starfield", 1))
        assertEquals(listOf("Star Fox", "Star Dew", "Starfield"), titles(idx2, "star"))
        assertEquals(listOf("Starfield"), titles(idx2, "starf"))
        // Every word has to match somewhere.
        assertEquals(listOf("Star Dew"), titles(idx2, "dew star"))
        assertEquals(emptyList<String>(), titles(idx2, "star wars"))
    }

    @Test fun oneLetterOnlyMatchesTheStartOfAWord() {
        val idx = index(game("Celeste"), game("Stardew Valley"), game("Slay the Spire"))
        assertEquals(listOf("Slay the Spire", "Stardew Valley"), titles(idx, "s").sorted())
        assertEquals(listOf("Celeste"), titles(idx, "les"))
    }

    @Test fun typosAreForgivenForLongerWords() {
        assertTrue(E.oneEdit("stardew", "stardew"))
        assertTrue(E.oneEdit("stardw", "stardew"))      // missing letter
        assertTrue(E.oneEdit("starddew", "stardew"))    // extra letter
        assertTrue(E.oneEdit("stsrdew", "stardew"))     // wrong letter
        assertTrue(E.oneEdit("stadrew", "stardew"))     // swapped letters
        assertFalse(E.oneEdit("stdraew", "stardew"))
        assertFalse(E.oneEdit("stardust", "stardew"))
        val idx = index(game("Stardew Valley", 100), game("Hollow Knight", 50), game("Celeste", 10))
        assertEquals(listOf("Stardew Valley"), titles(idx, "stradew"))
        assertEquals(listOf("Stardew Valley"), titles(idx, "stsrd"))       // a typo while still typing
        assertEquals(listOf("Hollow Knight"), titles(idx, "hollow knigt"))
        assertEquals(listOf("Celeste"), titles(idx, "celest"))
        assertEquals(listOf("Celeste"), titles(idx, "xeleste"))            // even the first letter
        // Short words must be right (too many near misses otherwise).
        assertEquals(emptyList<String>(), titles(idx, "cel3"))
        // Typo matches rank after real ones and are labelled as close.
        val idx2 = index(game("Hades"), game("Hadess Quest"), game("Shades"))
        val g = E.search(idx2, "hadess").first()
        assertEquals("Hadess Quest", g.hits.first().doc.title)
        assertTrue(g.hits.drop(1).all { it.rank >= E.FUZZY_RANK })
    }

    @Test fun accentsAndApostrophesDontMatter() {
        val idx = index(game("Pokémon Legends"), game("Baldur's Gate 3"), game("Tom Clancy’s The Division"))
        assertEquals(listOf("Pokémon Legends"), titles(idx, "pokemon"))
        assertEquals(listOf("Pokémon Legends"), titles(idx, "POKÉ"))
        assertEquals(listOf("Baldur's Gate 3"), titles(idx, "baldurs"))
        assertEquals(listOf("Baldur's Gate 3"), titles(idx, "baldur's gate"))
        assertEquals(listOf("Tom Clancy’s The Division"), titles(idx, "clancy's"))
    }

    @Test fun operatorsRestrictToOneKind() {
        assertEquals(Kind.NOTE, E.parse("notes: boss").kind)
        assertEquals(listOf("boss"), E.parse("notes: boss").words)
        assertEquals(Kind.NOTE, E.parse("NOTE:boss fight").kind)
        assertEquals(Kind.ACH, E.parse("ach: secret").kind)
        assertEquals(Kind.NEWS, E.parse("news:").kind)
        assertEquals(Kind.SETTING, E.parse("settings: theme").kind)
        assertNull(E.parse("re:zero").kind)                        // not an operator: just text
        assertEquals(listOf("re", "zero"), E.parse("re:zero").words)
        assertEquals("notes: boss", E.withKind("boss", Kind.NOTE))
        assertEquals("ach: boss", E.withKind("notes: boss", Kind.ACH))
        assertEquals("boss", E.withKind("notes:  boss", null))
        assertEquals("re:zero", E.withKind("re:zero", null))

        val idx = index(game("Boss Rush", 10), Doc(Kind.NOTE, "The boss in area 2 is hard", "Your note on Hades", appid = 1),
            Doc(Kind.ACH, "Boss Slayer", "Hades", appid = 1), Doc(Kind.NOTE, "Cozy evening", appid = 2))
        // Games and achievements start with "boss"; the note only has it as a later word.
        assertEquals(listOf(Kind.GAME, Kind.ACH, Kind.NOTE), E.search(idx, "boss").map { it.kind })
        assertEquals(listOf(Kind.NOTE), E.search(idx, "notes: boss").map { it.kind })
        assertEquals(listOf(Kind.ACH), E.search(idx, "ach:boss").map { it.kind })
        // A kind on its own lists everything of that kind.
        assertEquals(2, E.search(idx, "notes:").single().total)
        assertEquals(emptyList<Everything.Group>(), E.search(idx, "news: boss"))
        assertEquals(emptyList<Everything.Group>(), E.search(idx, "   "))
    }

    @Test fun groupsAreOrderedByTheirBestMatchAndCapped() {
        val docs = buildList {
            add(Doc(Kind.FEATURE, "Your sky", body = "stars constellations", ref = "sky"))
            add(game("Skyrim", 900)); add(game("Sky Force", 10)); add(game("Big Sky Country", 1))
            repeat(100) { add(Doc(Kind.ACH, "Sky walker $it", appid = it, weight = it.toLong())) }
        }
        val groups = E.search(Everything.Index(docs), "sky")
        // Games and achievements start with "sky" (rank 1); the feature has it as a later word (rank 2).
        assertEquals(listOf(Kind.GAME, Kind.ACH, Kind.FEATURE), groups.map { it.kind })
        val ach = groups.first { it.kind == Kind.ACH }
        assertEquals(100, ach.total)
        assertEquals(E.GROUP_MAX, ach.hits.size)
        assertEquals("Sky walker 99", ach.hits.first().doc.title)   // heavier first among equals
        // The exact name beats everything.
        assertEquals(Kind.FEATURE, E.search(Everything.Index(docs), "your sky").first().kind)
    }

    @Test fun highlightsMapBackToTheOriginalText() {
        fun lit(text: String, q: String) = E.highlight(text, q).map { text.substring(it.first, it.last + 1) }
        assertEquals(listOf("Star"), lit("Stardew Valley", "star"))
        assertEquals(listOf("Pokém"), lit("Pokémon", "pokem"))
        assertEquals(listOf("Baldur's"), lit("Baldur's Gate", "baldurs"))
        assertEquals(listOf("Hollow", "Knight"), lit("Hollow Knight", "knight hollow"))
        assertEquals(listOf("boss", "boss"), lit("The boss, then another boss", "boss"))
        assertEquals(listOf("Stardew"), lit("Stardew Valley", "stradew"))       // the typo's word
        assertEquals(listOf("les"), lit("Celeste", "les"))                    // inside a word when nothing starts with it
        assertEquals(emptyList<String>(), lit("Celeste", ""))
    }

    @Test fun excerptsCentreOnTheFirstMatch() {
        val long = "We started on the farm and spent a long time fixing fences. " + "Lots of filler words here. ".repeat(10) + "Then the boss in the mines finally fell."
        val ex = E.excerpt(long, E.parse("boss"), 80)
        assertTrue(ex, ex.startsWith("…") && "boss" in ex && ex.length <= 82)
        assertEquals("Short note", E.excerpt("Short\nnote", E.parse("x")))
    }

    @Test fun suggestionsComeFromYourOwnLibrary() {
        val s = E.suggestions(mapOf("Indie" to 400, "Co-op" to 30, "Cozy" to 12, "Puzzle" to 3), listOf("Beat the boss", "boss rush tonight", "farm day"), hasNews = true)
        assertEquals(listOf("co-op", "cozy", "notes: boss", "news: update"), s)
        assertEquals(listOf("cozy", "co-op"), E.suggestions(emptyMap(), emptyList(), false))
    }

    @Test fun findsWhatLibrarySearchFinds() {
        // The same games as the Library search for plain queries (and maybe more: accents and typos).
        val rnd = Random(5)
        val words = listOf("Star", "Dark", "Valley", "Souls", "Hollow", "Knight", "Café", "Zero", "Tom Clancy’s", "Half-Life™")
        val tags = listOf("Action", "RPG", "Cozy", "Open World", "Roguelike", "Farming Sim", "Co-op", "Puzzle")
        val games = List(400) { i ->
            GameView(i, "${words[rnd.nextInt(words.size)]} ${words[rnd.nextInt(words.size)]}", rnd.nextInt(0, 3000), 0, "Games",
                listOf("RPGs", "Puzzle & Platformers")[rnd.nextInt(2)], tags = tags.shuffled(rnd).take(rnd.nextInt(0, 5)))
        }
        val docs = games.map { g -> Doc(Kind.GAME, g.name, body = "${g.group} ${g.tags.take(12).joinToString(" ")}", appid = g.appid, weight = g.playtime.toLong()) }
        val lib = LibrarySearch(games)
        for (q in listOf("star", "dark souls", "cozy", "valley", "knight", "rpg", "zero", "open world", "half life", "co op", "cafe")) {
            val mine = docs.filter { E.rank(it, E.parse(q)) >= 0 }.map { it.appid }.toSet()
            val theirs = lib.search(q, 2000).map { it.appid }
            assertTrue(q, theirs.isNotEmpty() || q == "cafe")
            assertEquals(q, emptyList<Int>(), theirs.filter { it !in mine })
        }
        // Accents: "cafe" finds "Café" here (the Library search needs the é).
        assertTrue(docs.filter { E.rank(it, E.parse("cafe")) >= 0 }.any { "Café" in it.title })
    }

    @Test fun typingStaysFastOnABigLibrary() {
        val rnd = Random(42)
        val words = listOf("Star", "Dark", "Valley", "Souls", "Legend", "Quest", "Hollow", "Knight", "Space", "City", "Farm", "Dungeon", "Tale", "Night",
            "Sky", "Iron", "Blade", "Dream", "Forest", "Ocean", "Cyber", "Punk", "Witch", "Crystal", "Shadow", "Light", "War", "Zero")
        val tags = listOf("Action", "Adventure", "RPG", "Indie", "Strategy", "Simulation", "Casual", "Puzzle", "Platformer", "Roguelike", "Open World",
            "Story Rich", "Pixel Graphics", "Cozy", "Relaxing", "Farming Sim", "Horror", "Survival", "Co-op", "Multiplayer", "Sci-fi", "Fantasy")
        fun name() = "${words[rnd.nextInt(words.size)]} ${words[rnd.nextInt(words.size)]}"
        fun sentence(n: Int) = List(n) { words[rnd.nextInt(words.size)].lowercase() + listOf("", "s", "ing", "ed")[rnd.nextInt(4)] }.joinToString(" ")
        val t0 = System.nanoTime()
        val docs = ArrayList<Doc>()
        repeat(2000) { i -> docs += Doc(Kind.GAME, "${name()} #$i", "12 h · RPGs", "RPGs ${tags.shuffled(rnd).take(12).joinToString(" ")}", 10_000 + i, rnd.nextLong(0, 20_000)) }
        repeat(3000) { i -> docs += Doc(Kind.NOTE, sentence(rnd.nextInt(4, 30)), "Your note", name(), 10_000 + i % 2000, i.toLong()) }
        repeat(3000) { i -> docs += Doc(Kind.JOURNAL, sentence(rnd.nextInt(3, 12)), "A game · 1 Dec", name(), 10_000 + i % 2000, i.toLong()) }
        repeat(20_000) { i -> docs += Doc(Kind.ACH, name(), "A game · 12% of players", name(), 10_000 + i % 2000, i.toLong(), detail = sentence(8)) }
        repeat(1500) { i -> docs += Doc(Kind.NEWS, sentence(6), "A game · Event", name(), 10_000 + i % 2000, i.toLong(), detail = sentence(30)) }
        val idx = Everything.Index(docs)
        val buildMs = (System.nanoTime() - t0) / 1e6
        // Typing a name one letter at a time (with a typo on the way), then a few kinds of search.
        val typing = listOf("s", "st", "sta", "star", "stard", "starde", "stardew", "dark souls", "shadwo", "notes: forest", "ach: crystal", "news: punk", "zzzzzzz")
        repeat(3) { typing.forEach { E.search(idx, it) } }   // warm up
        val times = typing.map { q -> val s = System.nanoTime(); E.search(idx, q); (System.nanoTime() - s) / 1e6 }
        println("PERF everything index build (%d docs)  %8.2f ms".format(idx.size, buildMs))
        typing.zip(times).forEach { (q, ms) -> println("PERF everything search %-16s %8.2f ms".format("\"$q\"", ms)) }
        // Generous on purpose (CI machines vary): a few ms per keystroke on a desktop JVM; only something badly wrong trips this.
        assertTrue("slowest keystroke ${times.max()} ms", times.max() < 1_000)
        assertTrue("build $buildMs ms", buildMs < 10_000)
    }
}
