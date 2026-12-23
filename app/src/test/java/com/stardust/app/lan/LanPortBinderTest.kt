package com.stardust.app.lan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.BindException

class LanPortBinderTest {
    @Test
    fun bindsFirstPortWhenAvailable() {
        val tried = mutableListOf<Int>()
        val result = LanPortBinder.bindFirstAvailablePort { port ->
            tried += port
            "ok-$port"
        }

        assertEquals(PortBindResult.Bound(8765, "ok-8765"), result)
        assertEquals(listOf(8765), tried)
    }

    @Test
    fun advancesAcrossOccupiedPortsAndWrappedBindExceptions() {
        val tried = mutableListOf<Int>()
        val result = LanPortBinder.bindFirstAvailablePort { port ->
            tried += port
            when (port) {
                8765 -> throw BindException("Address already in use")
                8766 -> throw IllegalStateException("CIO wrapper", BindException("in use"))
                else -> "bound-$port"
            }
        }

        assertEquals(PortBindResult.Bound(8767, "bound-8767"), result)
        assertEquals(listOf(8765, 8766, 8767), tried)
    }

    @Test
    fun returnsExhaustedWhenEntireRangeOccupied() {
        val tried = mutableListOf<Int>()
        val result = LanPortBinder.bindFirstAvailablePort { port ->
            tried += port
            throw BindException("Port $port busy")
        }

        assertTrue(result is PortBindResult.Exhausted)
        val exhausted = result as PortBindResult.Exhausted
        assertEquals(8765..8775, exhausted.portsTried)
        assertEquals((8765..8775).toList(), tried)
        assertTrue(exhausted.message.contains("8765..8775"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rethrowsNonBindExceptionImmediately() {
        LanPortBinder.bindFirstAvailablePort {
            throw IllegalArgumentException("bad config")
        }
    }
}
