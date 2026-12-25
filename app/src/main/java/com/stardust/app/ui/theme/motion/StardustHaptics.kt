package com.stardust.app.ui.theme.motion

import android.os.Build
import androidx.compose.ui.hapticfeedback.HapticFeedbackType

/**
 * Resolves Stardust's three tactile primitives against the running platform,
 * falling back to API-26-safe types when a richer constant is unavailable.
 *
 * - tick: [HapticFeedbackType.SegmentTick] needs Compose UI >= 1.8 and API >= 34,
 *   otherwise [HapticFeedbackType.TextHandleMove].
 * - confirm: [HapticFeedbackType.Confirm] needs API >= 30, otherwise
 *   [HapticFeedbackType.LongPress].
 * - reject: [HapticFeedbackType.Reject] needs API >= 30, otherwise
 *   [HapticFeedbackType.LongPress].
 *
 * The Compose UI condition is a compile-time fact: this module resolves
 * Compose UI 1.13.1 through the Compose BOM (1.8 introduced SegmentTick), so
 * the constant is always available at runtime and only the API level decides.
 * [apiLevel] is injectable so the fallback table stays unit-testable on the JVM.
 */
object StardustHaptics {

    /** First Compose UI minor line that ships [HapticFeedbackType.SegmentTick]. */
    const val SEGMENT_TICK_MIN_COMPOSE_UI_MINOR = 8

    /** First platform API with a real segment-tick constant. */
    const val SEGMENT_TICK_MIN_API = 34

    /** First platform API with real confirm / reject constants. */
    const val CONFIRM_REJECT_MIN_API = 30

    /** Compile-time capability: Compose UI 1.13.1 >= 1.8 provides SegmentTick. */
    const val COMPOSE_UI_PROVIDES_SEGMENT_TICK = true

    fun tick(apiLevel: Int = Build.VERSION.SDK_INT): HapticFeedbackType =
        if (COMPOSE_UI_PROVIDES_SEGMENT_TICK && apiLevel >= SEGMENT_TICK_MIN_API) {
            HapticFeedbackType.SegmentTick
        } else {
            HapticFeedbackType.TextHandleMove
        }

    fun confirm(apiLevel: Int = Build.VERSION.SDK_INT): HapticFeedbackType =
        if (apiLevel >= CONFIRM_REJECT_MIN_API) {
            HapticFeedbackType.Confirm
        } else {
            HapticFeedbackType.LongPress
        }

    fun reject(apiLevel: Int = Build.VERSION.SDK_INT): HapticFeedbackType =
        if (apiLevel >= CONFIRM_REJECT_MIN_API) {
            HapticFeedbackType.Reject
        } else {
            HapticFeedbackType.LongPress
        }
}
