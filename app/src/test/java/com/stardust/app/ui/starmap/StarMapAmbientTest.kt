package com.stardust.app.ui.starmap

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * S9 quiet-playground contracts: empty-map fling inertia, rare silent meteor,
 * darkroom develop timeline, edge vernier and the corner offset readout.
 * Everything here is pure JVM maths; rendering is exercised on-device.
 */
class StarMapAmbientTest {

    // ---------- corner offset readout ----------

    @Test
    fun cameraReadout_formatsSignedDpWithOneDecimal() {
        assertEquals(
            "ΔX +12.5  ΔY -3.0",
            StarMapCameraReadout.format(Offset(37.5f, -9f), densityPx = 3f),
        )
        assertEquals(
            "ΔX +50.0  ΔY -2.5",
            StarMapCameraReadout.format(Offset(100f, -5f), densityPx = 2f),
        )
    }

    @Test
    fun cameraReadout_normalisesNegativeZeroAndRejectsBadDensity() {
        assertEquals(
            "ΔX +0.0  ΔY +0.0",
            StarMapCameraReadout.format(Offset(-0.1f, 0.1f), densityPx = 3f),
        )
        assertEquals(
            "ΔX +0.0  ΔY +0.0",
            StarMapCameraReadout.format(Offset(100f, 100f), densityPx = 0f),
        )
        assertEquals(
            "ΔX +0.0  ΔY +0.0",
            StarMapCameraReadout.format(Offset(Float.NaN, Float.POSITIVE_INFINITY), 3f),
        )
        assertEquals(800L, StarMapCameraReadout.SETTLE_MS)
    }

    // ---------- fling tracker ----------

    @Test
    fun flingTracker_reportsVelocityAndTravelFromRecentSamples() {
        val tracker = StarMapFlingTracker(7L, 1_000L, Offset.Zero)
        tracker.onSample(1_016L, Offset(16f, 0f))
        tracker.onSample(1_032L, Offset(32f, 0f))
        tracker.onSample(1_048L, Offset(48f, 0f))
        val velocity = tracker.velocityPxPerSecond()
        assertEquals(1000f, velocity.x, 0.01f)
        assertEquals(0f, velocity.y, 0.01f)
        assertEquals(48f, tracker.travelPx, 0.01f)
    }

    @Test
    fun flingTracker_liftingAfterPauseReportsZeroVelocityButKeepsTravel() {
        val tracker = StarMapFlingTracker(7L, 1_000L, Offset.Zero)
        tracker.onSample(1_016L, Offset(16f, 0f))
        tracker.onSample(1_032L, Offset(32f, 0f))
        tracker.onSample(1_048L, Offset(48f, 0f))
        tracker.onSample(1_400L, Offset(48f, 0f))
        assertEquals(Offset.Zero, tracker.velocityPxPerSecond())
        assertEquals(48f, tracker.travelPx, 0.01f)
    }

    @Test
    fun flingTracker_travelIsLongestDistanceFromDown() {
        val tracker = StarMapFlingTracker(1L, 0L, Offset(10f, 10f))
        tracker.onSample(10L, Offset(40f, 50f)) // 50px
        tracker.onSample(20L, Offset(20f, 20f)) // 14.1px, back near start
        assertEquals(50f, tracker.travelPx, 0.01f)
        assertEquals(Offset.Zero, StarMapFlingTracker(1L, 0L, Offset.Zero).velocityPxPerSecond())
    }

    // ---------- empty-map fling inertia ----------

    @Test
    fun fling_shouldStart_requiresFastLongSingleFingerSwipe() {
        val density = 3f
        assertTrue(StarMapFling.shouldStart(900f * density, 12f * density, density))
        assertFalse(StarMapFling.shouldStart(899f * density, 12f * density, density))
        assertFalse(StarMapFling.shouldStart(900f * density, 11.9f * density, density))
        assertFalse(StarMapFling.shouldStart(Float.NaN, 100f, density))
        assertFalse(StarMapFling.shouldStart(5000f, 100f, 0f))
        assertFalse(StarMapFling.shouldStart(5000f, Float.POSITIVE_INFINITY, density))
    }

    @Test
    fun fling_step_integratesExponentialDecayAndIsFrameRateIndependent() {
        val tau = StarMapFling.TIME_CONSTANT_SECONDS
        val v0 = Offset(1000f, -200f)
        val dtMs = 16f
        val decay = exp(-(dtMs / 1000f) / tau)
        val single = StarMapFling.step(v0, dtMs)
        assertEquals(v0.x * tau * (1f - decay), single.delta.x, 0.01f)
        assertEquals(v0.y * tau * (1f - decay), single.delta.y, 0.01f)
        assertEquals(v0.x * decay, single.velocity.x, 0.01f)
        assertEquals(v0.y * decay, single.velocity.y, 0.01f)

        // Two 16ms steps move exactly as far as one 32ms step.
        val first = StarMapFling.step(v0, 16f)
        val second = StarMapFling.step(first.velocity, 16f)
        val whole = StarMapFling.step(v0, 32f)
        assertEquals(whole.delta.x, first.delta.x + second.delta.x, 0.01f)
        assertEquals(whole.velocity.x, second.velocity.x, 0.01f)

        // Frame spikes are clamped to MAX_FRAME_DT_MS so a stall cannot teleport.
        val clamped = StarMapFling.step(v0, 500f)
        val atCap = StarMapFling.step(v0, StarMapFling.MAX_FRAME_DT_MS)
        assertEquals(atCap.delta.x, clamped.delta.x, 0.001f)
        assertEquals(v0, StarMapFling.step(v0, 0f).velocity)
    }

    @Test
    fun fling_shouldStop_onLowSpeedOrDurationCap() {
        val density = 3f
        assertTrue(StarMapFling.shouldStop(Offset(70f * density, 0f), 100f, density))
        assertFalse(StarMapFling.shouldStop(Offset(70f * density + 1f, 0f), 100f, density))
        assertTrue(StarMapFling.shouldStop(Offset(5000f, 0f), StarMapFling.MAX_DURATION_MS, density))
        assertFalse(
            StarMapFling.shouldStop(Offset(5000f, 0f), StarMapFling.MAX_DURATION_MS - 1f, density),
        )
        assertTrue(StarMapFling.shouldStop(Offset(5000f, 0f), 10f, 0f))
        assertEquals(1500f, StarMapFling.MAX_DURATION_MS)
    }

    // ---------- rare silent meteor ----------

    @Test
    fun meteor_shouldLaunch_isRareAndOnlyAfterLongFastEmptyFling() {
        val density = 3f
        fun launch(
            roll: Float = 0.10f,
            speed: Float = 1100f * density,
            travel: Float = 150f * density,
            now: Long = 100_000L,
            last: Long? = null,
            empty: Boolean = true,
        ) = StarMapMeteor.shouldLaunch(
            isEmpty = empty,
            speedPxPerSec = speed,
            travelPx = travel,
            densityPx = density,
            nowMillis = now,
            lastLaunchMillis = last,
            roll = roll,
        )

        // Probability band is [0, 0.20) => about 15–25% rare.
        assertTrue(launch(roll = 0f))
        assertTrue(launch(roll = 0.1999f))
        assertFalse(launch(roll = 0.20f))
        assertFalse(launch(roll = -0.01f))
        assertTrue(StarMapMeteor.PROBABILITY in 0.15f..0.25f)

        // Not on a non-empty map, slow fling, short travel or bad input.
        assertFalse(launch(empty = false))
        assertFalse(launch(speed = 1100f * density - 1f))
        assertFalse(launch(travel = 150f * density - 1f))
        assertFalse(launch(speed = Float.NaN))
        assertFalse(
            StarMapMeteor.shouldLaunch(true, 5000f, 1000f, 0f, 10L, null, 0f),
        )

        // Cooldown: 6000ms between two streaks.
        assertFalse(launch(now = 100_000L, last = 100_000L - 5_999L))
        assertTrue(launch(now = 100_000L, last = 100_000L - 6_000L))
        assertEquals(6_000L, StarMapMeteor.COOLDOWN_MS)
    }

    @Test
    fun meteor_alphaFadesInThenOutAndEndsAtZero() {
        assertEquals(0f, StarMapMeteor.alphaAt(0f), 0.0001f)
        assertEquals(0f, StarMapMeteor.alphaAt(1f), 0.0001f)
        assertEquals(1f, StarMapMeteor.alphaAt(0.5f), 0.0001f)
        assertEquals(sin(PI * 0.25).toFloat(), StarMapMeteor.alphaAt(0.25f), 0.0001f)
        assertEquals(sin(PI * 0.75).toFloat(), StarMapMeteor.alphaAt(0.75f), 0.0001f)
        assertEquals(0f, StarMapMeteor.alphaAt(-1f), 0.0001f)
        assertEquals(0f, StarMapMeteor.alphaAt(2f), 0.0001f)
    }

    @Test
    fun meteor_streakIsAMovingHairlineSegment() {
        val flight = StarMapMeteorFlight(
            id = 1L,
            startedAtNanos = 1_000_000_000L,
            durationMs = 400f,
            start = Offset(10f, 20f),
            end = Offset(110f, 220f),
            peakAlpha = 0.4f,
            strokeWidthPx = 1.5f,
            trailFraction = 0.5f,
        )
        assertEquals(0f, StarMapMeteor.progressAt(flight, 1_000_000_000L), 0.0001f)
        assertEquals(0.5f, StarMapMeteor.progressAt(flight, 1_200_000_000L), 0.0001f)
        assertEquals(1f, StarMapMeteor.progressAt(flight, 1_900_000_000L), 0.0001f)
        assertEquals(0f, StarMapMeteor.alphaAt(flight, 1_000_000_000L), 0.0001f)
        assertEquals(0.4f, StarMapMeteor.alphaAt(flight, 1_200_000_000L), 0.0001f)

        val (tailHalf, headHalf) = StarMapMeteor.streakAt(flight, 0.5f)
        assertEquals(Offset(10f, 20f), tailHalf)
        assertEquals(Offset(60f, 120f), headHalf)
        val (tailEnd, headEnd) = StarMapMeteor.streakAt(flight, 1f)
        assertEquals(Offset(60f, 120f), tailEnd)
        assertEquals(Offset(110f, 220f), headEnd)
    }

    @Test
    fun meteor_flight_staysDiagonalEphemeralAndOnCanvas() {
        val density = 3f
        val canvas = Size(1080f, 1800f)
        for (seed in 1..40) {
            val flight = StarMapMeteor.flight(
                random = Random(seed),
                swipeVelocity = Offset(3000f, 0f),
                canvasSize = canvas,
                densityPx = density,
                startedAtNanos = 5_000_000_000L,
                id = seed.toLong(),
            )
            assertEquals(seed.toLong(), flight.id)
            assertTrue("duration ${flight.durationMs}", flight.durationMs in 350f..550f)
            assertTrue("peak ${flight.peakAlpha}", flight.peakAlpha in 0.32f..0.48f)
            assertEquals(0.5f * density, flight.strokeWidthPx, 0.0001f)
            assertEquals(StarMapMeteor.TRAIL_FRACTION, flight.trailFraction, 0.0001f)
            val delta = flight.end - flight.start
            val length = delta.getDistance()
            assertTrue("length $length", length in 230f * density * 0.72f..340f * density + 1f)
            // Forced away from horizontal / vertical rules.
            assertTrue("dx ${delta.x}", delta.x > 0f)
            assertTrue("dy ${delta.y}", abs(delta.y) > 1f)
            val margin = 18f * density - 0.01f
            for (point in listOf(flight.start, flight.end)) {
                assertTrue("x ${point.x}", point.x in margin..(canvas.width - margin))
                assertTrue("y ${point.y}", point.y in margin..(canvas.height - margin))
            }
        }
    }

    @Test
    fun meteor_flight_verticalSwipeStillBecomesDiagonal() {
        val density = 2f
        for (seed in 1..20) {
            val flight = StarMapMeteor.flight(
                random = Random(seed),
                swipeVelocity = Offset(0f, 4000f),
                canvasSize = Size(1080f, 2000f),
                densityPx = density,
                startedAtNanos = 0L,
                id = seed.toLong(),
            )
            val delta = flight.end - flight.start
            assertTrue(abs(delta.x) > 1f)
            assertTrue(delta.y > 0f)
        }
    }

    // ---------- darkroom develop ----------

    @Test
    fun develop_starBrightensOver300msFromADimEmber() {
        val start = 10_000_000_000L
        assertEquals(0f, StarMapDevelop.elapsedMs(start - 1_000_000L, start), 0.0001f)
        assertEquals(150f, StarMapDevelop.elapsedMs(start + 150_000_000L, start), 0.0001f)
        assertEquals(300f, StarMapDevelop.elapsedMs(start + 900_000_000L, start), 0.0001f)
        assertEquals(0.5f, StarMapDevelop.progress(150f), 0.0001f)
        assertFalse(StarMapDevelop.isFinished(299.9f))
        assertTrue(StarMapDevelop.isFinished(300f))
        assertEquals(300f, StarMapDevelop.DURATION_MS)

        assertEquals(0.06f, StarMapDevelop.starAlpha(0f), 0.0001f)
        assertEquals(1f, StarMapDevelop.starAlpha(1f), 0.0001f)
        // easeOutCubic(0.5) = 0.875 => 0.06 + 0.94 * 0.875
        assertEquals(0.8825f, StarMapDevelop.starAlpha(0.5f), 0.0001f)
        val samples = (0..10).map { StarMapDevelop.starAlpha(it / 10f) }
        for (i in 1 until samples.size) {
            assertTrue("star must only brighten", samples[i] >= samples[i - 1])
        }
        assertTrue(samples[1] - samples[0] > samples[9] - samples[8])
    }

    @Test
    fun develop_reticleContractsFrom24dpTo9dpWhileFading() {
        val density = 3f
        assertEquals(24f * density, StarMapDevelop.bracketHalfExtentPx(0f, density), 0.001f)
        assertEquals(9f * density, StarMapDevelop.bracketHalfExtentPx(1f, density), 0.001f)
        assertEquals(
            (24f - 15f * 0.875f) * density,
            StarMapDevelop.bracketHalfExtentPx(0.5f, density),
            0.001f,
        )
        assertEquals(0.85f, StarMapDevelop.bracketAlpha(0f), 0.0001f)
        assertEquals(0f, StarMapDevelop.bracketAlpha(1f), 0.0001f)
        assertEquals(0.85f * 0.125f, StarMapDevelop.bracketAlpha(0.5f), 0.0001f)
        var previous = Float.MAX_VALUE
        for (i in 0..10) {
            val half = StarMapDevelop.bracketHalfExtentPx(i / 10f, density)
            assertTrue("reticle must contract", half <= previous)
            previous = half
        }
    }

    // ---------- edge vernier ----------

    @Test
    fun vernier_laysOutPitch6dpWithEveryFifthTickMajor() {
        val density = 3f
        val ticks = StarMapVernier.ticks(axisLengthPx = 1000f, cameraOffsetPx = 0f, densityPx = density)
        assertEquals(56, ticks.size) // 0, 18, ..., 990
        assertEquals(0f, ticks.first().positionPx, 0.001f)
        assertTrue(ticks.first().major)
        assertEquals(7f * density, ticks.first().lengthPx, 0.001f)
        assertEquals(0.56f, ticks.first().alpha, 0.0001f)
        assertEquals(18f, ticks[1].positionPx, 0.001f)
        assertFalse(ticks[1].major)
        assertEquals(3f * density, ticks[1].lengthPx, 0.001f)
        assertEquals(0.40f, ticks[1].alpha, 0.0001f)
        assertEquals(90f, ticks[5].positionPx, 0.001f)
        assertTrue(ticks[5].major)
        assertEquals(12, ticks.count { it.major })
        for (i in 1 until ticks.size) {
            assertEquals(6f * density, ticks[i].positionPx - ticks[i - 1].positionPx, 0.001f)
        }
    }

    @Test
    fun vernier_dimsToRestingAlphaAndBlendsWithActivity() {
        val density = 3f
        // Resting: the ruler sinks back once the camera has settled.
        val resting = StarMapVernier.ticks(
            axisLengthPx = 1000f,
            cameraOffsetPx = 0f,
            densityPx = density,
            activity = 0f,
        )
        assertEquals(0.14f, resting.first().alpha, 0.0001f)
        assertEquals(0.08f, resting[1].alpha, 0.0001f)
        // Moving: the default state is the bright instrument alpha.
        val moving = StarMapVernier.ticks(1000f, 0f, density)
        assertEquals(StarMapVernier.MAJOR_ALPHA, moving.first().alpha, 0.0001f)
        assertEquals(StarMapVernier.MINOR_ALPHA, moving[1].alpha, 0.0001f)
        // Geometry is identical in both states; only alpha differs.
        assertEquals(resting.size, moving.size)
        for (i in resting.indices) {
            assertEquals(resting[i].positionPx, moving[i].positionPx, 0.001f)
            assertEquals(resting[i].major, moving[i].major)
        }
        // Mid-blend stays between the two states and monotonic in activity.
        var previous = 0f
        for (step in 0..10) {
            val activity = step / 10f
            val ticks = StarMapVernier.ticks(1000f, 0f, density, activity = activity)
            val major = ticks.first().alpha
            assertTrue(
                "major alpha out of range at $activity: $major",
                major >= StarMapVernier.MAJOR_ALPHA_RESTING - 1e-4f &&
                    major <= StarMapVernier.MAJOR_ALPHA + 1e-4f,
            )
            assertTrue("major alpha moved backwards at $activity", major >= previous - 1e-5f)
            previous = major
        }
        // The blend is linear: the midpoint sits exactly halfway.
        val midpoint = StarMapVernier.ticks(1000f, 0f, density, activity = 0.5f)
        assertEquals(0.35f, midpoint.first().alpha, 0.0001f)
        assertEquals(0.24f, midpoint[1].alpha, 0.0001f)
        // Out-of-range / non-finite activity is clamped, never NaN.
        val over = StarMapVernier.ticks(1000f, 0f, density, activity = 4f)
        assertEquals(0.56f, over.first().alpha, 0.0001f)
        val under = StarMapVernier.ticks(1000f, 0f, density, activity = -2f)
        assertEquals(0.14f, under.first().alpha, 0.0001f)
        val nan = StarMapVernier.ticks(1000f, 0f, density, activity = Float.NaN)
        assertEquals(0.14f, nan.first().alpha, 0.0001f)
    }

    @Test
    fun vernier_slidesAgainstCameraOffsetWithDamping() {
        val density = 3f
        // A wider base ruler so ticks entering from the right edge (source
        // positions beyond the visible 1000px axis) can be matched too.
        val base = StarMapVernier.ticks(1200f, 0f, density).associateBy { it.positionPx }
        val panned = StarMapVernier.ticks(1000f, 100f, density)
        // shift = -100 * 0.55 = -55px: every tick is the base ruler shifted left.
        assertEquals(72f - 55f, panned.first().positionPx, 0.001f)
        assertFalse(panned.first().major)
        for (tick in panned) {
            assertTrue(tick.positionPx in 0f..1000f)
            val source = base[tick.positionPx + 55f]
            assertTrue("tick at ${tick.positionPx} must correspond to a base tick", source != null)
            assertEquals(source!!.major, tick.major)
        }

        // Negative offset slides the ruler right.
        val reverse = StarMapVernier.ticks(1000f, -100f, density)
        assertEquals(1f, reverse.first().positionPx, 0.001f)
        assertTrue(reverse.first().positionPx in 0f..18f)
    }

    @Test
    fun vernier_staysWithinAxisAndRejectsInvalidInput() {
        val ticks = StarMapVernier.ticks(333f, 87f, 2.75f)
        assertTrue(ticks.isNotEmpty())
        for (tick in ticks) {
            assertTrue(tick.positionPx >= 0f && tick.positionPx <= 333f)
        }
        assertTrue(StarMapVernier.ticks(0f, 0f, 3f).isEmpty())
        assertTrue(StarMapVernier.ticks(-10f, 0f, 3f).isEmpty())
        assertTrue(StarMapVernier.ticks(100f, Float.NaN, 3f).isEmpty())
        assertTrue(StarMapVernier.ticks(100f, 0f, 0f).isEmpty())
    }

    @Test
    fun develop_pickTargetPrefersNewestStarLandedDuringFocus() {
        val stars = listOf(
            "old" to 1_000L,
            "during-early" to 5_000L,
            "during-late" to 9_000L,
        )
        assertEquals("during-late", StarMapDevelop.pickTarget(stars, sinceWallClock = 5_000L))
        // The session start itself is inside the window.
        assertEquals("during-late", StarMapDevelop.pickTarget(stars, sinceWallClock = 9_000L))
        // No star landed during the session -> nothing to develop.
        assertNull(StarMapDevelop.pickTarget(stars, sinceWallClock = 9_001L))
        assertNull(StarMapDevelop.pickTarget(emptyList(), sinceWallClock = 0L))
    }
}
