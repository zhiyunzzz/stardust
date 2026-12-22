package com.stardust.app.ui.theme

import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PaintingStyle
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/**
 * S1a contract tests for the 256x256 nearest-neighbour film grain.
 *
 * The texture itself is generated on-device (a Bitmap is required for the
 * tiled shader), but the luminance generator is pure JVM code and is pinned
 * here so the grain cannot silently turn into a flat grey or a moving pattern.
 */
class FilmGrainTest {

    @Test
    fun defaults_lockTheDesignContract() {
        assertEquals(256, FilmGrainDefaults.SIZE)
        assertEquals(0.025f, FilmGrainDefaults.ALPHA, 0f)
        assertTrue(FilmGrainDefaults.ALPHA >= 0.02f && FilmGrainDefaults.ALPHA <= 0.035f)
    }

    @Test
    fun luma_isA256Square_andDeterministic() {
        val first = generateFilmGrainLuma()
        val second = generateFilmGrainLuma()
        assertEquals(256 * 256, first.size)
        assertArrayEquals(first, second)
        assertArrayEquals(first, generateFilmGrainLuma(FilmGrainDefaults.SIZE, FilmGrainDefaults.SEED))
    }

    @Test
    fun differentSeeds_produceDifferentTextures() {
        val a = generateFilmGrainLuma(seed = 1L)
        val b = generateFilmGrainLuma(seed = 2L)
        assertFalse("the seed must actually change the texture", a.contentEquals(b))
    }

    @Test
    fun luma_isBalancedGrayscaleNoise() {
        val luma = generateFilmGrainLuma().map { it.toInt() and 0xFF }
        assertEquals(0, luma.min())
        assertEquals(255, luma.max())
        assertEquals(256, luma.toSet().size)
        val mean = luma.sum().toDouble() / luma.size
        val sd = sqrt(luma.sumOf { (it - mean) * (it - mean) } / luma.size)
        assertTrue("mean $mean should sit near 127.5", mean in 125.0..131.0)
        assertTrue("sd $sd should be close to uniform noise", sd in 70.0..77.0)
    }

    @Test
    fun nonPositiveSize_isRejected() {
        for (size in intArrayOf(0, -1, -256)) {
            assertThrows(IllegalArgumentException::class.java) {
                generateFilmGrainLuma(size = size)
            }
        }
    }

    @Test
    fun paintConfiguration_forcesNearestNeighbourSampling() {
        val shader = newStubShader()
        val paint = FakePaint()

        configureFilmGrainPaint(paint, shader = shader, alpha = FilmGrainDefaults.ALPHA)

        // AndroidPaint maps FilterQuality.None to android.graphics.Paint.isFilterBitmap = false.
        assertEquals(FilterQuality.None, paint.filterQuality)
        assertEquals(FilmGrainDefaults.ALPHA, paint.alpha, 0f)
        assertSame(shader, paint.shader)
    }

    @Test
    fun paintConfiguration_overwritesAnyInheritedSamplingAndAlpha() {
        val inheritedShader = newStubShader()
        val replacementShader = newStubShader()
        val paint = FakePaint().apply {
            filterQuality = FilterQuality.High
            alpha = 0.9f
            shader = inheritedShader
        }

        configureFilmGrainPaint(paint, shader = replacementShader, alpha = FilmGrainDefaults.ALPHA)

        assertEquals(FilterQuality.None, paint.filterQuality)
        assertEquals(FilmGrainDefaults.ALPHA, paint.alpha, 0f)
        assertSame(replacementShader, paint.shader)
    }

    /**
     * On Android, Compose's `Shader` is a typealias for `android.graphics.Shader`.
     * The unit-test android.jar stub gives it a plain (deprecated) constructor;
     * reflection keeps this identity-only double without a compile warning.
     */
    private fun newStubShader(): Shader =
        Class.forName("android.graphics.Shader").getDeclaredConstructor().newInstance() as Shader

    /** Minimal Compose [Paint] fake: lets JVM tests inspect the state we apply. */
    private class FakePaint : Paint {
        override var alpha: Float = 1f
        override var isAntiAlias: Boolean = true
        override var color: Color = Color.Black
        override var blendMode: BlendMode = BlendMode.SrcOver
        override var style: PaintingStyle = PaintingStyle.Fill
        override var strokeWidth: Float = 0f
        override var strokeCap: StrokeCap = StrokeCap.Butt
        override var strokeJoin: StrokeJoin = StrokeJoin.Miter
        override var strokeMiterLimit: Float = 4f
        override var filterQuality: FilterQuality = FilterQuality.Low
        override var shader: Shader? = null
        override var colorFilter: ColorFilter? = null
        override var pathEffect: PathEffect? = null
    }
}
