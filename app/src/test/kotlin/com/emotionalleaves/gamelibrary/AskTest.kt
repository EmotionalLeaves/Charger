package com.emotionalleaves.gamelibrary

import com.emotionalleaves.gamelibrary.domain.Ask
import com.emotionalleaves.gamelibrary.domain.Ask.Energy
import com.emotionalleaves.gamelibrary.domain.Ask.Novelty
import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.Genres
import com.emotionalleaves.gamelibrary.domain.Logic
import com.emotionalleaves.gamelibrary.domain.Setup
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** 💬 Ask: reading what you say, explaining it back, and ranking the library for it. */
class AskTest {
    private val now = 1_780_000_000L
    private val day = 86_400L

    private val PAD = listOf("Single-player", "Full controller support")
    private val COOP = listOf("Multi-player", "Co-op", "Online Co-op", "Shared/Split Screen Co-op", "Full controller support", "Remote Play Together")

    private fun game(appid: Int, name: String, tags: List<String>, playtime: Int = 0, daysAgo: Int? = null, cats: List<String>? = PAD,
                     status: String? = null, recent: Int = 0) =
        GameView(appid, name, playtime, if (daysAgo == null) 0 else now - daysAgo * day, Genres.ROOT_GAMES, Genres.groupFor(tags = tags),
            status = status, recent = recent, tags = tags, setup = Setup.flags(cats))

    private val LIB = listOf(
        game(1, "Stardew Valley", listOf("Farming Sim", "Life Sim", "Pixel Graphics", "Cozy", "Relaxing"), 9100, 21, COOP),
        game(2, "Hades", listOf("Action Roguelike", "Roguelike", "Hack and Slash", "Mythology"), 3200, 2, PAD, "Playing", recent = 120),
        game(3, "The Witcher 3: Wild Hunt", listOf("Open World", "RPG", "Story Rich", "Fantasy"), 12500, 200),
        game(4, "Phasmophobia", listOf("Horror", "Online Co-Op", "Psychological Horror", "Multiplayer"), 300, 90, COOP),
        game(5, "Doom Eternal", listOf("FPS", "Shooter", "Action", "Fast-Paced"), 0, null),
        game(6, "Portal 2", listOf("Puzzle", "Puzzle Platformer", "First-Person", "Co-op"), 900, 300, COOP),
        game(7, "Celeste", listOf("Precision Platformer", "Platformer", "Pixel Graphics", "Difficult"), 260, 10),
        game(8, "Slay the Spire", listOf("Card Game", "Deckbuilding", "Roguelike", "Strategy"), 2200, 40),
        game(9, "Dead Cells", listOf("Action Roguelike", "Metroidvania", "Roguelite", "Pixel Graphics"), 0, null),
        game(10, "Outer Wilds", listOf("Exploration", "Space", "Mystery", "Story Rich"), 0, null),
        game(11, "Unpacking", listOf("Cozy", "Relaxing", "Casual", "Puzzle"), 200, 21),
        game(12, "It Takes Two", listOf("Co-op", "Platformer", "Adventure", "Split Screen"), 400, 120, COOP),
        game(13, "Factorio", listOf("Automation", "Base Building", "Resource Management", "Simulation"), 600, 70, listOf("Single-player", "Partial Controller Support")),
        game(14, "Vampire Survivors", listOf("Bullet Heaven", "Roguelite", "Pixel Graphics", "Casual"), 1500, 30, COOP),
        game(15, "Disco Elysium", listOf("RPG", "Story Rich", "Detective", "Choices Matter"), 0, null, listOf("Single-player")),
        game(16, "Hades II", listOf("Action Roguelike", "Roguelike", "Mythology", "Hack and Slash"), 0, null),
        game(17, "Euro Truck Simulator 2", listOf("Simulation", "Driving", "Relaxing", "Open World"), 50, 400),
        game(18, "Rocket League", listOf("Sports", "Racing", "Competitive", "Football (Soccer)"), 700, 15, COOP),
    )
    private val names = Ask.Names(LIB)
    private fun p(s: String) = Ask.parse(s, names)

    @After fun reset() { Logic.lengthHints = emptyMap(); Logic.feelHints = emptyMap() }

    // ------------------------------------------------------------------ reading it
    @Test fun theExamplePrompts() {
        p("something cozy for 30 minutes").let { assertTrue(it.cozy); assertEquals(30, it.minutes) }
        p("a story game on the sofa").let { assertEquals(listOf("story"), it.want); assertEquals(Setup.SOFA, it.setup) }
        p("quick roguelike run").let { assertEquals(20, it.minutes); assertEquals(listOf("roguelike"), it.want) }
        assertEquals(Novelty.NEW, p("something new I haven't touched").novelty)
        p("co-op with a friend tonight").let { assertEquals(Setup.TOGETHER, it.setup); assertEquals("a friend", it.who); assertNull(it.minutes) }
        assertEquals(Energy.GENTLE, p("I'm tired").energy)
        // Every example reads as something.
        Ask.EXAMPLES.forEach { assertFalse(it, p(it).isEmpty) }
    }

    @Test fun times() {
        mapOf(
            "20 min" to 20, "20min" to 20, "45 minutes" to 45, "for 10 mins" to 10, "half an hour" to 30, "half hour" to 30, "an hour" to 60,
            "one hour" to 60, "an hour and a half" to 90, "1.5 hours" to 90, "2h" to 120, "a couple of hours" to 120, "two hours" to 120,
            "20-30 minutes" to 30, "20 to 30 min" to 30, "fifteen minutes" to 15, "twenty minutes" to 20, "a few minutes" to 15,
            "quarter of an hour" to 15, "quick" to 20, "something short" to 20, "lunch break" to 20, "before bed" to 20,
            "not too long" to 20, "all evening" to 180, "a long session" to 180, "I've got all night" to 180,
        ).forEach { (s, m) -> assertEquals(s, m, p(s).minutes) }
        assertNull(p("co-op tonight").minutes)
        assertNull(p("It Takes Two").minutes)
    }

    @Test fun energyAndMood() {
        mapOf(
            "I'm tired" to Energy.GENTLE, "so tired" to Energy.GENTLE, "I'm sad" to Energy.GENTLE, "low energy" to Energy.GENTLE, "rough day" to Energy.GENTLE,
            "feeling down" to Energy.GENTLE, "brain fried" to Energy.GENTLE, "I don't want to think" to Energy.GENTLE,
            "something chill" to Energy.CHILL, "relaxing" to Energy.CHILL, "I'd like something chill" to Energy.CHILL,
            "hyped" to Energy.HYPE, "something fast and intense" to Energy.HYPE, "lots of energy" to Energy.HYPE,
            "something thinky" to Energy.FOCUSED, "I want to focus" to Energy.FOCUSED,
        ).forEach { (s, e) -> assertEquals(s, e, p(s).energy) }
        assertNull(p("I'm not tired").energy)
        assertTrue(p("cosy and wholesome").cozy)
        // "I'd like" isn't a game.
        assertEquals(emptyList<Ask.Like>(), p("I'd like something chill").like)
    }

    @Test fun setups() {
        assertEquals(Setup.SOFA, p("on the couch with a controller").setup)
        assertEquals(Setup.SOFA, p("in bed on the steam deck").setup)
        assertEquals(Setup.PHONE, p("on my phone for 10 mins").setup)
        p("play with Sam on the couch").let { assertEquals(Setup.TOGETHER, it.setup); assertEquals("Sam", it.who) }
        p("with my boyfriend").let { assertEquals(Setup.TOGETHER, it.setup); assertEquals("my boyfriend", it.who) }
        assertEquals(Setup.TOGETHER, p("couch co-op").setup)
        assertEquals(Setup.TOGETHER, p("something we can play together").setup)
        assertNull(p("solo please").setup)
        assertNull(p("not with friends").setup)
    }

    @Test fun novelty() {
        mapOf(
            "something new" to Novelty.NEW, "never played" to Novelty.NEW, "from my backlog" to Novelty.NEW,
            "keep going with what I was playing" to Novelty.CONTINUE, "continue my save" to Novelty.CONTINUE,
            "finally finish something" to Novelty.FINISH, "something I'm close to finishing" to Novelty.FINISH,
            "something I know" to Novelty.KNOWN, "an old favourite" to Novelty.KNOWN, "nothing new" to Novelty.KNOWN, "a comfort game" to Novelty.KNOWN,
            "something I haven't played in ages" to Novelty.REVISIT, "haven't touched in a while" to Novelty.REVISIT,
        ).forEach { (s, n) -> assertEquals(s, n, p(s).novelty) }
    }

    @Test fun genresWithSynonyms() {
        mapOf(
            "fps" to "shooter", "shooters" to "shooter", "an rpg" to "rpg", "a jrpg" to "rpg", "metroidvania" to "metroidvania", "farming" to "farming",
            "a puzzle game" to "puzzle", "rogue-lite" to "roguelike", "roguelike" to "roguelike", "story" to "story", "narrative" to "story",
            "visual novel" to "story", "strategy" to "strategy", "turn-based tactics" to "strategy", "racing" to "racing", "football" to "sports",
            "deckbuilder" to "cards", "horror" to "horror", "something spooky" to "horror", "souls-like" to "challenge", "city builder" to "building",
            "sci-fi" to "scifi", "space" to "scifi", "detective" to "mystery", "free to play" to "free",
        ).forEach { (s, t) -> assertTrue("$s → ${p(s).want}", t in p(s).want) }
        // The longer phrase wins: survival horror is horror, a deckbuilder isn't the Steam Deck.
        assertEquals(listOf("horror"), p("survival horror").want)
        p("deckbuilder on the steam deck").let { assertEquals(listOf("cards"), it.want); assertEquals(Setup.SOFA, it.setup) }
        assertEquals(setOf("racing", "sports"), p("racing or sports").want.toSet())
    }

    @Test fun negatives() {
        p("not horror").let { assertEquals(listOf("horror"), it.avoid); assertEquals(emptyList<String>(), it.want) }
        assertEquals(listOf("shooter"), p("no shooters").avoid)
        assertEquals(listOf("horror"), p("anything but horror").avoid)
        assertEquals(listOf("horror"), p("I don't want anything scary").avoid)
        p("cozy but nothing too hard").let { assertTrue(it.cozy); assertEquals(listOf("challenge"), it.avoid) }
        p("no horror, something cozy").let { assertTrue(it.cozy); assertEquals(listOf("horror"), it.avoid) }
        // Without a comma (voice): a "not" doesn't reach past another idea.
        p("no horror something cozy").let { assertTrue(it.cozy); assertEquals(listOf("horror"), it.avoid) }
        p("a story, not sci-fi").let { assertEquals(listOf("story"), it.want); assertEquals(listOf("scifi"), it.avoid) }
        p("roguelike without cards").let { assertEquals(listOf("roguelike"), it.want); assertEquals(listOf("cards"), it.avoid) }
    }

    @Test fun namedGames() {
        p("like Hades").let { assertEquals(listOf(2), it.like.map { l -> l.appid }); assertEquals(emptyList<String>(), it.want) }
        p("something like Hades but quick").let { assertEquals(listOf(2), it.like.map { l -> l.appid }); assertEquals(20, it.minutes) }
        assertEquals(listOf(16), p("similar to hades ii").like.map { it.appid })
        assertEquals(listOf(2), p("a hades-like").like.map { it.appid })
        assertEquals(listOf(3), p("like the witcher").like.map { it.appid })
        assertEquals(listOf(1), p("kind of like stardew valley, on the sofa").like.map { it.appid })
        assertEquals(Setup.SOFA, p("kind of like stardew valley, on the sofa").setup)
        p("something like Minecraft").let { assertEquals("Minecraft", it.like.single().name); assertTrue("Sandbox" in it.like.single().tags) }
        // Not games: "like" the verb.
        assertEquals(emptyList<Ask.Like>(), p("I feel like playing something cozy").like)
        assertTrue(p("I feel like playing something cozy").cozy)
        assertTrue(Ask.parse("").isEmpty); assertTrue(Ask.parse("   ").isEmpty)
    }

    // ------------------------------------------------------------------ saying it back
    @Test fun explainsAsChips() {
        val q = p("something cozy for 30 minutes on the sofa, not horror")
        assertEquals("⏱ 30 min · 🛋 sofa · ☕ cozy · not horror", Ask.explain(q))
        assertEquals("⏱ 1.5 h · 👥 with Sam · ⚡ high energy · shooter", Ask.explain(p("hype shooter with Sam for an hour and a half")))
        assertEquals("⏱ all evening · 🔁 not played in a while · RPG", Ask.explain(p("an rpg I haven't played in ages, all evening")))
        assertEquals("like Hades · no cards", Ask.explain(p("like hades, no cards")))
        // Each chip takes its own piece away.
        val chips = Ask.chips(q)
        assertEquals(listOf("time", "setup", "cozy", "avoid:horror"), chips.map { it.id })
        assertEquals("🛋 sofa · ☕ cozy · not horror", Ask.explain(Ask.without(q, "time")))
        assertEquals("⏱ 30 min · 🛋 sofa · ☕ cozy", Ask.explain(Ask.without(q, "avoid:horror")))
        var all = q; chips.forEach { all = Ask.without(all, it.id) }
        assertTrue(all.isEmpty)
        val l = p("like hades"); assertTrue(Ask.without(l, Ask.chips(l).single().id).isEmpty)
        assertEquals("2 h", Ask.timeLabel(120)); assertEquals("45 min", Ask.timeLabel(45))
    }

    @Test fun whyItFits() {
        val unpacking = LIB.first { it.appid == 11 }
        assertEquals("Cozy, short sessions, and you haven't touched it in 3 weeks", Ask.why(unpacking, p("something cozy for 30 minutes"), now))
        assertEquals("You haven't touched it yet", Ask.why(LIB.first { it.appid == 5 }, Ask.Query(), now))
        assertEquals("A roguelike and you've been playing it lately", Ask.why(LIB.first { it.appid == 2 }, p("roguelike"), now))
        assertTrue(Ask.why(LIB.first { it.appid == 12 }, p("co-op with Sam"), now).contains("made for playing with Sam", ignoreCase = true))
        assertTrue(Ask.why(LIB.first { it.appid == 9 }, p("like hades"), now, LIB.associateBy { it.appid }).contains("a lot like Hades", ignoreCase = true))
        Logic.lengthHints = mapOf(10 to 200)
        assertTrue(Ask.why(LIB.first { it.appid == 10 }, p("all evening"), now).contains("short enough to finish in one go", ignoreCase = true))
        Logic.lengthHints = mapOf(8 to 2400)
        assertEquals("Strategy and you're 91% through", Ask.why(LIB.first { it.appid == 8 }, p("finish some strategy"), now))
        assertEquals("3 weeks", Ask.ago(21)); assertEquals("2 months", Ask.ago(70)); assertEquals("over a year", Ask.ago(400))
        assertEquals("2 months", Ask.ago(56)); assertEquals("6 weeks", Ask.ago(44)); assertEquals("3 months", Ask.ago(80))
    }

    // ------------------------------------------------------------------ ranking
    private fun ask(s: String, turn: Int = 0, previous: Int? = null, prefer: Int? = null, skip: Set<Int> = emptySet()) =
        Ask.answer(LIB, p(s), now, 20_000, turn, previous, prefer, skip)

    @Test fun rankingFitsWhatWasAsked() {
        ask("something cozy for 30 minutes, not horror").let { a ->
            (listOf(a.pick!!) + a.alternates).forEach { assertTrue(it.game.name, Logic.isCozy(it.game)) }
            (listOf(a.pick!!) + a.alternates).forEach { assertFalse(it.game.name, "Horror" in it.game.tags) }
        }
        assertTrue(Ask.isTopic(ask("quick roguelike run").pick!!.game, Ask.topic("roguelike")!!))
        ask("co-op with a friend tonight").let { a -> assertEquals(Setup.Fit.Full, Setup.fit(a.pick!!.game.setup, Setup.TOGETHER)) }
        assertEquals(0, ask("something new I haven't touched").pick!!.game.playtime)
        ask("a story game on the sofa").pick!!.game.let { assertTrue(it.name, Ask.isTopic(it, Ask.topic("story")!!)); assertNotEquals(Setup.Fit.No, Setup.fit(it.setup, Setup.SOFA)) }
        // Like Hades: never Hades itself, and something with runs.
        ask("like Hades").let { a -> assertNotEquals(2, a.pick!!.game.appid); assertTrue(a.pick!!.game.name, a.pick!!.game.appid in setOf(16, 9, 14, 8)) }
        assertEquals(2, ask("keep going with what I was playing").pick!!.game.appid)
        ask("I'm tired").pick!!.game.let { g -> assertFalse(g.name, g.tags.take(8).any { it in setOf("Horror", "Difficult", "Souls-like", "Competitive") }) }
        // No shooters, no horror: neither shows up anywhere in the answer.
        ask("hype, no shooters, no horror").let { a -> (listOf(a.pick!!) + a.alternates).forEach { assertTrue(it.game.name, it.game.appid !in setOf(4, 5)) } }
        // Each answer has a pick, two alternates, all different, and a reason for each.
        ask("anything").let { a -> val ids = (listOf(a.pick!!) + a.alternates).map { it.game.appid }; assertEquals(3, ids.toSet().size); assertTrue((listOf(a.pick!!) + a.alternates).all { it.why.isNotBlank() }) }
    }

    @Test fun sameDaySameAnswerAndAnotherNeverRepeats() {
        val q = "something cozy for 30 minutes"
        assertEquals(ask(q).pick!!.game.appid, ask(q).pick!!.game.appid)
        var prev: Int? = null
        for (t in 0 until 15) {
            val pick = ask(q, turn = t, previous = prev).pick!!.game.appid
            assertNotEquals("turn $t", prev, pick)
            prev = pick
        }
        // Another walks through several different games, not just two.
        assertTrue((0 until Ask.WINDOW).map { ask("anything", turn = it).pick!!.game.appid }.toSet().size >= 4)
        // Even if the pool shifts under it, the game just shown isn't shown again straight away.
        val first = ask(q).pick!!.game.appid
        assertNotEquals(first, ask(q, turn = Ask.WINDOW, previous = first).pick!!.game.appid)
        // A tapped alternate becomes the pick; "Not this one" leaves it out.
        val alt = ask(q).alternates.first().game.appid
        assertEquals(alt, ask(q, prefer = alt).pick!!.game.appid)
        assertTrue(ask(q, skip = setOf(first)).let { a -> (listOf(a.pick!!) + a.alternates).none { it.game.appid == first } })
    }

    @Test fun honestWhenNothingFits() {
        // No metroidvania with that setup and length: the closest, and a note saying so.
        val a = Ask.answer(LIB.filter { it.appid != 9 }, p("metroidvania"), now)
        assertNotNull(a.pick); assertTrue(a.notes.single().contains("metroidvania"))
        // Said no to everything: no pick (never something you said no to).
        val none = Ask.answer(LIB.filter { it.appid in setOf(4) }, p("not horror"), now)
        assertNull(none.pick); assertTrue(none.notes.isNotEmpty())
        assertNull(Ask.answer(emptyList(), p("cozy"), now).pick)
        // Finished and dropped games, tools and demos are never picked.
        val done = LIB.map { if (it.appid != 7) it.copy(status = "Finished") else it }
        assertEquals(7, Ask.answer(done, p("cozy"), now).pick!!.game.appid)
    }

    @Test fun rankingTwoThousandGamesIsQuick() {
        val tags = listOf("Action", "Adventure", "RPG", "Indie", "Strategy", "Simulation", "Casual", "Puzzle", "Platformer", "Roguelike", "Roguelite",
            "Open World", "Story Rich", "Pixel Graphics", "Cozy", "Relaxing", "Farming Sim", "Horror", "Survival", "Co-op", "FPS", "Shooter", "Sci-fi",
            "Fantasy", "Card Game", "Deckbuilding", "Metroidvania", "Souls-like", "City Builder", "Automation", "Sandbox", "Exploration", "Difficult", "Racing", "Sports")
        val rnd = Random(7)
        val big = (0 until 2000).map { i ->
            val t = tags.shuffled(rnd).take(rnd.nextInt(4, 14))
            GameView(10_000 + i, "Game number $i ${tags[i % tags.size]}", if (rnd.nextInt(3) == 0) 0 else rnd.nextInt(1, 20_000),
                if (rnd.nextBoolean()) now - rnd.nextLong(1, 400) * day else 0, Genres.ROOT_GAMES, Genres.groupFor(tags = t), tags = t,
                setup = Setup.flags(if (rnd.nextBoolean()) COOP else PAD), recent = if (rnd.nextInt(20) == 0) 60 else 0)
        }
        val queries = Ask.EXAMPLES + listOf("like game number 12", "no horror, no shooters, cozy, 20 min, sofa", "hype roguelike with Sam for an hour",
            "something I haven't played in ages, strategy or city builder", "finish an rpg", "anything")
        val t0 = System.nanoTime()
        val n = Ask.Names(big)
        repeat(3) { r -> queries.forEach { s -> val a = Ask.answer(big, Ask.parse(s, n), now, turn = r); assertNotNull(s, a.pick) } }
        val ms = (System.nanoTime() - t0) / 1_000_000
        println("PERF ask: ${queries.size * 3} answers over 2,000 games in $ms ms")
        assertTrue("took $ms ms", ms < 4000)
    }
}
