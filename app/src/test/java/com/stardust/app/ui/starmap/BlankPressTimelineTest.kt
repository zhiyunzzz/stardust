package com.stardust.app.ui.starmap

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM contract tests for the blank-area two-phase press. The Compose
 * overlay only draws [BlankPressFrame] values; all timings, radii, alphas and
 * gesture transitions are verified here.
 */
class BlankPressTimelineTest {

    private val origin = Offset(120f, 240f)
    private val start = 10_000L
    private fun active() = BlankPressState.Active(origin, start)

    @Test
    fun geometry_matchesTheTwoPhaseContract() {
        // Phase 1: outer ring 1.25dp, 10dp -> 56dp, alpha 0.72, 520ms.
        assertEquals(1.25f, BlankPressGeometry.RIPPLE_OUTER_STROKE_DP, 0f)
        assertEquals(10f, BlankPressGeometry.RIPPLE_OUTER_START_RADIUS_DP, 0f)
        assertEquals(56f, BlankPressGeometry.RIPPLE_OUTER_END_RADIUS_DP, 0f)
        assertEquals(0.72f, BlankPressGeometry.RIPPLE_OUTER_START_ALPHA, 0f)
        assertEquals(520L, BlankPressGeometry.RIPPLE_OUTER_DURATION_MS)

        // Phase 1: inner ring 0.75dp, delayed 80ms, 6dp -> 36dp, alpha 0.50, 440ms.
        assertEquals(0.75f, BlankPressGeometry.RIPPLE_INNER_STROKE_DP, 0f)
        assertEquals(80L, BlankPressGeometry.RIPPLE_INNER_DELAY_MS)
        assertEquals(6f, BlankPressGeometry.RIPPLE_INNER_START_RADIUS_DP, 0f)
        assertEquals(36f, BlankPressGeometry.RIPPLE_INNER_END_RADIUS_DP, 0f)
        assertEquals(0.50f, BlankPressGeometry.RIPPLE_INNER_START_ALPHA, 0f)
        assertEquals(440L, BlankPressGeometry.RIPPLE_INNER_DURATION_MS)
        assertEquals(520L, BlankPressGeometry.RIPPLE_TOTAL_MS)

        // Phase 1: 8dp crosshair at 0.75dp for 280ms.
        assertEquals(8f, BlankPressGeometry.CROSSHAIR_LENGTH_DP, 0f)
        assertEquals(0.75f, BlankPressGeometry.CROSSHAIR_STROKE_DP, 0f)
        assertEquals(280L, BlankPressGeometry.CROSSHAIR_DURATION_MS)

        // Phase 2: 180ms delay + 700ms charge = 880ms hold.
        assertEquals(180L, BlankPressGeometry.LONG_PRESS_DELAY_MS)
        assertEquals(700L, BlankPressGeometry.CHARGE_DURATION_MS)
        assertEquals(880L, BlankPressGeometry.TOTAL_HOLD_MS)
        assertEquals(160L, BlankPressGeometry.DIAL_CONFIRM_EXIT_MS)
        assertEquals(120L, BlankPressGeometry.DIAL_CANCEL_FADE_MS)

        // Dial: locked 88–96dp outer diameter, minimal strokes, 2dp pivot.
        val nominalDiameter = BlankPressGeometry.DIAL_DIAMETER_DP
        val visualDiameter = nominalDiameter + BlankPressGeometry.DIAL_ARC_STROKE_DP
        assertTrue("dial diameter $nominalDiameter must be 88..96dp", nominalDiameter in 88f..96f)
        assertTrue("dial visual diameter $visualDiameter must be 88..96dp", visualDiameter in 88f..96f)
        assertEquals(90f, BlankPressGeometry.DIAL_DIAMETER_DP, 0f)
        assertEquals(0.5f, BlankPressGeometry.DIAL_TRACK_STROKE_DP, 0f)
        assertEquals(1.25f, BlankPressGeometry.DIAL_ARC_STROKE_DP, 0f)
        assertEquals(1f, BlankPressGeometry.DIAL_HAND_STROKE_DP, 0f)
        assertEquals(2f, BlankPressGeometry.DIAL_PIVOT_DIAMETER_DP, 0f)
        assertEquals(12, BlankPressGeometry.DIAL_TICK_COUNT)
        assertEquals(12, blankDialTickAnglesDegrees().size)
    }

    @Test
    fun dialAngles_startAtTwelveAndSweepClockwiseWithMajorTicksAt3_6_9_12() {
        // Clockwise from 12 o'clock: 0.25 => 3 o'clock, 0.5 => 6, 0.75 => 9, 1 => 12.
        assertEquals(-90f, blankDialHandAngleDegrees(0f), 0.001f)
        assertEquals(0f, blankDialHandAngleDegrees(0.25f), 0.001f)
        assertEquals(90f, blankDialHandAngleDegrees(0.5f), 0.001f)
        assertEquals(180f, blankDialHandAngleDegrees(0.75f), 0.001f)
        assertEquals(270f, blankDialHandAngleDegrees(1f), 0.001f)
        assertEquals(0f, blankDialSweepDegrees(0f), 0.001f)
        assertEquals(360f, blankDialSweepDegrees(1f), 0.001f)
        // Clamps out-of-range progress.
        assertEquals(-90f, blankDialHandAngleDegrees(-1f), 0.001f)
        assertEquals(270f, blankDialHandAngleDegrees(2f), 0.001f)

        val ticks = blankDialTickAnglesDegrees()
        assertEquals(-90f, ticks[0], 0.001f) // 12 o'clock
        assertEquals(0f, ticks[3], 0.001f) // 3 o'clock
        assertEquals(90f, ticks[6], 0.001f) // 6 o'clock
        assertEquals(180f, ticks[9], 0.001f) // 9 o'clock
        assertEquals(listOf(0, 3, 6, 9), ticks.indices.filter { it % 3 == 0 })
        // Tick spacing is uniform 30°.
        for (i in 1 until ticks.size) {
            assertEquals(30f, ticks[i] - ticks[i - 1], 0.001f)
        }
    }

    @Test
    fun phaseOne_atTouchDown_onlyOuterRippleAndCrosshairAreVisible() {
        val frame = blankPressFrame(active(), start)
        val outer = frame.outerRipple
        assertNotNull(outer)
        assertEquals(10f, outer!!.radiusDp, 0.001f)
        assertEquals(0.72f, outer.alpha, 0.001f)
        assertNull("inner ring must wait 80ms", frame.innerRipple)
        assertEquals(1f, frame.crosshairAlpha, 0.001f)
        assertEquals("no dial in phase 1", 0f, frame.dialAlpha, 0f)
        assertEquals(0f, frame.dialProgress, 0f)
    }

    @Test
    fun phaseOne_outerRipple_easesOutTo56dpAndFadesToZeroAt520ms() {
        val at25Percent = blankPressFrame(active(), start + 130)
        val expectedEased = 1f - 0.75f * 0.75f * 0.75f // EaseOutCubic(0.25)
        assertEquals(expectedEased, easeOutCubic(0.25f), 0.0001f)
        assertEquals(10f + 46f * expectedEased, at25Percent.outerRipple!!.radiusDp, 0.01f)
        assertEquals(0.72f * (1f - expectedEased), at25Percent.outerRipple!!.alpha, 0.001f)
        // EaseOut is faster than linear at the start.
        assertTrue(at25Percent.outerRipple!!.radiusDp > 10f + 46f * 0.25f)

        val radii = listOf(0L, 65L, 130L, 260L, 390L, 519L).map {
            blankPressFrame(active(), start + it).outerRipple!!.radiusDp
        }
        val alphas = listOf(0L, 65L, 130L, 260L, 390L, 519L).map {
            blankPressFrame(active(), start + it).outerRipple!!.alpha
        }
        for (i in 1 until radii.size) {
            assertTrue("outer radius must grow monotonically", radii[i] > radii[i - 1])
            assertTrue("outer alpha must fall monotonically", alphas[i] < alphas[i - 1])
        }
        assertEquals(10f, radii.first(), 0.001f)
        assertEquals(0.72f, alphas.first(), 0.001f)
        assertNull("outer ring is gone at 520ms", blankPressFrame(active(), start + 520).outerRipple)
    }

    @Test
    fun phaseOne_innerRipple_isDelayed80ms_andEndsWithOuterAt520ms() {
        assertNull(blankPressFrame(active(), start + 79).innerRipple)
        val at80 = blankPressFrame(active(), start + 80).innerRipple
        assertNotNull(at80)
        assertEquals(6f, at80!!.radiusDp, 0.001f)
        assertEquals(0.50f, at80.alpha, 0.001f)

        val at300 = blankPressFrame(active(), start + 300).innerRipple!!
        assertTrue(at300.radiusDp > 6f && at300.radiusDp < 36f)
        assertTrue(at300.alpha > 0f && at300.alpha < 0.50f)

        // Inner ring ends at 80 + 440 = 520ms, same moment as the outer ring;
        // at 519ms it is still on screen but almost fully faded.
        val innerAt519 = blankPressFrame(active(), start + 519).innerRipple
        assertNotNull(innerAt519)
        // Float precision makes the residual alpha round to exactly 0 at 519ms.
        assertTrue(innerAt519!!.alpha >= 0f && innerAt519.alpha < 0.01f)
        assertNull(blankPressFrame(active(), start + 520).innerRipple)
        // Just before the end the outer ring is also still on screen.
        assertNotNull(blankPressFrame(active(), start + 519).outerRipple)
    }

    @Test
    fun phaseOne_crosshairFadesSoftlyOver280ms() {
        val at0 = blankPressFrame(active(), start).crosshairAlpha
        val at140 = blankPressFrame(active(), start + 140).crosshairAlpha
        assertEquals(1f, at0, 0.001f)
        assertTrue(at140 > 0f && at140 < 0.5f) // EaseOut fade is front-loaded
        assertEquals(0f, blankPressFrame(active(), start + 280).crosshairAlpha, 0f)
    }

    @Test
    fun dial_staysHiddenUntil180ms_thenFadesInAndChargesLinearlyTo360() {
        listOf(0L, 80L, 179L, 180L).forEach { offset ->
            val frame = blankPressFrame(active(), start + offset)
            assertEquals("dial alpha at +${offset}ms", 0f, frame.dialAlpha, 0f)
            assertEquals("dial progress at +${offset}ms", 0f, frame.dialProgress, 0f)
        }
        val justAfter = blankPressFrame(active(), start + 181)
        assertTrue(justAfter.dialAlpha > 0f)
        assertTrue(justAfter.dialProgress > 0f)

        // 180 + 140 = 320ms: fade-in complete.
        val entered = blankPressFrame(active(), start + 320)
        assertEquals(1f, entered.dialAlpha, 0.001f)
        assertEquals(140f / 700f, entered.dialProgress, 0.001f)

        // 180 + 350 = 530ms: half of the 700ms charge.
        val half = blankPressFrame(active(), start + 530)
        assertEquals(1f, half.dialAlpha, 0.001f)
        assertEquals(0.5f, half.dialProgress, 0.001f)
        assertEquals(1f, half.dialScale, 0.001f)

        val almost = blankPressFrame(active(), start + 879)
        assertEquals(699f / 700f, almost.dialProgress, 0.001f)
        val full = blankPressFrame(active(), start + 880)
        assertEquals(1f, full.dialProgress, 0.001f)
        assertEquals(1f, full.dialAlpha, 0.001f)
        // Ripples have finished by the time the dial is fully charged.
        assertNull(full.outerRipple)
        assertNull(full.innerRipple)
        assertEquals(0f, full.crosshairAlpha, 0f)
    }

    @Test
    fun releaseAtOrBefore180ms_isATap_ripplePlaysOutWithoutDial() {
        val at180 = blankPressOnUp(active(), start + 180)
        assertTrue(at180 is BlankPressState.RippleOnly)
        val at100 = blankPressOnUp(active(), start + 100)
        assertTrue(at100 is BlankPressState.RippleOnly)

        // Ripple keeps playing after release and never shows a dial.
        val at300 = blankPressFrame(at100, start + 300)
        assertNotNull(at300.outerRipple)
        assertNotNull(at300.innerRipple)
        assertEquals(0f, at300.dialAlpha, 0f)
        assertEquals(0f, at300.dialProgress, 0f)
        val at519 = blankPressFrame(at100, start + 519)
        assertNotNull(at519.outerRipple)
        val at520 = blankPressFrame(at100, start + 520)
        assertNull(at520.outerRipple)
        assertNull(at520.innerRipple)
        assertEquals(0f, at520.crosshairAlpha, 0f)
    }

    @Test
    fun cancelBefore180ms_isImmediateResetToZero() {
        assertNull(blankPressCancelled(active(), start + 100))
        assertNull(blankPressCancelled(active(), start + 180))
    }

    @Test
    fun releaseInDialPhase_freezesProgressAndFadesOutIn120ms() {
        val cancelled = blankPressOnUp(active(), start + 530)
        assertTrue(cancelled is BlankPressState.Cancelled)
        cancelled as BlankPressState.Cancelled
        assertEquals(0.5f, cancelled.progress, 0.001f)
        assertEquals(1f, cancelled.dialAlpha, 0.001f)
        assertEquals(start + 530, cancelled.atMillis)

        val atCancel = blankPressFrame(cancelled, start + 530)
        assertEquals(1f, atCancel.dialAlpha, 0.001f)
        assertEquals(0.5f, atCancel.dialProgress, 0.001f)
        assertEquals(1f, atCancel.dialScale, 0.001f)

        val mid = blankPressFrame(cancelled, start + 590)
        assertEquals(0.5f, mid.dialAlpha, 0.001f)
        assertEquals("progress stays frozen while fading", 0.5f, mid.dialProgress, 0.001f)
        assertTrue("dial shrinks slightly on cancel", mid.dialScale < 1f && mid.dialScale > 0.95f)

        val end = blankPressFrame(cancelled, start + 650)
        assertEquals(0f, end.dialAlpha, 0f)
        assertEquals(BlankPressGeometry.DIAL_CANCEL_SCALE, end.dialScale, 0.0001f)
    }

    @Test
    fun cancelDuringRipple_fadesTheRemainingRippleWithTheDial() {
        val cancelled = blankPressOnUp(active(), start + 400) as BlankPressState.Cancelled
        assertEquals((400f - 180f) / 700f, cancelled.progress, 0.001f)
        val activeAt460 = blankPressFrame(active(), start + 460).outerRipple!!
        val mid = blankPressFrame(cancelled, start + 460)
        // At +460 the cancel fade is exactly half-way (60ms of 120ms).
        val expectedAlpha = activeAt460.alpha * 0.5f
        assertEquals(expectedAlpha, mid.outerRipple!!.alpha, 0.001f)
        assertEquals(activeAt460.radiusDp, mid.outerRipple!!.radiusDp, 0.001f)
        assertNotNull(mid.innerRipple)
    }

    @Test
    fun cancelFadeEndsAtZeroAlphaWithTheDocumentedScale() {
        val cancelled = blankPressOnUp(active(), start + 530) as BlankPressState.Cancelled
        val justBeforeEnd = blankPressFrame(cancelled, start + 649)
        assertTrue(justBeforeEnd.dialAlpha > 0f && justBeforeEnd.dialAlpha < 0.02f)
        assertTrue(justBeforeEnd.dialScale < 1f)
        val end = blankPressFrame(cancelled, start + 650)
        assertEquals(0f, end.dialAlpha, 0f)
        assertEquals(BlankPressGeometry.DIAL_CANCEL_SCALE, end.dialScale, 0.0001f)
        assertNull(end.outerRipple)
        assertNull(end.innerRipple)
    }

    @Test
    fun confirmAt880ms_holdsFullDialThenScalesUpAndFadesFor160ms() {
        val confirmed = BlankPressState.Confirmed(
            origin = origin,
            startedAtMillis = start,
            atMillis = start + BlankPressGeometry.TOTAL_HOLD_MS,
        )
        val begin = blankPressFrame(confirmed, start + 880)
        assertEquals(1f, begin.dialProgress, 0f)
        assertEquals(1f, begin.dialAlpha, 0f)
        assertEquals(1f, begin.dialScale, 0f)
        assertNull(begin.outerRipple)
        assertNull(begin.innerRipple)

        val mid = blankPressFrame(confirmed, start + 960)
        assertEquals(0.5f, mid.dialAlpha, 0.001f)
        assertEquals(1f + (BlankPressGeometry.DIAL_CONFIRM_SCALE - 1f) * 0.5f, mid.dialScale, 0.001f)
        assertEquals("the full 360° dial is held during the exit", 1f, mid.dialProgress, 0f)

        val end = blankPressFrame(confirmed, start + 1040)
        assertEquals(0f, end.dialAlpha, 0f)
        assertEquals(BlankPressGeometry.DIAL_CONFIRM_SCALE, end.dialScale, 0.0001f)
        assertEquals(1f, end.dialProgress, 0f)
    }

    @Test
    fun hitTest_excludesGlassAddFitAllAndUndoBar_butAllowsBlankCanvas() {
        val size = IntSize(1000, 1800)
        val density = 3f
        val navBottom = 72f
        fun blank(
            x: Float,
            y: Float,
            fitAllVisible: Boolean = true,
            undoBarSize: IntSize = IntSize(420, 144),
        ) = BlankPressHitTest.isBlankArea(
            point = Offset(x, y),
            canvasSize = size,
            densityPx = density,
            navBarBottomPx = navBottom,
            fitAllVisible = fitAllVisible,
            undoBarSize = undoBarSize,
        )

        // Open canvas near the top and middle.
        assertTrue(blank(100f, 100f))
        assertTrue(blank(500f, 900f))

        // Glass "+" is 76dp (228px) wide at bottom-centre, 20dp above the nav bar:
        // centre = (500, 1800 - 72 - 60 - 114) = (500, 1554), radius 114 (+4dp margin).
        assertFalse(blank(500f, 1554f))
        assertFalse(blank(500f + 120f, 1554f))
        assertTrue(blank(500f + 140f, 1554f))
        assertFalse(blank(500f, 1554f + 120f))
        assertTrue(blank(500f, 1554f + 140f))

        // Fit All: 56dp (168px) at end 20dp / bottom 30dp above nav bar.
        assertFalse(blank(900f, 1600f, fitAllVisible = true))
        assertTrue("Fit All area is blank while the button is hidden", blank(900f, 1600f, fitAllVisible = false))

        // Undo bar: bottom-centre, 108dp above nav bar; 420x144px measured size.
        assertFalse(blank(500f, 1300f))
        assertTrue(blank(500f, 1250f))
        assertTrue(blank(100f, 1300f))

        // Outside the canvas / degenerate sizes never start a press.
        assertFalse(blank(-1f, 10f))
        assertFalse(blank(10f, -1f))
        assertFalse(blank(1001f, 10f))
        assertFalse(blank(10f, 1801f))
        assertFalse(
            BlankPressHitTest.isBlankArea(
                point = Offset(10f, 10f),
                canvasSize = IntSize.Zero,
                densityPx = 3f,
                navBarBottomPx = 0f,
                fitAllVisible = false,
            ),
        )
    }
}
