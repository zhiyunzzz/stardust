package com.stardust.app.core.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ThemeColorMathTest {
    @Test fun wcagContrastMatchesKnownAnchors() {
        assertEquals(21.0, ThemeColorMath.contrastRatio("#FFFFFF", "#000000")!!, 0.01)
        assertEquals(1.0, ThemeColorMath.contrastRatio("#123456", "#123456")!!, 1e-9)
        assertEquals(4.5, ThemeColorMath.contrastRatio("#767676", "#FFFFFF")!!, 0.05)
        assertEquals("#D8DCE4", ThemeColorMath.canonicalHex("#d8dce4"))
        assertNull(ThemeColorMath.canonicalHex("#12345"))
        assertEquals("#A84440", ThemeColorMath.rgb("#A84440FF")?.hex())
    }

    @Test fun hslRoundTripPreservesHueForOrdinaryColors() {
        val original = ThemeColorMath.rgb("#C7C9D1")!!
        val hsl = ThemeColorMath.rgbToHsl(original)
        val back = ThemeColorMath.hslToRgb(hsl.hue, hsl.saturation, hsl.lightness)
        assertTrue(abs(original.r - back.r) <= 1)
        assertTrue(abs(original.g - back.g) <= 1)
        assertTrue(abs(original.b - back.b) <= 1)
        assertEquals(0.0, ThemeColorMath.rgbToHsl(ThemeColorMath.rgb("#777777")!!).saturation, 1e-9)
    }

    @Test fun guardFlagsNeonAndSaturatedPurpleButAllowsMinerals() {
        assertNotNull(ThemeColorMath.chromaViolation(ThemeColorMath.rgb("#FF00FF")!!))
        assertNotNull(ThemeColorMath.chromaViolation(ThemeColorMath.rgb("#7A3DB8")!!))
        assertNull(ThemeColorMath.chromaViolation(ThemeColorMath.rgb("#D8DCE4")!!))
        assertNull(ThemeColorMath.chromaViolation(ThemeColorMath.rgb("#DFC088")!!))
        val cyan = ThemeColorMath.rgb("#00E5FF")!! // hue ~187, not purple, but saturation 1.0 > .72
        assertNotNull(ThemeColorMath.chromaViolation(cyan))
    }

    @Test fun autoTuneProducesRealQuantizedColorThatPassesAllPairs() {
        val backgrounds = listOf("#07080B", "#07080B", "#090A0E", "#0B0D12", "#101218", "#15171E")
        val original = "#555A66"
        val before = backgrounds.minOf { ThemeColorMath.contrastRatio(original, it)!! }
        assertTrue(before < 4.5)
        val suggestion = when (val r = ThemeColorMath.autoTune("$.palette.text.muted", original, backgrounds, true)) {
            is AutoTuneResult.Suggestion -> r.value
            else -> error("expected suggestion, got $r")
        }
        assertEquals("$.palette.text.muted", suggestion.path)
        assertTrue(suggestion.quantized)
        assertTrue(suggestion.guardPassed)
        assertTrue(suggestion.afterMinContrast >= 4.5)
        assertTrue(suggestion.after != suggestion.before)
        val afterRatio = backgrounds.minOf { ThemeColorMath.contrastRatio(suggestion.after, it)!! }
        assertTrue(afterRatio >= 4.5)
        assertEquals(afterRatio, suggestion.afterMinContrast, 0.001)
        assertTrue(suggestion.hueDeltaDeg!! <= 3.0)
        assertTrue(abs(suggestion.saturationAfter - suggestion.saturationBefore) <= 0.02)
        assertEquals(4.5, suggestion.requiredRatio, 1e-9)
    }

    @Test fun autoTuneForAccentOnPrimaryChecksSinglePair() {
        val original = "#777777"
        val result = ThemeColorMath.autoTune("$.palette.accent.onPrimary", original, listOf("#888888"), true)
        val s = (result as AutoTuneResult.Suggestion).value
        assertTrue(ThemeColorMath.contrastRatio(s.after, "#888888")!! >= 4.5)
        assertNull(s.hueDeltaDeg)
        assertEquals(0.0, s.saturationBefore, 1e-9)
        assertTrue(s.deltaLightness >= 0.0)
    }

    @Test fun autoTuneDiscreteMaximallyContrastingCaseStillPasses() {
        val result = ThemeColorMath.autoTune("$.palette.text.muted", "#101010", listOf("#101010"), false)
        val s = (result as AutoTuneResult.Suggestion).value
        assertTrue(ThemeColorMath.contrastRatio(s.after, "#101010")!! >= 4.5)
        assertFalse(s.after == s.before)
    }

    @Test fun autoTuneFindsFeasibleMiddleBandWhenBothExtremesFail() {
        val backgrounds = listOf("#000000", "#FFFFFF")
        // #777777 is too bright for white and too dark for black; neither L=0 nor L=1 can pass both,
        // while a narrow mid-grey band around #767676 satisfies 4.5:1 against both.
        val result = ThemeColorMath.autoTune("$.palette.text.muted", "#777777", backgrounds, true)
        val s = (result as AutoTuneResult.Suggestion).value
        assertTrue(backgrounds.all { ThemeColorMath.contrastRatio(s.after, it)!! >= 4.5 })
        assertTrue(s.afterMinContrast >= 4.5)
        assertTrue(s.after != s.before)
        assertNull(s.hueDeltaDeg)
        assertTrue(s.deltaLightness >= 0.0)
        val rawDelta = ThemeColorMath.rgbToHsl(ThemeColorMath.rgb(s.after)!!).lightness -
            ThemeColorMath.rgbToHsl(ThemeColorMath.rgb(s.before)!!).lightness
        assertEquals(abs(rawDelta), s.deltaLightness, 0.0001)
    }

    @Test fun autoTuneCarriesQuantizedContrastTimes() {
        val s = (ThemeColorMath.autoTune(
            "$.palette.text.muted", "#555A66",
            listOf("#07080B", "#07080B", "#090A0E", "#0B0D12", "#101218", "#15171E"), true,
        ) as AutoTuneResult.Suggestion).value
        assertTrue((s.hueDeltaDeg ?: 999.0) <= 3.0)
        assertTrue(s.deltaLightness > 0.0)
    }
}
