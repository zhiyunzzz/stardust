package com.stardust.app.focus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * S5 contract tests for the DND ownership ledger and crash-safe restore state
 * machine. Pure JVM: an in-memory preferences store and a scripted gateway.
 */
class FocusDndPrefsTest {

    private val store = InMemoryFocusStore()
    private val prefs = FocusDndPrefs(store)
    private val gateway = FakeGateway(initialFilter = FocusInterruption.FILTER_PRIORITY)
    private val manager = FocusDndManager(prefs, gateway)

    @Test
    fun capture_recordsOriginalFilterWithoutClaimingOwnership() {
        val captured = prefs.capture("session-1", FocusInterruption.FILTER_PRIORITY)

        assertEquals(
            FocusDndSnapshot(
                sessionId = "session-1",
                originalInterruptionFilter = FocusInterruption.FILTER_PRIORITY,
                dndAppliedByUs = false,
            ),
            captured,
        )
        assertEquals(captured, prefs.snapshot())
        assertEquals(3, store.size)
    }

    @Test
    fun capture_neverOverwritesAnExistingSnapshot() {
        val first = prefs.capture("session-1", FocusInterruption.FILTER_PRIORITY)!!
        prefs.markAppliedByUs(true, "session-1")
        val owned = prefs.snapshot()!!

        val second = prefs.capture("session-2", FocusInterruption.FILTER_ALARMS)

        assertEquals(owned, second)
        assertEquals(owned, prefs.snapshot())
        assertEquals("session-1", first.sessionId)
        assertEquals(FocusInterruption.FILTER_PRIORITY, prefs.snapshot()!!.originalInterruptionFilter)
        assertTrue(prefs.snapshot()!!.dndAppliedByUs)
        assertEquals(3, store.size)
    }

    @Test
    fun capture_refusesToOverwritePartialResidue() {
        prefs.capture("session-1", FocusInterruption.FILTER_PRIORITY)
        val ownerKey = store.keys().single { store.readString(it) != null }
        store.remove(ownerKey)

        assertNull(prefs.snapshot())
        assertTrue(prefs.hasAnySnapshotData())

        assertNull(prefs.capture("session-2", FocusInterruption.FILTER_ALARMS))
        assertTrue(prefs.hasAnySnapshotData())
        assertEquals(1, store.keys().count { store.readInt(it) != null })
        assertNull(store.readString(ownerKey))
    }

    @Test
    fun markAppliedByUs_keepsOwnerAndOriginal_andRejectsAnotherSession() {
        prefs.capture("session-1", FocusInterruption.FILTER_PRIORITY)

        assertFalse(prefs.markAppliedByUs(true, "session-2"))
        val untouched = prefs.snapshot()!!
        assertEquals("session-1", untouched.sessionId)
        assertEquals(FocusInterruption.FILTER_PRIORITY, untouched.originalInterruptionFilter)
        assertFalse(untouched.dndAppliedByUs)

        assertTrue(prefs.markAppliedByUs(true, "session-1"))
        assertTrue(prefs.snapshot()!!.dndAppliedByUs)
        assertEquals("session-1", prefs.snapshot()!!.sessionId)
        assertEquals(
            FocusInterruption.FILTER_PRIORITY,
            prefs.snapshot()!!.originalInterruptionFilter,
        )
    }

    @Test
    fun clearSnapshot_removesAllKeys() {
        prefs.capture("session-1", FocusInterruption.FILTER_PRIORITY)
        prefs.markAppliedByUs(true, "session-1")

        prefs.clearSnapshot()

        assertNull(prefs.snapshot())
        assertFalse(prefs.hasAnySnapshotData())
        assertTrue(store.isEmpty())
    }

    @Test
    fun applyForSession_rechecksPolicyAccessBeforeTouchingStateOrFilter() {
        gateway.access = false

        assertEquals(FocusDndApplyResult.NoAccess, manager.applyForSession("session-1"))
        assertEquals(1, gateway.accessChecks)
        assertEquals(0, gateway.setCalls)
        assertFalse(prefs.hasAnySnapshotData())
        assertEquals(FocusInterruption.FILTER_PRIORITY, gateway.filter)

        gateway.access = true
        val applied = manager.applyForSession("session-1") as FocusDndApplyResult.Applied
        assertEquals(2, gateway.accessChecks)
        assertEquals("session-1", applied.snapshot.sessionId)
        assertEquals(FocusInterruption.FILTER_PRIORITY, applied.snapshot.originalInterruptionFilter)
        assertTrue(applied.snapshot.dndAppliedByUs)
        assertEquals(FocusInterruption.FILTER_NONE, gateway.filter)
        assertEquals(listOf(FocusInterruption.FILTER_NONE), gateway.setHistory)
    }

    @Test
    fun applyForSession_neverOverwritesAnotherSessionsSnapshot() {
        manager.applyForSession("session-1") as FocusDndApplyResult.Applied

        val stale = manager.applyForSession("session-2") as FocusDndApplyResult.StaleSnapshot

        assertEquals("session-1", stale.snapshot.sessionId)
        assertEquals(FocusInterruption.FILTER_PRIORITY, stale.snapshot.originalInterruptionFilter)
        assertEquals(FocusInterruption.FILTER_NONE, gateway.filter)
        assertEquals(2, gateway.accessChecks)
        assertEquals(1, gateway.setCalls)
        assertEquals(stale.snapshot, prefs.snapshot())

        val mismatch = manager.restoreForSession("session-2") as FocusDndRestoreResult.SessionMismatch
        assertEquals(stale.snapshot, mismatch.snapshot)
        assertTrue(prefs.hasAnySnapshotData())
        assertEquals(1, gateway.setCalls)

        val restored = manager.restoreForSession("session-1") as FocusDndRestoreResult.Restored
        assertEquals("session-1", restored.snapshot.sessionId)
        assertEquals(FocusInterruption.FILTER_PRIORITY, gateway.filter)
        assertFalse(prefs.hasAnySnapshotData())
    }

    @Test
    fun applyForSession_whenAlreadyDoNotDisturb_recordsUnownedSnapshotWithoutWriting() {
        val quietGateway = FakeGateway(initialFilter = FocusInterruption.FILTER_NONE)
        val quietManager = FocusDndManager(prefs, quietGateway)

        val result = quietManager.applyForSession("session-1") as FocusDndApplyResult.AlreadyApplied

        assertEquals(FocusInterruption.FILTER_NONE, result.snapshot.originalInterruptionFilter)
        assertFalse(result.snapshot.dndAppliedByUs)
        assertEquals(0, quietGateway.setCalls)
        assertTrue(prefs.hasAnySnapshotData())
        val checksAfterApply = quietGateway.accessChecks
        assertEquals(1, checksAfterApply)

        quietGateway.access = false
        val restored = quietManager.restoreForSession("session-1") as FocusDndRestoreResult.Restored
        assertFalse(restored.snapshot.dndAppliedByUs)
        assertEquals(0, quietGateway.setCalls)
        assertEquals(checksAfterApply + 1, quietGateway.accessChecks)
        assertFalse(prefs.hasAnySnapshotData())
    }

    @Test
    fun restoreForSession_rechecksAccessAndKeepsSnapshotUntilVerified() {
        manager.applyForSession("session-1") as FocusDndApplyResult.Applied
        val owned = prefs.snapshot()!!
        val checksBeforeRestore = gateway.accessChecks
        gateway.access = false

        val deferred = manager.restoreForSession("session-1") as FocusDndRestoreResult.Deferred
        assertEquals(FocusDndDeferredReason.NO_ACCESS, deferred.reason)
        assertEquals(checksBeforeRestore + 1, gateway.accessChecks)
        assertEquals(1, gateway.setCalls)
        assertEquals(owned, prefs.snapshot())
        assertEquals(FocusInterruption.FILTER_NONE, gateway.filter)

        gateway.access = true
        gateway.failSet = true
        val failed = manager.restoreForSession("session-1") as FocusDndRestoreResult.Deferred
        assertEquals(FocusDndDeferredReason.APPLY_FAILED, failed.reason)
        assertEquals(checksBeforeRestore + 2, gateway.accessChecks)
        assertEquals(2, gateway.setCalls)
        assertEquals(owned, prefs.snapshot())

        gateway.failSet = false
        val restored = manager.restoreForSession("session-1") as FocusDndRestoreResult.Restored
        assertEquals(owned.sessionId, restored.snapshot.sessionId)
        assertEquals(checksBeforeRestore + 3, gateway.accessChecks)
        assertEquals(FocusInterruption.FILTER_PRIORITY, gateway.filter)
        assertFalse(prefs.hasAnySnapshotData())

        assertEquals(
            FocusDndRestoreResult.NothingToRestore,
            manager.restoreForSession("session-1"),
        )
    }

    @Test
    fun restoreForSession_keepsSnapshotWhenGatewayThrowsSecurityException() {
        manager.applyForSession("session-1") as FocusDndApplyResult.Applied
        gateway.throwOnSet = true

        val result = manager.restoreForSession("session-1") as FocusDndRestoreResult.Deferred

        assertEquals(FocusDndDeferredReason.APPLY_FAILED, result.reason)
        assertTrue(prefs.hasAnySnapshotData())
        assertTrue(prefs.snapshot()!!.dndAppliedByUs)
    }

    @Test
    fun failedApply_keepsSnapshotThenRestoreReturnsOriginalFilter() {
        gateway.failSet = true

        val result = manager.applyForSession("session-1")

        assertEquals(FocusDndApplyResult.Failed, result)
        assertTrue(prefs.hasAnySnapshotData())
        assertTrue(prefs.snapshot()!!.dndAppliedByUs)
        assertEquals(FocusInterruption.FILTER_PRIORITY, gateway.filter)

        gateway.failSet = false
        val restored = manager.restoreForSession("session-1") as FocusDndRestoreResult.Restored
        assertEquals(FocusInterruption.FILTER_PRIORITY, restored.snapshot.originalInterruptionFilter)
        assertEquals(FocusInterruption.FILTER_PRIORITY, gateway.filter)
        assertFalse(prefs.hasAnySnapshotData())
    }

    @Test
    fun reconcileResidual_survivesRestartAndRestoresOnlyOnce() {
        manager.applyForSession("session-1") as FocusDndApplyResult.Applied
        val restarted = FocusDndManager(FocusDndPrefs(store), gateway)

        val restored = restarted.reconcileResidual() as FocusDndRestoreResult.Restored

        assertEquals("session-1", restored.snapshot.sessionId)
        assertEquals(FocusInterruption.FILTER_PRIORITY, gateway.filter)
        assertFalse(restarted.hasPendingSnapshot())
        assertEquals(FocusDndRestoreResult.NothingToRestore, restarted.reconcileResidual())
        assertEquals(2, gateway.setCalls)
    }

    @Test
    fun reconcileResidual_clearsPartialResidueWithoutWritingTheFilter() {
        prefs.capture("session-1", FocusInterruption.FILTER_PRIORITY)
        store.remove(store.keys().single { store.readString(it) != null })
        assertTrue(prefs.hasAnySnapshotData())

        val result = manager.reconcileResidual()

        assertEquals(FocusDndRestoreResult.NothingToRestore, result)
        assertFalse(prefs.hasAnySnapshotData())
        assertEquals(0, gateway.setCalls)
        assertEquals(0, gateway.accessChecks)
    }

    @Test
    fun applyForSession_doesNotWriteFilterWhenOwnershipCommitFails() {
        store.failEdits = true

        val failed = manager.applyForSession("session-1")

        assertEquals(FocusDndApplyResult.Failed, failed)
        assertEquals(0, gateway.setCalls)
        assertEquals(FocusInterruption.FILTER_PRIORITY, gateway.filter)
        assertFalse(prefs.hasAnySnapshotData())

        store.failEdits = false
        val applied = manager.applyForSession("session-1") as FocusDndApplyResult.Applied
        assertEquals("session-1", applied.snapshot.sessionId)
        assertTrue(applied.snapshot.dndAppliedByUs)
        assertEquals(FocusInterruption.FILTER_PRIORITY, applied.snapshot.originalInterruptionFilter)
        assertEquals(1, gateway.setCalls)
        assertEquals(FocusInterruption.FILTER_NONE, gateway.filter)
    }

    @Test
    fun applyForSession_retriesAlreadyDoNotDisturbWithoutClaimingOwnership() {
        val quietGateway = FakeGateway(initialFilter = FocusInterruption.FILTER_NONE)
        val quietManager = FocusDndManager(prefs, quietGateway)
        quietManager.applyForSession("session-1") as FocusDndApplyResult.AlreadyApplied

        val retried = quietManager.applyForSession("session-1") as FocusDndApplyResult.AlreadyApplied

        assertFalse(retried.snapshot.dndAppliedByUs)
        assertEquals(0, quietGateway.setCalls)
        assertEquals(3, store.size)
    }

    @Test
    fun restoreForSession_keepsSnapshotWhenOwnershipClearFails() {
        manager.applyForSession("session-1") as FocusDndApplyResult.Applied
        store.failEdits = true

        val deferred = manager.restoreForSession("session-1") as FocusDndRestoreResult.Deferred

        assertEquals(FocusDndDeferredReason.APPLY_FAILED, deferred.reason)
        assertEquals(FocusInterruption.FILTER_PRIORITY, gateway.filter)
        assertTrue(prefs.snapshot()!!.dndAppliedByUs)

        store.failEdits = false
        val restored = manager.restoreForSession("session-1") as FocusDndRestoreResult.Restored
        assertEquals(FocusInterruption.FILTER_PRIORITY, restored.snapshot.originalInterruptionFilter)
        assertFalse(prefs.hasAnySnapshotData())
    }

    private class InMemoryFocusStore : FocusPrefsStore {
        private val values = mutableMapOf<String, Any>()

        var failEdits: Boolean = false
        val size: Int get() = values.size
        fun isEmpty(): Boolean = values.isEmpty()
        fun keys(): Set<String> = values.keys.toSet()
        fun remove(key: String) {
            values.remove(key)
        }

        override fun readString(key: String): String? = values[key] as? String
        override fun readInt(key: String): Int? = values[key] as? Int
        override fun readLong(key: String): Long? = values[key] as? Long
        override fun readBoolean(key: String): Boolean? = values[key] as? Boolean

        override fun edit(block: (MutableMap<String, Any?>) -> Unit): Boolean {
            if (failEdits) return false
            val changes = mutableMapOf<String, Any?>()
            block(changes)
            for ((key, value) in changes) {
                if (value == null) values.remove(key) else values[key] = value
            }
            return true
        }
    }

    private class FakeGateway(initialFilter: Int) : InterruptionFilterGateway {
        var access: Boolean = true
        var filter: Int = initialFilter
        var accessChecks: Int = 0
            private set
        var setCalls: Int = 0
            private set
        var failSet: Boolean = false
        var throwOnSet: Boolean = false
        val setHistory = mutableListOf<Int>()

        override fun isNotificationPolicyAccessGranted(): Boolean {
            accessChecks++
            return access
        }

        override fun currentInterruptionFilter(): Int = filter

        override fun setInterruptionFilter(filter: Int): Boolean {
            setCalls++
            setHistory += filter
            if (throwOnSet || !access) throw SecurityException("policy access denied")
            if (!failSet) this.filter = filter
            return true
        }
    }
}
