package com.stardust.app.ui.starmap

import androidx.compose.ui.geometry.Offset

enum class StarLandingKind { NEW_STAR, REIGNITE }

/**
 * A short, one-shot landing effect. [startedAtNanos] is on the same elapsed
 * nano clock as the ambient motion ticks, so the Canvas can sample it without
 * tying animation state to wall time.
 */
data class StarLandingEffect(
    val starId: String,
    val startedAtNanos: Long,
    val kind: StarLandingKind = StarLandingKind.NEW_STAR,
)

/**
 * Pure timing / curve math for "落笔成星": 420ms Bezier particle travel plus a
 * 300ms target light-thread growth, finished by 760ms.
 */
object StarLandingTimeline {
    const val TRAVEL_MS = 420f
    const val GROWTH_START_MS = 380f
    const val GROWTH_MS = 300f
    const val TOTAL_MS = 760f

    fun elapsedMs(nowNanos: Long, startedAtNanos: Long): Float =
        ((nowNanos - startedAtNanos).coerceAtLeast(0L)) / 1_000_000f

    fun travelProgress(elapsedMs: Float): Float = easeOutCubic(elapsedMs / TRAVEL_MS)

    fun growthProgress(elapsedMs: Float): Float =
        easeOutCubic((elapsedMs - GROWTH_START_MS) / GROWTH_MS)

    fun isFinished(elapsedMs: Float): Boolean = elapsedMs >= TOTAL_MS

    fun quadraticPoint(start: Offset, control: Offset, end: Offset, t: Float): Offset {
        val c = t.coerceIn(0f, 1f)
        val u = 1f - c
        return Offset(
            x = u * u * start.x + 2f * u * c * control.x + c * c * end.x,
            y = u * u * start.y + 2f * u * c * control.y + c * c * end.y,
        )
    }

    private fun easeOutCubic(t: Float): Float {
        val c = t.coerceIn(0f, 1f)
        val inverse = 1f - c
        return 1f - inverse * inverse * inverse
    }
}
