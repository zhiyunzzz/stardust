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
    fun layout(stars: List<StarEntity>): Map<String, StarLayoutPoint> {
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
        return result
    }

    /**
     * Next slot for a new star. A freshly created star has the newest
     * `createdAt` so it appends after the existing `(createdAt, id)` order.
     */
    fun nextAutoPosition(stars: List<StarEntity>): StarLayoutPoint =
        positionFor(stars.size)
}
