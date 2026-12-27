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
    /**
     * Progress (0..1) of stored category colours through the night-vision
     * curve. Only mid-transition palettes set a value in (0, 1); full night
     * palettes keep [isNightVision] true so the final mapping happens once.
     */
    val starNightBlend: Float = 0f,
)

/** Default Deep Space palette. */
val DeepSpacePalette = StardustPalette(
    isNightVision = false,
    backgroundTop = Color(0xFF050607),
    backgroundMid = Color(0xFF08090C),
    backgroundBottom = Color(0xFF0B0D11),
    nebulaCool = Color(0x00000000), // Nebula washes off: flat obsidian, no blue haze
    nebulaWarm = Color(0x00000000),
    surfaceSheet = Color(0xFF101216),
    surfaceElevated = Color(0xFF16181E),
    scrim = Color(0x8F040507), // rgba(4,5,7,0.56)
    hairline = Color(0x12FFFFFF), // rgba(255,255,255,0.07)
    hairlineStrong = Color(0x24FFFFFF), // rgba(255,255,255,0.14)
    textPrimary = Color(0xFFE9EBEF),
    textSecondary = Color(0xFF969DAA),
    textMuted = Color(0xFF7E8694),
    tickMuted = Color(0xFF4B5464),
    accentPrimary = Color(0xFFE9EBEF),
    onAccent = Color(0xFF08090C),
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
    starNightBlend = 1f,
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
