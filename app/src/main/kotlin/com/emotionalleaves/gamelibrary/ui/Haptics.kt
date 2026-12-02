package com.emotionalleaves.gamelibrary.ui

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Rich haptics for big moments (pack bursts, legendary pulls). Uses the phone's haptic "primitives" where
 * supported (Android 11+, most Pixels/Samsungs), a short waveform otherwise, and does nothing without a vibrator.
 */
object Haptics {
    private fun vibrator(ctx: Context): Vibrator? = runCatching {
        if (Build.VERSION.SDK_INT >= 31) ctx.getSystemService(VibratorManager::class.java).defaultVibrator
        else @Suppress("DEPRECATION") ctx.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
    }.getOrNull()?.takeIf { it.hasVibrator() }

    private fun primitives(v: Vibrator, vararg p: Int) = Build.VERSION.SDK_INT >= 30 && v.areAllPrimitivesSupported(*p)

    /** Rising rumble while a pack charges (0..1). */
    fun charge(ctx: Context, level: Float) {
        val v = vibrator(ctx) ?: return
        runCatching {
            if (primitives(v, VibrationEffect.Composition.PRIMITIVE_LOW_TICK)) {
                v.vibrate(VibrationEffect.startComposition().addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.3f + 0.7f * level).compose())
            } else v.vibrate(VibrationEffect.createOneShot((15 + 25 * level).toLong(), (60 + 150 * level).toInt().coerceIn(1, 255)))
        }
    }

    /** The pack bursting open. */
    fun burst(ctx: Context) {
        val v = vibrator(ctx) ?: return
        runCatching {
            if (primitives(v, VibrationEffect.Composition.PRIMITIVE_THUD, VibrationEffect.Composition.PRIMITIVE_QUICK_RISE)) {
                v.vibrate(VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.8f)
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 1f, 30).compose())
            } else v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 30, 40, 80), intArrayOf(0, 120, 0, 255), -1))
        }
    }

    /** A legendary (or other big) reveal: a spin and a sparkle of clicks. */
    fun legendary(ctx: Context) {
        val v = vibrator(ctx) ?: return
        runCatching {
            if (primitives(v, VibrationEffect.Composition.PRIMITIVE_SPIN, VibrationEffect.Composition.PRIMITIVE_CLICK)) {
                v.vibrate(VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_SPIN, 1f)
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.8f, 60)
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.6f, 60)
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1f, 60).compose())
            } else v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 60, 50, 30, 50, 30, 50, 90), intArrayOf(0, 200, 0, 150, 0, 150, 0, 255), -1))
        }
    }
}
