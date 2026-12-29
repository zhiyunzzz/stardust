package com.stardust.app.focus

import org.junit.Assert.assertEquals
import org.junit.Test

class FocusStatusIndicatorTest {
    @Test
    fun text_isEmpty_whenNeitherStatusIsActive() {
        assertEquals("", FocusStatusIndicator.text(lockTaskActive = false, dndTakenOver = false))
    }

    @Test
    fun text_showsOnlyLocked_forScreenPinning() {
        assertEquals("LOCKED", FocusStatusIndicator.text(lockTaskActive = true, dndTakenOver = false))
    }

    @Test
    fun text_showsOnlyDnd_forOwnedDndTakeover() {
        assertEquals("DND", FocusStatusIndicator.text(lockTaskActive = false, dndTakenOver = true))
    }

    @Test
    fun text_showsBothInFixedOrder_withoutTyingTheFlags() {
        assertEquals(
            "LOCKED · DND",
            FocusStatusIndicator.text(lockTaskActive = true, dndTakenOver = true),
        )
    }
}
