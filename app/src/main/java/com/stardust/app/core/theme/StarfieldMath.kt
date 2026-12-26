package com.stardust.app.core.theme

import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** Line patterns available to star orbits and constellation links (S8a). */
enum class StarLinePattern { SOLID, DASHED, DASH_DOT }

/** Maturity glyphs. Deliberately no four-point sparkle variant. */
enum class StarGlyphShape { DOT, RING, CROSSHAIR }

/** How stars that have not been touched for a while are darkened. */
enum class DormancyMode { THRESHOLD, RAMP }

data class StarSizeParams(
    val baseDp: Float = 3.0f,
    val logCoefficient: Float = 2.85f,
    val maxDp: Float = 11.5f,
)

data class DormancyParams(
    val mode: DormancyMode = DormancyMode.THRESHOLD,
    val windowDays: Int = 30,
    val floor: Float = 0.35f,
    val exponent: Float = 1.0f,
)

data class StarGeometryParams(
    val raw: StarGlyphShape = StarGlyphShape.DOT,
    val incubating: StarGlyphShape = StarGlyphShape.RING,
    val landed: StarGlyphShape = StarGlyphShape.CROSSHAIR,
)

/**
 * Internal S8a starfield parameters. The default values mirror the S8
 * ThemeSpec schema; the declarative theme engine itself is S8b.
 */
data class StarfieldParams(
    val grainOpacity: Float = 0.025f,
    val grainSeed: Int = 24317,
    val l1Density: Float = 0.22f,
    val l1Uniformity: Float = 0.65f,
    val l1Opacity: Float = 0.32f,
    val l1Seed: Int = 43197,
    val parallaxL0: Float = 0.08f,
    val parallaxL1: Float = 0.25f,
    val zoomDampingL0: Float = 0.08f,
    val zoomDampingL1: Float = 0.25f,
    val starSize: StarSizeParams = StarSizeParams(),
    val dormancy: DormancyParams = DormancyParams(),
    val orbitWidthDp: Float = 0.7f,
    val orbitPattern: StarLinePattern = StarLinePattern.SOLID,
    val linkWidthDp: Float = 0.75f,
    val linkPattern: StarLinePattern = StarLinePattern.SOLID,
    val geometry: StarGeometryParams = StarGeometryParams(),
) {
    companion object {
        val Default = StarfieldParams()
    }
}

/** Effective layer parameters after system, power and night-vision modifiers. */
data class StarfieldTuning(
    val parallaxL0: Float,
    val parallaxL1: Float,
    val zoomDampingL0: Float,
    val zoomDampingL1: Float,
    val grainOpacity: Float,
    val l1Density: Float,
    val l1Opacity: Float,
    val frozen: Boolean,
)

/**
 * Pure, allocation-light starfield math shared by Compose layers and JVM tests.
 *
 * World coordinates used by the star map are physical pixels, so line widths
 * are clamped in world px and converted back to screen px by [scale].
 */
object StarfieldMath {
    const val MIN_ZOOM = 0.4f
    const val MAX_ZOOM = 4.0f
    const val DAY_MILLIS = 86_400_000L
    const val L1_GRID = 32
    const val L1_TILE_DP = 1024f
    const val L0_TEXTURE_SIZE = 256
    const val GRAIN_OPACITY_MAX = 0.08f
    const val L1_DENSITY_MAX = 0.6f
    const val L1_OPACITY_MAX = 0.6f

    private const val SALT_PRESENT = 0x61C8864680B583EBL
    private const val SALT_X = 0x3C6EF372FE94F82BL
    private const val SALT_Y = 0x1B873593A5A356FAL
    private const val SALT_RADIUS = 0x5BD1E995CC9E2D51L
    private const val SALT_ALPHA = 0x27D4EB2F165667C5L

    /** Non-negative remainder; `floorMod(-1, 10) == 9`, `floorMod(-10, 10) == 0`. */
    fun floorMod(value: Float, modulus: Float): Float {
        require(modulus > 0f && modulus.isFinite()) { "modulus must be positive and finite" }
        val remainder = value % modulus
        return when {
            remainder < 0f -> remainder + modulus
            remainder == 0f -> 0f
            else -> remainder
        }
    }

    /** L0/L1 zoom response: `S = zoom^damping` (1 when frozen). */
    fun layerScale(zoom: Float, damping: Float): Float =
        zoom.coerceIn(MIN_ZOOM, MAX_ZOOM).pow(damping.coerceAtLeast(0f))

    /** Screen-space tile phase `(C·(1−S) + offset·p) mod (T·S)`. */
    fun layerPhase(
        centerPx: Float,
        offsetPx: Float,
        scale: Float,
        parallax: Float,
        tilePeriodPx: Float,
    ): Float = floorMod(centerPx * (1f - scale) + offsetPx * parallax, tilePeriodPx * scale)

    /** Reduce Motion (`animatorDurationScale == 0`) and Power Save both freeze. */
    fun shouldAnimate(animatorDurationScale: Float, powerSaveMode: Boolean): Boolean =
        animatorDurationScale > 0f && !powerSaveMode

    /**
     * Combines independence/power/night-vision modifiers. Order is commutative:
     * strengths multiply and parallax/zoom damping are zeroed by any freeze.
     */
    fun tuning(
        params: StarfieldParams,
        motionEnabled: Boolean,
        powerSaveMode: Boolean,
        nightVision: Boolean,
    ): StarfieldTuning {
        val powerStrength = if (powerSaveMode) 0.5f else 1f
        val nvMotion = if (nightVision) 0.5f else 1f
        val effectiveMotion = motionEnabled && !powerSaveMode
        val grain = params.grainOpacity * powerStrength * (if (nightVision) 0.6f else 1f)
        val density = params.l1Density * powerStrength * (if (nightVision) 0.55f else 1f)
        val l1Alpha = params.l1Opacity * (if (nightVision) 0.55f else 1f)
        return StarfieldTuning(
            parallaxL0 = if (effectiveMotion) params.parallaxL0 * nvMotion else 0f,
            parallaxL1 = if (effectiveMotion) params.parallaxL1 * nvMotion else 0f,
            zoomDampingL0 = if (effectiveMotion) params.zoomDampingL0 * nvMotion else 0f,
            zoomDampingL1 = if (effectiveMotion) params.zoomDampingL1 * nvMotion else 0f,
            grainOpacity = grain.coerceIn(0f, GRAIN_OPACITY_MAX),
            l1Density = density.coerceIn(0f, L1_DENSITY_MAX),
            l1Opacity = l1Alpha.coerceIn(0f, L1_OPACITY_MAX),
            frozen = !effectiveMotion,
        )
    }

    /** Radius baseline in dp: `r = min(maxDp, baseDp + logCoefficient · ln(1 + n))`. */
    fun starRadiusDp(
        totalDescendants: Int,
        params: StarSizeParams = StarSizeParams(),
    ): Float {
        val descendants = max(totalDescendants, 0).toDouble()
        val radius = params.baseDp.toDouble() + params.logCoefficient.toDouble() * ln(1.0 + descendants)
        return min(params.maxDp.toDouble(), radius).toFloat()
    }

    /**
     * S10i M1–M4 glyph radius in dp. The continuous [starRadiusDp] curve is
     * evaluated only at each size tier's lower bound (descendants 0 / 1 / 3 / 6)
     * and rounded to two decimals, so every star in one tier shares one radius:
     * M1 3.00dp, M2 4.98dp, M3 6.95dp, M4 8.55dp with the default parameters.
     * ThemeSpec's base/coefficient/max still drive the result.
     */
    fun starEffectiveRadiusDp(
        totalDescendants: Int,
        params: StarSizeParams = StarSizeParams(),
    ): Float {
        val tierBase = when {
            totalDescendants <= 0 -> 0
            totalDescendants <= 2 -> 1
            totalDescendants <= 5 -> 3
            else -> 6
        }
        val raw = starRadiusDp(tierBase, params)
        return (raw * 100f).roundToInt() / 100f
    }

    /**
     * Existing S5–S7 threshold behavior is the default. `RAMP` is opt-in and
     * never turns a non-RAW, non-leaf or `applyDimming == false` star dim.
     */
    fun dimBrightness(
        nowMillis: Long,
        lastInteractedAtMillis: Long,
        dimAfterMillis: Long,
        applyDimming: Boolean,
        isRawLeaf: Boolean,
        dormancy: DormancyParams = DormancyParams(),
    ): Float {
        if (!applyDimming || !isRawLeaf) return 1f
        if (dormancy.mode == DormancyMode.THRESHOLD) {
            return if (nowMillis > lastInteractedAtMillis + dimAfterMillis) dormancy.floor else 1f
        }
        val ageDays = (nowMillis - lastInteractedAtMillis).toDouble() / DAY_MILLIS
        if (ageDays <= 0.0) return 1f
        val fraction = (ageDays / dormancy.windowDays.toDouble()).coerceIn(0.0, 1.0)
        val floor = dormancy.floor.toDouble()
        val curved = fraction.pow(dormancy.exponent.toDouble())
        return (1.0 - (1.0 - floor) * curved).toFloat().coerceIn(0f, 1f)
    }

    /** World line width (px) that never renders thinner than 1 physical px. */
    fun lineWorldWidthPx(widthDp: Float, density: Float, scale: Float): Float {
        require(scale > 0f && density > 0f) { "density and scale must be positive" }
        return max(widthDp * density, 1f / scale)
    }

    fun lineScreenWidthPx(widthDp: Float, density: Float, scale: Float): Float =
        lineWorldWidthPx(widthDp, density, scale) * scale

    /**
     * Dash intervals in world pixels for an on/off [PathEffect]. SOLID returns
     * an empty array so callers can skip creating a native path effect.
     */
    fun linePatternIntervals(pattern: StarLinePattern, worldWidthPx: Float): FloatArray =
        when (pattern) {
            StarLinePattern.SOLID -> FloatArray(0)
            StarLinePattern.DASHED -> floatArrayOf(3f * worldWidthPx, 2f * worldWidthPx)
            StarLinePattern.DASH_DOT ->
                floatArrayOf(3f * worldWidthPx, 1.5f * worldWidthPx, 0.5f * worldWidthPx, 1.5f * worldWidthPx)
        }

    /**
     * Night-vision star spectrum: keep relative luminance ordering, squash
     * every colour into the baked dark-red band `#8C3F3A..#CB6F68` and preserve
     * alpha. Quantized ARGB is the single implementation shared with Compose.
     */
    fun nightVisionArgb(argb: Int): Int {
        val a = (argb ushr 24) and 0xFF
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        val luminance = 0.2126 * linearize(r) + 0.7152 * linearize(g) + 0.0722 * linearize(b)
        val t = ((luminance - 0.30) / 0.42).coerceIn(0.0, 1.0)
        val nr = lerp(140.0, 203.0, t).roundToInt().coerceIn(0, 255)
        val ng = lerp(63.0, 111.0, t).roundToInt().coerceIn(0, 255)
        val nb = lerp(58.0, 104.0, t).roundToInt().coerceIn(0, 255)
        return (a shl 24) or (nr shl 16) or (ng shl 8) or nb
    }

    private fun linearize(channel: Int): Double {
        val value = channel / 255.0
        return if (value <= 0.04045) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
    }

    private fun lerp(start: Double, stop: Double, fraction: Double): Double =
        start + (stop - start) * fraction

    /** SplitMix64: deterministic across JVM/Android, no platform RNG involved. */
    fun splitMix64(value: Long): Long {
        var z = value + -7046029254386353131L
        z = (z xor (z ushr 30)) * -4658895280553007687L
        z = (z xor (z ushr 27)) * -7723592293110705685L
        return z xor (z ushr 31)
    }

    /** Uniform [0, 1) hash of a cell and salt, independent per salt. */
    fun hash01(seed: Int, cellX: Int, cellY: Int, salt: Long): Float {
        val mixed = splitMix64(
            seed.toLong() xor
                (cellX.toLong() * -7046029254386353131L) xor
                (cellY.toLong() * -4658895280553007687L) xor
                salt,
        )
        return ((mixed ushr 11).toDouble() / 9_007_199_254_740_992.0).toFloat().coerceIn(0f, 1f)
    }

    data class L1GridPoint(
        val xFraction: Float,
        val yFraction: Float,
        val radiusTier: Int,
        val alphaTier: Int,
    )

    /**
     * Deterministic 32×32 L1 grid inside a wrapped tile. Jitter shrinks by
     * `0.75 * uniformity`; even `uniformity = 1` keeps a 25% jitter (near-grid),
     * while `0` allows the full cell jitter.
     */
    fun l1Points(
        density: Float,
        uniformity: Float,
        seed: Int,
    ): List<L1GridPoint> {
        val probability = density.coerceIn(0f, L1_DENSITY_MAX)
        val evenness = uniformity.coerceIn(0f, 1f)
        val amplitude = 1f - 0.75f * evenness
        val points = ArrayList<L1GridPoint>((L1_GRID * L1_GRID * probability).toInt().coerceAtLeast(0))
        for (cy in 0 until L1_GRID) {
            for (cx in 0 until L1_GRID) {
                if (hash01(seed, cx, cy, SALT_PRESENT) >= probability) continue
                val jx = (hash01(seed, cx, cy, SALT_X) - 0.5f) * amplitude
                val jy = (hash01(seed, cx, cy, SALT_Y) - 0.5f) * amplitude
                val radiusTier = (hash01(seed, cx, cy, SALT_RADIUS) * 3f).toInt().coerceIn(0, 2)
                val alphaTier = (hash01(seed, cx, cy, SALT_ALPHA) * 3f).toInt().coerceIn(0, 2)
                points += L1GridPoint(
                    xFraction = (cx + 0.5f + jx) / L1_GRID,
                    yFraction = (cy + 0.5f + jy) / L1_GRID,
                    radiusTier = radiusTier,
                    alphaTier = alphaTier,
                )
            }
        }
        return points
    }

    /** Deterministic 256×256 grain alpha mask; alpha is `hash % 256`. */
    fun grainAlphaMask(seed: Int, size: Int = L0_TEXTURE_SIZE): IntArray {
        require(size > 0) { "size must be positive" }
        val pixels = IntArray(size * size)
        for (i in pixels.indices) {
            val mixed = splitMix64(seed.toLong() xor (i.toLong() * -7046029254386353131L))
            pixels[i] = ((mixed ushr 56) and 0xFF).toInt()
        }
        return pixels
    }
}
