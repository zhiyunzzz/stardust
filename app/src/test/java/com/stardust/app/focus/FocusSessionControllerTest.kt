package com.stardust.app.focus

import com.stardust.app.data.local.entity.FocusSessionEntity
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure JVM tests for the cancellation-safe Focus settlement boundary. */
class FocusSessionControllerTest {

    @Test
    fun confirmEndEarly_survivesCallerCancellationAndConcurrentResume() = runBlocking {
        val store = InMemoryFocusStore()
        val dndPrefs = FocusDndPrefs(store)
        val gateway = TestGateway(FocusInterruption.FILTER_PRIORITY)
        val dndManager = FocusDndManager(dndPrefs, gateway)
        val sessionPrefs = FocusSessionPrefs(store)
        var now = 1_000L
        val inserted = mutableListOf<FocusSessionEntity>()
        val insertCalls = AtomicInteger(0)
        val insertStarted = CompletableDeferred<Unit>()
        val releaseInsert = CompletableDeferred<Unit>()
        val controller = FocusSessionController(
            dndManager = dndManager,
            sessionPrefs = sessionPrefs,
            sessionIdFactory = { "session-1" },
            elapsedRealtime = { now },
            wallClock = { 50_000L + (now - 1_000L) },
            airplaneModeOn = { true },
            loadCategory = { null },
            loadFocusRecord = { id -> inserted.firstOrNull { it.id == id } },
            insertFocusRecord = { session ->
                insertCalls.incrementAndGet()
                insertStarted.complete(Unit)
                releaseInsert.await()
                inserted += session
            },
        )

        controller.openSetup()
        controller.continueToPreflight()
        controller.beginFocus()
        assertEquals(FocusPhase.ACTIVE, controller.state.value.phase)
        assertEquals(FocusInterruption.FILTER_NONE, gateway.filter)
        assertEquals("session-1", dndPrefs.snapshot()?.sessionId)
        assertTrue(sessionPrefs.hasActiveFlag())

        now += 66_000L
        controller.requestEscapeConfirm()
        val initiatorScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val initiator = initiatorScope.launch { controller.confirmEndEarly() }
        withTimeout(5_000L) { insertStarted.await() }
        assertEquals(FocusPhase.ENDING, controller.state.value.phase)

        // ENDING removes the escape overlay, which cancels its coroutine scope.
        initiator.cancel()
        val resumeScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val resume = resumeScope.launch { controller.resumeEnding() }
        yield()
        assertEquals(FocusPhase.ENDING, controller.state.value.phase)

        releaseInsert.complete(Unit)
        withTimeout(5_000L) { initiator.join() }
        withTimeout(5_000L) { resume.join() }

        val state = controller.state.value
        assertEquals(FocusPhase.SUMMARY, state.phase)
        val summary = state.summary!!
        assertEquals("session-1", summary.sessionId)
        assertEquals(1, summary.actualMinutes)
        assertFalse(summary.completed)
        assertTrue(summary.recordSaved)
        assertFalse(summary.dndRestorePending)
        assertEquals(1, insertCalls.get())
        assertEquals(1, inserted.size)
        assertEquals("session-1", inserted.single().id)
        assertFalse(sessionPrefs.hasActiveFlag())
        assertFalse(dndPrefs.hasAnySnapshotData())
        assertEquals(FocusInterruption.FILTER_PRIORITY, gateway.filter)

        controller.resumeEnding()
        assertEquals(FocusPhase.SUMMARY, controller.state.value.phase)
        assertEquals(1, insertCalls.get())
        initiatorScope.cancel()
        resumeScope.cancel()
    }

    private class InMemoryFocusStore : FocusPrefsStore {
        private val values = mutableMapOf<String, Any>()

        override fun readString(key: String): String? = values[key] as? String
        override fun readInt(key: String): Int? = values[key] as? Int
        override fun readLong(key: String): Long? = values[key] as? Long
        override fun readBoolean(key: String): Boolean? = values[key] as? Boolean

        override fun edit(block: (MutableMap<String, Any?>) -> Unit): Boolean {
            val changes = mutableMapOf<String, Any?>()
            block(changes)
            for ((key, value) in changes) {
                if (value == null) values.remove(key) else values[key] = value
            }
            return true
        }
    }

    private class TestGateway(initialFilter: Int) : InterruptionFilterGateway {
        var filter: Int = initialFilter
            private set

        override fun isNotificationPolicyAccessGranted(): Boolean = true
        override fun currentInterruptionFilter(): Int = filter

        override fun setInterruptionFilter(filter: Int): Boolean {
            this.filter = filter
            return true
        }
    }
}
