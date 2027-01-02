package com.stardust.app.core.layout

import com.stardust.app.data.local.entity.StarEntity
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** A world-space (dp) position produced by the deterministic auto layout. */
data class StarLayoutPoint(val x: Float, val y: Float)

/**
 * Deterministic golden-angle "phyllotaxis" auto placement for stars the user
 * has not positioned manually.
 *
 * Slot index 0 is the calm centre ring and each subsequent slot spirals out at
 * the golden angle (≈137.5°), so arbitrary insertion orders never overlap and
 * the star map grows as a single organic disc. Slots are assigned over the full
 * `(createdAt, id)` order: a manual star keeps its stored `(posX, posY)` but
 * still occupies its own slot, so pinning or unpinning one star never
 * reshuffles the auto stars around it. The result never depends on Room
 * iteration order.
 */
object StarAutoLayout {
    const val GOLDEN_ANGLE_RADIANS = 2.39996323f
    const val INNER_RADIUS_DP = 26f
    const val RADIUS_PER_SQRT_DP = 24f
    private const val START_ANGLE_RADIANS = 0.6f

    fun positionFor(index: Int): StarLayoutPoint {
        val slot = index.coerceAtLeast(0)
        val radius = INNER_RADIUS_DP + RADIUS_PER_SQRT_DP * sqrt(slot.toDouble()).toFloat()
        val angle = START_ANGLE_RADIANS + slot * GOLDEN_ANGLE_RADIANS
        return StarLayoutPoint(
            x = (cos(angle.toDouble()) * radius).toFloat(),
            y = (sin(angle.toDouble()) * radius).toFloat(),
        )
    }

    /**
     * Resolve every star's effective world position (dp).
     *
     * Manual stars keep their stored `(posX, posY)` and still occupy their
     * `(createdAt, id)` slot, so pinning/unpinning one star never reshuffles
     * the rest. Deleting a star removes its slot; the remaining order stays
     * deterministic.
     */
    fun layout(
        stars: List<StarEntity>,
        whisperIds: Set<String> = emptySet(),
    ): Map<String, StarLayoutPoint> {
        val ordered = stars.sortedWith(
            compareBy<StarEntity> { it.createdAt }.thenBy { it.id },
        )
        val result = LinkedHashMap<String, StarLayoutPoint>(stars.size * 2)
        ordered.forEachIndexed { index, star ->
            result[star.id] = if (star.isManualPos) {
                StarLayoutPoint(star.posX.toFloat(), star.posY.toFloat())
            } else {
                positionFor(index)
            }
        }
        if (whisperIds.isNotEmpty()) {
            // Whisper stars that are not pinned manually leave the core and
            // are placed on the outer ring around the non-whisper centroid.
            // Manually pinned stars (whisper or not) are never moved.
            val autoWhispers = ordered.filter { !it.isManualPos && it.id in whisperIds }
            if (autoWhispers.isNotEmpty()) {
                val core = ordered.filter { it.id !in whisperIds }
                    .map { result.getValue(it.id) }
                val manualWhispers = ordered.filter { it.isManualPos && it.id in whisperIds }
                    .map { result.getValue(it.id) }
                val placed = WhisperRingLayout.place(
                    core = core,
                    manualWhispers = manualWhispers,
                    autoWhisperIds = autoWhispers.map { it.id },
                )
                for ((id, point) in placed) result[id] = point
            }
        }
        return result
    }

    /**
     * Next slot for a new star. A freshly created star has the newest
     * `createdAt` so it appends after the existing `(createdAt, id)` order.
     */
    fun nextAutoPosition(stars: List<StarEntity>): StarLayoutPoint =
        positionFor(stars.size)
}
