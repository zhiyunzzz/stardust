package com.stardust.app.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * S1a contract tests for the two custom palettes and the mineral spectrum.
 * Every token is pinned to docs/DESIGN_SYSTEM.md so a stray Material purple
 * or a bone-white night-vision button fails the build immediately.
 */
class StardustPaletteTest {

    @Test
    fun deepSpace_matchesTheDesignTokens() {
        assertFalse(DeepSpacePalette.isNightVision)
        assertArgbHex(0xFF070A10L, DeepSpacePalette.backgroundTop)
        assertArgbHex(0xFF0B101BL, DeepSpacePalette.backgroundMid)
        assertArgbHex(0xFF101725L, DeepSpacePalette.backgroundBottom)
        assertArgbHex(0x097492B8L, DeepSpacePalette.nebulaCool)
        assertArgbHex(0x06B08E72L, DeepSpacePalette.nebulaWarm)
        assertArgbHex(0xEB111622L, DeepSpacePalette.surfaceSheet)
        assertArgbHex(0xF0181F2EL, DeepSpacePalette.surfaceElevated)
        assertArgbHex(0x8F05080EL, DeepSpacePalette.scrim)
        assertArgbHex(0x1ADFE5EEL, DeepSpacePalette.hairline)
        assertArgbHex(0x38DFE5EEL, DeepSpacePalette.hairlineStrong)
        assertArgbHex(0xFFDFE5EEL, DeepSpacePalette.textPrimary)
        assertArgbHex(0xFF758196L, DeepSpacePalette.textSecondary)
        assertArgbHex(0xFF68748BL, DeepSpacePalette.textMuted)
        assertArgbHex(0xFF4D5769L, DeepSpacePalette.tickMuted)
        assertArgbHex(0xFFDFE5EEL, DeepSpacePalette.accentPrimary)
        assertArgbHex(0xFF0B101BL, DeepSpacePalette.onAccent)
        assertArgbHex(0xFFB86A6AL, DeepSpacePalette.dangerMuted)
        assertArgbHex(0x1FB86A6AL, DeepSpacePalette.dangerSurface)
    }

    @Test
    fun nightVision_matchesTheDesignTokens() {
        assertTrue(NightVisionPalette.isNightVision)
        assertArgbHex(0xFF0A0404L, NightVisionPalette.backgroundTop)
        assertArgbHex(0xFF0E0505L, NightVisionPalette.backgroundMid)
        assertArgbHex(0xFF120606L, NightVisionPalette.backgroundBottom)
        assertArgbHex(0x09CD7670L, NightVisionPalette.nebulaCool)
        assertArgbHex(0x06CD7670L, NightVisionPalette.nebulaWarm)
        assertArgbHex(0xF0160909L, NightVisionPalette.surfaceSheet)
        assertArgbHex(0xF2220E0EL, NightVisionPalette.surfaceElevated)
        assertArgbHex(0x8F050303L, NightVisionPalette.scrim)
        assertArgbHex(0x24CD7670L, NightVisionPalette.hairline)
        assertArgbHex(0x47CD7670L, NightVisionPalette.hairlineStrong)
        assertArgbHex(0xFFC77A74L, NightVisionPalette.textPrimary)
        assertArgbHex(0xFF9A5A55L, NightVisionPalette.textSecondary)
        assertArgbHex(0xFF834B47L, NightVisionPalette.textMuted)
        assertArgbHex(0xFF4F2B2AL, NightVisionPalette.tickMuted)
        assertArgbHex(0xFFB85E58L, NightVisionPalette.accentPrimary)
        assertArgbHex(0xFF120606L, NightVisionPalette.onAccent)
        assertArgbHex(0xFFA84440L, NightVisionPalette.dangerMuted)
        assertArgbHex(0x1FA84440L, NightVisionPalette.dangerSurface)
    }

    @Test
    fun nightVision_neverUsesBoneWhiteButtonsOrAccents() {
        val darkRoles = listOf(
            NightVisionPalette.surfaceSheet,
            NightVisionPalette.surfaceElevated,
            NightVisionPalette.accentPrimary,
            NightVisionPalette.dangerMuted,
            NightVisionPalette.textPrimary,
            NightVisionPalette.textSecondary,
            NightVisionPalette.textMuted,
        )
        for (color in darkRoles) {
            val maxChannel = maxOf(color.red, color.green, color.blue)
            assertTrue("night-vision channel $maxChannel should stay dark red", maxChannel <= 0.80f)
        }
        assertTrue(NightVisionPalette.accentPrimary.red > NightVisionPalette.accentPrimary.green)
        assertTrue(NightVisionPalette.dangerMuted.red > NightVisionPalette.dangerMuted.green)
        assertNotEquals(NightVisionPalette.accentPrimary, NightVisionPalette.dangerMuted)
    }

    @Test
    fun deepSpace_primaryTextMeetsAAA_andSecondaryMeetsAA() {
        assertTrue(contrastRatio(DeepSpacePalette.textPrimary, DeepSpacePalette.backgroundMid) >= 12.0)
        assertTrue(contrastRatio(DeepSpacePalette.textPrimary, DeepSpacePalette.backgroundTop) >= 12.0)
        assertTrue(contrastRatio(DeepSpacePalette.textSecondary, DeepSpacePalette.backgroundMid) >= 4.5)
        assertTrue(contrastRatio(DeepSpacePalette.accentPrimary, DeepSpacePalette.onAccent) >= 12.0)
    }

    @Test
    fun nightVision_primaryTextAndPrimaryActionRemainReadable() {
        assertTrue(contrastRatio(NightVisionPalette.textPrimary, NightVisionPalette.backgroundMid) >= 5.0)
        assertTrue(contrastRatio(NightVisionPalette.textPrimary, NightVisionPalette.backgroundTop) >= 5.0)
        assertTrue(contrastRatio(NightVisionPalette.accentPrimary, NightVisionPalette.onAccent) >= 4.0)
    }

    @Test
    fun translucentLayers_keepDesignAlpha() {
        assertEquals(0.92f, DeepSpacePalette.surfaceSheet.alpha, 0.005f)
        assertEquals(0.94f, DeepSpacePalette.surfaceElevated.alpha, 0.005f)
        assertEquals(0.56f, DeepSpacePalette.scrim.alpha, 0.005f)
        assertEquals(0.035f, DeepSpacePalette.nebulaCool.alpha, 0.001f)
        assertEquals(0.025f, DeepSpacePalette.nebulaWarm.alpha, 0.002f)
        assertEquals(0.94f, NightVisionPalette.surfaceSheet.alpha, 0.005f)
        assertEquals(0.95f, NightVisionPalette.surfaceElevated.alpha, 0.005f)
        assertEquals(0.56f, NightVisionPalette.scrim.alpha, 0.005f)
        assertEquals(0.14f, NightVisionPalette.hairline.alpha, 0.002f)
        assertEquals(0.28f, NightVisionPalette.hairlineStrong.alpha, 0.002f)
    }

    @Test
    fun mineralSpectrum_matchesTheDesignTokens() {
        assertRgbHex(0xD8DCE4, StarSpectrum.Uncategorized)
        assertRgbHex(0xDFC088, StarSpectrum.Daily)
        assertRgbHex(0x8AB4C8, StarSpectrum.Development)
        assertRgbHex(0xA699C2, StarSpectrum.Writing)
        assertRgbHex(0xC6888A, StarSpectrum.Video)
        assertRgbHex(0x8BAEA2, StarSpectrum.Reference)
        assertEquals(
            listOf(
                StarSpectrum.Daily,
                StarSpectrum.Development,
                StarSpectrum.Writing,
                StarSpectrum.Video,
                StarSpectrum.Reference,
            ),
            StarSpectrum.categoryColors,
        )
        assertEquals(5, StarSpectrum.categoryColors.toSet().size)
        assertFalse(StarSpectrum.Uncategorized in StarSpectrum.categoryColors)
    }
}
