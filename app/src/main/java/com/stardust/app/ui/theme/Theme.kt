package com.stardust.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.stardust.app.core.theme.StarfieldParams
import com.stardust.app.core.theme.ThemeSpec

/** Provides the active Deep Space or Night Vision palette. */
val LocalStardustPalette = staticCompositionLocalOf { DeepSpacePalette }
val LocalStardustThemeSpec = staticCompositionLocalOf<ThemeSpec?> { null }
val LocalStardustStarfieldParams = staticCompositionLocalOf<StarfieldParams?> { null }

/** Access point for Stardust design tokens inside composables. */
object StardustTheme {
    val colors: StardustPalette
        @Composable
        @ReadOnlyComposable
        get() = LocalStardustPalette.current
}

/**
 * Stardust theme. Deliberately avoids Material 3's default purple:
 * every Material colour role is mapped onto our own palette, and screens use
 * [StardustTheme.colors] / [StardustType] directly for precise control.
 *
 * @param nightVision full-page dark-red palette. Preview rendering and active
 *   S5 focus sessions share this single appearance path.
 */
@Composable
fun StardustTheme(
    nightVision: Boolean = false,
    spec: ThemeSpec? = null,
    content: @Composable () -> Unit,
) {
    val inheritedSpec = LocalStardustThemeSpec.current
    val effectiveSpec = spec ?: inheritedSpec
    val effectiveNightVision = nightVision || effectiveSpec?.isNightVision == true
    val palette = if (effectiveSpec != null) {
        remember(effectiveSpec, effectiveNightVision) {
            paletteFromThemeSpec(effectiveSpec, effectiveNightVision)
        }
    } else {
        if (nightVision) NightVisionPalette else DeepSpacePalette
    }
    val colorScheme = remember(palette) { palette.toColorScheme() }
    val inheritedParams = LocalStardustStarfieldParams.current
    val params = if (effectiveSpec != null) {
        remember(effectiveSpec) { effectiveSpec.starfieldParams() }
    } else {
        inheritedParams
    }

    CompositionLocalProvider(
        LocalStardustPalette provides palette,
        LocalStardustThemeSpec provides effectiveSpec,
        LocalStardustStarfieldParams provides params,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = StardustMaterialTypography,
            shapes = StardustMaterialShapes,
            content = content,
        )
    }
}

/**
 * Derives the UI palette from the same ThemeSpec persisted by the LAN
 * workbench. Night vision reads its locked `nightVision` section; other
 * presets read `palette`. Hex values are #RRGGBB or #RRGGBBAA.
 */
internal fun paletteFromThemeSpec(spec: ThemeSpec, nightVision: Boolean): StardustPalette {
    val prefix = if (nightVision) "nightVision" else "palette"
    fun color(path: String): Color = parseSpecColor(spec.string("$prefix.$path"))
    val base = if (nightVision) NightVisionPalette else DeepSpacePalette
    // Night vision has no separate line token in its locked section: the
    // constellation/rails link must use the red-band accent, never the
    // stored standard palette's pale link colour.
    val link = if (nightVision) {
        parseSpecColor(spec.string("nightVision.accent.primary"))
    } else {
        parseSpecColor(spec.string("palette.line.link"))
    }
    val surfaceSheet = color("surface.sheet")
    val surfaceRecessed = if (nightVision) {
        color("background.top")
    } else {
        spec.stringOrNull("palette.surface.recessed")?.let(::parseSpecColor)
            ?: blendSrgb(color("background.top"), surfaceSheet, 0.40f)
    }
    val primaryAction = if (nightVision) {
        null
    } else {
        val keys = listOf(
            "enabledFill", "enabledBorder", "enabledInk",
            "pressedFill", "pressedBorder", "pressedInk",
            "disabledBorder", "disabledInk",
        )
        if (keys.all { spec.stringOrNull("palette.primaryAction.$it") != null }) {
            StardustPrimaryActionTone(
                enabledFill = color("primaryAction.enabledFill"),
                enabledBorder = color("primaryAction.enabledBorder"),
                enabledInk = color("primaryAction.enabledInk"),
                pressedFill = color("primaryAction.pressedFill"),
                pressedBorder = color("primaryAction.pressedBorder"),
                pressedInk = color("primaryAction.pressedInk"),
                disabledBorder = color("primaryAction.disabledBorder"),
                disabledInk = color("primaryAction.disabledInk"),
            )
        } else {
            null
        }
    }
    val selectionKeys = listOf(
        "fill", "pressFill", "outline", "indicatorBar", "disabledBorder", "disabledText",
    )
    val selection = if (nightVision || !selectionKeys.all { spec.stringOrNull("palette.selection.$it") != null }) {
        null
    } else {
        selectionKeys.map { color("selection.$it") }
    }
    return base.copy(
        isNightVision = nightVision,
        backgroundTop = color("background.top"),
        backgroundMid = color("background.mid"),
        backgroundBottom = color("background.bottom"),
        surfaceSheet = surfaceSheet,
        surfaceElevated = color("surface.elevated"),
        surfaceRecessed = surfaceRecessed,
        scrim = color("surface.scrim"),
        hairline = color("line.hairline"),
        hairlineStrong = color("line.hairlineStrong"),
        textPrimary = color("text.primary"),
        textSecondary = color("text.secondary"),
        textMuted = color("text.muted"),
        tickMuted = color("text.tick"),
        accentPrimary = color("accent.primary"),
        onAccent = color("accent.onPrimary"),
        dangerMuted = color("danger.stroke"),
        dangerText = color("danger.text"),
        dangerSurface = color("danger.surface"),
        link = link,
        starUncategorized = parseSpecColor(spec.string("palette.stars.uncategorized")),
        starMinerals = spec.stringList("palette.stars.minerals").map(::parseSpecColor),
        starNightBlend = if (nightVision) 1f else 0f,
        primaryAction = primaryAction,
        selectionToneFill = if (nightVision) base.selectionToneFill else selection?.get(0),
        selectionTonePressFill = if (nightVision) base.selectionTonePressFill else selection?.get(1),
        selectionToneOutline = if (nightVision) base.selectionToneOutline else selection?.get(2),
        selectionToneIndicatorBar = if (nightVision) base.selectionToneIndicatorBar else selection?.get(3),
        controlDisabledBorder = if (nightVision) base.controlDisabledBorder else selection?.get(4),
        controlDisabledText = if (nightVision) base.controlDisabledText else selection?.get(5),
    )
}

internal fun parseSpecColor(hex: String): Color {
    val raw = hex.removePrefix("#")
    return when (raw.length) {
        8 -> Color(
            red = raw.substring(0, 2).toInt(16) / 255f,
            green = raw.substring(2, 4).toInt(16) / 255f,
            blue = raw.substring(4, 6).toInt(16) / 255f,
            alpha = raw.substring(6, 8).toInt(16) / 255f,
        )
        else -> Color(0xFF000000L.toInt() or raw.toInt(16))
    }
}

/**
 * Material 3 text-style fallback: all 15 roles reuse one of the nine Stardust
 * roles so a stray M3 component can never fall back to Roboto defaults.
 */
internal val StardustMaterialTypography: Typography = Typography(
    displayLarge = StardustType.focusClock,
    displayMedium = StardustType.focusClock,
    displaySmall = StardustType.pageTitle,
    headlineLarge = StardustType.pageTitle,
    headlineMedium = StardustType.pageTitle,
    headlineSmall = StardustType.brandWordmark,
    titleLarge = StardustType.pageTitle,
    titleMedium = StardustType.brandWordmark,
    titleSmall = StardustType.constellationLabel,
    bodyLarge = StardustType.body,
    bodyMedium = StardustType.bodyCompact,
    bodySmall = StardustType.starShortTitle,
    labelLarge = StardustType.numericMeta,
    labelMedium = StardustType.constellationLabel,
    labelSmall = StardustType.celestialTick,
)

/**
 * Material 3 shape fallback following DESIGN_SYSTEM.md §4: 6-8dp inputs/tags,
 * 12dp cards/dialogs, 16dp bottom sheets, and nothing rounder than 16dp.
 */
internal val StardustMaterialShapes: Shapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(16.dp),
)

/**
 * Material 3 fallback mapping. Every one of the 48 roles is filled from
 * Stardust tokens (no Material baseline purple leaks through). The 12 fixed
 * roles are lit surfaces in M3, so they map to our lit foreground tokens with
 * dark on* ink; in Night Vision those surfaces are muted red, never bone white.
 */
internal fun StardustPalette.toColorScheme(): ColorScheme = darkColorScheme(
    primary = accentPrimary,
    onPrimary = onAccent,
    primaryContainer = surfaceElevated,
    onPrimaryContainer = textPrimary,
    inversePrimary = accentPrimary,
    secondary = textSecondary,
    onSecondary = onAccent,
    secondaryContainer = surfaceElevated,
    onSecondaryContainer = textPrimary,
    tertiary = textSecondary,
    onTertiary = onAccent,
    tertiaryContainer = surfaceElevated,
    onTertiaryContainer = textPrimary,
    background = backgroundMid,
    onBackground = textPrimary,
    surface = surfaceSheet,
    onSurface = textPrimary,
    surfaceVariant = surfaceElevated,
    onSurfaceVariant = textSecondary,
    surfaceTint = Color.Transparent,
    inverseSurface = textPrimary,
    inverseOnSurface = backgroundMid,
    error = dangerText,
    onError = onAccent,
    errorContainer = dangerSurface,
    onErrorContainer = textPrimary,
    outline = hairlineStrong,
    outlineVariant = hairline,
    scrim = scrim,
    surfaceBright = surfaceElevated,
    surfaceDim = backgroundBottom,
    surfaceContainerLowest = backgroundBottom,
    surfaceContainerLow = surfaceSheet,
    surfaceContainer = surfaceSheet,
    surfaceContainerHigh = surfaceElevated,
    surfaceContainerHighest = surfaceElevated,
    primaryFixed = accentPrimary,
    primaryFixedDim = textPrimary,
    onPrimaryFixed = onAccent,
    onPrimaryFixedVariant = onAccent,
    secondaryFixed = textPrimary,
    secondaryFixedDim = accentPrimary,
    onSecondaryFixed = onAccent,
    onSecondaryFixedVariant = onAccent,
    tertiaryFixed = textPrimary,
    tertiaryFixedDim = accentPrimary,
    onTertiaryFixed = onAccent,
    onTertiaryFixedVariant = onAccent,
)
