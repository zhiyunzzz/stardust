package com.stardust.app.focus

/**
 * Read-only micro status for the active focus stage. LOCKED reflects the real
 * system lock-task state; DND reflects only a takeover that this focus session
 * actually owns. Neither flag is inferred from the other.
 */
internal object FocusStatusIndicator {
    private const val LOCKED = "LOCKED"
    private const val DND = "DND"
    private const val SEPARATOR = " · "

    fun text(lockTaskActive: Boolean, dndTakenOver: Boolean): String = when {
        lockTaskActive && dndTakenOver -> LOCKED + SEPARATOR + DND
        lockTaskActive -> LOCKED
        dndTakenOver -> DND
        else -> ""
    }
}
