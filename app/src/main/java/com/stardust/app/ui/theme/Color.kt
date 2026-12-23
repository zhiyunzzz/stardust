package com.stardust.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import kotlin.math.pow

/**
 * Semantic colour tokens for the Stardust "quiet night sky" visual language.
 *
 * Values mirror docs/DESIGN_SYSTEM.md §1. Components should read these tokens
 * through [StardustTheme.colors] instead of hard-coding hex values.
 */
@Immutable
data class StardustPalette(
    val isNightVision: Boolean,
    val backgroundTop: Color,
    val backgroundMid: Color,
    val backgroundBottom: Color,
    val nebulaCool: Color,
    val nebulaWarm: Color,
    val surfaceSheet: Color,
    val surfaceElevated: Color,
    val scrim: Color,
    val hairline: Color,
    val hairlineStrong: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val tickMuted: Color,
    val accentPrimary: Color,
    val onAccent: Color,
    val dangerMuted: Color,
    val dangerSurface: Color,
)

/** Default Deep Space palette. */
val DeepSpacePalette = StardustPalette(
    isNightVision = false,
    backgroundTop = Color(0xFF070A10),
    backgroundMid = Color(0xFF0B101B),
    backgroundBottom = Color(0xFF101725),
    nebulaCool = Color(0x097492B8), // rgba(116,146,184,0.035)
    nebulaWarm = Color(0x06B08E72), // rgba(176,142,114,0.025)
    surfaceSheet = Color(0xEB111622), // rgba(17,22,34,0.92)
    surfaceElevated = Color(0xF0181F2E), // rgba(24,31,46,0.94)
    scrim = Color(0x8F05080E), // rgba(5,8,14,0.56)
    hairline = Color(0x1ADFE5EE), // rgba(223,229,238,0.10)
    hairlineStrong = Color(0x38DFE5EE), // rgba(223,229,238,0.22)
    textPrimary = Color(0xFFDFE5EE),
    textSecondary = Color(0xFF758196),
    textMuted = Color(0xFF68748B),
    tickMuted = Color(0xFF4D5769),
    accentPrimary = Color(0xFFDFE5EE),
    onAccent = Color(0xFF0B101B),
    dangerMuted = Color(0xFFB86A6A),
    dangerSurface = Color(0x1FB86A6A), // rgba(184,106,106,0.12)
)

/** Dark-red night-vision palette. Never use bone-white fills here. */
val NightVisionPalette = StardustPalette(
    isNightVision = true,
    backgroundTop = Color(0xFF0A0404),
    backgroundMid = Color(0xFF0E0505),
    backgroundBottom = Color(0xFF120606),
    nebulaCool = Color(0x09CD7670), // rgba(205,118,112,0.035)
    nebulaWarm = Color(0x06CD7670), // rgba(205,118,112,0.025)
    surfaceSheet = Color(0xF0160909), // rgba(22,9,9,0.94)
    surfaceElevated = Color(0xF2220E0E), // rgba(34,14,14,0.95)
    scrim = Color(0x8F050303), // rgba(5,3,3,0.56)
    hairline = Color(0x24CD7670), // rgba(205,118,112,0.14)
    hairlineStrong = Color(0x47CD7670), // rgba(205,118,112,0.28)
    textPrimary = Color(0xFFC77A74),
    textSecondary = Color(0xFF9A5A55),
    textMuted = Color(0xFF834B47),
    tickMuted = Color(0xFF4F2B2A),
    accentPrimary = Color(0xFFB85E58),
    onAccent = Color(0xFF120606),
    dangerMuted = Color(0xFFA84440),
    dangerSurface = Color(0x1FA84440), // rgba(168,68,64,0.12)
)

/**
 * Mineral spectrum used for category-tinted stars.
 * Each value is the "normal light" colour; night vision maps it through
 * [nightVisionStarColor] instead of using these values directly.
 */
object StarSpectrum {
    val Uncategorized = Color(0xFFD8DCE4)
    val Daily = Color(0xFFDFC088)
    val Development = Color(0xFF8AB4C8)
    val Writing = Color(0xFFA699C2)
    val Video = Color(0xFFC6888A)
    val Reference = Color(0xFF8BAEA2)

    /** All defined category colours, in docs/DESIGN_SYSTEM.md order. */
    val categoryColors: List<Color> = listOf(Daily, Development, Writing, Video, Reference)
}

/**
 * Maps a star's normal-light colour into the red night-vision palette.
 *
 * Steps documented in DESIGN_SYSTEM.md §2.4:
 *  1. linearize sRGB channels (EOTF);
 *  2. relative luminance L = 0.2126R + 0.7152G + 0.0722B;
 *  3. t = ((L - 0.30) / 0.42).coerceIn(0, 1);
 *  4. R = lerp(0.549, 0.796, t), G = lerp(0.247, 0.435, t), B = lerp(0.227, 0.408, t).
 *
 * Linearization matters: without it all six mineral colours would collide in
 * the narrow warm-brown band. The result keeps them distinguishable across
 * #8C3F3A..#CB6F68. Alpha is preserved so opacity overlays still work.
 */
fun nightVisionStarColor(color: Color): Color {
    val luminance = 0.2126 * linearizeSrgb(color.red) +
        0.7152 * linearizeSrgb(color.green) +
        0.0722 * linearizeSrgb(color.blue)
    val t = ((luminance - 0.30) / 0.42).coerceIn(0.0, 1.0)
    return Color(
        red = lerpDouble(140.0 / 255.0, 203.0 / 255.0, t).toFloat(),
        green = lerpDouble(63.0 / 255.0, 111.0 / 255.0, t).toFloat(),
        blue = lerpDouble(58.0 / 255.0, 104.0 / 255.0, t).toFloat(),
        alpha = color.alpha,
    )
}

private fun linearizeSrgb(channel: Float): Double {
    val value = channel.toDouble()
    return if (value <= 0.04045) {
        value / 12.92
    } else {
        ((value + 0.055) / 1.055).pow(2.4)
    }
}

private fun lerpDouble(start: Double, stop: Double, fraction: Double): Double =
    start + (stop - start) * fraction
