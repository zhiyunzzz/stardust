package com.stardust.app.ui.theme.motion

import androidx.compose.animation.core.CubicBezierEasing

/**
 * S9.5 precision micro-motion table from the visual director.
 *
 * Durations are milliseconds and feed `tween(durationMillis = ..., easing = ...)`.
 * Every curve is monotonic with no overshoot: the output never leaves [0, 1]
 * and never moves backwards, so no spring bounce can sneak into Stardust.
 *
 * This object is the single source of truth for motion constants. The S9
 * verified timelines (`StarMapAmbient`, `StarMapBlankPress`, `FocusExitGesture`)
 * keep their own already-accepted geometry/timings and are deliberately not
 * retimed here; new work reads these names instead of inventing literals.
 */
object StardustMotionSpec {

    /** Hard cut: no transition at all. */
    const val HardCut = 0

    // ---- Scene 1: empty-star-map reticle / star core ----

    /** Reticle arms opening outward. */
    const val ReticleExpand = 70

    /** The ring holds at full radius before fading. */
    const val RingHold = 80

    /** Ring visible fade. */
    const val RingFade = 230

    /** Reticle arms closing back inward. */
    const val ReticleClose = 110

    /** Star core warm-up. */
    const val StarCore = 60

    /** Anchor ring that seats the new star. */
    const val StarAnchorRing = 80

    // ---- Scene 2: focus / darkroom ----

    /** Dwell period with no visual sweep. */
    const val DwellSilent = 150

    /** Dwell sweep across the dial. */
    const val DwellSweep = 500

    /** Lock-in tick after the sweep completes. */
    const val SweepLock = 60

    /** Abort / cancel exit. */
    const val AbortOut = 80

    /** Bottom sheet shift. */
    const val SheetShift = 160

    /** Option tick feedback. */
    const val OptionTick = 120

    /** Entering full-page night vision. */
    const val NightVision = 320

    /** Focus type scale swap. */
    const val TypeSwap = 180

    /** Timer entrance. */
    const val TimerIn = 120

    /** Focus stage exit. */
    const val FocusOut = 160

    /** Leaving night vision back to the stored appearance. */
    const val NightVisionOut = 240

    // ---- Scene 3: instrument press feedback ----

    /** Press-in: the disc inverts to the accent fill. */
    const val PressIn = 90

    /** Release: back to the resting fill. */
    const val PressOut = 160

    // ---- Scene 4: edge vernier (star-map ruler) ----

    /** Ruler ticks brighten while the camera is moving. */
    const val VernierIn = 140

    /** Ruler ticks dim back to the resting alpha once the camera settles. */
    const val VernierOut = 320

    // ---- Easing curves (all monotonic, no overshoot) ----

    /** Shutter opening: very fast start, long quiet settle. */
    val ShutterOpen = CubicBezierEasing(0.05f, 0.70f, 0.10f, 1.00f)

    /** Detent: confident step with no overshoot. */
    val Detent = CubicBezierEasing(0.20f, 0.00f, 0.00f, 1.00f)

    /** Closing: quick departure, decelerating tail. */
    val CloseIn = CubicBezierEasing(0.55f, 0.00f, 1.00f, 0.45f)

    /** Escapement: constant linear travel. */
    val Escapement = CubicBezierEasing(0.00f, 0.00f, 1.00f, 1.00f)

    /** Night-vision fade: slow start, smooth landing. */
    val NightFade = CubicBezierEasing(0.40f, 0.00f, 0.20f, 1.00f)
}
