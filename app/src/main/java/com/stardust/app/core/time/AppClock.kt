package com.stardust.app.core.time

/**
 * Wall-clock source used for interaction timestamps and the 30-day dimming
 * window. Injected through [com.stardust.app.AppContainer] so time-dependent
 * logic can be driven by a fake clock in tests.
 */
fun interface AppClock {
    fun nowMillis(): Long

    companion object {
        /** Production wall clock (system time, may be adjusted by the user). */
        val System: AppClock = AppClock { java.lang.System.currentTimeMillis() }
    }
}
