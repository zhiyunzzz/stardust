package com.stardust.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.stardust.app.core.theme.StarfieldMath

/**
 * Form C primary-action tokens carried by a theme spec. `null` on a palette
 * means "derive from the standard semantic tokens" (older custom themes).
 */
@Immutable
data class StardustPrimaryActionTone(
    val enabledFill: Color,
    val enabledBorder: Color,
    val enabledInk: Color,
    val pressedFill: Color,
    val pressedBorder: Color,
    val pressedInk: Color,
    val disabledBorder: Color,
    val disabledInk: Color,
)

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
    /** Recessed input surface; defaults to [backgroundTop] for locked palettes. */
    val surfaceRecessed: Color = backgroundTop,
    /** Form C action tokens from the theme spec; null falls back to derived tone. */
    val primaryAction: StardustPrimaryActionTone? = null,
    /** Theme-spec selection press tokens; null keeps the legacy derived fallback. */
    val selectionToneFill: Color? = null,
    val selectionTonePressFill: Color? = null,
    val selectionToneOutline: Color? = null,
    val selectionToneIndicatorBar: Color? = null,
    /** Disabled control outline/ink tokens; null falls back to the form-C / legacy tone. */
    val controlDisabledBorder: Color? = null,
    val controlDisabledText: Color? = null,
)

/** Default Obsidian palette (also the fallback before a theme spec is loaded). */
val DeepSpacePalette = StardustPalette(
    isNightVision = false,
    backgroundTop = Color(0xFF050608),
    backgroundMid = Color(0xFF06080B),
    backgroundBottom = Color(0xFF080A0D),
    nebulaCool = Color(0x00000000), // Nebula washes off: flat obsidian, no blue haze
    nebulaWarm = Color(0x00000000),
    surfaceSheet = Color(0xFF0E1015),
    surfaceElevated = Color(0xFF14171E),
    surfaceRecessed = Color(0xFF090B0F),
    scrim = Color(0x8F050608), // rgba(5,6,8,0.56)
    hairline = Color(0xFF1D2129),
    hairlineStrong = Color(0xFF2A303B),
    textPrimary = Color(0xFFDCE1EA),
    textSecondary = Color(0xFF8F98A8),
    textMuted = Color(0xFF788296),
    tickMuted = Color(0xFF4E5665),
    accentPrimary = Color(0xFFE9EBEF),
    onAccent = Color(0xFF08090C),
    dangerMuted = Color(0xFFA84440),
    dangerText = Color(0xFFCC625D),
    dangerSurface = Color(0x1FA84440), // rgba(168,68,64,0.12)
    selectionToneFill = Color(0xFF1A2029),
    selectionTonePressFill = Color(0xFF212834),
    selectionToneOutline = Color(0xFF7D8AA0),
    selectionToneIndicatorBar = Color(0xFF8EA4C8),
    controlDisabledBorder = Color(0xFF252B35),
    controlDisabledText = Color(0xFF626B7A),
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
    dangerText = Color(0xFFC77A74),
    dangerSurface = Color(0x1FA84440), // rgba(168,68,64,0.12)
    selectionToneFill = Color(0xFF260F0F),
    selectionTonePressFill = Color(0xFF2D1413),
    selectionToneOutline = Color(0xFF9A5A55),
    selectionToneIndicatorBar = Color(0xFFB85E58),
    controlDisabledBorder = Color(0xFF623835),
    controlDisabledText = Color(0xFF9A5A55),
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

/**
 * Display-only mapping for stored mineral/status swatches. Night Vision renders
 * every user-visible colour sample inside its red band; the persisted hex stays raw.
 */
fun StardustPalette.displaySwatchColor(raw: Color): Color =
    if (isNightVision) nightVisionStarColor(raw) else raw
