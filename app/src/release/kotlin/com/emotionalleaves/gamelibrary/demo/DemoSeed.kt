package com.emotionalleaves.gamelibrary.demo

/**
 * Release builds: the demo library (src/demo, debug and benchmark builds only) does not exist here, so no intent can
 * fill a real user's database with made-up games.
 */
object DemoSeed {
    @Suppress("UNUSED_PARAMETER")
    fun handle(activity: android.app.Activity, intent: android.content.Intent?) = Unit
}
