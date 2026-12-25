package com.stardust.app.ui.theme.motion

import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * S9.5 tactile fallback table:
 * - tick: SegmentTick only when Compose UI >= 1.8 (compile-time) and API >= 34,
 *   otherwise TextHandleMove;
 * - confirm / reject: Confirm / Reject on API >= 30, otherwise LongPress.
 */
class StardustHapticsTest {

    @Test
    fun composeUiCapability_isCompileTimeTrue_forTheResolvedBom() {
        assertTrue(StardustHaptics.COMPOSE_UI_PROVIDES_SEGMENT_TICK)
        assertEquals(8, StardustHaptics.SEGMENT_TICK_MIN_COMPOSE_UI_MINOR)
        assertEquals(34, StardustHaptics.SEGMENT_TICK_MIN_API)
        assertEquals(30, StardustHaptics.CONFIRM_REJECT_MIN_API)
    }

    @Test
    fun tick_usesSegmentTick_fromApi34_upToCurrentPlatform() {
        assertEquals(HapticFeedbackType.SegmentTick, StardustHaptics.tick(apiLevel = 34))
        assertEquals(HapticFeedbackType.SegmentTick, StardustHaptics.tick(apiLevel = 35))
        assertEquals(HapticFeedbackType.SegmentTick, StardustHaptics.tick(apiLevel = 36))
    }

    @Test
    fun tick_fallsBackToTextHandleMove_belowApi34() {
        for (api in listOf(26, 30, 33)) {
            assertEquals(
                "API $api must fall back to TextHandleMove",
                HapticFeedbackType.TextHandleMove,
                StardustHaptics.tick(apiLevel = api),
            )
        }
    }

    @Test
    fun confirm_usesConfirm_fromApi30_andLongPressBelow() {
        assertEquals(HapticFeedbackType.LongPress, StardustHaptics.confirm(apiLevel = 29))
        assertEquals(HapticFeedbackType.Confirm, StardustHaptics.confirm(apiLevel = 30))
        assertEquals(HapticFeedbackType.Confirm, StardustHaptics.confirm(apiLevel = 34))
    }

    @Test
    fun reject_usesReject_fromApi30_andLongPressBelow() {
        assertEquals(HapticFeedbackType.LongPress, StardustHaptics.reject(apiLevel = 29))
        assertEquals(HapticFeedbackType.Reject, StardustHaptics.reject(apiLevel = 30))
        assertEquals(HapticFeedbackType.Reject, StardustHaptics.reject(apiLevel = 33))
    }

    @Test
    fun tickConfirmAndReject_areDistinctPrimitives() {
        assertEquals(HapticFeedbackType.SegmentTick, StardustHaptics.tick(apiLevel = 34))
        assertEquals(HapticFeedbackType.Confirm, StardustHaptics.confirm(apiLevel = 30))
        assertEquals(HapticFeedbackType.Reject, StardustHaptics.reject(apiLevel = 30))
        assertTrue(
            HapticFeedbackType.SegmentTick != HapticFeedbackType.Confirm &&
                HapticFeedbackType.Confirm != HapticFeedbackType.Reject &&
                HapticFeedbackType.SegmentTick != HapticFeedbackType.Reject,
        )
    }
}
