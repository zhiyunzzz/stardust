package com.stardust.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.stardust.app.core.theme.StarfieldMath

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
    val dangerText: Color,
    val dangerSurface: Color,
    val link: Color = StarSpectrum.Uncategorized,
    val starUncategorized: Color = StarSpectrum.Uncategorized,
    val starMinerals: List<Color> = StarSpectrum.categoryColors,
)

/** Default Deep Space palette. */
val DeepSpacePalette = StardustPalette(
    isNightVision = false,
    backgroundTop = Color(0xFF07080B),
    backgroundMid = Color(0xFF090A0E),
    backgroundBottom = Color(0xFF0B0D12),
    nebulaCool = Color(0x00000000), // Nebula washes off: flat obsidian, no blue haze
    nebulaWarm = Color(0x00000000),
    surfaceSheet = Color(0xFF101218),
    surfaceElevated = Color(0xFF15171E),
    scrim = Color(0x8F050609), // rgba(5,6,9,0.56)
    hairline = Color(0x0DFFFFFF), // rgba(255,255,255,0.05)
    hairlineStrong = Color(0x1AFFFFFF), // rgba(255,255,255,0.10)
    textPrimary = Color(0xFFE8EAEE),
    textSecondary = Color(0xFF8B92A0),
    textMuted = Color(0xFF788296),
    tickMuted = Color(0xFF4D5769),
    accentPrimary = Color(0xFFE8EAEE),
    onAccent = Color(0xFF0B0D12),
    dangerMuted = Color(0xFFA84440),
    dangerText = Color(0xFFCC625D),
    dangerSurface = Color(0x1FA84440), // rgba(168,68,64,0.12)
)

/**
 * Night-vision semantic palette. Production S5 keeps the obsidian theme and
 * uses only the night-vision star spectrum and compact badge tokens; the
 * full-page fields remain for foundation previews and Material-role tests.
 */
val NightVisionPalette = StardustPalette(
    isNightVision = true,
    backgroundTop = Color(0xFF050101),
    backgroundMid = Color(0xFF050101),
    backgroundBottom = Color(0xFF050101),
    nebulaCool = Color(0x00000000), // Flat near-black red: no brown gradient or hazy wash
    nebulaWarm = Color(0x00000000),
    surfaceSheet = Color(0xFF0F0404),
    surfaceElevated = Color(0xFF180606),
    scrim = Color(0x8F040101), // rgba(4,1,1,0.56)
    hairline = Color(0x402A0C0C), // rgba(42,12,12,0.25)
    hairlineStrong = Color(0x732A0C0C), // rgba(42,12,12,0.45)
    textPrimary = Color(0xFFC77A74),
    textSecondary = Color(0xFF9A5A55),
    textMuted = Color(0xFF834B47),
    tickMuted = Color(0xFF4F2B2A),
    accentPrimary = Color(0xFFB85E58),
    onAccent = Color(0xFF120606),
    dangerMuted = Color(0xFFA84440),
    dangerText = Color(0xFFCC625D),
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
 * The actual conversion lives in pure [StarfieldMath.nightVisionArgb] so the
 * starfield layers and the theme use one quantized mapping. Linearization
 * matters: without it all six mineral colours would collide in the narrow
 * warm-brown band (#8C3F3A..#CB6F68). Alpha is preserved.
 */
fun nightVisionStarColor(color: Color): Color = Color(StarfieldMath.nightVisionArgb(color.toArgb()))
