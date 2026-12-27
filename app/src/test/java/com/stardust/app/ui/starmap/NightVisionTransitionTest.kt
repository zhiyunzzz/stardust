package com.stardust.app.ui.starmap

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import com.stardust.app.core.theme.StarfieldMath
import com.stardust.app.core.theme.StarfieldParams
import com.stardust.app.ui.theme.DeepSpacePalette
import com.stardust.app.ui.theme.NightVisionPalette
import com.stardust.app.ui.theme.StarSpectrum
import com.stardust.app.ui.theme.nightVisionStarColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class NightVisionTransitionTest {

    @Test
    fun endpoints_reuseTheExactDayAndNightPalettes() {
        assertSame(DeepSpacePalette, nightVisionBlendPalette(DeepSpacePalette, NightVisionPalette, 0f))
        assertSame(DeepSpacePalette, nightVisionBlendPalette(DeepSpacePalette, NightVisionPalette, -0.5f))
        assertSame(NightVisionPalette, nightVisionBlendPalette(DeepSpacePalette, NightVisionPalette, 1f))
        assertSame(NightVisionPalette, nightVisionBlendPalette(DeepSpacePalette, NightVisionPalette, 2f))
    }

    @Test
    fun midpoint_interpolatesChromeAndLinkAndMapsStarsOnlyOnce() {
        val mid = nightVisionBlendPalette(DeepSpacePalette, NightVisionPalette, 0.5f)
        assertFalse(mid.isNightVision)
        assertColorEquals(lerp(DeepSpacePalette.link, NightVisionPalette.link, 0.5f), mid.link)
        assertColorEquals(lerp(DeepSpacePalette.textSecondary, NightVisionPalette.textSecondary, 0.5f), mid.textSecondary)
        assertColorEquals(lerp(DeepSpacePalette.tickMuted, NightVisionPalette.tickMuted, 0.5f), mid.tickMuted)
        assertColorEquals(lerp(DeepSpacePalette.accentPrimary, NightVisionPalette.accentPrimary, 0.5f), mid.accentPrimary)
        val expectedStars = StarSpectrum.categoryColors.map {
            lerp(it, nightVisionStarColor(it), 0.5f)
        }
        assertEquals(expectedStars.size, mid.starMinerals.size)
        expectedStars.zip(mid.starMinerals).forEach { (expected, actual) -> assertColorEquals(expected, actual) }
        // isNightVision=false means starColorFor must not map the blended star again.
        val paletteMapped = nightVisionBlendPalette(DeepSpacePalette, NightVisionPalette, 0.25f)
        assertColorEquals(
            lerp(StarSpectrum.Uncategorized, nightVisionStarColor(StarSpectrum.Uncategorized), 0.25f),
            paletteMapped.starUncategorized,
        )
    }

    @Test
    fun nightEndpoint_neverUsesBoneWhiteStarsAndKeepsTheCoreCeiling() {
        assertEquals(0xFFB86A64.toInt(), NightVisionStarBase.toArgb())
        assertEquals(0xFFCB6F68.toInt(), NightVisionCoreHighlight.toArgb())
        assertEquals(NightVisionCoreHighlight, nightVisionStarColor(Color.White))
        val mapped = NightVisionPalette.starMinerals.map(::nightVisionStarColor) +
            nightVisionStarColor(NightVisionPalette.starUncategorized)
        for (color in mapped) {
            assertTrue(color.red <= NightVisionCoreHighlight.red)
            assertTrue(color.green <= NightVisionCoreHighlight.green)
            assertTrue(color.blue <= NightVisionCoreHighlight.blue)
            assertTrue(color != Color(0xFFF4F7FC))
        }
    }

    @Test
    fun backgroundCrossfade_reachesTheLowOpacityNightBaseAndClampsEndpoints() {
        val params = StarfieldParams.Default
        val normal = StarfieldMath.tuning(params, motionEnabled = true, powerSaveMode = false, nightVision = false)
        val night = StarfieldMath.tuning(params, motionEnabled = true, powerSaveMode = false, nightVision = true)
        assertTrue(night.grainOpacity < normal.grainOpacity)
        assertTrue(night.l1Opacity < normal.l1Opacity)
        assertEquals(0f, starfieldTransitionOpacity(normal.grainOpacity, 0f, night = true), 0f)
        assertEquals(normal.grainOpacity, starfieldTransitionOpacity(normal.grainOpacity, 0f, night = false), 1e-6f)
        assertEquals(night.grainOpacity, starfieldTransitionOpacity(night.grainOpacity, 1f, night = true), 1e-6f)
        assertEquals(0f, starfieldTransitionOpacity(night.grainOpacity, 1f, night = false), 0f)
        assertEquals(normal.grainOpacity * 0.5f, starfieldTransitionOpacity(normal.grainOpacity, 0.5f, night = false), 1e-6f)
        assertEquals(night.grainOpacity * 0.5f, starfieldTransitionOpacity(night.grainOpacity, 0.5f, night = true), 1e-6f)
        assertEquals(0f, starfieldTransitionOpacity(0.08f, -1f, night = true), 0f)
        assertEquals(0f, starfieldTransitionOpacity(0.08f, 4f, night = false), 0f)
    }

    private fun assertColorEquals(expected: Color, actual: Color) {
        assertEquals("red", expected.red, actual.red, 0.004f)
        assertEquals("green", expected.green, actual.green, 0.004f)
        assertEquals("blue", expected.blue, actual.blue, 0.004f)
        assertEquals("alpha", expected.alpha, actual.alpha, 0.004f)
    }
}
