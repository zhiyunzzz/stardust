package com.stardust.app.ui.timelapse

import com.stardust.app.data.local.entity.StarEntity
import com.stardust.app.data.local.entity.StarStatus
import com.stardust.app.ui.starmap.StarRenderSnapshot

data class StarReplayRange(val startMillis: Long, val endMillis: Long) {
    val durationMillis: Long get() = (endMillis - startMillis).coerceAtLeast(1L)
}

/**
 * Pure time-lapse model. Stars appear at their real created_at instant, a
 * LANDED star shows as incubating until its real landed_at instant, and every
 * replay snapshot is built with applyDimming=false (the 30-day fade is ignored).
 */
object StarReplayPolicy {
    fun rangeOf(stars: List<StarEntity>): StarReplayRange? {
        if (stars.isEmpty()) return null
        var min = Long.MAX_VALUE
        var max = Long.MIN_VALUE
        for (star in stars) {
            val created = star.createdAt
            val landed = star.landedAt
            if (created < min) min = created
            if (created > max) max = created
            if (landed != null) {
                if (landed < min) min = landed
                if (landed > max) max = landed
            }
        }
        val end = if (max <= min) min + 1L else max
        return StarReplayRange(min, end)
    }

    fun starsAt(stars: List<StarEntity>, atMillis: Long): List<StarEntity> = stars.mapNotNull { star ->
        when {
            star.createdAt > atMillis -> null
            star.status == StarStatus.LANDED &&
                star.landedAt != null &&
                star.landedAt > atMillis -> star.copy(status = StarStatus.INCUBATING, landedAt = null)
            else -> star
        }
    }

    fun snapshotAt(stars: List<StarEntity>, atMillis: Long): StarRenderSnapshot =
        StarRenderSnapshot.build(
            stars = starsAt(stars, atMillis),
            nowMillis = atMillis,
            applyDimming = false,
        )

    fun progress(atMillis: Long, range: StarReplayRange): Float =
        ((atMillis - range.startMillis).toDouble() / range.durationMillis.toDouble())
            .toFloat().coerceIn(0f, 1f)

    fun timeAt(progress: Float, range: StarReplayRange): Long =
        range.startMillis + (progress.coerceIn(0f, 1f) * range.durationMillis).toLong()
}
