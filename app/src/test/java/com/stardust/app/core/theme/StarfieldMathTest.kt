package com.stardust.app.core.theme

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.pow

/** Pure JVM contracts for S8a starfield math (no Android or Compose runtime). */
class StarfieldMathTest {

    @Test
    fun floorMod_wrapsNegativePhaseIntoOneTile() {
        assertEquals(9f, StarfieldMath.floorMod(-1f, 10f), 0f)
        assertEquals(0f, StarfieldMath.floorMod(-10f, 10f), 0f)
        assertEquals(5f, StarfieldMath.floorMod(25f, 10f), 0f)
        assertEquals(0f, StarfieldMath.floorMod(0f, 10f), 0f)
        val zero = StarfieldMath.floorMod(-20f, 10f)
        assertEquals(0f, zero, 0f)
        assertEquals(0, zero.toRawBits())
    }

    @Test
    fun layerScale_followsPowerCurveAndIsIdentityAtZoomOne() {
        assertEquals(1f, StarfieldMath.layerScale(1f, 0.25f), 0.0001f)
        assertEquals(4f, StarfieldMath.layerScale(4f, 1f), 0.0001f)
        assertEquals(1.4142135f, StarfieldMath.layerScale(4f, 0.25f), 0.0001f)
        assertEquals(0.4f.pow(0.08f), StarfieldMath.layerScale(0.4f, 0.08f), 0.0001f)
        assertEquals(1f, StarfieldMath.layerScale(4f, 0f), 0f)
    }

    @Test
    fun layerPhase_staysInsideTileAndWrapsInTheSamePlane() {
        val center = 540f
        val tile = 256f
        val scale = 0.8f
        val parallax = 0.25f
        val a = StarfieldMath.layerPhase(center, 100f, scale, parallax, tile)
        val b = StarfieldMath.layerPhase(center, 100f + tile * scale / parallax, scale, parallax, tile)
        assertEquals(a, b, 0.01f)
        val p = StarfieldMath.layerPhase(center, -1234.5f, scale, parallax, tile)
        assertTrue(p >= 0f && p < tile * scale)
        val q = StarfieldMath.layerPhase(center, 9876.5f, scale, parallax, tile)
        assertTrue(q >= 0f && q < tile * scale)
    }

    @Test
    fun layerPhase_isLocallyContinuousAcrossSeam() {
        val center = 540f
        val tile = 256f
        val scale = 1.2f
        val parallax = 0.08f
        val period = tile * scale
        // Slide the offset across the point where the phase crosses zero.
        var worstStep = 0f
        var previous = StarfieldMath.layerPhase(center, 0f, scale, parallax, tile)
        var offset = 0f
        while (offset < period / parallax * 2f) {
            offset += 0.25f
            val current = StarfieldMath.layerPhase(center, offset, scale, parallax, tile)
            val forward = StarfieldMath.floorMod(current - previous, period)
            worstStep = maxOf(worstStep, minOf(forward, period - forward))
            previous = current
        }
        assertTrue("phase jumped by $worstStep", worstStep < 0.05f)
    }

    @Test
    fun frozenLayerScaleAndPhaseMatchReduceMotionContract() {
        val params = StarfieldParams.Default
        assertEquals(1f, StarfieldMath.layerScale(4f, 0f), 0f)
        val phase = StarfieldMath.layerPhase(540f, 1500f, 1f, 0f, 256f)
        assertEquals(0f, phase, 0f)
    }

    @Test
    fun shouldAnimate_obeysAnimatorScaleAndPowerSave() {
        assertTrue(StarfieldMath.shouldAnimate(1f, false))
        assertTrue(StarfieldMath.shouldAnimate(0.5f, false))
        assertFalse(StarfieldMath.shouldAnimate(0f, false))
        assertFalse(StarfieldMath.shouldAnimate(1f, true))
        assertFalse(StarfieldMath.shouldAnimate(0f, true))
    }

    @Test
    fun tuning_reduceMotionFreezesMotionButKeepsStrength() {
        val params = StarfieldParams.Default
        val normal = StarfieldMath.tuning(params, motionEnabled = true, powerSaveMode = false, nightVision = false)
        val reduced = StarfieldMath.tuning(params, motionEnabled = false, powerSaveMode = false, nightVision = false)
        assertFalse(normal.frozen)
        assertTrue(reduced.frozen)
        assertEquals(0f, reduced.parallaxL0, 0f)
        assertEquals(0f, reduced.parallaxL1, 0f)
        assertEquals(0f, reduced.zoomDampingL0, 0f)
        assertEquals(0f, reduced.zoomDampingL1, 0f)
        assertEquals(normal.grainOpacity, reduced.grainOpacity, 0f)
        assertEquals(normal.l1Density, reduced.l1Density, 0f)
        assertEquals(normal.l1Opacity, reduced.l1Opacity, 0f)
    }

    @Test
    fun tuning_powerSaveHalvesGrainAndDensityAndFreezesMotion() {
        val params = StarfieldParams.Default
        val normal = StarfieldMath.tuning(params, motionEnabled = true, powerSaveMode = false, nightVision = false)
        // Even if the caller still reports animations enabled, Power Save
        // alone must freeze parallax and zoom damping.
        val saving = StarfieldMath.tuning(params, motionEnabled = true, powerSaveMode = true, nightVision = false)
        assertTrue(saving.frozen)
        assertEquals(0f, saving.parallaxL0, 0f)
        assertEquals(0f, saving.parallaxL1, 0f)
        assertEquals(0f, saving.zoomDampingL0, 0f)
        assertEquals(0f, saving.zoomDampingL1, 0f)
        assertEquals(normal.grainOpacity * 0.5f, saving.grainOpacity, 0.00001f)
        assertEquals(normal.l1Density * 0.5f, saving.l1Density, 0.00001f)
        assertEquals(normal.l1Opacity, saving.l1Opacity, 0.00001f)
    }

    @Test
    fun tuning_nightVisionDimsStrengthAndLowersParallax() {
        val params = StarfieldParams.Default
        val normal = StarfieldMath.tuning(params, motionEnabled = true, powerSaveMode = false, nightVision = false)
        val night = StarfieldMath.tuning(params, motionEnabled = true, powerSaveMode = false, nightVision = true)
        assertFalse(night.frozen)
        assertEquals(normal.parallaxL0 * 0.5f, night.parallaxL0, 0.00001f)
        assertEquals(normal.parallaxL1 * 0.5f, night.parallaxL1, 0.00001f)
        assertEquals(normal.zoomDampingL0 * 0.5f, night.zoomDampingL0, 0.00001f)
        assertEquals(normal.zoomDampingL1 * 0.5f, night.zoomDampingL1, 0.00001f)
        assertEquals(normal.grainOpacity * 0.6f, night.grainOpacity, 0.00001f)
        assertEquals(normal.l1Density * 0.55f, night.l1Density, 0.00001f)
        assertEquals(normal.l1Opacity * 0.55f, night.l1Opacity, 0.00001f)
    }

    @Test
    fun tuning_nightVisionAndPowerSaveStackAndClampToBounds() {
        val params = StarfieldParams(grainOpacity = 0.08f, l1Density = 0.6f, l1Opacity = 0.6f)
        val both = StarfieldMath.tuning(params, motionEnabled = false, powerSaveMode = true, nightVision = true)
        assertEquals(0.08f * 0.5f * 0.6f, both.grainOpacity, 0.00001f)
        assertEquals(0.6f * 0.5f * 0.55f, both.l1Density, 0.00001f)
        assertEquals(0.6f * 0.55f, both.l1Opacity, 0.00001f)
        val huge = StarfieldParams(grainOpacity = 1f, l1Density = 2f, l1Opacity = 2f)
        val clamped = StarfieldMath.tuning(huge, motionEnabled = true, powerSaveMode = false, nightVision = false)
        assertEquals(StarfieldMath.GRAIN_OPACITY_MAX, clamped.grainOpacity, 0f)
        assertEquals(StarfieldMath.L1_DENSITY_MAX, clamped.l1Density, 0f)
        assertEquals(StarfieldMath.L1_OPACITY_MAX, clamped.l1Opacity, 0f)
    }

    @Test
    fun starRadius_followsExistingLogBaseline() {
        val params = StarSizeParams()
        assertEquals(3f, StarfieldMath.starRadiusDp(0, params), 0.0001f)
        assertEquals(3f + 2.85f * kotlin.math.ln(6.0).toFloat(), StarfieldMath.starRadiusDp(5, params), 0.001f)
        assertEquals(11.5f, StarfieldMath.starRadiusDp(10_000, params), 0f)
        assertTrue(StarfieldMath.starRadiusDp(20, params) > StarfieldMath.starRadiusDp(5, params))
        assertEquals(3f, StarfieldMath.starRadiusDp(-4, params), 0f)
    }

    @Test
    fun dimBrightness_thresholdKeepsDefaultStrictAfter30Days() {
        val last = 1_000_000L
        val after = 30L * StarfieldMath.DAY_MILLIS
        assertEquals(1f, StarfieldMath.dimBrightness(last + after, last, after, true, true), 0f)
        assertEquals(0.35f, StarfieldMath.dimBrightness(last + after + 1, last, after, true, true), 0f)
        assertEquals(1f, StarfieldMath.dimBrightness(last + after * 2, last, after, false, true), 0f)
        assertEquals(1f, StarfieldMath.dimBrightness(last + after * 2, last, after, true, false), 0f)
    }

    @Test
    fun dimBrightness_rampIsMonotonicAndHitsFloorAtThirtyDays() {
        val last = 0L
        val after = 30L * StarfieldMath.DAY_MILLIS
        val ramp = DormancyParams(mode = DormancyMode.RAMP, floor = 0.35f, exponent = 1f)
        assertEquals(1f, StarfieldMath.dimBrightness(last, last, after, true, true, ramp), 0f)
        val fifteen = StarfieldMath.dimBrightness(15L * StarfieldMath.DAY_MILLIS, last, after, true, true, ramp)
        assertEquals(0.675f, fifteen, 0.0001f)
        assertEquals(0.35f, StarfieldMath.dimBrightness(after, last, after, true, true, ramp), 0.0001f)
        assertEquals(0.35f, StarfieldMath.dimBrightness(after * 3, last, after, true, true, ramp), 0.0001f)
        val squared = ramp.copy(exponent = 2f)
        assertEquals(0.8375f, StarfieldMath.dimBrightness(15L * StarfieldMath.DAY_MILLIS, last, after, true, true, squared), 0.0001f)
        assertEquals(1f, StarfieldMath.dimBrightness(after, last, after, false, true, ramp), 0f)
        assertEquals(1f, StarfieldMath.dimBrightness(after, last, after, true, false, ramp), 0f)
    }

    @Test
    fun lineWidths_keepOnePhysicalPixelAtLowZoom() {
        val density = 2.625f
        assertEquals(5f, StarfieldMath.lineWorldWidthPx(0.7f, density, 0.2f), 0.0001f)
        assertEquals(1f, StarfieldMath.lineScreenWidthPx(0.7f, density, 0.2f), 0.0001f)
        assertEquals(1.8375f, StarfieldMath.lineWorldWidthPx(0.7f, density, 4f), 0.0001f)
        assertEquals(7.35f, StarfieldMath.lineScreenWidthPx(0.7f, density, 4f), 0.0001f)
        assertEquals(1.96875f, StarfieldMath.lineWorldWidthPx(0.75f, density, 1f), 0.0001f)
    }

    @Test
    fun linePatterns_useWidthScaledIntervals() {
        assertEquals(0, StarfieldMath.linePatternIntervals(StarLinePattern.SOLID, 2f).size)
        assertArrayEquals(floatArrayOf(6f, 4f), StarfieldMath.linePatternIntervals(StarLinePattern.DASHED, 2f), 0f)
        assertArrayEquals(
            floatArrayOf(6f, 3f, 1f, 3f),
            StarfieldMath.linePatternIntervals(StarLinePattern.DASH_DOT, 2f),
            0f,
        )
    }

    @Test
    fun nightVisionArgb_usesBakedRedBandAndPreservesAlpha() {
        assertEquals(0xFF8C3F3A.toInt(), StarfieldMath.nightVisionArgb(0xFF000000.toInt()))
        assertEquals(0xFFCB6F68.toInt(), StarfieldMath.nightVisionArgb(0xFFFFFFFF.toInt()))
        val translucent = StarfieldMath.nightVisionArgb(0x6BD8DCE4)
        assertEquals(0x6B, translucent ushr 24 and 0xFF)
        val expected = mapOf(
            0xFFD8DCE4.toInt() to 0xFFCA6E67.toInt(),
            0xFFDFC088.toInt() to 0xFFB25C56.toInt(),
            0xFF8AB4C8.toInt() to 0xFF9E4D47.toInt(),
            0xFFA699C2.toInt() to 0xFF93443F.toInt(),
            0xFFC6888A.toInt() to 0xFF8E413C.toInt(),
            0xFF8BAEA2.toInt() to 0xFF994943.toInt(),
        )
        for ((source, mapped) in expected) {
            assertEquals(mapped, StarfieldMath.nightVisionArgb(source))
        }
        for (mapped in expected.values) {
            val r = mapped ushr 16 and 0xFF
            val g = mapped ushr 8 and 0xFF
            val b = mapped and 0xFF
            assertTrue("red must dominate in $mapped", r > g && r > b && r in 140..203)
            assertTrue("green stays inside baked band", g in 63..111)
            assertTrue("blue stays inside baked band", b in 58..104)
        }
    }

    @Test
    fun l1Points_areDeterministicAndRespectDensityAndUniformity() {
        assertTrue(StarfieldMath.l1Points(0f, 0.65f, 43197).isEmpty())
        val baseline = StarfieldMath.l1Points(0.22f, 0.65f, 43197)
        assertEquals(baseline, StarfieldMath.l1Points(0.22f, 0.65f, 43197))
        assertNotEquals(baseline, StarfieldMath.l1Points(0.22f, 0.65f, 43198))
        val denser = StarfieldMath.l1Points(0.5f, 0.65f, 43197)
        assertTrue(denser.size > baseline.size)
        assertTrue("count ${denser.size}", denser.size in 430..590)
        val uniform = StarfieldMath.l1Points(0.6f, 1f, 43197)
        assertEquals(0.6f * 32f * 32f, uniform.size.toFloat(), 45f)
        for (point in uniform) {
            val gx = point.xFraction * 32f
            val gy = point.yFraction * 32f
            val nearestX = kotlin.math.floor(gx) + 0.5f
            val nearestY = kotlin.math.floor(gy) + 0.5f
            assertTrue("uniform x deviation ${gx - nearestX}", abs(gx - nearestX) <= 0.126f)
            assertTrue("uniform y deviation ${gy - nearestY}", abs(gy - nearestY) <= 0.126f)
        }
        for (point in denser) {
            assertTrue(point.xFraction in 0f..1f && point.yFraction in 0f..1f)
            assertTrue(point.radiusTier in 0..2 && point.alphaTier in 0..2)
        }
        val wild = StarfieldMath.l1Points(0.6f, 0f, 43197)
        assertTrue(wild.any { p -> abs(p.xFraction * 32f - 0.5f - kotlin.math.round(p.xFraction * 32f - 0.5f)) > 0.05f })
    }

    @Test
    fun grainAlphaMask_isDeterministic256SquareAndNonUniform() {
        val first = StarfieldMath.grainAlphaMask(24317)
        val second = StarfieldMath.grainAlphaMask(24317)
        assertEquals(256 * 256, first.size)
        assertArrayEquals(first, second)
        assertTrue(first.any { it != first[0] })
        assertTrue(first.all { it in 0..255 })
        assertFalse(first.contentEquals(StarfieldMath.grainAlphaMask(24318)))
    }

    @Test
    fun defaultParams_mirrorSchemaAndMaturityGlyphs() {
        val params = StarfieldParams.Default
        assertEquals(0.025f, params.grainOpacity, 0f)
        assertEquals(24317, params.grainSeed)
        assertEquals(0.22f, params.l1Density, 0f)
        assertEquals(0.65f, params.l1Uniformity, 0f)
        assertEquals(0.32f, params.l1Opacity, 0f)
        assertEquals(43197, params.l1Seed)
        assertEquals(0.08f, params.parallaxL0, 0f)
        assertEquals(0.25f, params.parallaxL1, 0f)
        assertEquals(0.08f, params.zoomDampingL0, 0f)
        assertEquals(0.25f, params.zoomDampingL1, 0f)
        assertEquals(0.7f, params.orbitWidthDp, 0f)
        assertEquals(0.75f, params.linkWidthDp, 0f)
        assertEquals(StarGlyphShape.DOT, params.geometry.raw)
        assertEquals(StarGlyphShape.RING, params.geometry.incubating)
        assertEquals(StarGlyphShape.CROSSHAIR, params.geometry.landed)
        assertEquals(setOf("DOT", "RING", "CROSSHAIR"), StarGlyphShape.values().map { it.name }.toSet())
        assertEquals(DormancyMode.THRESHOLD, params.dormancy.mode)
        assertEquals(30, params.dormancy.windowDays)
    }

}
