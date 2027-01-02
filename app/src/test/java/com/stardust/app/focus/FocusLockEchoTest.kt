package com.stardust.app.focus

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure JVM tests for the LOCKED echo / screen-pin lifetime boundary. */
class FocusLockEchoTest {
    @Test
    fun activeAndEscapeConfirmOwnThePin() {
        assertTrue(FocusLockEcho.wantsLock(FocusPhase.ACTIVE))
        assertTrue(FocusLockEcho.wantsLock(FocusPhase.ESCAPE_CONFIRM))
    }

    @Test
    fun echoNeverReportsLockedOutsideActiveOrEscapeConfirm() {
        FocusPhase.entries.forEach { phase ->
            val systemLocked = true
            val expected = phase == FocusPhase.ACTIVE || phase == FocusPhase.ESCAPE_CONFIRM
            assertTrue("phase=$phase", FocusLockEcho.echo(phase, systemLocked) == expected)
            assertFalse("phase=$phase system unlocked", FocusLockEcho.echo(phase, false))
        }
    }

    @Test
    fun stopIsRequestedFromMeteorOnward() {
        assertFalse(FocusLockEcho.shouldStop(FocusPhase.SETUP))
        assertFalse(FocusLockEcho.shouldStop(FocusPhase.PREFLIGHT))
        assertFalse(FocusLockEcho.shouldStop(FocusPhase.ACTIVE))
        assertFalse(FocusLockEcho.shouldStop(FocusPhase.ESCAPE_CONFIRM))
        assertTrue(FocusLockEcho.shouldStop(FocusPhase.METEOR))
        assertTrue(FocusLockEcho.shouldStop(FocusPhase.ENDING))
        assertTrue(FocusLockEcho.shouldStop(FocusPhase.SUMMARY))
        assertFalse(FocusLockEcho.shouldStop(FocusPhase.IDLE))
    }
}
