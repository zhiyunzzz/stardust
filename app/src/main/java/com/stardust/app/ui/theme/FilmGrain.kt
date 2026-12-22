package com.stardust.app.ui.theme

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap

/**
 * Shared constants for the 256x256 monochrome film-grain texture.
 *
 * Keep the alpha inside 0.02..0.035: the grain is meant to be felt, not seen.
 */
object FilmGrainDefaults {
    const val SIZE = 256
    const val SEED = 0x5EED2026L
    const val ALPHA = 0.025f
}

/**
 * Generates a repeatable square of grayscale luminance values.
 *
 * Pure JVM code (no Android / Compose dependencies) so the texture's
 * determinism and distribution can be unit-tested on the JVM.
 * Uses a 64-bit LCG (Knuth's MMIX constants) and takes bits 40..47 so the
 * visual result is evenly distributed across all 256 luma values.
 */
fun generateFilmGrainLuma(
    size: Int = FilmGrainDefaults.SIZE,
    seed: Long = FilmGrainDefaults.SEED,
): ByteArray {
    require(size > 0) { "size must be positive, was $size" }
    val out = ByteArray(size * size)
    var state = seed
    for (i in out.indices) {
        state = state * 6364136223846793005L + 1442695040888963407L
        out[i] = ((state ushr 40) and 0xFFL).toByte()
    }
    return out
}

/**
 * Process-wide cache for the single 256x256 noise bitmap and its tiled shader.
 *
 * The bitmap is created at most once and tiled with [TileMode.Repeated].
 * [ImageShader] does not set a filter mode on its BitmapShader, so sampling is
 * controlled by the explicit [Paint] passed to Canvas.drawRect in
 * [configureFilmGrainPaint]. Do not draw this shader through DrawScope's brush
 * overload: that path injects [FilterQuality.Low] and softens the grain.
 */
object FilmGrainCache {
    @Volatile
    private var cachedShader: Shader? = null

    fun getOrCreate(): Shader {
        cachedShader?.let { return it }
        return synchronized(this) {
            cachedShader ?: createImageShader().also { cachedShader = it }
        }
    }

    private fun createImageShader(): Shader {
        val size = FilmGrainDefaults.SIZE
        val luma = generateFilmGrainLuma(size = size)
        val argb = IntArray(size * size) { index ->
            val v = luma[index].toInt() and 0xFF
            (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
        val bitmap = Bitmap.createBitmap(argb, size, size, Bitmap.Config.ARGB_8888)
        val image: ImageBitmap = bitmap.asImageBitmap()
        return ImageShader(image, TileMode.Repeated, TileMode.Repeated)
    }
}

/**
 * Applies the grain's sampling and opacity to an explicit Compose [Paint].
 *
 * AndroidPaint maps [FilterQuality.None] to
 * `android.graphics.Paint.isFilterBitmap = false` (see `setNativeFilterQuality`
 * in AndroidPaint.android.kt). Keeping that value on our own Paint is what
 * guarantees nearest-neighbour texels for the 256x256 grain: the DrawScope
 * brush overload would instead use DrawScope.DefaultFilterQuality
 * ([FilterQuality.Low]) and blur the grain into soft blobs.
 */
internal fun configureFilmGrainPaint(paint: Paint, shader: Shader?, alpha: Float) {
    paint.filterQuality = FilterQuality.None
    paint.shader = shader
    paint.alpha = alpha
}

/**
 * Draws the cached 256x256 tiled grain over this element's background.
 * Call this on a background layer (never as a substitute for blur).
 */
@Composable
fun Modifier.filmGrain(alpha: Float = FilmGrainDefaults.ALPHA): Modifier {
    val shader = remember { FilmGrainCache.getOrCreate() }
    val paint = remember { Paint() }
    return drawBehind {
        configureFilmGrainPaint(paint, shader, alpha)
        drawContext.canvas.drawRect(
            left = 0f,
            top = 0f,
            right = size.width,
            bottom = size.height,
            paint = paint,
        )
    }
}
