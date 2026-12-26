package com.stardust.app.ui.starmap

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Rect
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** One RA tick on the top celestial ruler. [worldX] is in world px. */
@Immutable
data class RaTick(
    val worldX: Float,
    val major: Boolean,
    val label: String?,
)

/** One declination tick on the left celestial ruler. [worldY] is in world px. */
@Immutable
data class DecTick(
    val worldY: Float,
    val major: Boolean,
    val label: String?,
)

/**
 * Pure celestial-ruler math: RA runs 24h across 360dp (15dp per hour, 12h at
 * world x=0); Dec runs +90° at the top to -90° at the bottom at 0.25°/dp.
 *
 * Ticks are laid out in world coordinates so they pan and zoom with the star
 * field; the Canvas converts them to screen space and draws the labels.
 */
object StarMapTicks {
    const val DP_PER_RA_HOUR = 15f
    const val HOURS_PER_DAY = 24
    const val DEGREES_PER_DP = 0.25f
    const val RA_MINOR_STEP_HOURS = 1
    const val DEC_MINOR_STEP_DEGREES = 6
    const val DEC_MIN_DEGREES = -90
    const val DEC_MAX_DEGREES = 90
    /** Compile-time label of [DEC_MAX_DEGREES]; safe to look up on the draw path. */
    const val DEC_MAX_LABEL = "+90°"
    const val RULER_MAJOR_TICK_DP = 9f
    const val RULER_MINOR_TICK_DP = 5f
    const val RULER_LABEL_GAP_DP = 4f
    const val RULER_RA_LABEL_TOP_DP = RULER_MAJOR_TICK_DP + RULER_LABEL_GAP_DP
    const val RULER_DEC_LABEL_LEFT_DP = RULER_MAJOR_TICK_DP + RULER_LABEL_GAP_DP
    /** Extra air required between an RA label and the top-left `+90°` Dec label. */
    const val RULER_CORNER_CLEARANCE_DP = 4f

    private val RA_MAJOR_STEPS = intArrayOf(1, 2, 4, 6, 12)
    private val DEC_MAJOR_STEPS = intArrayOf(6, 12, 18, 30, 60, 90)

    fun raHoursAt(worldX: Float, densityPx: Float): Float =
        if (densityPx <= 0f) 0f else worldX / (DP_PER_RA_HOUR * densityPx) + 12f

    fun decDegreesAt(worldY: Float, densityPx: Float): Float =
        if (densityPx <= 0f) 0f else -(worldY / densityPx) * DEGREES_PER_DP

    /** Formats e.g. 4.2h as "04h 12m", wrapping at 24h. */
    fun formatRa(hours: Float): String {
        val normalized = ((hours % HOURS_PER_DAY) + HOURS_PER_DAY) % HOURS_PER_DAY
        val totalMinutes = (normalized * 60f).roundToInt() % (HOURS_PER_DAY * 60)
        return String.format(Locale.ROOT, "%02dh %02dm", totalMinutes / 60, totalMinutes % 60)
    }

    /** Short default-zoom RA label for a whole hour, e.g. 6 -> "06h". */
    fun formatRaShort(hours: Int): String =
        String.format(Locale.ROOT, "%02dh", floorMod(hours, HOURS_PER_DAY))

    /** Formats e.g. 18 as "+18°", -6 as "-6°", 0 as "0°". */
    fun formatDec(degrees: Float): String {
        val rounded = degrees.roundToInt().coerceIn(DEC_MIN_DEGREES, DEC_MAX_DEGREES)
        return when (rounded) {
            0 -> "0°"
            DEC_MAX_DEGREES -> DEC_MAX_LABEL
            else -> String.format(Locale.ROOT, "%+d°", rounded)
        }
    }

    /**
     * Pure 2D AABB overlap with an optional clearance ring around rect B.
     * Rect A is `[aLeft, aRight] × [aTop, aBottom]`, B is `[bLeft, bRight] ×
     * [bTop, bBottom]`. Strict inequalities mean merely touching edges do not
     * overlap; a positive [clearancePx] grows B on every side. Allocation-free.
     */
    fun labelsOverlap(
        aLeft: Float,
        aTop: Float,
        aRight: Float,
        aBottom: Float,
        bLeft: Float,
        bTop: Float,
        bRight: Float,
        bBottom: Float,
        clearancePx: Float = 0f,
    ): Boolean {
        val clear = clearancePx.coerceAtLeast(0f)
        return aLeft < bRight + clear && aRight > bLeft - clear &&
            aTop < bBottom + clear && aBottom > bTop - clear
    }

    /**
     * Visible RA ticks for [viewport] inside [viewportRect]. Minor ticks are
     * every hour; major ticks pick the smallest step from [RA_MAJOR_STEPS]
     * whose screen spacing is at least [minMajorSpacingPx]. Sparse default
     * steps (>= 6h) use short whole-hour labels ("00h"/"06h"/...) so the
     * default map stays quiet; zooming in to denser steps restores minutes.
     */
    fun visibleRaTicks(
        viewport: StarMapViewport,
        viewportRect: Rect,
        densityPx: Float,
        minMajorSpacingPx: Float,
    ): List<RaTick> {
        val scale = viewport.scale
        if (scale <= 0f || densityPx <= 0f || viewportRect.width <= 0f) return emptyList()
        val worldLeft = (viewportRect.left - viewport.offset.x) / scale
        val worldRight = (viewportRect.right - viewport.offset.x) / scale
        val hourAtLeft = raHoursAt(worldLeft, densityPx)
        val hourAtRight = raHoursAt(worldRight, densityPx)
        if (!hourAtLeft.isFinite() || !hourAtRight.isFinite()) return emptyList()
        val firstHour = ceil(hourAtLeft).toInt()
        val lastHour = floor(hourAtRight).toInt()
        if (lastHour < firstHour) return emptyList()
        val pxPerHour = DP_PER_RA_HOUR * densityPx * scale
        val majorStep = RA_MAJOR_STEPS.firstOrNull { it * pxPerHour >= minMajorSpacingPx }
            ?: RA_MAJOR_STEPS.last()
        return (firstHour..lastHour).map { hour ->
            val worldX = (hour - 12f) * DP_PER_RA_HOUR * densityPx
            val major = floorMod(hour, majorStep) == 0
            val normalizedHour = floorMod(hour, HOURS_PER_DAY)
            RaTick(
                worldX = worldX,
                major = major,
                label = if (major) {
                    if (majorStep >= 6) formatRaShort(normalizedHour) else formatRa(normalizedHour.toFloat())
                } else {
                    null
                },
            )
        }
    }

    /**
     * Visible declination ticks for [viewport] inside [viewportRect]. Minor
     * ticks are every 6°; major steps adapt from [DEC_MAJOR_STEPS]. Rows are
     * clamped to ±90° and sorted top-to-bottom by world y.
     */
    fun visibleDecTicks(
        viewport: StarMapViewport,
        viewportRect: Rect,
        densityPx: Float,
        minMajorSpacingPx: Float,
    ): List<DecTick> {
        val scale = viewport.scale
        if (scale <= 0f || densityPx <= 0f || viewportRect.height <= 0f) return emptyList()
        val worldTop = (viewportRect.top - viewport.offset.y) / scale
        val worldBottom = (viewportRect.bottom - viewport.offset.y) / scale
        val topDeg = decDegreesAt(worldTop, densityPx)
        val bottomDeg = decDegreesAt(worldBottom, densityPx)
        if (!topDeg.isFinite() || !bottomDeg.isFinite()) return emptyList()
        val minDeg = maxOf(DEC_MIN_DEGREES.toFloat(), minOf(topDeg, bottomDeg))
        val maxDeg = minOf(DEC_MAX_DEGREES.toFloat(), maxOf(topDeg, bottomDeg))
        if (minDeg > maxDeg) return emptyList()
        val first = ceil(minDeg / DEC_MINOR_STEP_DEGREES).toInt() * DEC_MINOR_STEP_DEGREES
        val last = floor(maxDeg / DEC_MINOR_STEP_DEGREES).toInt() * DEC_MINOR_STEP_DEGREES
        if (last < first) return emptyList()
        val pxPerDegree = (1f / DEGREES_PER_DP) * densityPx * scale
        val majorStep = DEC_MAJOR_STEPS.firstOrNull { it * pxPerDegree >= minMajorSpacingPx }
            ?: DEC_MAJOR_STEPS.last()
        return (first..last step DEC_MINOR_STEP_DEGREES).map { deg ->
            DecTick(
                worldY = -(deg.toFloat() / DEGREES_PER_DP) * densityPx,
                major = floorMod(deg, majorStep) == 0,
                label = if (floorMod(deg, majorStep) == 0) formatDec(deg.toFloat()) else null,
            )
        }.sortedBy { it.worldY }
    }

    private fun floorMod(value: Int, modulus: Int): Int = ((value % modulus) + modulus) % modulus
}
