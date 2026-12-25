package com.stardust.app.ui.starmap

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/**
 * S9 quiet-playground maths for the empty star map and its edge ornaments.
 *
 * Every helper here is pure so the frame-loop overlays in
 * [StarMapAmbientOverlay] can be pinned by JVM unit tests without Android.
 */
private fun easeOutCubicAmbient(t: Float): Float {
    val c = 1f - t.coerceIn(0f, 1f)
    return 1f - c * c * c
}

/** Corner camera-offset readout shown only while panning / zooming. */
object StarMapCameraReadout {
    /** Quiet period after the last gesture frame before the readout fades. */
    const val SETTLE_MS = 800L
    const val FADE_IN_MS = 140
    const val FADE_OUT_MS = 240

    /**
     * Real camera offset in dp, e.g. `ΔX +12.5  ΔY -3.0`. Values are rounded
     * to 0.1dp and negative zero is normalised so the readout never flickers
     * between signs while a finger hovers around the origin.
     */
    fun format(offset: Offset, densityPx: Float): String {
        if (!densityPx.isFinite() || densityPx <= 0f) return "ΔX +0.0  ΔY +0.0"
        return "ΔX ${signedDp(offset.x / densityPx)}  ΔY ${signedDp(offset.y / densityPx)}"
    }

    private fun signedDp(valueDp: Float): String {
        val safe = if (valueDp.isFinite()) valueDp else 0f
        val rounded = kotlin.math.round(safe * 10f) / 10f
        val normalised = if (abs(rounded) < 0.05f) 0f else rounded
        return String.format(Locale.ROOT, "%+.1f", normalised)
    }
}

/**
 * Velocity sampler for the single-finger fling detector. It keeps only the
 * last [VELOCITY_WINDOW_MS] of samples (at least two) so a finger that pauses
 * before lifting reports zero velocity instead of a stale fling.
 */
class StarMapFlingTracker(
    val pointerId: Long,
    downTimeMillis: Long,
    private val downPosition: Offset,
) {
    private val times = ArrayList<Long>(8)
    private val positions = ArrayList<Offset>(8)
    private var maxTravel = 0f

    init {
        record(downTimeMillis, downPosition)
    }

    /** Longest distance from the down point reached during this gesture. */
    val travelPx: Float get() = maxTravel

    fun onSample(timeMillis: Long, position: Offset) {
        record(timeMillis, position)
    }

    fun velocityPxPerSecond(): Offset {
        if (times.size < 2) return Offset.Zero
        val dt = times[times.size - 1] - times[0]
        if (dt <= 0L || dt > MAX_SAMPLE_SPAN_MS) return Offset.Zero
        val delta = positions[positions.size - 1] - positions[0]
        return delta / (dt / 1000f)
    }

    private fun record(timeMillis: Long, position: Offset) {
        val t = if (times.isNotEmpty()) max(timeMillis, times[times.size - 1]) else timeMillis
        times += t
        positions += position
        while (times.size > 2 && t - times[0] > VELOCITY_WINDOW_MS) {
            times.removeAt(0)
            positions.removeAt(0)
        }
        while (times.size > MAX_SAMPLES) {
            times.removeAt(0)
            positions.removeAt(0)
        }
        maxTravel = max(maxTravel, (position - downPosition).getDistance())
    }

    companion object {
        const val VELOCITY_WINDOW_MS = 96L
        const val MAX_SAMPLE_SPAN_MS = 120L
        private const val MAX_SAMPLES = 10
    }
}

/** An inertial pan started when a fast empty-map flick is released. */
data class StarMapFlingStart(
    val id: Long,
    val velocityPxPerSec: Offset,
)

/** Exponential-decay fling integration for the empty star map. */
object StarMapFling {
    const val MIN_START_SPEED_DP_PER_S = 900f
    const val MIN_START_TRAVEL_DP = 12f
    const val STOP_SPEED_DP_PER_S = 70f
    const val MAX_DURATION_MS = 1_500f
    const val MAX_FRAME_DT_MS = 40f
    const val TIME_CONSTANT_SECONDS = 0.26f

    data class Step(
        val delta: Offset,
        val velocity: Offset,
    )

    fun shouldStart(speedPxPerSec: Float, travelPx: Float, densityPx: Float): Boolean {
        if (!speedPxPerSec.isFinite() || !travelPx.isFinite()) return false
        if (!densityPx.isFinite() || densityPx <= 0f) return false
        return speedPxPerSec >= MIN_START_SPEED_DP_PER_S * densityPx &&
            travelPx >= MIN_START_TRAVEL_DP * densityPx
    }

    /**
     * Exact integral of `v(t) = v0 * exp(-t / tau)` over one clamped frame:
     * the travel delta is frame-rate independent while the velocity decays.
     */
    fun step(
        velocity: Offset,
        dtMillis: Float,
        timeConstantSeconds: Float = TIME_CONSTANT_SECONDS,
    ): Step {
        val dt = dtMillis.coerceIn(0f, MAX_FRAME_DT_MS) / 1000f
        if (dt <= 0f) return Step(Offset.Zero, velocity)
        val tau = timeConstantSeconds.coerceAtLeast(0.01f)
        val decay = exp(-dt / tau)
        return Step(
            delta = velocity * (tau * (1f - decay)),
            velocity = velocity * decay,
        )
    }

    fun shouldStop(velocity: Offset, elapsedMs: Float, densityPx: Float): Boolean {
        if (elapsedMs >= MAX_DURATION_MS) return true
        if (!densityPx.isFinite() || densityPx <= 0f) return true
        return velocity.getDistance() <= STOP_SPEED_DP_PER_S * densityPx
    }
}

/**
 * A single silent meteor streak: 0.5dp hairline, no glow, fade-in then
 * fade-out over 350–550ms, launched rarely after a fast long empty-map fling.
 */
data class StarMapMeteorFlight(
    val id: Long,
    val startedAtNanos: Long,
    val durationMs: Float,
    val start: Offset,
    val end: Offset,
    val peakAlpha: Float,
    val strokeWidthPx: Float,
    val trailFraction: Float,
)

object StarMapMeteor {
    const val PROBABILITY = 0.20f
    const val COOLDOWN_MS = 6_000L
    const val MIN_SPEED_DP_PER_S = 1_100f
    const val MIN_TRAVEL_DP = 150f
    const val MIN_DURATION_MS = 350f
    const val MAX_DURATION_MS = 550f
    const val STROKE_DP = 0.5f
    const val MIN_LENGTH_DP = 230f
    const val MAX_LENGTH_DP = 340f
    const val MIN_PEAK_ALPHA = 0.32f
    const val MAX_PEAK_ALPHA = 0.48f
    const val TRAIL_FRACTION = 0.55f
    const val EDGE_MARGIN_DP = 18f

    fun shouldLaunch(
        isEmpty: Boolean,
        speedPxPerSec: Float,
        travelPx: Float,
        densityPx: Float,
        nowMillis: Long,
        lastLaunchMillis: Long?,
        roll: Float,
    ): Boolean {
        if (!isEmpty) return false
        if (!speedPxPerSec.isFinite() || !travelPx.isFinite()) return false
        if (!densityPx.isFinite() || densityPx <= 0f) return false
        if (speedPxPerSec < MIN_SPEED_DP_PER_S * densityPx) return false
        if (travelPx < MIN_TRAVEL_DP * densityPx) return false
        if (lastLaunchMillis != null) {
            val since = nowMillis - lastLaunchMillis
            if (since in 0 until COOLDOWN_MS) return false
        }
        return roll >= 0f && roll < PROBABILITY
    }

    /** Fade in / fade out envelope: 0 at both ends, 1 at the midpoint. */
    fun alphaAt(progress: Float): Float {
        val p = progress.coerceIn(0f, 1f)
        if (p <= 0f || p >= 1f) return 0f
        return sin(PI * p).toFloat().coerceIn(0f, 1f)
    }

    fun progressAt(flight: StarMapMeteorFlight, nowNanos: Long): Float {
        val elapsedMs = (nowNanos - flight.startedAtNanos) / 1_000_000f
        if (!elapsedMs.isFinite()) return 1f
        return (elapsedMs / flight.durationMs).coerceIn(0f, 1f)
    }

    fun alphaAt(flight: StarMapMeteorFlight, nowNanos: Long): Float =
        alphaAt(progressAt(flight, nowNanos)) * flight.peakAlpha

    /** Visible streak segment: a short moving head with a trailing tail. */
    fun streakAt(flight: StarMapMeteorFlight, progress: Float): Pair<Offset, Offset> {
        val p = progress.coerceIn(0f, 1f)
        val tailP = (p - flight.trailFraction).coerceAtLeast(0f)
        val delta = flight.end - flight.start
        return Offset(
            flight.start.x + delta.x * tailP,
            flight.start.y + delta.y * tailP,
        ) to Offset(
            flight.start.x + delta.x * p,
            flight.start.y + delta.y * p,
        )
    }

    fun flight(
        random: Random,
        swipeVelocity: Offset,
        canvasSize: Size,
        densityPx: Float,
        startedAtNanos: Long,
        id: Long,
    ): StarMapMeteorFlight {
        val speed = swipeVelocity.getDistance()
        val baseX: Float
        val baseY: Float
        if (speed > 1e-3f && speed.isFinite()) {
            baseX = swipeVelocity.x / speed
            baseY = swipeVelocity.y / speed
        } else {
            baseX = 0.80f
            baseY = 0.60f
        }
        val baseAngle = atan2(baseY, baseX)
        val swing = (random.nextFloat() * 2f - 1f) * 0.42f // ±24°
        var dirX = cos(baseAngle + swing).toFloat()
        var dirY = sin(baseAngle + swing).toFloat()
        if (abs(dirY) < 0.34f || abs(dirX) < 0.34f) {
            // Keep the gesture's general heading but make the streak a clean
            // diagonal so it never reads as a horizontal rule or a vertical
            // guillotine.
            val signX = if (dirX < 0f) -1f else 1f
            val signY = when {
                abs(dirY) < 0.06f -> if (random.nextBoolean()) 1f else -1f
                dirY < 0f -> -1f
                else -> 1f
            }
            dirX = signX * 0.78f
            dirY = signY * 0.62f
        }
        val lengthPx = (MIN_LENGTH_DP + random.nextFloat() * (MAX_LENGTH_DP - MIN_LENGTH_DP)) * densityPx
        val half = lengthPx / 2f
        val center = Offset(
            x = canvasSize.width * (0.30f + random.nextFloat() * 0.40f),
            y = canvasSize.height * (0.32f + random.nextFloat() * 0.36f),
        )
        val margin = EDGE_MARGIN_DP * densityPx
        val minX = minOf(margin, canvasSize.width / 2f)
        val maxX = maxOf(canvasSize.width - margin, canvasSize.width / 2f)
        val minY = minOf(margin, canvasSize.height / 2f)
        val maxY = maxOf(canvasSize.height - margin, canvasSize.height / 2f)
        val start = Offset(
            x = (center.x - dirX * half).coerceIn(minX, maxX),
            y = (center.y - dirY * half).coerceIn(minY, maxY),
        )
        val end = Offset(
            x = (center.x + dirX * half).coerceIn(minX, maxX),
            y = (center.y + dirY * half).coerceIn(minY, maxY),
        )
        val durationMs = MIN_DURATION_MS + random.nextFloat() * (MAX_DURATION_MS - MIN_DURATION_MS)
        val peakAlpha = MIN_PEAK_ALPHA + random.nextFloat() * (MAX_PEAK_ALPHA - MIN_PEAK_ALPHA)
        return StarMapMeteorFlight(
            id = id,
            startedAtNanos = startedAtNanos,
            durationMs = durationMs,
            start = start,
            end = end,
            peakAlpha = peakAlpha,
            strokeWidthPx = STROKE_DP * densityPx,
            trailFraction = TRAIL_FRACTION,
        )
    }
}

/** A newly landed (or reignited) star being developed in the dark room. */
data class StarMapDevelopFlight(
    val starId: String,
    val startedAtNanos: Long,
)

object StarMapDevelop {
    const val DURATION_MS = 300f
    const val BRACKET_START_DP = 24f
    const val BRACKET_END_DP = 9f
    const val BRACKET_ARM_RATIO = 0.42f
    const val BRACKET_INITIAL_ALPHA = 0.85f
    const val CENTER_CROSS_DP = 4f
    const val CENTER_GAP_DP = 1.5f
    const val STAR_FLOOR_ALPHA = 0.06f

    fun elapsedMs(nowNanos: Long, startedAtNanos: Long): Float {
        val ms = (nowNanos - startedAtNanos) / 1_000_000f
        if (!ms.isFinite()) return 0f
        return ms.coerceIn(0f, DURATION_MS)
    }

    fun progress(elapsedMs: Float): Float = (elapsedMs / DURATION_MS).coerceIn(0f, 1f)

    fun isFinished(elapsedMs: Float): Boolean = elapsedMs >= DURATION_MS

    /** Star body: develops from a dim ember to full brightness. */
    fun starAlpha(progress: Float): Float {
        val p = progress.coerceIn(0f, 1f)
        return STAR_FLOOR_ALPHA + (1f - STAR_FLOOR_ALPHA) * easeOutCubicAmbient(p)
    }

    /** Reticle half-extent: contracts from 24dp to 9dp while fading out. */
    fun bracketHalfExtentPx(progress: Float, densityPx: Float): Float {
        val p = progress.coerceIn(0f, 1f)
        return (BRACKET_START_DP + (BRACKET_END_DP - BRACKET_START_DP) * easeOutCubicAmbient(p)) * densityPx
    }

    fun bracketAlpha(progress: Float): Float =
        BRACKET_INITIAL_ALPHA * (1f - easeOutCubicAmbient(progress.coerceIn(0f, 1f)))

    /**
     * Picks the star to develop when focus hands the map back: the newest star
     * whose `createdAt` falls inside the session window. Stars that already
     * existed before the session stay untouched.
     */
    fun pickTarget(createdAtById: List<Pair<String, Long>>, sinceWallClock: Long): String? =
        createdAtById
            .filter { it.second >= sinceWallClock }
            .maxByOrNull { it.second }
            ?.first
}

/**
 * Edge vernier: hairline ticks that slide against the camera offset. The
 * ruler is purely visual (6dp pitch, 5th tick slightly longer) and uses the
 * theme's low-contrast tick token so it never competes with stars.
 *
 * Ticks carry two alpha states: bright while the camera is moving so the
 * ruler reads as a measuring instrument, and a resting alpha that sinks back
 * once the camera settles. [activity] blends between them (0 = resting,
 * 1 = moving).
 */
object StarMapVernier {
    const val SPACING_DP = 6f
    const val MINOR_LENGTH_DP = 3f
    const val MAJOR_LENGTH_DP = 7f
    const val MAJOR_EVERY = 5
    const val DAMPING = 0.55f

    /** Tick alpha while the camera is moving. */
    const val MINOR_ALPHA = 0.40f
    const val MAJOR_ALPHA = 0.56f

    /** Tick alpha once the camera has settled. */
    const val MINOR_ALPHA_RESTING = 0.08f
    const val MAJOR_ALPHA_RESTING = 0.14f

    /** Quiet period after the last camera move before the ruler dims. */
    const val SETTLE_MS = 240L

    data class Tick(
        val positionPx: Float,
        val lengthPx: Float,
        val alpha: Float,
        val major: Boolean,
    )

    fun ticks(
        axisLengthPx: Float,
        cameraOffsetPx: Float,
        densityPx: Float,
        spacingDp: Float = SPACING_DP,
        activity: Float = 1f,
    ): List<Tick> {
        if (!axisLengthPx.isFinite() || axisLengthPx <= 0f) return emptyList()
        if (!cameraOffsetPx.isFinite() || !densityPx.isFinite() || densityPx <= 0f) return emptyList()
        val spacingPx = spacingDp * densityPx
        if (spacingPx <= 0f) return emptyList()
        val blend = if (activity.isFinite()) activity.coerceIn(0f, 1f) else 0f
        val minorAlpha = MINOR_ALPHA_RESTING + (MINOR_ALPHA - MINOR_ALPHA_RESTING) * blend
        val majorAlpha = MAJOR_ALPHA_RESTING + (MAJOR_ALPHA - MAJOR_ALPHA_RESTING) * blend
        val shift = -cameraOffsetPx * DAMPING
        var index = ceil((0f - shift) / spacingPx).toInt()
        val out = ArrayList<Tick>()
        val maxTicks = (axisLengthPx / spacingPx).toInt() + 3
        var emitted = 0
        while (emitted < maxTicks) {
            val pos = shift + index * spacingPx
            if (pos > axisLengthPx) break
            if (pos >= 0f) {
                val major = Math.floorMod(index, MAJOR_EVERY) == 0
                out += Tick(
                    positionPx = pos,
                    lengthPx = (if (major) MAJOR_LENGTH_DP else MINOR_LENGTH_DP) * densityPx,
                    alpha = if (major) majorAlpha else minorAlpha,
                    major = major,
                )
                emitted++
            }
            index++
        }
        return out
    }
}
