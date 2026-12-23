package com.stardust.app.lan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class LanSecurityTest {
    private val validator = LanOriginValidator("192.168.1.23", 8765)

    @Test
    fun hostValidationAllowsExactIpAndPortAndBlocksRebinding() {
        assertTrue(validator.validateHost("192.168.1.23:8765"))
        assertFalse(validator.validateHost(null))
        assertFalse(validator.validateHost(""))
        assertFalse(validator.validateHost("192.168.1.23"))
        assertFalse(validator.validateHost("192.168.1.23:8766"))
        assertFalse(validator.validateHost("localhost:8765"))
        assertFalse(validator.validateHost("127.0.0.1:8765"))
        assertFalse(validator.validateHost("evil.example:8765"))
        assertFalse(validator.validateHost("192.168.1.23:8765@evil.example"))
        assertFalse(validator.validateHost("192.168.1.23:8765/path"))
    }

    @Test
    fun originValidationBlocksNullCrossOriginAndOriginlessWrites() {
        assertTrue(validator.validateOrigin("http://192.168.1.23:8765", null, isStateChanging = true))
        assertTrue(validator.validateOrigin(null, "http://192.168.1.23:8765/index.html", isStateChanging = true))
        assertTrue(validator.validateOrigin(null, null, isStateChanging = false))

        assertFalse(validator.validateOrigin("null", null, isStateChanging = false))
        assertFalse(validator.validateOrigin("http://evil.example", null, isStateChanging = false))
        assertFalse(validator.validateOrigin("http://192.168.1.23:8766", null, isStateChanging = true))
        assertFalse(validator.validateOrigin("https://192.168.1.23:8765", null, isStateChanging = true))
        assertFalse(validator.validateOrigin("http://192.168.1.23:8765/sub", null, isStateChanging = true))
        assertFalse(validator.validateOrigin(null, "http://evil.example/page", isStateChanging = false))
        assertFalse(validator.validateOrigin(null, null, isStateChanging = true))
    }

    @Test
    fun oneTimePinCreatesSingleSessionUntilResetAndResetKillsAllSse() {
        var now = 1_000L
        val hub = LanSseHub()
        val auth = LanAuthManager(sseHub = hub, oneTimePin = true, nowMillis = { now })

        val oldPin = auth.currentPin
        val firstLogin = auth.exchangePin(oldPin)
        assertTrue(firstLogin is LanAuthResult.Success)
        val session = (firstLogin as LanAuthResult.Success).session
        assertNotNull(auth.validateSession(session.token))

        // Second use of the same one-time PIN is rejected while existing session stays active.
        assertEquals(LanAuthResult.PinAlreadyConsumed, auth.exchangePin(oldPin))
        assertNotNull(auth.validateSession(session.token))

        val closedCount = AtomicInteger(0)
        hub.register(
            sessionToken = session.token,
            pinGeneration = session.pinGeneration,
            send = { _, _ -> true },
            close = { closedCount.incrementAndGet() },
        )
        hub.register(
            sessionToken = "other-session",
            pinGeneration = session.pinGeneration,
            send = { _, _ -> true },
            close = { closedCount.incrementAndGet() },
        )
        assertEquals(2, hub.activeCount)

        // Resetting PIN revokes every existing session and disconnects every active SSE stream immediately.
        val newPin = auth.resetPin()
        assertNull(auth.validateSession(session.token))
        assertEquals(0, auth.activeSessionCount)
        assertEquals(0, hub.activeCount)
        assertEquals(2, closedCount.get())
        assertEquals(2L, auth.pinGeneration)
        if (newPin != oldPin) {
            assertEquals(LanAuthResult.InvalidPin, auth.exchangePin(oldPin))
        }
        assertTrue(auth.exchangePin(newPin) is LanAuthResult.Success)
    }

    @Test
    fun expiredSessionsAreClearedAndRepeatedWrongPinsRateLimit() {
        var now = 10_000L
        val auth = LanAuthManager(
            oneTimePin = false,
            nowMillis = { now },
            sessionTtlMillis = 5_000L,
            maxFailedAttempts = 3,
            lockoutMillis = 10_000L,
        )

        val login = auth.exchangePin(auth.currentPin) as LanAuthResult.Success
        assertNotNull(auth.validateSession(login.session.token))

        now += 5_001L
        assertNull(auth.validateSession(login.session.token))
        assertEquals(0, auth.activeSessionCount)

        val wrongPin = if (auth.currentPin == "000000") "111111" else "000000"
        assertEquals(LanAuthResult.InvalidPin, auth.exchangePin(wrongPin))
        assertEquals(LanAuthResult.InvalidPin, auth.exchangePin(wrongPin))
        val locked = auth.exchangePin(wrongPin)
        assertTrue(locked is LanAuthResult.RateLimited)
        assertTrue(auth.exchangePin(auth.currentPin) is LanAuthResult.RateLimited)

        now += 10_000L
        val unlocked = auth.exchangePin(auth.currentPin)
        assertTrue(unlocked is LanAuthResult.Success)
        assertNotEquals(login.session.token, (unlocked as LanAuthResult.Success).session.token)
    }

    @Test
    fun logoutRevokesOnlyMatchingSessionAndItsSse() {
        val hub = LanSseHub()
        val auth = LanAuthManager(sseHub = hub, oneTimePin = false)
        val s1 = (auth.exchangePin(auth.currentPin) as LanAuthResult.Success).session
        val s2 = (auth.exchangePin(auth.currentPin) as LanAuthResult.Success).session

        val closed = mutableListOf<String>()
        hub.register(s1.token, s1.pinGeneration, send = { _, _ -> true }, close = { closed += "s1" })
        hub.register(s2.token, s2.pinGeneration, send = { _, _ -> true }, close = { closed += "s2" })

        assertTrue(auth.revokeSession(s1.token))
        assertNull(auth.validateSession(s1.token))
        assertNotNull(auth.validateSession(s2.token))
        assertEquals(listOf("s1"), closed)
        assertEquals(1, hub.activeCount)
    }

    @Test
    fun atomicSseRegistrationRejectsRevokedSessionAndTracksValidOne() {
        val hub = LanSseHub()
        val auth = LanAuthManager(sseHub = hub, oneTimePin = false)
        val session = (auth.exchangePin(auth.currentPin) as LanAuthResult.Success).session

        val closed = AtomicInteger(0)
        val registered = auth.registerSseIfValid(
            token = session.token,
            send = { _, _ -> true },
            close = { closed.incrementAndGet() },
        )
        assertNotNull(registered)
        assertEquals(1, hub.activeCount)

        auth.resetPin()
        assertEquals(1, closed.get())
        assertEquals(0, hub.activeCount)

        val rejectedAfterReset = auth.registerSseIfValid(
            token = session.token,
            send = { _, _ -> true },
            close = { closed.incrementAndGet() },
        )
        assertNull(rejectedAfterReset)
        assertEquals(0, hub.activeCount)
    }
}
