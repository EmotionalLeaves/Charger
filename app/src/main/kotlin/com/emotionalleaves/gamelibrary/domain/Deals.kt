package com.emotionalleaves.gamelibrary.domain

/**
 * 📡 Deal radar and 🎯 price targets: your wishlist ranked by how good each price is right now, and the price you'd
 * like to hear about. Pure (no database, no network), so the ranking, the verdicts and the "tell me once" rule are
 * unit-tested. Prices are in cents (US store), like [Prices].
 *
 * Tone: information only. Nothing here says "buy", and nothing counts down.
 */
object Deals {
    /** Chip kinds, strongest first. */
    enum class Kind { TARGET, LOWEST, GOOD, WAIT }

    /** The chip on a radar row. */
    @androidx.compose.runtime.Immutable
    data class Chip(val kind: Kind, val text: String)

    val TARGET_MET = Chip(Kind.TARGET, "Target met 🎯")
    val LOWEST = Chip(Kind.LOWEST, "Lowest we've seen")
    val GOOD = Chip(Kind.GOOD, "Good deal")
    val WAIT = Chip(Kind.WAIT, "Wait — it's been cheaper")

    /** One wishlist game as the radar sees it. [keyCents]: an in-stock Instant Gaming key price we already know, in dollars. */
    data class Input(
        val appid: Int, val name: String, val cents: Int, val discount: Int, val priceText: String,
        val history: List<Prices.Point>, val target: Int?, val keyCents: Int? = null,
    )

    @androidx.compose.runtime.Immutable
    data class Deal(
        val appid: Int, val name: String, val cents: Int, val discount: Int, val priceText: String,
        /** Lowest price we've seen (today included), null without history. */
        val lowest: Int?,
        /** The usual full price, when we know it. */
        val regular: Int?,
        val target: Int?,
        val chip: Chip?,
        /** A key that's cheaper than Steam right now (in stock, dollars), else null. */
        val keyCents: Int?,
        /** Higher is a better deal right now (only for ordering). */
        val score: Double,
    ) {
        val targetMet: Boolean get() = targetMet(target, cents)
        /** Cents still to go down to the target (0 when met), null without a target or a price. */
        val toTarget: Int? get() = if (target == null || cents <= 0) null else (cents - target).coerceAtLeast(0)
    }

    /** True when there's a price and it's at or under the target. */
    fun targetMet(target: Int?, cents: Int): Boolean = target != null && target > 0 && cents in 1..target

    /** What the radar knows about one game: its chip, lowest and usual prices, and how good a deal it is. */
    fun deal(i: Input, now: Long): Deal {
        val paid = i.cents > 0
        val stats = if (paid) Prices.stats(i.history + Prices.Point(now, i.cents, i.discount), now) else null
        val verdict = if (paid) Prices.verdict(i.history, i.cents, i.discount, now) else null
        val met = targetMet(i.target, i.cents)
        val chip = when {
            met -> TARGET_MET
            verdict?.kind == Prices.Kind.LOWEST -> LOWEST
            verdict?.kind == Prices.Kind.GOOD -> GOOD
            verdict?.kind == Prices.Kind.WAIT -> WAIT
            else -> null
        }
        val key = i.keyCents?.takeIf { paid && it in 1 until i.cents }
        val lowest = stats?.lowest
        val regular = stats?.regular?.takeIf { lowest != null && it > lowest }
        var score = 0.0
        if (paid) {
            score += i.discount * 0.5
            score += when (chip?.kind) {
                Kind.TARGET -> 100.0; Kind.LOWEST -> 60.0; Kind.GOOD -> 40.0; Kind.WAIT -> -10.0; null -> 0.0
            }
            // How far down from the usual price toward the lowest it is (0 at full price, 1 at the lowest).
            if (lowest != null && regular != null) score += 20.0 * ((regular - i.cents).toDouble() / (regular - lowest)).coerceIn(0.0, 1.0)
            if (key != null) score += minOf(15.0, (i.cents - key) * 30.0 / i.cents)
        } else score = -1000.0   // free or price unknown: nothing to weigh up, so last
        return Deal(i.appid, i.name, i.cents, i.discount, i.priceText, lowest, regular, i.target, chip, key, score)
    }

    enum class Sort(val label: String) {
        BEST("✨ Best deal"), DISCOUNT("🏷️ Biggest discount"), TARGET("🎯 Closest to target")
    }

    /** The radar's order. Ties fall back to the best deal, then the name, so the list never shuffles by itself. */
    fun rank(deals: List<Deal>, sort: Sort = Sort.BEST): List<Deal> {
        val best = compareByDescending<Deal> { it.score }.thenByDescending { it.discount }.thenBy { it.name.lowercase() }.thenBy { it.appid }
        return when (sort) {
            Sort.BEST -> deals.sortedWith(best)
            Sort.DISCOUNT -> deals.sortedWith(compareByDescending<Deal> { if (it.cents > 0) it.discount else -1 }.then(best))
            // Games with a target first, by how far above it they are (as a share of the target: met ones lead).
            Sort.TARGET -> deals.sortedWith(compareBy<Deal> { if (it.target != null && it.cents > 0) 0 else 1 }
                .thenBy { d -> if (d.target != null && d.cents > 0) d.cents.toDouble() / d.target else 0.0 }.then(best))
        }
    }

    /** "$3.00 to go to your $12.00" / "Under your $15.00" (null without a target). */
    fun targetLine(d: Deal): String? {
        val t = d.target ?: return null
        if (d.cents <= 0) return "🎯 Your price: ${Prices.money(t)}"
        return if (d.targetMet) "🎯 Under your ${Prices.money(t)}" else "🎯 ${Prices.money(d.cents - t)} above your ${Prices.money(t)}"
    }

    // ------------------------------------------------------------------ choosing a target

    @androidx.compose.runtime.Immutable
    data class Preset(val label: String, val cents: Int)

    /**
     * Friendly suggestions for a target: the lowest we've seen, 25% off the usual price, and a round number under
     * today's price. Only prices under the usual one, no repeats, highest first.
     */
    fun presets(cents: Int, lowest: Int?, regular: Int?): List<Preset> {
        val base = listOfNotNull(regular, cents.takeIf { it > 0 }).maxOrNull() ?: return emptyList()
        val out = ArrayList<Preset>()
        lowest?.takeIf { it in 1 until base }?.let { out += Preset("Lowest seen · ${Prices.money(it)}", it) }
        snap(base * 3 / 4).takeIf { it in 1 until base }?.let { out += Preset("25% off · ${Prices.money(it)}", it) }
        roundBelow(minOf(base, if (cents > 0) cents else base)).takeIf { it in 1 until base }?.let { out += Preset(Prices.money(it).removeSuffix(".00"), it) }
        return out.distinctBy { it.cents }.sortedByDescending { it.cents }
    }

    /** A round number comfortably under [cents]: whole dollars under $10, fives under $30, tens above. */
    fun roundBelow(cents: Int): Int {
        if (cents <= 100) return 0
        val aim = cents * 9 / 10
        val step = when { aim < 1000 -> 100; aim < 3000 -> 500; else -> 1000 }
        val r = aim / step * step
        return if (r > 0) r else (aim / 100 * 100)
    }

    /** The slider's steps: 25 cents. */
    fun snap(cents: Int): Int = (cents + 12) / 25 * 25

    /** The slider runs from $1 to the usual price (or today's, when that's all we know). */
    fun sliderMax(cents: Int, regular: Int?, target: Int?): Int =
        maxOf(listOfNotNull(regular, cents.takeIf { it > 0 }, target).maxOrNull() ?: 0, 200)

    /** Where the slider starts: your target, else the first suggestion, else 25% off. */
    fun startAt(cents: Int, lowest: Int?, regular: Int?, target: Int?): Int =
        target ?: presets(cents, lowest, regular).firstOrNull()?.cents ?: snap(maxOf(cents, 100) * 3 / 4)

    // ------------------------------------------------------------------ "tell me once"

    /**
     * What the wishlist check should say about targets. [news]: games to name now; [told]: what to remember once they've
     * been named; [keep]: what to remember if nothing is sent this time (only the forgetting).
     */
    data class Check(val news: List<Int>, val told: Map<Int, Int>, val keep: Map<Int, Int>)

    /**
     * Never twice for the same drop: a game is named when its price first gets to your target, and again only after it
     * went back above it (a new drop) or fell at least another 10% below the price you were told about. A target that
     * was removed, or a price that's above the target again, is forgotten. A game whose price we couldn't read this
     * time is left as it was (a hiccup never re-alerts). [prices]: today's price per wishlist game.
     */
    fun check(prices: Map<Int, Int>, targets: Map<Int, Int>, told: Map<Int, Int>): Check {
        val keep = told.filter { (a, _) ->
            val t = targets[a] ?: return@filter false
            val c = prices[a] ?: return@filter true
            targetMet(t, c)
        }
        val news = targets.mapNotNull { (a, t) ->
            val c = prices[a] ?: return@mapNotNull null
            if (!targetMet(t, c)) return@mapNotNull null
            val before = keep[a]
            if (before == null || c <= before * 9 / 10) a else null
        }.sorted()
        return Check(news, keep + news.associateWith { prices.getValue(it) }, keep)
    }
}
