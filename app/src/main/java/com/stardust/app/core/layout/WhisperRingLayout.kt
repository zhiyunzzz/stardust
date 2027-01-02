package com.stardust.app.core.layout

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Centre, inner radius and outer radius (world dp) of the whisper outer ring. */
data class WhisperRingBounds(
    val centroidX: Float,
    val centroidY: Float,
    val coreRadiusDp: Float,
    val innerRadiusDp: Float,
    val outerRadiusDp: Float,
)

/**
 * Deterministic outer-ring placement for whisper ("碎碎念") stars that the user
 * has not pinned manually.
 *
 * - The ring is centred on the centroid of the non-whisper stars and measured
 *   against their core radius (farthest core point from the centroid plus the
 *   largest possible star core radius, 11.5 dp).
 * - Every auto-placed whisper lands in `[R_in, R_out]` around that centroid,
 *   so it never crowds the core centre.
 * - The plane is split into [SECTOR_COUNT] angular sectors; each star is put
 *   into the least dense sector first (existing core stars and manually pinned
 *   whispers count as density), which spreads whispers into quiet directions.
 * - Candidates are clamped along their ray into the conservative visible
 *   world window `±VISIBLE_WORLD_HALF_WIDTH_DP × ±VISIBLE_WORLD_HALF_HEIGHT_DP`
 *   (a 720 × 1280 dp world stays inside the default fit-all viewport at the
 *   0.4× minimum scale on a 360 dp wide phone), so no whisper is laid out
 *   off-screen.
 * - A library without any non-whisper star (empty core) falls back to (0, 0).
 *
 * The function is pure and depends only on its inputs, so the same star list
 * always yields the same map (no Room iteration order, no randomness).
 */
object WhisperRingLayout {
    /** Marker for "[0,0] is the safe fallback when the non-whisper core is empty". */
    const val EMPTY_CORE_FALLBACK_X = 0f
    const val EMPTY_CORE_FALLBACK_Y = 0f

    /** Largest core glyph radius (dp): DESIGN_SYSTEM §6.1 upper bound. */
    const val CORE_GLYPH_RADIUS_DP = 11.5f

    /** R_in = max(coreRadius + clearance, coreRadius × innerFactor). */
    const val INNER_FACTOR = 1.15f
    const val MIN_CLEARANCE_DP = 16f

    /** R_out = max(R_in + band, coreRadius × outerFactor). */
    const val OUTER_FACTOR = 1.75f
    const val MIN_BAND_DP = 24f

    /** Angular sectors used for low-density preference. */
    const val SECTOR_COUNT = 12

    /** Radial tiers inside [R_in, R_out] (inner → middle → outer). */
    const val RADIAL_TIERS = 3

    /** Visible-world half extents (dp) the ring is clamped into. */
    const val VISIBLE_WORLD_HALF_WIDTH_DP = 360f
    const val VISIBLE_WORLD_HALF_HEIGHT_DP = 640f

    private const val TWO_PI = 2.0 * PI
    private const val EPS = 1e-9

    fun bounds(core: List<StarLayoutPoint>): WhisperRingBounds? {
        if (core.isEmpty()) return null
        var sx = 0.0
        var sy = 0.0
        for (p in core) {
            sx += p.x
            sy += p.y
        }
        val cx = sx / core.size
        val cy = sy / core.size
        var maxDistance = 0.0
        for (p in core) {
            val d = hypot(p.x - cx, p.y - cy)
            if (d > maxDistance) maxDistance = d
        }
        val coreRadius = maxDistance + CORE_GLYPH_RADIUS_DP
        val inner = max(coreRadius + MIN_CLEARANCE_DP, coreRadius * INNER_FACTOR)
        val outer = max(inner + MIN_BAND_DP, coreRadius * OUTER_FACTOR)
        return WhisperRingBounds(
            centroidX = cx.toFloat(),
            centroidY = cy.toFloat(),
            coreRadiusDp = coreRadius.toFloat(),
            innerRadiusDp = inner.toFloat(),
            outerRadiusDp = outer.toFloat(),
        )
    }

    /**
     * @param core base layout points of every non-whisper star.
     * @param manualWhispers stored positions of manually pinned whisper stars
     *   (never moved; only counted as density).
     * @param autoWhisperIds ids of non-pinned whisper stars in deterministic
     *   `(createdAt, id)` order.
     * @return id → world position only for [autoWhisperIds].
     */
    fun place(
        core: List<StarLayoutPoint>,
        manualWhispers: List<StarLayoutPoint>,
        autoWhisperIds: List<String>,
    ): Map<String, StarLayoutPoint> {
        if (autoWhisperIds.isEmpty()) return emptyMap()
        val ring = bounds(core) ?: return autoWhisperIds.associateWith {
            StarLayoutPoint(EMPTY_CORE_FALLBACK_X, EMPTY_CORE_FALLBACK_Y)
        }
        val cx = ring.centroidX.toDouble()
        val cy = ring.centroidY.toDouble()

        // Density per sector from everything already on the map: the core and
        // manually pinned whispers (which keep their stored coordinates).
        val density = IntArray(SECTOR_COUNT)
        for (p in core) density[sectorOf(p.x - cx, p.y - cy)] += 1
        for (p in manualWhispers) density[sectorOf(p.x - cx, p.y - cy)] += 1
        val placedInSector = IntArray(SECTOR_COUNT)

        val result = LinkedHashMap<String, StarLayoutPoint>(autoWhisperIds.size * 2)
        var lastAngle = Double.NaN
        for (id in autoWhisperIds) {
            val sector = pickSector(density, placedInSector, lastAngle)
            val fill = placedInSector[sector]
            val tier = fill % RADIAL_TIERS
            val lap = fill / RADIAL_TIERS
            val sectorSpan = TWO_PI / SECTOR_COUNT
            val center = (sector + 0.5) * sectorSpan
            // Small deterministic offsets keep same-sector stars from stacking
            // on one ray: tiers fan out inside the sector, extra laps shift.
            val tierOffset = (tier - (RADIAL_TIERS - 1) / 2.0) * sectorSpan * 0.16
            val lapOffset = (lap % 3 - 1) * sectorSpan * 0.12
            val angle = center + tierOffset + lapOffset
            val radius = ring.innerRadiusDp +
                (ring.outerRadiusDp - ring.innerRadiusDp) *
                (tier.toDouble() / (RADIAL_TIERS - 1))
            result[id] = clampAlongRay(cx, cy, cos(angle), sin(angle), radius)
            density[sector] += 1
            placedInSector[sector] += 1
            lastAngle = angle
        }
        return result
    }

    private fun pickSector(density: IntArray, placed: IntArray, lastAngle: Double): Int {
        var best = 0
        var bestLoad = Int.MAX_VALUE
        var bestSpread = -1.0
        val span = TWO_PI / SECTOR_COUNT
        for (s in 0 until SECTOR_COUNT) {
            val load = density[s] + placed[s]
            val mid = (s + 0.5) * span
            val spread = if (lastAngle.isNaN()) {
                // First pick: prefer the sector opposite the densest one is
                // overkill; a fixed starting sector keeps results stable.
                (SECTOR_COUNT - s).toDouble()
            } else {
                val delta = abs(((mid - lastAngle) % TWO_PI + TWO_PI) % TWO_PI)
                min(delta, TWO_PI - delta)
            }
            val better = when {
                load < bestLoad -> true
                load > bestLoad -> false
                spread > bestSpread + 1e-9 -> true
                else -> false
            }
            if (better) {
                best = s
                bestLoad = load
                bestSpread = spread
            }
        }
        return best
    }

    private fun sectorOf(dx: Double, dy: Double): Int {
        if (abs(dx) < EPS && abs(dy) < EPS) return 0
        val angle = (atan2(dy, dx) + TWO_PI) % TWO_PI
        return floor(angle / (TWO_PI / SECTOR_COUNT)).toInt().coerceIn(0, SECTOR_COUNT - 1)
    }

    /**
     * Farthest point along the ray (centroid + direction·t, t ∈ [0, radius])
     * that stays inside the visible world box. When the ray does not touch the
     * box (centroid far outside via manual pins), the raw point is projected
     * into the box instead so the result is always visible.
     */
    private fun clampAlongRay(
        cx: Double,
        cy: Double,
        dx: Double,
        dy: Double,
        radius: Double,
    ): StarLayoutPoint {
        val hw = VISIBLE_WORLD_HALF_WIDTH_DP.toDouble()
        val hh = VISIBLE_WORLD_HALF_HEIGHT_DP.toDouble()
        var tEnter = 0.0
        var tExit = radius
        var hit = true
        // x slab
        if (abs(dx) < EPS) {
            if (abs(cx) > hw) hit = false
        } else {
            var a = (-hw - cx) / dx
            var b = (hw - cx) / dx
            if (a > b) {
                val tmp = a
                a = b
                b = tmp
            }
            tEnter = max(tEnter, a)
            tExit = min(tExit, b)
        }
        // y slab
        if (abs(dy) < EPS) {
            if (abs(cy) > hh) hit = false
        } else {
            var a = (-hh - cy) / dy
            var b = (hh - cy) / dy
            if (a > b) {
                val tmp = a
                a = b
                b = tmp
            }
            tEnter = max(tEnter, a)
            tExit = min(tExit, b)
        }
        if (hit && tEnter <= tExit && tExit >= 0.0) {
            val t = tExit.coerceAtLeast(0.0)
            return StarLayoutPoint(
                (cx + dx * t).coerceIn(-hw, hw).toFloat(),
                (cy + dy * t).coerceIn(-hh, hh).toFloat(),
            )
        }
        val rawX = cx + dx * radius
        val rawY = cy + dy * radius
        return StarLayoutPoint(
            rawX.coerceIn(-hw, hw).toFloat(),
            rawY.coerceIn(-hh, hh).toFloat(),
        )
    }
}
