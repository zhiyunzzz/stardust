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

/** Provides the active Deep Space or Night Vision palette. */
val LocalStardustPalette = staticCompositionLocalOf { DeepSpacePalette }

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
 * @param nightVision preview-only full-page dark-red palette. Production S5
 *   keeps this obsidian theme and applies night vision to star spectra and the
 *   compact status badge only.
 */
@Composable
fun StardustTheme(
    nightVision: Boolean = false,
    content: @Composable () -> Unit,
) {
    val palette = if (nightVision) NightVisionPalette else DeepSpacePalette
    val colorScheme = remember(palette) { palette.toColorScheme() }

    CompositionLocalProvider(LocalStardustPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = StardustMaterialTypography,
            shapes = StardustMaterialShapes,
            content = content,
        )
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
