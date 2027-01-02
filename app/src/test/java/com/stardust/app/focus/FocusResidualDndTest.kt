package com.stardust.app.focus

import com.stardust.app.data.local.entity.FocusSessionEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression coverage for DND residue after leaving focus:
 * a snapshot left behind by an earlier session must be returned on exit even
 * when the new session never acquired ownership of the interruption filter.
 */
class FocusResidualDndTest {

    private class InMemoryStore : FocusPrefsStore {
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

    private class Gateway(initialFilter: Int, var access: Boolean = true) : InterruptionFilterGateway {
        var filter: Int = initialFilter
            private set
        override fun isNotificationPolicyAccessGranted(): Boolean = access
        override fun currentInterruptionFilter(): Int = filter
        override fun setInterruptionFilter(filter: Int): Boolean {
            if (!access) return false
            this.filter = filter
            return true
        }
    }

    private fun newController(
        store: InMemoryStore,
        manager: FocusDndManager,
        sessionId: String,
        records: MutableList<FocusSessionEntity>,
        now: () -> Long,
    ): FocusSessionController = FocusSessionController(
        dndManager = manager,
        sessionPrefs = FocusSessionPrefs(store),
        sessionIdFactory = { sessionId },
        elapsedRealtime = now,
        wallClock = { 50_000L },
        airplaneModeOn = { true },
        loadCategory = { null },
        loadFocusRecord = { id -> records.firstOrNull { it.id == id } },
        insertFocusRecord = { records += it },
    )

    @Test
    fun residualFromOlderSession_isReturnedOnExit_evenIfNewSessionNeverOwnedDnd() = runBlocking {
        val store = InMemoryStore()
        val dndPrefs = FocusDndPrefs(store)
        // Older session took DND down to NONE but its restore never completed.
        dndPrefs.capture("old-session", FocusInterruption.FILTER_PRIORITY, appliedByUs = true)
        assertEquals(FocusInterruption.FILTER_PRIORITY, dndPrefs.snapshot()?.originalInterruptionFilter)
        assertTrue(dndPrefs.hasAnySnapshotData())

        val gateway = Gateway(FocusInterruption.FILTER_NONE, access = false)
        val manager = FocusDndManager(dndPrefs, gateway)
        val records = mutableListOf<FocusSessionEntity>()
        var now = 1_000L
        val controller = newController(store, manager, "new-session", records) { now }

        controller.openSetup()
        controller.continueToPreflight()
        controller.beginFocus()
        assertEquals(FocusPhase.ACTIVE, controller.state.value.phase)
        assertFalse(controller.state.value.active!!.dndTakenOver)
        assertEquals("old-session", dndPrefs.snapshot()?.sessionId)
        assertEquals(FocusInterruption.FILTER_NONE, gateway.filter)

        // User grants DND access; the session ends early and must hand DND back.
        gateway.access = true
        now += 60_000L
        controller.requestEscapeConfirm()
        assertEquals(FocusPhase.ESCAPE_CONFIRM, controller.state.value.phase)
        controller.confirmEndEarly()

        val summary = controller.state.value.summary!!
        assertEquals(FocusPhase.SUMMARY, controller.state.value.phase)
        assertFalse(summary.dndRestorePending)
        assertEquals(FocusInterruption.FILTER_PRIORITY, gateway.filter)
        assertFalse(dndPrefs.hasAnySnapshotData())
        assertNull(dndPrefs.snapshot())
        assertEquals(1, records.size)
        assertFalse(FocusSessionPrefs(store).hasActiveFlag())
    }

    @Test
    fun pendingRestore_reconcilesWhenSummaryIsDismissedAfterAccessIsGranted() = runBlocking {
        val store = InMemoryStore()
        val dndPrefs = FocusDndPrefs(store)
        dndPrefs.capture("old-session", FocusInterruption.FILTER_ALL, appliedByUs = true)
        val gateway = Gateway(FocusInterruption.FILTER_NONE, access = false)
        val manager = FocusDndManager(dndPrefs, gateway)
        val records = mutableListOf<FocusSessionEntity>()
        var now = 1_000L
        val controller = newController(store, manager, "new-session", records) { now }

        controller.openSetup()
        controller.continueToPreflight()
        controller.beginFocus()
        now += 60_000L
        controller.requestEscapeConfirm()
        controller.confirmEndEarly()
        assertEquals(FocusPhase.SUMMARY, controller.state.value.phase)
        assertTrue(controller.state.value.summary!!.dndRestorePending)
        assertEquals(FocusInterruption.FILTER_NONE, gateway.filter)

        gateway.access = true
        controller.dismissSummary()
        assertEquals(FocusPhase.IDLE, controller.state.value.phase)
        assertEquals(FocusInterruption.FILTER_ALL, gateway.filter)
        assertFalse(dndPrefs.hasAnySnapshotData())
    }

    @Test
    fun freshSessionWithAccess_appliesAndRestoresDndCleanly() = runBlocking {
        val store = InMemoryStore()
        val dndPrefs = FocusDndPrefs(store)
        val gateway = Gateway(FocusInterruption.FILTER_PRIORITY, access = true)
        val manager = FocusDndManager(dndPrefs, gateway)
        val records = mutableListOf<FocusSessionEntity>()
        var now = 1_000L
        val controller = newController(store, manager, "s-1", records) { now }

        controller.openSetup()
        controller.continueToPreflight()
        controller.beginFocus()
        assertTrue(controller.state.value.active!!.dndTakenOver)
        assertEquals(FocusInterruption.FILTER_NONE, gateway.filter)
        assertEquals("s-1", dndPrefs.snapshot()?.sessionId)

        now += 25 * 60_000L
        controller.tick()
        assertEquals(FocusPhase.METEOR, controller.state.value.phase)
        controller.finishAfterMeteor()
        assertEquals(FocusPhase.SUMMARY, controller.state.value.phase)
        assertFalse(controller.state.value.summary!!.dndRestorePending)
        assertTrue(controller.state.value.summary!!.completed)
        assertEquals(FocusInterruption.FILTER_PRIORITY, gateway.filter)
        assertFalse(dndPrefs.hasAnySnapshotData())
    }
}
