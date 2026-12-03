package com.emotionalleaves.gamelibrary.domain

import androidx.compose.runtime.Immutable

/**
 * 🎯 Goals: your own little quest log per game ("Beat the Hydra", "Find the 3rd key", "Try the bow"), so the thread
 * between sessions isn't lost. Goals can have a few steps (one level, never deeper), one open goal or step is "★ Next up",
 * and finishing one pays a little XP, once ever (see [ref]). Pure rules only; the table lives in data/GoalStore.
 */
@Immutable
data class Goal(
    val id: Long, val appid: Int, val parentId: Long?, val text: String, val pos: Int, val doneAt: Long?, val next: Boolean,
    val createdAt: Long,
) {
    val done: Boolean get() = doneAt != null
    val isStep: Boolean get() = parentId != null
}

/** A goal with its steps (open ones in your order first, then the done ones). */
@Immutable
data class GoalTree(val goal: Goal, val steps: List<Goal>) {
    val openSteps: List<Goal> get() = steps.filter { !it.done }
    val doneSteps: Int get() = steps.count { it.done }
}

object Goals {
    /** XP for finishing a goal, and for one of its steps: small on purpose. */
    const val GOAL_XP = 10
    const val STEP_XP = 4
    /** A goal is a handful of steps at most: more than that is a second goal. */
    const val MAX_STEPS = 5
    /** Short enough to read at a glance on Today's card. */
    const val MAX_TEXT = 120
    /** The XP ledger kind (see ProgressStore.award). */
    const val XP_KIND = "goal"

    /** The XP ledger ref for a goal: one award per goal, ever (undo and redo can't earn it twice). */
    fun ref(id: Long) = "goal:$id"

    /** XP for finishing [g]. */
    fun xp(g: Goal) = if (g.isStep) STEP_XP else GOAL_XP

    /** One line, no runs of spaces, at most [MAX_TEXT] characters; blank → null. */
    fun clean(text: String): String? = text.replace(Regex("\\s+"), " ").trim().take(MAX_TEXT).trim().ifEmpty { null }

    private val ORDER = compareBy<Goal>({ it.pos }, { it.id })

    /**
     * The goals of one game as trees, in your order. A step whose goal is gone (or that points at another step) is
     * shown as a goal of its own, so nothing ever disappears.
     */
    fun trees(all: List<Goal>): List<GoalTree> {
        val tops = all.filter { it.parentId == null || all.none { p -> p.id == it.parentId && p.parentId == null } }
        val topIds = tops.map { it.id }.toHashSet()
        val steps = all.filter { it.parentId != null && it.parentId in topIds && it !in tops }.groupBy { it.parentId!! }
        return tops.sortedWith(ORDER).map { t ->
            val s = steps[t.id].orEmpty()
            GoalTree(t, s.filter { !it.done }.sortedWith(ORDER) + s.filter { it.done }.sortedWith(compareBy({ it.doneAt }, { it.id })))
        }
    }

    /** Goals still to do, in your order. */
    fun open(all: List<Goal>): List<GoalTree> = trees(all).filter { !it.goal.done }

    /** Finished goals, newest first (they fold away under "Done (n)"). */
    fun done(all: List<Goal>): List<GoalTree> = trees(all).filter { it.goal.done }.sortedWith(compareByDescending<GoalTree> { it.goal.doneAt }.thenByDescending { it.goal.id })

    /** Everything still to do, in reading order: each open goal, then its open steps. */
    fun order(all: List<Goal>): List<Goal> = open(all).flatMap { listOf(it.goal) + it.openSteps }

    /** The goal or step that's the one obvious next thing to do: the one you starred, else the first open step of your first goal (or that goal). */
    fun nextUp(all: List<Goal>): Goal? {
        val open = order(all)
        open.firstOrNull { it.next }?.let { return it }
        val first = open(all).firstOrNull() ?: return null
        return first.openSteps.firstOrNull() ?: first.goal
    }

    /** True when [g] is starred by you, not just first in line. */
    fun starred(all: List<Goal>): Boolean = order(all).any { it.next }

    /**
     * Who carries the star once [doneId] is finished: the next open thing after it in reading order (its next step,
     * or the next goal), wrapping round to the start; null if nothing's left. Only matters when [doneId] had the star.
     */
    fun nextAfter(all: List<Goal>, doneId: Long): Goal? {
        val before = order(all)
        val i = before.indexOfFirst { it.id == doneId }
        val done = all.firstOrNull { it.id == doneId }
        // A finished goal takes its steps with it.
        val gone = setOf(doneId) + if (done != null && done.parentId == null) all.filter { it.parentId == doneId }.map { it.id } else emptyList()
        val rest = if (i < 0) before else before.drop(i + 1) + before.take(i)
        return rest.firstOrNull { it.id !in gone }
    }

    /** What finishing [id] changes: the ids that become done with it, and whether its goal finishes too. */
    data class Finish(val done: List<Long>, val parentDone: Long?)

    /**
     * Ticking [id]: its open steps finish with it (a goal done is done), and ticking a goal's last open step finishes
     * the goal as well.
     */
    fun finish(all: List<Goal>, id: Long): Finish {
        val g = all.firstOrNull { it.id == id } ?: return Finish(emptyList(), null)
        if (g.done) return Finish(emptyList(), null)
        if (g.parentId == null) return Finish(listOf(id) + all.filter { it.parentId == id && !it.done }.map { it.id }, null)
        val parent = all.firstOrNull { it.id == g.parentId && it.parentId == null }
        val lastStep = parent != null && !parent.done && all.none { it.parentId == parent.id && !it.done && it.id != id }
        return Finish(listOf(id), if (lastStep) parent!!.id else null)
    }

    /** [ids] (siblings) with [from] moved to [to]: the new order, to save as positions 0, 1, 2… */
    fun <T> move(ids: List<T>, from: Int, to: Int): List<T> {
        if (from !in ids.indices || to !in ids.indices || from == to) return ids
        val m = ids.toMutableList()
        m.add(to, m.removeAt(from))
        return m
    }

    /** Can [parent] take another step? (Steps can't have steps, and a goal has [MAX_STEPS] at most.) */
    fun canAddStep(all: List<Goal>, parent: Goal): Boolean =
        parent.parentId == null && all.count { it.parentId == parent.id } < MAX_STEPS

    /** An idea from an achievement: "Try: Hydra Slayer", and the goal it would become. */
    @Immutable
    data class Idea(val label: String, val text: String)

    /**
     * Up to [n] ideas from the achievements you haven't got yet, the ones most players have first (the gentlest next
     * step). Never one that's already a goal. Offline: only what's saved. Nothing is added unless you tap it.
     * [locked]: (name, description, % of players) of each locked achievement.
     */
    fun ideas(locked: List<Triple<String, String, Float>>, goals: List<Goal>, n: Int = 3): List<Idea> {
        val have = goals.map { Everything.fold(it.text) }.toHashSet()
        return locked.filter { it.first.isNotBlank() }.sortedByDescending { it.third }.asSequence()
            .map { (name, desc, _) ->
                val text = clean(if (desc.isNotBlank() && name.length + desc.length < 90) "$name: $desc" else name) ?: name
                Idea("Try: $name", text)
            }
            .filter { Everything.fold(it.text) !in have && have.none { h -> h.startsWith(Everything.fold(it.label.removePrefix("Try: "))) } }
            .distinctBy { it.text }.take(n).toList()
    }

    /** "1 of 3 steps": said only once something's done (no "0/3" staring back). */
    fun stepsLine(t: GoalTree): String? = if (t.steps.isEmpty() || t.doneSteps == 0) null else "${t.doneSteps} of ${t.steps.size} steps"
}
