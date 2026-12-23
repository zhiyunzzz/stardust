package com.stardust.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guards the Material 3 fallback mapping: all 48 roles must come from
 * Stardust tokens, and none of the 12 "fixed" roles may fall back to the
 * Material baseline purple that [StardustTheme] deliberately replaces.
 */
class MaterialColorSchemeTest {

    @Test
    fun deepSpace_mapsAllTwelveFixedRoles_toLitStardustTokens() {
        assertFixedRoles(DeepSpacePalette.toColorScheme(), DeepSpacePalette)
    }

    @Test
    fun nightVision_mapsAllTwelveFixedRoles_toLitStardustTokens() {
        assertFixedRoles(NightVisionPalette.toColorScheme(), NightVisionPalette)
    }

    @Test
    fun all48Roles_comeFromStardustTokens_neverMaterialBaselinePurple() {
        val materialBaselinePurple = setOf(
            0xFFEADDFF, 0xFFD0BCFF, 0xFF21005D, 0xFF4F378B,
            0xFFE8DEF8, 0xFFCCC2DC, 0xFF1D192B, 0xFF4A4458,
            0xFFFFD8E4, 0xFFEFB8C8, 0xFF31111D, 0xFF633B48,
        ).map { Color(it) }.toSet()

        for ((label, palette) in listOf("DeepSpace" to DeepSpacePalette, "NightVision" to NightVisionPalette)) {
            val scheme = palette.toColorScheme()
            val roles = scheme.allRoles()
            assertEquals("$label must expose all 48 Material roles", 48, roles.size)
            assertEquals("$label.error must use the text-grade danger token", palette.dangerText, scheme.error)
            val allowed = palette.allTokenColors() + Color.Transparent

            for ((role, color) in roles) {
                assertTrue("$label.$role=$color is not a Stardust token", color in allowed)
                assertFalse("$label.$role leaks Material baseline purple", color in materialBaselinePurple)
            }
        }
    }

    @Test
    fun fixedRolePairs_meetWcagAa_contrast() {
        for ((label, scheme) in listOf(
            "DeepSpace" to DeepSpacePalette.toColorScheme(),
            "NightVision" to NightVisionPalette.toColorScheme(),
        )) {
            val pairs = listOf(
                "primaryFixed" to (scheme.primaryFixed to scheme.onPrimaryFixed),
                "primaryFixedDim" to (scheme.primaryFixedDim to scheme.onPrimaryFixed),
                "primaryFixedVariant" to (scheme.primaryFixed to scheme.onPrimaryFixedVariant),
                "secondaryFixed" to (scheme.secondaryFixed to scheme.onSecondaryFixed),
                "secondaryFixedDim" to (scheme.secondaryFixedDim to scheme.onSecondaryFixed),
                "secondaryFixedVariant" to (scheme.secondaryFixed to scheme.onSecondaryFixedVariant),
                "tertiaryFixed" to (scheme.tertiaryFixed to scheme.onTertiaryFixed),
                "tertiaryFixedDim" to (scheme.tertiaryFixedDim to scheme.onTertiaryFixed),
                "tertiaryFixedVariant" to (scheme.tertiaryFixed to scheme.onTertiaryFixedVariant),
                "primaryFixedDimOnVariant" to
                    (scheme.primaryFixedDim to scheme.onPrimaryFixedVariant),
                "secondaryFixedDimOnVariant" to
                    (scheme.secondaryFixedDim to scheme.onSecondaryFixedVariant),
                "tertiaryFixedDimOnVariant" to
                    (scheme.tertiaryFixedDim to scheme.onTertiaryFixedVariant),
            )
            for ((role, pair) in pairs) {
                val ratio = contrastRatio(pair.first, pair.second)
                assertTrue("$label $role contrast $ratio is below 4.5", ratio >= 4.5)
            }
        }
    }

    @Test
    fun materialTypography_exposesOnlyStardustRoles() {
        val type = StardustMaterialTypography
        assertEquals(StardustType.focusClock, type.displayLarge)
        assertEquals(StardustType.focusClock, type.displayMedium)
        assertEquals(StardustType.pageTitle, type.displaySmall)
        assertEquals(StardustType.pageTitle, type.headlineLarge)
        assertEquals(StardustType.pageTitle, type.headlineMedium)
        assertEquals(StardustType.brandWordmark, type.headlineSmall)
        assertEquals(StardustType.pageTitle, type.titleLarge)
        assertEquals(StardustType.brandWordmark, type.titleMedium)
        assertEquals(StardustType.constellationLabel, type.titleSmall)
        assertEquals(StardustType.body, type.bodyLarge)
        assertEquals(StardustType.bodyCompact, type.bodyMedium)
        assertEquals(StardustType.starShortTitle, type.bodySmall)
        assertEquals(StardustType.numericMeta, type.labelLarge)
        assertEquals(StardustType.constellationLabel, type.labelMedium)
        assertEquals(StardustType.celestialTick, type.labelSmall)
    }

    @Test
    fun materialShapes_lockTheDesignSystemRadii() {
        assertEquals(RoundedCornerShape(6.dp), StardustMaterialShapes.extraSmall)
        assertEquals(RoundedCornerShape(8.dp), StardustMaterialShapes.small)
        assertEquals(RoundedCornerShape(12.dp), StardustMaterialShapes.medium)
        assertEquals(RoundedCornerShape(16.dp), StardustMaterialShapes.large)
        assertEquals(RoundedCornerShape(16.dp), StardustMaterialShapes.extraLarge)
    }

    private fun assertFixedRoles(scheme: ColorScheme, palette: StardustPalette) {
        val litA = palette.accentPrimary
        val litB = palette.textPrimary
        val ink = palette.onAccent

        assertEquals(litA, scheme.primaryFixed)
        assertEquals(litB, scheme.primaryFixedDim)
        assertEquals(ink, scheme.onPrimaryFixed)
        assertEquals(ink, scheme.onPrimaryFixedVariant)
        assertEquals(litB, scheme.secondaryFixed)
        assertEquals(litA, scheme.secondaryFixedDim)
        assertEquals(ink, scheme.onSecondaryFixed)
        assertEquals(ink, scheme.onSecondaryFixedVariant)
        assertEquals(litB, scheme.tertiaryFixed)
        assertEquals(litA, scheme.tertiaryFixedDim)
        assertEquals(ink, scheme.onTertiaryFixed)
        assertEquals(ink, scheme.onTertiaryFixedVariant)
    }

    private fun StardustPalette.allTokenColors(): Set<Color> = setOf(
        backgroundTop, backgroundMid, backgroundBottom, nebulaCool, nebulaWarm,
        surfaceSheet, surfaceElevated, scrim, hairline, hairlineStrong,
        textPrimary, textSecondary, textMuted, tickMuted, accentPrimary,
        onAccent, dangerMuted, dangerText, dangerSurface,
    )

    private fun ColorScheme.allRoles(): List<Pair<String, Color>> = listOf(
        "primary" to primary,
        "onPrimary" to onPrimary,
        "primaryContainer" to primaryContainer,
        "onPrimaryContainer" to onPrimaryContainer,
        "inversePrimary" to inversePrimary,
        "secondary" to secondary,
        "onSecondary" to onSecondary,
        "secondaryContainer" to secondaryContainer,
        "onSecondaryContainer" to onSecondaryContainer,
        "tertiary" to tertiary,
        "onTertiary" to onTertiary,
        "tertiaryContainer" to tertiaryContainer,
        "onTertiaryContainer" to onTertiaryContainer,
        "background" to background,
        "onBackground" to onBackground,
        "surface" to surface,
        "onSurface" to onSurface,
        "surfaceVariant" to surfaceVariant,
        "onSurfaceVariant" to onSurfaceVariant,
        "surfaceTint" to surfaceTint,
        "inverseSurface" to inverseSurface,
        "inverseOnSurface" to inverseOnSurface,
        "error" to error,
        "onError" to onError,
        "errorContainer" to errorContainer,
        "onErrorContainer" to onErrorContainer,
        "outline" to outline,
        "outlineVariant" to outlineVariant,
        "scrim" to scrim,
        "surfaceBright" to surfaceBright,
        "surfaceContainer" to surfaceContainer,
        "surfaceContainerHigh" to surfaceContainerHigh,
        "surfaceContainerHighest" to surfaceContainerHighest,
        "surfaceContainerLow" to surfaceContainerLow,
        "surfaceContainerLowest" to surfaceContainerLowest,
        "surfaceDim" to surfaceDim,
        "primaryFixed" to primaryFixed,
        "primaryFixedDim" to primaryFixedDim,
        "onPrimaryFixed" to onPrimaryFixed,
        "onPrimaryFixedVariant" to onPrimaryFixedVariant,
        "secondaryFixed" to secondaryFixed,
        "secondaryFixedDim" to secondaryFixedDim,
        "onSecondaryFixed" to onSecondaryFixed,
        "onSecondaryFixedVariant" to onSecondaryFixedVariant,
        "tertiaryFixed" to tertiaryFixed,
        "tertiaryFixedDim" to tertiaryFixedDim,
        "onTertiaryFixed" to onTertiaryFixed,
        "onTertiaryFixedVariant" to onTertiaryFixedVariant,
    )
}
