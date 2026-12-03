package com.emotionalleaves.gamelibrary.ui

/**
 * Switches for A/B frame-timing measurements (scripts/jank). Only the debug/benchmark demo seeder sets them, from an
 * adb extra (`--es gl_off nebula,ambient`); release builds never do, so there they are always empty. They last until
 * the process ends.
 */
/*
 * Knobs: nebula (plain background), ambient (no idle motion, no trailers), video (no trailers), winbg (no window
 * background), fulltrailer (the lighter trailer of small phones), fixes (the measured fixes undone, to compare in one run).
 */
object PerfKnobs {
    @Volatile var off: Set<String> = emptySet()
    fun off(knob: String): Boolean = knob in off
}
