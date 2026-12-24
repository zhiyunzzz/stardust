package com.stardust.app.ui.components

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.IntSize
import com.stardust.app.ui.theme.StardustPalette
import kotlin.math.roundToInt

private const val SKY_GRADIENT_ROWS = 256
private const val SKY_GRADIENT_MID_STOP = 0.46f

/**
 * The shared sky backdrop: vertical gradient plus two very faint nebula
 * washes. Starfield screens draw the tinted L0/L1 starfield over this base;
 * the old untinted film grain is intentionally not applied here so night
 * vision can never show neutral white dust or double grain.
 *
 * The three-field gradient is baked once into a one-pixel-wide texture.
 * Redrawing a gradient Brush here used to rebuild and evaluate full-screen
 * shaders on every pan frame. Zero-alpha nebula washes are skipped rather
 * than issuing shader passes with nothing to paint.
 */
@Composable
fun Modifier.stardustSkyBackground(colors: StardustPalette): Modifier {
    val top = colors.backgroundTop
    val mid = colors.backgroundMid
    val bottom = colors.backgroundBottom
    val flat = top == mid && mid == bottom
    val gradient = remember(top, mid, bottom) {
        if (flat) null else skyGradientBitmap(top.toArgb(), mid.toArgb(), bottom.toArgb())
    }
    return this.drawBehind {
        if (gradient == null) {
            drawRect(color = top)
        } else {
            drawImage(
                image = gradient,
                dstSize = IntSize(
                    size.width.roundToInt().coerceAtLeast(1),
                    size.height.roundToInt().coerceAtLeast(1),
                ),
                filterQuality = FilterQuality.Low,
            )
        }
        // Cool wash drifting in from the upper right.
        if (colors.nebulaCool.alpha > 0f) {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(colors.nebulaCool, colors.nebulaCool.copy(alpha = 0f)),
                    center = Offset(size.width * 0.82f, size.height * 0.10f),
                    radius = size.width * 0.86f,
                )
            )
        }
        // Warm wash low on the left, like distant starlight on dust.
        if (colors.nebulaWarm.alpha > 0f) {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(colors.nebulaWarm, colors.nebulaWarm.copy(alpha = 0f)),
                    center = Offset(size.width * 0.10f, size.height * 0.80f),
                    radius = size.width * 0.78f,
                )
            )
        }
    }
}

private fun skyGradientBitmap(top: Int, mid: Int, bottom: Int): ImageBitmap {
    val pixels = IntArray(SKY_GRADIENT_ROWS) { row ->
        val fraction = row / (SKY_GRADIENT_ROWS - 1f)
        if (fraction <= SKY_GRADIENT_MID_STOP) {
            lerpArgb(top, mid, fraction / SKY_GRADIENT_MID_STOP)
        } else {
            lerpArgb(mid, bottom, (fraction - SKY_GRADIENT_MID_STOP) / (1f - SKY_GRADIENT_MID_STOP))
        }
    }
    return Bitmap.createBitmap(pixels, 1, SKY_GRADIENT_ROWS, Bitmap.Config.ARGB_8888).asImageBitmap()
}

private fun lerpArgb(from: Int, to: Int, fraction: Float): Int {
    val t = fraction.coerceIn(0f, 1f)
    fun channel(shift: Int): Int {
        val a = (from ushr shift) and 0xFF
        val b = (to ushr shift) and 0xFF
        return (a + (b - a) * t).roundToInt().coerceIn(0, 255)
    }
    return (channel(24) shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
}
