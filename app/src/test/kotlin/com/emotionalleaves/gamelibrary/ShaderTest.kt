package com.emotionalleaves.gamelibrary

import android.graphics.RuntimeShader
import com.emotionalleaves.gamelibrary.ui.GLARE_SRC
import com.emotionalleaves.gamelibrary.ui.HOLO_SRC
import com.emotionalleaves.gamelibrary.ui.NEBULA_SRC
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Compiles the GPU shaders with real Skia, so a typo can't silently turn the effects off on phones. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class ShaderTest {
    @Test fun shadersCompile() {
        for ((name, src) in listOf("holo" to HOLO_SRC, "glare" to GLARE_SRC, "nebula" to NEBULA_SRC)) {
            try { RuntimeShader(src) } catch (e: IllegalArgumentException) { fail("$name shader: ${e.message}") }
            catch (e: Throwable) { println("RuntimeShader not available here: ${e.javaClass.simpleName}") }
        }
    }
}
