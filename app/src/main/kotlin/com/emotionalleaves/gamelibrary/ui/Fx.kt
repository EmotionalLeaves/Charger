package com.emotionalleaves.gamelibrary.ui

import androidx.compose.foundation.background
import androidx.compose.ui.graphics.lerp

import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.graphics.graphicsLayer
import android.content.Context
import android.graphics.RuntimeShader
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Calm visuals: fewer moving things (for older phones, power saving, or if motion is just too much). */
val LocalCalm = staticCompositionLocalOf { false }

// ------------------------------------------------------------------ phone tilt
/** Phone tilt from gravity, x/y in -1..1, smoothed. Zero when there is no sensor. */
val LocalTilt = staticCompositionLocalOf<State<Offset>> { mutableStateOf(Offset.Zero) }

@Composable
fun rememberTilt(enabled: Boolean = true): State<Offset> {
    val ctx = LocalContext.current
    val state = remember { mutableStateOf(Offset.Zero) }
    DisposableEffect(enabled) {
        if (!enabled) { state.value = Offset.Zero; return@DisposableEffect onDispose { } }
        val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = sm?.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        var base: Offset? = null
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val raw = Offset((-e.values[0] / 9.81f).coerceIn(-1f, 1f), (e.values[1] / 9.81f).coerceIn(-1f, 1f))
                // Relative to how you first held the phone, so "neutral" is however you're holding it.
                val b = base ?: raw.also { base = it }
                val rel = Offset(((raw.x - b.x) * 2.2f).coerceIn(-1f, 1f), ((raw.y - b.y) * 2.2f).coerceIn(-1f, 1f))
                val old = state.value
                val next = Offset(old.x + (rel.x - old.x) * 0.18f, old.y + (rel.y - old.y) * 0.18f)
                // Ignore sensor jitter: when the phone is still, nothing redraws.
                // (A coarse threshold: hand tremor alone shouldn't redraw every tilting card on screen.)
                if (kotlin.math.abs(next.x - old.x) > 0.01f || kotlin.math.abs(next.y - old.y) > 0.01f) state.value = next
                // Drift the neutral point slowly toward the current grip.
                base = Offset(b.x + (raw.x - b.x) * 0.004f, b.y + (raw.y - b.y) * 0.004f)
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        // Only while the app is on screen.
        val owner = (ctx as? androidx.lifecycle.LifecycleOwner)?.lifecycle
        val obs = androidx.lifecycle.LifecycleEventObserver { _, ev ->
            if (ev == androidx.lifecycle.Lifecycle.Event.ON_START && sensor != null) sm?.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
            if (ev == androidx.lifecycle.Lifecycle.Event.ON_STOP) sm?.unregisterListener(listener)
        }
        if (owner != null) owner.addObserver(obs) else if (sensor != null) sm?.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
        onDispose { owner?.removeObserver(obs); sm?.unregisterListener(listener) }
    }
    return state
}

// ------------------------------------------------------------------ holographic foil (AGSL, Android 13+)
internal const val HOLO_SRC = """
uniform float2 size;
uniform float2 tilt;
uniform float time;
uniform float strength;

half3 hue(float h) {
    float3 k = float3(0.0, 2.0/3.0, 1.0/3.0);
    return half3(clamp(abs(fract(h + k) * 6.0 - 3.0) - 1.0, 0.0, 1.0));
}
float hash(float2 p) { return fract(sin(dot(p, float2(127.1, 311.7))) * 43758.5453); }

half4 main(float2 xy) {
    float2 uv = xy / size;
    // Diagonal rainbow bands that slide as the card tilts.
    float band = uv.x * 1.3 + uv.y * 0.9 + tilt.x * 0.9 - tilt.y * 0.6 + time * 0.05;
    half3 rainbow = hue(fract(band * 1.6));
    // A soft glare spot that moves opposite to the tilt, like light on a real card.
    float2 light = float2(0.5 - tilt.x * 0.6, 0.35 - tilt.y * 0.6);
    float glare = smoothstep(0.55, 0.0, distance(uv, light));
    // Glitter: tiny cells that twinkle.
    float2 cell = floor(xy / 5.0);
    float tw = hash(cell);
    float sparkle = step(0.985, tw) * (0.5 + 0.5 * sin(time * 3.0 + tw * 60.0 + tilt.x * 8.0));
    float a = (0.22 + 0.25 * glare) * strength;
    half3 col = rainbow * a + half3(glare * 0.35 * strength) + half3(sparkle * strength);
    return half4(col, clamp(a + sparkle * strength, 0.0, 1.0));
}
"""

internal const val GLARE_SRC = """
uniform float2 size;
uniform float2 tilt;
half4 main(float2 xy) {
    float2 uv = xy / size;
    float2 light = float2(0.5 - tilt.x * 0.7, 0.3 - tilt.y * 0.7);
    float g = smoothstep(0.6, 0.0, distance(uv, light)) * 0.22;
    return half4(half3(g), g);
}
"""

private val shaderOk = Build.VERSION.SDK_INT >= 33

@RequiresApi(33)
private class HoloShaders {
    val holo = RuntimeShader(HOLO_SRC)
    val glare = RuntimeShader(GLARE_SRC)
}

/**
 * Compiled once for the whole app: compiling a shader per card made scrolling stutter. Each draw sets its own
 * uniforms right before drawing, and Android snapshots the shader at that moment, so sharing is safe.
 */
private val sharedHolo: Any? by lazy {
    if (shaderOk) runCatching { HoloShaders() }.onFailure { android.util.Log.w("GL", "holo shader", it) }.getOrNull() else null
}

private val RAINBOW = listOf(Color(0x00FFFFFF), Color(0x66FF6BD5), Color(0x6670E1FF), Color(0x66FFF27A), Color(0x667CFFB2), Color(0x00FFFFFF))

/**
 * Holographic overlay for a card. Shiny cards get the full rainbow foil with glitter; every card gets a light glare.
 * Both follow the phone's tilt (and [extraTilt], e.g. a finger drag). Reads tilt only while drawing: no recomposition.
 */
@Composable
fun Modifier.holoFoil(shiny: Boolean, extraTilt: Offset = Offset.Zero): Modifier {
    val tilt = LocalTilt.current
    // Only shiny cards need a running clock (for the glitter); plain glare just follows the tilt.
    val timeState: State<Float>? = if (shiny) rememberInfiniteTransition(label = "holo").animateFloat(0f, 60f, infiniteRepeatable(tween(60000, easing = LinearEasing)), label = "time") else null
    val shaders = sharedHolo
    if (shaders != null && Build.VERSION.SDK_INT >= 33) {
        shaders as HoloShaders
        return this.drawWithContent {
            drawContent()
            val tv = tilt.value + extraTilt
            // Shaders only run on the GPU; a software canvas (screenshots, some edge cases) gets the simple version.
            if (!drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
                if (shiny) drawRect(Brush.linearGradient(RAINBOW, start = Offset(tv.x * size.width, 0f), end = Offset(size.width * (1 + tv.x), size.height)), blendMode = BlendMode.Screen)
                return@drawWithContent
            }
            if (shiny) {
                shaders.holo.setFloatUniform("size", size.width, size.height)
                shaders.holo.setFloatUniform("tilt", tv.x, tv.y)
                shaders.holo.setFloatUniform("time", timeState?.value ?: 0f)
                shaders.holo.setFloatUniform("strength", 1f)
                drawRect(ShaderBrush(shaders.holo), blendMode = BlendMode.Plus)
            } else {
                shaders.glare.setFloatUniform("size", size.width, size.height)
                shaders.glare.setFloatUniform("tilt", tv.x, tv.y)
                drawRect(ShaderBrush(shaders.glare), blendMode = BlendMode.Plus)
            }
        }
    }
    // Older phones: a sliding rainbow gradient that still follows the tilt.
    return if (!shiny) this else this.drawWithContent {
        drawContent()
        val tv = tilt.value + extraTilt
        val w = size.width
        val x = (((timeState?.value ?: 0f) / 3f) % 1f + tv.x * 0.5f) * w * 2 - w
        drawRect(Brush.linearGradient(RAINBOW, start = Offset(x, 0f), end = Offset(x + w, size.height)), blendMode = BlendMode.Screen)
    }
}

// ------------------------------------------------------------------ living background (AGSL)
internal const val NEBULA_SRC = """
uniform float2 size;
uniform float time;
uniform half4 c1;
uniform half4 c2;
uniform half4 c3;
uniform half4 bg;
uniform float2 tilt;
uniform float light;

float hash(float2 p) { return fract(sin(dot(p, float2(41.3, 289.1))) * 43758.5453); }
float noise(float2 p) {
    float2 i = floor(p); float2 f = fract(p);
    float2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + float2(1, 0)), u.x), mix(hash(i + float2(0, 1)), hash(i + float2(1, 1)), u.x), u.y);
}
float fbm(float2 p) {
    float v = 0.0; float a = 0.5;
    for (int i = 0; i < 2; i++) { v += a * noise(p); p = p * 2.03 + float2(1.7, 9.2); a *= 0.5; }
    return v * 1.33;
}
half4 main(float2 xy) {
    float2 uv = xy / size.y;
    float t = time * 0.035;
    // Domain warping makes the clouds swirl slowly into each other.
    float2 q = float2(fbm(uv * 1.6 + t), fbm(uv * 1.6 + float2(5.2, 1.3) - t));
    float2 r = q * q;   // one warp step is enough at this softness (and half the work)
    float f = fbm(uv * 1.6 + q * 1.5 + tilt * 0.15);
    half3 col = mix(bg.rgb, c1.rgb, half(clamp(f * f * 1.6, 0.0, 0.55)));
    col = mix(col, c2.rgb, half(clamp(length(q) * 0.35 - 0.1, 0.0, 0.35)));
    col = mix(col, c3.rgb, half(clamp(r.x * r.y * 0.55, 0.0, 0.25)));
    // Stars, gently twinkling.
    float2 cell = floor(xy);
    float s = hash(cell);
    float star = step(0.9965, s) * (0.6 + 0.4 * sin(time * 1.5 + s * 90.0));
    col += half3(star * 0.8 * (1.0 - light));
    // Darken towards the bottom so text stays easy to read (light mode: fade towards white instead).
    col *= half(1.0 - 0.35 * (1.0 - light) * (xy.y / size.y));
    col = mix(col, half3(1.0), half(light * 0.3 * (xy.y / size.y)));
    return half4(col, 1.0);
}
"""

@RequiresApi(33)
private class NebulaShader { val s = RuntimeShader(NEBULA_SRC) }

/** Full-screen animated nebula behind everything (GPU shader on Android 13+, soft glowing orbs before that). */
@Composable
fun Nebula(modifier: Modifier = Modifier, animate: Boolean = true, covered: Boolean = false) {
    val hidden = covered && !PerfKnobs.off("fixes")
    val sh = remember { if (shaderOk) runCatching { NebulaShader() }.onFailure { android.util.Log.w("GL", "nebula shader", it) }.getOrNull() else null }
    // The clouds drift slowly: they follow the shared ambient clock (still while you scroll or change screens, see
    // AmbientClock), redrawn at most every 80 ms, and not at all when something covers them or in calm mode.
    // Paused, they keep their place and carry on from it.
    val ambient = rememberAmbient()
    val pausedAt = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val offset = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val live = remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(animate, hidden) {
        val on = animate && !hidden
        if (on && !live.value) { offset.floatValue += ambient.seconds.floatValue - pausedAt.floatValue; live.value = true }
        if (!on && live.value) { pausedAt.floatValue = ambient.seconds.floatValue; live.value = false }
    }
    val timeAnim = remember(ambient) {
        androidx.compose.runtime.derivedStateOf {
            val t = (if (live.value) ambient.seconds.floatValue else pausedAt.floatValue) - offset.floatValue
            kotlin.math.floor(t / 0.08f) * 0.08f
        }
    }
    // Under a screen that paints its own opaque page (and no screen change showing it): nothing to draw at all.
    // It used to be drawn (held still) under such pages anyway: a full-screen layer on every frame that nobody saw.
    if (hidden) { androidx.compose.foundation.layout.Spacer(modifier.fillMaxSize()); return }
    if (sh == null || Build.VERSION.SDK_INT < 33) { Aurora(modifier, animate); return }
    if (PerfKnobs.off("nebula")) { val bg = LocalPalette.current.bg; androidx.compose.foundation.layout.Spacer(modifier.fillMaxSize().background(bg)); return }
    val p = LocalPalette.current
    val brush = remember(sh) { ShaderBrush(sh.s) }   // one brush; each frame only updates the shader's values
    // Drawn at half resolution and scaled up: a quarter of the pixels to shade, and the soft clouds look the same.
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.fillMaxSize()) {
    Canvas(Modifier.requiredSize(maxWidth / 3 + 1.dp, maxHeight / 3 + 1.dp).align(androidx.compose.ui.Alignment.TopStart).graphicsLayer {
        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f); scaleX = 3f; scaleY = 3f
        // Offscreen: rendered into its own half-size buffer, then scaled. Without this the scale is applied while
        // drawing and the shader still runs for every screen pixel.
        compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
    }) {
        if (!drawContext.canvas.nativeCanvas.isHardwareAccelerated) { drawRect(p.bg); return@Canvas }
        sh.s.setFloatUniform("size", size.width, size.height)
        sh.s.setFloatUniform("time", timeAnim.value)
        fun col(name: String, c: Color) { val a = c.toArgb(); sh.s.setFloatUniform(name, ((a shr 16) and 255) / 255f, ((a shr 8) and 255) / 255f, (a and 255) / 255f, 1f) }
        // Light: the same clouds in soft pastels. Black: only the stars, on pure black.
        when (p.mode) {
            Mode.LIGHT -> { col("c1", lerp(p.bg, p.accent, 0.42f)); col("c2", lerp(p.bg, p.accent2, 0.5f)); col("c3", lerp(p.bg, Color(0xFFF472B6), 0.4f)) }
            Mode.AMOLED -> { col("c1", p.bg); col("c2", p.bg); col("c3", p.bg) }
            Mode.DARK -> { col("c1", p.accent); col("c2", p.accent2); col("c3", Color(0xFFF472B6)) }
        }
        col("bg", p.bg)
        sh.s.setFloatUniform("light", if (p.light) 1f else 0f)
        sh.s.setFloatUniform("tilt", 0f, 0f)   // tilt no longer redraws the whole background (it was most of the lag)
        drawRect(brush)
    }
    }
}

// ------------------------------------------------------------------ light rays (pack openings)
/** Rotating god-rays in [color], for big reveals. */
@Composable
fun LightRays(color: Color, modifier: Modifier = Modifier, rays: Int = 14, intensity: Float = 1f) {
    val t = rememberInfiniteTransition(label = "rays")
    val rot by t.animateFloat(0f, 360f, infiniteRepeatable(tween(24000, easing = LinearEasing)), label = "rot")
    val pulse by t.animateFloat(0.75f, 1f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "pulse")
    // Wedges and gradients are built once per size; each frame only rotates and fades them.
    // Built once per size; each frame the layer just turns and fades (no redraw).
    // ModulateAlpha: fading without an offscreen buffer, so rays reaching past the edges aren't clipped to a turning square.
    androidx.compose.foundation.layout.Spacer(modifier.graphicsLayer { rotationZ = rot; alpha = pulse; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha }.drawWithCache {
        val c = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height / 2f)
        val r = size.maxDimension * 0.75f
        val sweep = 360f / rays / 2
        val wedges = androidx.compose.ui.graphics.Path().apply {
            for (i in 0 until rays) {
                val a0 = i * 360f / rays
                moveTo(c.x, c.y)
                lineTo(c.x + r * cos((a0) * PI.toFloat() / 180f), c.y + r * sin((a0) * PI.toFloat() / 180f))
                lineTo(c.x + r * cos((a0 + sweep) * PI.toFloat() / 180f), c.y + r * sin((a0 + sweep) * PI.toFloat() / 180f))
                close()
            }
        }
        val rayBrush = Brush.radialGradient(listOf(color.copy(alpha = 0.55f * intensity), Color.Transparent), c, r)
        val core = Brush.radialGradient(listOf(color.copy(alpha = 0.7f * intensity), Color.Transparent), c, r * 0.45f)
        onDrawBehind {
            drawPath(wedges, rayBrush)
            drawCircle(core, r * 0.45f, c)
        }
    })
}


/**
 * Draws the content once into [layer] (so it can be saved as a picture to share) and shows that layer.
 * Software canvases (tests) can't draw layers, so there it just draws normally.
 */
fun Modifier.recordInto(layer: androidx.compose.ui.graphics.layer.GraphicsLayer): Modifier = this.drawWithContent {
    if (drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
        layer.record { this@drawWithContent.drawContent() }
        drawLayer(layer)
    } else drawContent()
}
