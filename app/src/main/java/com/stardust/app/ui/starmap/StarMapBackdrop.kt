package com.stardust.app.ui.starmap

import androidx.compose.runtime.Immutable
import kotlin.math.PI
import kotlin.math.sin

/**
 * One of the fixed-seed background dust stars from DESIGN_SYSTEM.md §6.4.
 *
 * Coordinates are normalised to the viewport (`0..1`) so the dust field stays
 * screen-fixed while the constellation is panned and zoomed.
 */
@Immutable
data class StarDust(
    val x: Float,
    val y: Float,
    val radiusDp: Float,
    val alpha: Float,
    val phase: Float,
    val periodSeconds: Float,
)

/**
 * Fixed-seed background star dust (90–130 stars) and its slow breathing.
 *
 * Pure Kotlin so generation and the motion-policy decision can be tested on
 * the JVM without a device or Compose runtime.
 */
object StarMapBackdrop {
    const val STAR_DUST_COUNT = 108
    const val STAR_DUST_SEED = 0x5EEDD057L

    private val ALPHA_LEVELS = floatArrayOf(0.12f, 0.22f, 0.36f)

    /**
     * Deterministic LCG stream. The seed and call order are part of the visual
     * contract: a given build always produces the same night sky.
     */
    fun generateStarDust(
        count: Int = STAR_DUST_COUNT,
        seed: Long = STAR_DUST_SEED,
    ): List<StarDust> {
        require(count >= 0) { "count must be >= 0" }
        var state = seed

        fun nextUnit(): Float {
            state = state * 6364136223846793005L + 1442695040888963407L
            return ((state ushr 40) and 0xFFFFFFL).toFloat() / 16_777_216f
        }

        return List(count) {
            val x = nextUnit()
            val y = nextUnit()
            val radiusDp = 0.5f + nextUnit() * 1.0f
            val alpha = ALPHA_LEVELS[
                (nextUnit() * ALPHA_LEVELS.size).toInt().coerceIn(0, ALPHA_LEVELS.lastIndex),
            ]
            val phase = nextUnit()
            val periodSeconds = 3f + nextUnit() * 4f
            StarDust(
                x = x,
                y = y,
                radiusDp = radiusDp,
                alpha = alpha,
                phase = phase,
                periodSeconds = periodSeconds,
            )
        }
    }

    /**
     * Background breathing and all other animations are disabled when the
     * system animator scale is zero or power saving is on.
     */
    fun shouldAnimate(animatorDurationScale: Float, powerSaveMode: Boolean): Boolean =
        animatorDurationScale > 0f && !powerSaveMode

    /** Slow sine breathing: base alpha × [0.5, 1.0] never exceeds the token cap. */
    fun breathAlpha(baseAlpha: Float, seconds: Float, dust: StarDust): Float {
        val period = dust.periodSeconds.coerceAtLeast(1f)
        val wave = sin(2.0 * PI * (seconds / period + dust.phase)).toFloat()
        return baseAlpha * (0.75f + 0.25f * wave)
    }
}
