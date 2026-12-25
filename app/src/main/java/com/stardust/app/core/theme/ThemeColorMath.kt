package com.stardust.app.core.theme

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

data class ThemeRgb(val r: Int, val g: Int, val b: Int) {
    fun hex(): String = "#%02X%02X%02X".format(r, g, b)
}

data class ThemeHsl(val hue: Double, val saturation: Double, val lightness: Double)

/** One server-computed, hue-preserving luminance suggestion for a failing text token. */
data class AutoTuneSuggestion(
    val path: String,
    val before: String,
    val after: String,
    val beforeMinContrast: Double,
    val afterMinContrast: Double,
    val requiredRatio: Double,
    val hueBefore: Double,
    val hueAfter: Double,
    val hueDeltaDeg: Double?,
    val saturationBefore: Double,
    val saturationAfter: Double,
    val deltaLightness: Double,
    val quantized: Boolean = true,
    val guardPassed: Boolean = true,
)

sealed interface AutoTuneResult {
    data class Suggestion(val value: AutoTuneSuggestion) : AutoTuneResult
    data class Unresolvable(val reason: String) : AutoTuneResult
}

/**
 * WCAG 2.x / sRGB color math shared by the validator, suggestion engine and
 * (as a mirrored pure JS copy) the web darkroom preview. No Android types.
 */
object ThemeColorMath {
    const val REQUIRED_TEXT_CONTRAST = 4.5
    const val CHROMA_MAX_SATURATION = 0.72
    const val CHROMA_FORBIDDEN_MIN_HUE = 260.0
    const val CHROMA_FORBIDDEN_MAX_HUE = 325.0
    const val CHROMA_FORBIDDEN_SATURATION = 0.40
    private val HEX6 = Regex("^#[0-9A-Fa-f]{6}$")
    private val HEX8 = Regex("^#[0-9A-Fa-f]{8}$")

    fun isHex6(value: String): Boolean = HEX6.matches(value)
    fun isHex8(value: String): Boolean = HEX8.matches(value)
    fun isColor(value: String): Boolean = isHex6(value) || isHex8(value)

    /** Canonical uppercase hex; alpha stays last (`#RRGGBBAA`). Null for malformed input. */
    fun canonicalHex(value: String): String? = if (isColor(value)) value.uppercase() else null

    fun rgb(value: String): ThemeRgb? {
        val hex = canonicalHex(value) ?: return null
        return ThemeRgb(
            hex.substring(1, 3).toInt(16),
            hex.substring(3, 5).toInt(16),
            hex.substring(5, 7).toInt(16),
        )
    }

    fun rgbToHsl(rgb: ThemeRgb): ThemeHsl {
        val r = rgb.r / 255.0
        val g = rgb.g / 255.0
        val b = rgb.b / 255.0
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val l = (max + min) / 2.0
        val delta = max - min
        if (delta == 0.0) return ThemeHsl(0.0, 0.0, l)
        val denominator = 1.0 - abs(2.0 * l - 1.0)
        val s = if (denominator == 0.0) 0.0 else delta / denominator
        val rawHue = when (max) {
            r -> ((g - b) / delta) + if (g < b) 6.0 else 0.0
            g -> ((b - r) / delta) + 2.0
            else -> ((r - g) / delta) + 4.0
        }
        return ThemeHsl((rawHue * 60.0) % 360.0, s.coerceIn(0.0, 1.0), l)
    }

    fun hslToRgb(hue: Double, saturation: Double, lightness: Double): ThemeRgb {
        val h = ((hue % 360.0) + 360.0) % 360.0
        val s = saturation.coerceIn(0.0, 1.0)
        val l = lightness.coerceIn(0.0, 1.0)
        val c = (1.0 - abs(2.0 * l - 1.0)) * s
        val hp = h / 60.0
        val x = c * (1.0 - abs(hp % 2.0 - 1.0))
        val (r1, g1, b1) = when {
            hp < 1.0 -> Triple(c, x, 0.0)
            hp < 2.0 -> Triple(x, c, 0.0)
            hp < 3.0 -> Triple(0.0, c, x)
            hp < 4.0 -> Triple(0.0, x, c)
            hp < 5.0 -> Triple(x, 0.0, c)
            else -> Triple(c, 0.0, x)
        }
        val m = l - c / 2.0
        fun q(channel: Double): Int = floor(channel.coerceIn(0.0, 1.0) * 255.0 + 0.5).toInt().coerceIn(0, 255)
        return ThemeRgb(q(r1 + m), q(g1 + m), q(b1 + m))
    }

    fun relativeLuminance(rgb: ThemeRgb): Double {
        fun lin(v: Int): Double {
            val c = v / 255.0
            return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * lin(rgb.r) + 0.7152 * lin(rgb.g) + 0.0722 * lin(rgb.b)
    }

    fun contrastRatio(a: ThemeRgb, b: ThemeRgb): Double {
        val ya = relativeLuminance(a)
        val yb = relativeLuminance(b)
        val hi = maxOf(ya, yb)
        val lo = minOf(ya, yb)
        return (hi + 0.05) / (lo + 0.05)
    }

    fun contrastRatio(a: String, b: String): Double? {
        val ra = rgb(a) ?: return null
        val rb = rgb(b) ?: return null
        return contrastRatio(ra, rb)
    }

    /** Returns the offending hue/saturation when a standard-palette color breaks the guard. */
    fun chromaViolation(rgb: ThemeRgb): ThemeHsl? {
        val hsl = rgbToHsl(rgb)
        val neonPurple = hsl.hue >= CHROMA_FORBIDDEN_MIN_HUE && hsl.hue <= CHROMA_FORBIDDEN_MAX_HUE &&
            hsl.saturation > CHROMA_FORBIDDEN_SATURATION
        return if (hsl.saturation > CHROMA_MAX_SATURATION || neonPurple) hsl else null
    }

    fun hueDistance(a: Double, b: Double): Double {
        val d = abs(a - b) % 360.0
        return if (d > 180.0) 360.0 - d else d
    }

    private fun violatesGuard(hsl: ThemeHsl): Boolean {
        val neonPurple = hsl.hue >= CHROMA_FORBIDDEN_MIN_HUE && hsl.hue <= CHROMA_FORBIDDEN_MAX_HUE &&
            hsl.saturation > CHROMA_FORBIDDEN_SATURATION
        return hsl.saturation > CHROMA_MAX_SATURATION || neonPurple
    }

    private fun preservesHue(original: ThemeHsl, candidate: ThemeRgb): Boolean {
        if (original.saturation <= 0.02) return true
        val after = rgbToHsl(candidate)
        return after.saturation > 0.0 && hueDistance(original.hue, after.hue) <= 3.0
    }

    /** Unquantized HSL→sRGB in [0,1], used only for the continuous feasible-lightness search. */
    private fun continuousLuminance(hue: Double, saturation: Double, lightness: Double): Double {
        val h = ((hue % 360.0) + 360.0) % 360.0
        val s = saturation.coerceIn(0.0, 1.0)
        val l = lightness.coerceIn(0.0, 1.0)
        val c = (1.0 - abs(2.0 * l - 1.0)) * s
        val hp = h / 60.0
        val x = c * (1.0 - abs(hp % 2.0 - 1.0))
        val (r1, g1, b1) = when {
            hp < 1.0 -> Triple(c, x, 0.0)
            hp < 2.0 -> Triple(x, c, 0.0)
            hp < 3.0 -> Triple(0.0, c, x)
            hp < 4.0 -> Triple(0.0, x, c)
            hp < 5.0 -> Triple(x, 0.0, c)
            else -> Triple(c, 0.0, x)
        }
        val m = l - c / 2.0
        fun lin(v: Double): Double {
            val channel = v.coerceIn(0.0, 1.0)
            return if (channel <= 0.03928) channel / 12.92 else ((channel + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * lin(r1 + m) + 0.7152 * lin(g1 + m) + 0.0722 * lin(b1 + m)
    }

    private data class LuminanceInterval(val lo: Double, val hi: Double)

    /**
     * Contrast against one background is feasible when the candidate is darker
     * or lighter by at least the required ratio. Intersect those luminance
     * unions across every background first; the result may be a bounded band
     * strictly inside (0,1), not just a range reachable from L=0 or L=1.
     */
    private fun feasibleLuminance(bgRgb: List<ThemeRgb>): List<LuminanceInterval> {
        var feasible = listOf(LuminanceInterval(0.0, 1.0))
        for (bg in bgRgb) {
            val yb = relativeLuminance(bg)
            val branches = ArrayList<LuminanceInterval>()
            val darkerMax = (yb + 0.05) / REQUIRED_TEXT_CONTRAST - 0.05
            if (darkerMax >= 0.0) branches += LuminanceInterval(0.0, min(1.0, darkerMax))
            val lighterMin = REQUIRED_TEXT_CONTRAST * (yb + 0.05) - 0.05
            if (lighterMin <= 1.0) branches += LuminanceInterval(maxOf(0.0, lighterMin), 1.0)
            val next = ArrayList<LuminanceInterval>()
            for (a in feasible) for (b in branches) {
                val lo = maxOf(a.lo, b.lo)
                val hi = minOf(a.hi, b.hi)
                if (lo <= hi) next += LuminanceInterval(lo, hi)
            }
            if (next.isEmpty()) return emptyList()
            feasible = next
        }
        return feasible
    }

    /**
     * Lock H0/S0, intersect the per-background feasible luminance ranges, then
     * invert the monotone luminance curve (binary search, 48 steps) to find the
     * feasible lightness closest to L0. Re-evaluate quantized 8-bit sRGB colors:
     * the nearest discrete candidate to the original lightness wins; ties prefer
     * the same side as the continuous solution, then the lower k. No candidate
     * is ever accepted on continuous math alone.
     */
    fun autoTune(
        path: String,
        foreground: String,
        backgrounds: List<String>,
        chromaGuardEnabled: Boolean,
    ): AutoTuneResult {
        val fg = rgb(foreground) ?: return AutoTuneResult.Unresolvable("INVALID_FOREGROUND")
        val bgRgb = backgrounds.mapNotNull { rgb(it) }
        if (bgRgb.isEmpty() || bgRgb.size != backgrounds.size) {
            return AutoTuneResult.Unresolvable("INVALID_BACKGROUND")
        }
        val hsl0 = rgbToHsl(fg)
        val beforeMin = bgRgb.minOf { contrastRatio(fg, it) }
        // Chroma Guard is evaluated on the fixed H/S that the tune would keep,
        // not on an extreme-lightness RGB that quantizes to neutral white/black.
        if (chromaGuardEnabled && violatesGuard(hsl0)) {
            return AutoTuneResult.Unresolvable("UNRESOLVABLE_AT_FIXED_HUE")
        }
        val guardOk: (ThemeRgb) -> Boolean = {
            preservesHue(hsl0, it) && (!chromaGuardEnabled || chromaViolation(it) == null)
        }
        val feasible = feasibleLuminance(bgRgb)
        if (feasible.isEmpty()) return AutoTuneResult.Unresolvable("UNRESOLVABLE_AT_FIXED_HUE")
        // At fixed H/S, luminance is continuous and monotone non-decreasing in L.
        fun lightnessForLuminance(target: Double): Double {
            if (target <= 0.0) return 0.0
            if (target >= 1.0) return 1.0
            var lo = 0.0
            var hi = 1.0
            repeat(48) {
                val mid = (lo + hi) / 2.0
                if (continuousLuminance(hsl0.hue, hsl0.saturation, mid) < target) lo = mid else hi = mid
            }
            return (lo + hi) / 2.0
        }
        var lStar = Double.NaN
        var bestContinuousDistance = Double.MAX_VALUE
        for (interval in feasible) {
            val loL = lightnessForLuminance(interval.lo)
            val hiL = lightnessForLuminance(interval.hi)
            val nearest = when {
                hsl0.lightness < loL -> loL
                hsl0.lightness > hiL -> hiL
                else -> hsl0.lightness
            }
            val distance = abs(nearest - hsl0.lightness)
            if (distance < bestContinuousDistance) {
                bestContinuousDistance = distance
                lStar = nearest
            }
        }
        if (lStar.isNaN()) return AutoTuneResult.Unresolvable("UNRESOLVABLE_AT_FIXED_HUE")
        val k0 = (hsl0.lightness * 1024.0).roundToInt().coerceIn(0, 1024)
        val kStar = (lStar * 1024.0).roundToInt().coerceIn(0, 1024)
        data class Candidate(val k: Int, val rgb: ThemeRgb, val ratio: Double)
        val candidates = ArrayList<Candidate>()
        val seen = HashSet<Int>()
        for (k in 0..1024) {
            val candidate = hslToRgb(hsl0.hue, hsl0.saturation, k / 1024.0)
            if (!seen.add((candidate.r shl 16) or (candidate.g shl 8) or candidate.b)) continue
            if (!guardOk(candidate)) continue
            val ratio = bgRgb.minOf { contrastRatio(candidate, it) }
            if (ratio >= REQUIRED_TEXT_CONTRAST) candidates += Candidate(k, candidate, ratio)
        }
        val best = candidates.minWithOrNull(
            compareBy<Candidate> { abs(it.k - k0) }
                .thenBy { c ->
                    val sideCandidate = Integer.signum(c.k - k0)
                    val sideStar = Integer.signum(kStar - k0)
                    if (sideCandidate == sideStar) 0 else 1
                }
                .thenBy { it.k },
        ) ?: return AutoTuneResult.Unresolvable("UNRESOLVABLE_AT_FIXED_HUE")
        val after = best.rgb.hex()
        if (after == foreground.uppercase()) {
            return AutoTuneResult.Unresolvable("UNRESOLVABLE_AT_FIXED_HUE")
        }
        val afterHsl = rgbToHsl(best.rgb)
        return AutoTuneResult.Suggestion(
            AutoTuneSuggestion(
                path = path,
                before = foreground.uppercase(),
                after = after,
                beforeMinContrast = round3(beforeMin),
                afterMinContrast = round3(best.ratio),
                requiredRatio = REQUIRED_TEXT_CONTRAST,
                hueBefore = round3(hsl0.hue),
                hueAfter = round3(afterHsl.hue),
                hueDeltaDeg = if (hsl0.saturation <= 0.02 || afterHsl.saturation <= 0.02) {
                    null
                } else {
                    round3(hueDistance(hsl0.hue, afterHsl.hue))
                },
                saturationBefore = round4(hsl0.saturation),
                saturationAfter = round4(afterHsl.saturation),
                deltaLightness = round4(abs(afterHsl.lightness - hsl0.lightness)),
                guardPassed = guardOk(best.rgb),
            ),
        )
    }

    private fun round3(v: Double): Double = (v * 1000.0).roundToInt() / 1000.0
    private fun round4(v: Double): Double = (v * 10000.0).roundToInt() / 10000.0
}
