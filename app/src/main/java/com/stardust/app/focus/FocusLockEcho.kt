package com.stardust.app.focus

/**
 * Pure derivation of the focus screen's `LOCKED` echo from the real system
 * lock-task state and the controller phase.
 *
 * - ACTIVE owns the screen pin; ESCAPE_CONFIRM keeps it until the user decides.
 * - METEOR / ENDING / SUMMARY and every non-session phase never report LOCKED:
 *   once the countdown ends (or the user confirms ending), the session is over,
 *   so a stale `Activity.isInLockTaskMode()` readback must not leak into the UI.
 */
internal object FocusLockEcho {
    fun wantsLock(phase: FocusPhase): Boolean =
        phase == FocusPhase.ACTIVE || phase == FocusPhase.ESCAPE_CONFIRM

    fun echo(phase: FocusPhase, systemInLockTask: Boolean): Boolean =
        wantsLock(phase) && systemInLockTask

    fun shouldStop(phase: FocusPhase): Boolean = when (phase) {
        FocusPhase.METEOR, FocusPhase.ENDING, FocusPhase.SUMMARY -> true
        else -> false
    }
}
