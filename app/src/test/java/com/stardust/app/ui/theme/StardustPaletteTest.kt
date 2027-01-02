package com.stardust.app.ui.theme

import com.stardust.app.core.theme.ThemeTestSupport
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
        assertArgbHex(0xFF050608L, DeepSpacePalette.backgroundTop)
        assertArgbHex(0xFF06080BL, DeepSpacePalette.backgroundMid)
        assertArgbHex(0xFF080A0DL, DeepSpacePalette.backgroundBottom)
        assertArgbHex(0x00000000L, DeepSpacePalette.nebulaCool)
        assertArgbHex(0x00000000L, DeepSpacePalette.nebulaWarm)
        assertArgbHex(0xFF0E1015L, DeepSpacePalette.surfaceSheet)
        assertArgbHex(0xFF14171EL, DeepSpacePalette.surfaceElevated)
        assertArgbHex(0xFF090B0FL, DeepSpacePalette.surfaceRecessed)
        assertArgbHex(0x8F050608L, DeepSpacePalette.scrim)
        assertArgbHex(0xFF1D2129L, DeepSpacePalette.hairline)
        assertArgbHex(0xFF2A303BL, DeepSpacePalette.hairlineStrong)
        assertArgbHex(0xFFDCE1EAL, DeepSpacePalette.textPrimary)
        assertArgbHex(0xFF8F98A8L, DeepSpacePalette.textSecondary)
        assertArgbHex(0xFF788296L, DeepSpacePalette.textMuted)
        assertArgbHex(0xFF4E5665L, DeepSpacePalette.tickMuted)
        assertArgbHex(0xFFE9EBEFL, DeepSpacePalette.accentPrimary)
        assertArgbHex(0xFF08090CL, DeepSpacePalette.onAccent)
        assertArgbHex(0xFFA84440L, DeepSpacePalette.dangerMuted)
        assertArgbHex(0xFFCC625DL, DeepSpacePalette.dangerText)
        assertArgbHex(0x1FA84440L, DeepSpacePalette.dangerSurface)
        assertArgbHex(0xFF1A2029L, DeepSpacePalette.selectionFill)
        assertArgbHex(0xFF212834L, DeepSpacePalette.pressFill)
        assertArgbHex(0xFF7D8AA0L, DeepSpacePalette.selectionOutline)
        assertArgbHex(0xFF8EA4C8L, DeepSpacePalette.selectionIndicatorBar)
        assertArgbHex(0xFF252B35L, DeepSpacePalette.btnDisabledBorder)
        assertArgbHex(0xFF626B7AL, DeepSpacePalette.btnDisabledText)
    }

    @Test
    fun nightVision_matchesTheDesignTokens() {
        assertTrue(NightVisionPalette.isNightVision)
        assertArgbHex(0xFF050101L, NightVisionPalette.backgroundTop)
        assertArgbHex(0xFF050101L, NightVisionPalette.backgroundMid)
        assertArgbHex(0xFF050101L, NightVisionPalette.backgroundBottom)
        assertArgbHex(0x00000000L, NightVisionPalette.nebulaCool)
        assertArgbHex(0x00000000L, NightVisionPalette.nebulaWarm)
        assertArgbHex(0xFF0F0404L, NightVisionPalette.surfaceSheet)
        assertArgbHex(0xFF180606L, NightVisionPalette.surfaceElevated)
        assertArgbHex(0x8F040101L, NightVisionPalette.scrim)
        assertArgbHex(0x402A0C0CL, NightVisionPalette.hairline)
        assertArgbHex(0x732A0C0CL, NightVisionPalette.hairlineStrong)
        assertArgbHex(0xFFC77A74L, NightVisionPalette.textPrimary)
        assertArgbHex(0xFF9A5A55L, NightVisionPalette.textSecondary)
        assertArgbHex(0xFF834B47L, NightVisionPalette.textMuted)
        assertArgbHex(0xFF4F2B2AL, NightVisionPalette.tickMuted)
        assertArgbHex(0xFFB85E58L, NightVisionPalette.accentPrimary)
        assertArgbHex(0xFF120606L, NightVisionPalette.onAccent)
        assertArgbHex(0xFFA84440L, NightVisionPalette.dangerMuted)
        assertArgbHex(0xFFC77A74L, NightVisionPalette.dangerText)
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
        assertTrue(contrastRatio(DeepSpacePalette.textSecondary, DeepSpacePalette.surfaceSheet) >= 4.5)
        assertTrue(contrastRatio(DeepSpacePalette.accentPrimary, DeepSpacePalette.onAccent) >= 12.0)
    }

    @Test
    fun s5DangerAndNightVisionBadgeTokensStayPinned() {
        assertArgbHex(0xFFA84440L, DeepSpacePalette.dangerMuted)
        assertArgbHex(0xFFA84440L, NightVisionPalette.dangerMuted)
        assertArgbHex(0xFFCC625DL, DeepSpacePalette.dangerText)
        assertArgbHex(0xFFC77A74L, NightVisionPalette.dangerText)
        assertNotEquals(DeepSpacePalette.dangerMuted, DeepSpacePalette.dangerText)
        assertArgbHex(0xFFB85E58L, NightVisionPalette.accentPrimary)
        assertArgbHex(0xFF120606L, NightVisionPalette.onAccent)
        assertTrue(
            contrastRatio(NightVisionPalette.accentPrimary, NightVisionPalette.onAccent) >= 4.5,
        )
    }

    @Test
    fun readableSmallTextTokens_meetWcagAa_onObsidianSurfaces() {
        val surfaces = listOf(
            "backgroundTop" to DeepSpacePalette.backgroundTop,
            "surfaceSheet" to DeepSpacePalette.surfaceSheet,
            "surfaceElevated" to DeepSpacePalette.surfaceElevated,
        )
        for ((surface, background) in surfaces) {
            assertTrue(
                "dangerText on $surface should meet WCAG AA",
                contrastRatio(DeepSpacePalette.dangerText, background) >= 4.5,
            )
            assertTrue(
                "textMuted on $surface should meet WCAG AA",
                contrastRatio(DeepSpacePalette.textMuted, background) >= 4.5,
            )
        }
    }

    @Test
    fun nightVision_primaryTextAndPrimaryActionRemainReadable() {
        assertTrue(contrastRatio(NightVisionPalette.textPrimary, NightVisionPalette.backgroundMid) >= 5.0)
        assertTrue(contrastRatio(NightVisionPalette.textPrimary, NightVisionPalette.backgroundTop) >= 5.0)
        assertTrue(contrastRatio(NightVisionPalette.accentPrimary, NightVisionPalette.onAccent) >= 4.0)
    }

    @Test
    fun translucentLayers_keepDesignAlpha() {
        assertEquals(1.0f, DeepSpacePalette.surfaceSheet.alpha, 0.005f)
        assertEquals(1.0f, DeepSpacePalette.surfaceElevated.alpha, 0.005f)
        assertEquals(0.56f, DeepSpacePalette.scrim.alpha, 0.005f)
        assertEquals(0.0f, DeepSpacePalette.nebulaCool.alpha, 0.001f)
        assertEquals(0.0f, DeepSpacePalette.nebulaWarm.alpha, 0.001f)
        assertEquals(1.0f, DeepSpacePalette.hairline.alpha, 0.002f)
        assertEquals(1.0f, DeepSpacePalette.hairlineStrong.alpha, 0.002f)
        assertEquals(1.0f, NightVisionPalette.surfaceSheet.alpha, 0.005f)
        assertEquals(1.0f, NightVisionPalette.surfaceElevated.alpha, 0.005f)
        assertEquals(0.56f, NightVisionPalette.scrim.alpha, 0.005f)
        assertEquals(0.251f, NightVisionPalette.hairline.alpha, 0.002f)
        assertEquals(0.451f, NightVisionPalette.hairlineStrong.alpha, 0.002f)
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

    @Test
    fun themeSpecNightVision_linkUsesLockedRedBandAccentNotThePaleStoredLink() {
        val defaults = ThemeTestSupport.defaults()
        val nightSpec = defaults.preset("nightVision")!!.spec
        // The stored standard palette keeps its own link token; night vision
        // must not let that pale value leak into the live palette.
        assertEquals("#D8DCE4", nightSpec.string("palette.line.link"))

        val night = paletteFromThemeSpec(nightSpec, nightVision = true)
        assertTrue(night.isNightVision)
        assertArgbHex(0xFFB85E58L, night.link)

        val temporaryNight = paletteFromThemeSpec(defaults.preset("silverGelatin")!!.spec, nightVision = true)
        assertArgbHex(0xFFB85E58L, temporaryNight.link)
    }

    @Test
    fun themeSpecStandard_readsLinkAndMineralsFromThePresetPalette() {
        val defaults = ThemeTestSupport.defaults()
        val obsidian = paletteFromThemeSpec(defaults.baseline, nightVision = false)
        assertFalse(obsidian.isNightVision)
        assertArgbHex(0xFFD8DCE4L, obsidian.link)
        assertArgbHex(0xFFD8DCE4L, obsidian.starUncategorized)
        assertArgbHex(0xFFDFC088L, obsidian.starMinerals[0])
        assertArgbHex(0xFF8AB4C8L, obsidian.starMinerals[1])

        val silver = paletteFromThemeSpec(defaults.preset("silverGelatin")!!.spec, nightVision = false)
        assertArgbHex(0xFF93A9C6L, silver.link)
        assertArgbHex(0xFFC8B890L, silver.starMinerals[0])
        assertArgbHex(0xFF8FB0C4L, silver.starMinerals[1])
    }
}
