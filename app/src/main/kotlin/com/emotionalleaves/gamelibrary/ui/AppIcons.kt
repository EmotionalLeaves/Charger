package com.emotionalleaves.gamelibrary.ui

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import androidx.core.content.ContextCompat
import com.emotionalleaves.gamelibrary.MainActivity
import com.emotionalleaves.gamelibrary.R

/**
 * Home-screen icon choice. Each icon is an `<activity-alias>` of MainActivity in the manifest; exactly one is enabled
 * (and so carries the launcher entry) at a time. Widgets, shortcuts and notifications target MainActivity itself, so
 * switching never breaks them.
 */
object AppIcons {
    data class Choice(val id: String, val label: String, val alias: String, val icon: Int, val enabledByDefault: Boolean = false,
                      val months: Set<Int> = emptySet())

    val ALL = listOf(
        Choice("classic", "Classic", "LauncherClassic", R.mipmap.ic_launcher, enabledByDefault = true),
        Choice("midnight", "Midnight", "LauncherMidnight", R.mipmap.ic_launcher_midnight),
        Choice("sunrise", "Sunrise", "LauncherSunrise", R.mipmap.ic_launcher_sunrise),
        Choice("pixel", "Pixel", "LauncherPixel", R.mipmap.ic_launcher_pixel),
        Choice("winter", "Winter", "LauncherWinter", R.mipmap.ic_launcher_winter, months = setOf(11, 12, 1, 2)),
    )

    fun component(ctx: Context, c: Choice) = ComponentName(ctx.packageName, MainActivity::class.java.`package`!!.name + "." + c.alias)

    /** Which choice is live, from each alias's enabled setting (in [ALL]'s order). Falls back to the manifest default. */
    fun activeIndex(states: List<Int>): Int {
        val on = ALL.indices.filter { i ->
            when (states.getOrNull(i)) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, null -> ALL[i].enabledByDefault
                else -> false
            }
        }
        // More than one on (a switch cut short): the non-default one is the one you picked.
        return on.firstOrNull { !ALL[it].enabledByDefault } ?: on.firstOrNull() ?: ALL.indexOfFirst { it.enabledByDefault }
    }

    /** The settings that make [target] the only live icon, in [ALL]'s order. */
    fun statesFor(target: Int): List<Int> = ALL.indices.map {
        if (it == target) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
    }

    fun current(ctx: Context): Choice {
        val pm = ctx.packageManager
        val states = ALL.map { runCatching { pm.getComponentEnabledSetting(component(ctx, it)) }.getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT) }
        return ALL[activeIndex(states)]
    }

    /** Shown in the picker: every everyday icon, seasonal ones in their months, and whatever you're using now. */
    fun offered(month: Int, current: Choice): List<Choice> = ALL.filter { it.months.isEmpty() || month in it.months || it == current }

    /** Switches the launcher icon. The new one is turned on before the others go off, so there's never no way into the app. */
    fun apply(ctx: Context, choice: Choice): Boolean = runCatching {
        val pm = ctx.packageManager
        val target = ALL.indexOf(choice)
        val states = statesFor(target)
        pm.setComponentEnabledSetting(component(ctx, choice), states[target], PackageManager.DONT_KILL_APP)
        ALL.forEachIndexed { i, c -> if (i != target) pm.setComponentEnabledSetting(component(ctx, c), states[i], PackageManager.DONT_KILL_APP) }
        // Long-press shortcuts belong to the launcher entry: hand them to the new one.
        MainActivity.publishShortcuts(ctx)
    }.isSuccess

    /**
     * Switching the live launcher entry while the app is open can close it (Android drops a task whose root alias was
     * just disabled), so a choice is only remembered here and applied when you leave the app.
     */
    fun choose(ctx: Context, db: com.emotionalleaves.gamelibrary.data.Db, choice: Choice) = db.set(PENDING, ALL.indexOf(choice))

    fun pending(db: com.emotionalleaves.gamelibrary.data.Db): Choice? = ALL.getOrNull(db.int(PENDING, -1))

    /** On leaving the app: apply a pending choice; and if the icons are ever in a bad state (none or several on), repair it. */
    fun applyPendingOrRepair(ctx: Context, db: com.emotionalleaves.gamelibrary.data.Db) {
        pending(db)?.let { c -> db.set(PENDING, -1); apply(ctx, c); return }
        val pm = ctx.packageManager
        val on = ALL.count { c ->
            when (runCatching { pm.getComponentEnabledSetting(component(ctx, c)) }.getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> c.enabledByDefault
                else -> false
            }
        }
        if (on != 1) apply(ctx, current(ctx))
    }

    private const val PENDING = "app_icon_pending"

    /** Draws an icon's full layers (not the phone's own mask) so the round preview looks the same on every phone. */
    fun preview(ctx: Context, res: Int, px: Int): Bitmap? = runCatching {
        val d = ContextCompat.getDrawable(ctx, res) ?: return@runCatching null
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        if (d is AdaptiveIconDrawable) {
            // Layers are 108dp with the visible 72dp in the middle: grow them by a quarter on every side.
            val e = px / 4
            listOfNotNull(d.background, d.foreground).forEach { it.setBounds(-e, -e, px + e, px + e); it.draw(canvas) }
        } else { d.setBounds(0, 0, px, px); d.draw(canvas) }
        bmp
    }.getOrNull()
}
