package com.stardust.app.ui.starmap

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import com.stardust.app.core.theme.StarfieldMath
import com.stardust.app.core.theme.StarfieldParams
import com.stardust.app.core.theme.StarfieldTuning
import com.stardust.app.ui.theme.StarSpectrum
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

/** Shared 256x256 L0 texture: built once per seed, never inside the draw lambda. */
internal object StarfieldTextureCache {
    internal class Entry(
        val seed: Int,
        val normalRgb: Int,
        val nightRgb: Int,
        val normal: ImageBitmap,
        val night: ImageBitmap,
    )

    @Volatile
    private var cached: Entry? = null

    internal fun getOrCreate(seed: Int, normalRgb: Int, nightRgb: Int): Entry {
        cached?.takeIf { it.seed == seed && it.normalRgb == normalRgb && it.nightRgb == nightRgb }?.let { return it }
        return synchronized(this) {
            cached?.takeIf { it.seed == seed && it.normalRgb == normalRgb && it.nightRgb == nightRgb }
                ?: build(seed, normalRgb, nightRgb).also { cached = it }
        }
    }

    private fun build(seed: Int, normalRgb: Int, nightRgb: Int): Entry {
        val size = StarfieldMath.L0_TEXTURE_SIZE
        val alpha = StarfieldMath.grainAlphaMask(seed, size)
        // Bake both tints into the textures instead of running a per-pixel
        // ColorFilter over the full screen on every parallax frame.
        val normal = createTinted(alpha, normalRgb and 0x00FFFFFF, size)
        val night = createTinted(alpha, nightRgb and 0x00FFFFFF, size)
        return Entry(seed, normalRgb, nightRgb, normal, night)
    }

    private fun createTinted(alpha: IntArray, rgb: Int, size: Int): ImageBitmap {
        val argb = IntArray(size * size) { index -> (alpha[index] shl 24) or rgb }
        return Bitmap.createBitmap(argb, size, size, Bitmap.Config.ARGB_8888).asImageBitmap()
    }

}

/**
 * Per-configuration draw cache. Created in composition (`remember` keyed by
 * density/params/effective L1 density), reused across every pan/zoom frame.
 * L0 holds two pre-tinted Compose Paints (normal/night); L1 holds nine
 * preallocated FloatArray buckets (x/y pairs), their 2x2 pre-tiled copies and
 * nine native point Paints.
 */
internal class StarfieldResources(
    private val densityPx: Float,
    params: StarfieldParams,
    effectiveL1Density: Float,
    normalColor: Color = StarSpectrum.Uncategorized,
    nightColor: Color = Color(0xFF8C3F3A),
) {
    private val texture = StarfieldTextureCache.getOrCreate(
        seed = params.grainSeed,
        normalRgb = normalColor.toArgb(),
        nightRgb = nightColor.toArgb(),
    )
    private val l0NormalPaint = createL0Paint(texture.normal)
    private val l0NightPaint = createL0Paint(texture.night)

    private fun createL0Paint(bitmap: ImageBitmap): Paint = Paint().apply {
        filterQuality = FilterQuality.None
        shader = ImageShader(
            bitmap,
            TileMode.Repeated,
            TileMode.Repeated,
        )
    }

    private val l1Points = StarfieldMath.l1Points(
        density = effectiveL1Density,
        uniformity = params.l1Uniformity,
        seed = params.l1Seed,
    )
    private val l1TilePeriodPx = L1_TILE_DP * densityPx
    private val l1Buckets = Array(9) { bucket ->
        val radiusTier = bucket / 3
        val alphaTier = bucket % 3
        val selected = l1Points.filter { it.radiusTier == radiusTier && it.alphaTier == alphaTier }
        FloatArray(selected.size * 2).also { array ->
            for (i in selected.indices) {
                array[i * 2] = selected[i].xFraction * l1TilePeriodPx
                array[i * 2 + 1] = selected[i].yFraction * l1TilePeriodPx
            }
        }
    }
    private val l1Counts = IntArray(9) { l1Buckets[it].size / 2 }
    private val l1TiledBuckets = Array(9) { bucket ->
        val base = l1Buckets[bucket]
        val pointCount = base.size / 2
        FloatArray(pointCount * 4 * 2).also { array ->
            var cursor = 0
            for (tileY in -1..0) {
                for (tileX in -1..0) {
                    val dx = tileX * l1TilePeriodPx
                    val dy = tileY * l1TilePeriodPx
                    for (i in 0 until pointCount) {
                        array[cursor++] = base[i * 2] + dx
                        array[cursor++] = base[i * 2 + 1] + dy
                    }
                }
            }
        }
    }
    private val l1Paints = Array(9) { bucket ->
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.STROKE
            strokeCap = android.graphics.Paint.Cap.ROUND
        }
    }
    private val normalL1Color = normalColor.toArgb()
    private val nightL1Color = nightColor.copy(alpha = 1f).toArgb()

    /** L0: tiled shader, repeated both axes, nearest-neighbour sampling. */
    fun drawL0(
        scope: DrawScope,
        canvasWidth: Float,
        canvasHeight: Float,
        viewportOffset: Offset,
        layerScale: Float,
        parallax: Float,
        opacity: Float,
        nightVision: Boolean,
    ) {
        if (opacity <= 0f) return
        val scale = layerScale
        val phaseX = StarfieldMath.layerPhase(
            centerPx = canvasWidth * 0.5f,
            offsetPx = viewportOffset.x,
            scale = scale,
            parallax = parallax,
            tilePeriodPx = StarfieldMath.L0_TEXTURE_SIZE.toFloat(),
        )
        val phaseY = StarfieldMath.layerPhase(
            centerPx = canvasHeight * 0.5f,
            offsetPx = viewportOffset.y,
            scale = scale,
            parallax = parallax,
            tilePeriodPx = StarfieldMath.L0_TEXTURE_SIZE.toFloat(),
        )
        val paint = if (nightVision) l0NightPaint else l0NormalPaint
        paint.alpha = opacity.coerceIn(0f, 1f)
        // Compose ImageShader + FilterQuality.None: exact nearest-neighbour
        // BitmapShader tiling, with the Paint/Shader/cache reused every frame.
        val canvas = scope.drawContext.canvas
        canvas.save()
        canvas.translate(phaseX, phaseY)
        canvas.scale(scale, scale)
        canvas.drawRect(
            left = -phaseX / scale,
            top = -phaseY / scale,
            right = (canvasWidth - phaseX) / scale,
            bottom = (canvasHeight - phaseY) / scale,
            paint = paint,
        )
        canvas.restore()
    }

    /** L1: deterministic dark-star grid, repeated across visible tiles. */
    fun drawL1(
        scope: DrawScope,
        canvasWidth: Float,
        canvasHeight: Float,
        viewportOffset: Offset,
        layerScale: Float,
        parallax: Float,
        opacity: Float,
        nightVision: Boolean,
    ) {
        if (opacity <= 0f || l1Points.isEmpty()) return
        val scale = layerScale
        val tilePeriodPx = l1TilePeriodPx
        val screenPeriod = tilePeriodPx * scale
        val phaseX = StarfieldMath.layerPhase(
            centerPx = canvasWidth * 0.5f,
            offsetPx = viewportOffset.x,
            scale = scale,
            parallax = parallax,
            tilePeriodPx = tilePeriodPx,
        )
        val phaseY = StarfieldMath.layerPhase(
            centerPx = canvasHeight * 0.5f,
            offsetPx = viewportOffset.y,
            scale = scale,
            parallax = parallax,
            tilePeriodPx = tilePeriodPx,
        )
        val tileXStart = floor(-phaseX / screenPeriod).toInt()
        val tileXEnd = floor((canvasWidth - phaseX) / screenPeriod).toInt()
        val tileYStart = floor(-phaseY / screenPeriod).toInt()
        val tileYEnd = floor((canvasHeight - phaseY) / screenPeriod).toInt()

        val color = if (nightVision) nightL1Color else normalL1Color
        for (bucket in 0 until 9) {
            if (l1Counts[bucket] == 0) continue
            val radiusDp = L1_RADIUS_DP[bucket / 3]
            val paint = l1Paints[bucket]
            paint.color = color
            paint.alpha = (opacity * L1_ALPHA_FACTOR[bucket % 3] * 255f).roundToInt().coerceIn(0, 255)
            // Local stroke is later multiplied by canvas scale; screen diameter is
            // max(2 * radiusPx * scale, 1 physical px).
            paint.strokeWidth = max(2f * radiusDp * densityPx, 1f / scale)
        }

        val native = scope.drawContext.canvas.nativeCanvas
        native.save()
        native.translate(phaseX, phaseY)
        native.scale(scale, scale)
        if (canvasWidth <= screenPeriod && canvasHeight <= screenPeriod) {
            // phase is in [0, screenPeriod), so only tile offsets -1 and 0
            // can be visible on each axis. One drawPoints call per bucket draws
            // all four pre-tiled copies; Skia clips the off-screen ones.
            for (bucket in 0 until 9) {
                val pointCount = l1Counts[bucket]
                if (pointCount == 0) continue
                native.drawPoints(l1TiledBuckets[bucket], 0, pointCount * 8, l1Paints[bucket])
            }
        } else {
            // Very wide surfaces can show more than two tiles per axis: keep
            // the general tiled path so no points are dropped.
            for (tileY in tileYStart..tileYEnd) {
                for (tileX in tileXStart..tileXEnd) {
                    native.save()
                    native.translate(tileX * tilePeriodPx, tileY * tilePeriodPx)
                    for (bucket in 0 until 9) {
                        val pointCount = l1Counts[bucket]
                        if (pointCount == 0) continue
                        // Android's count argument is the number of float values to
                        // process (x/y per point), not the number of points.
                        native.drawPoints(l1Buckets[bucket], 0, pointCount * 2, l1Paints[bucket])
                    }
                    native.restore()
                }
            }
        }
        native.restore()
    }

    private companion object {
        const val L1_TILE_DP = StarfieldMath.L1_TILE_DP
        val L1_RADIUS_DP = floatArrayOf(0.55f, 0.80f, 1.05f)
        val L1_ALPHA_FACTOR = floatArrayOf(0.55f, 0.775f, 1f)
        const val NIGHT_STAR_COLOR = 0xFF8C3F3A.toInt()
    }
}
