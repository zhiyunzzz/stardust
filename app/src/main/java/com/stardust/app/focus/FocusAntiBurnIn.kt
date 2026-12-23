package com.stardust.app.focus

import kotlin.math.abs

data class FocusShift(
    val xDp: Float,
    val yDp: Float,
)

/**
 * Pixel-shift choreography for the dimmed focus screen. Offsets stay inside
 * ±2–4dp on each axis; reduced motion / battery saver freezes at (0, 0).
 */
object FocusAntiBurnIn {
    const val MIN_SHIFT_DP = 2f
    const val MAX_SHIFT_DP = 4f
    const val SHIFT_INTERVAL_MILLIS = 45_000L
    const val DIM_AFTER_MILLIS = 30_000L

    private val pattern = listOf(
        FocusShift(2f, 3f),
        FocusShift(4f, -2f),
        FocusShift(2f, -4f),
        FocusShift(-2f, -3f),
        FocusShift(-4f, 2f),
        FocusShift(-2f, 4f),
    )

    val patternSize: Int get() = pattern.size

    fun shiftFor(tick: Long, motionEnabled: Boolean): FocusShift {
        if (!motionEnabled) return FocusShift(0f, 0f)
        val index = Math.floorMod(tick, pattern.size.toLong()).toInt()
        return clampShift(pattern[index].xDp, pattern[index].yDp, motionEnabled = true)
    }

    /**
     * Clamps each axis into [±2, ±4]dp while preserving sign. A zero input
     * stays zero (no invented direction); non-finite input degrades to zero.
     * When motion is disabled the whole shift freezes at zero.
     */
    fun clampShift(
        xDp: Float,
        yDp: Float,
        motionEnabled: Boolean = true,
    ): FocusShift {
        if (!motionEnabled) return FocusShift(0f, 0f)
        return FocusShift(clampAxis(xDp), clampAxis(yDp))
    }

    private fun clampAxis(value: Float): Float {
        if (!value.isFinite()) return 0f
        if (value == 0f) return 0f
        val magnitude = abs(value).coerceIn(MIN_SHIFT_DP, MAX_SHIFT_DP)
        return if (value < 0f) -magnitude else magnitude
    }
}
