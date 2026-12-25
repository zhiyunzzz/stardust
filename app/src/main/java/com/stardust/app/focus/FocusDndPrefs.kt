package com.stardust.app.focus

/** Interruption filter constants mirroring [android.app.NotificationManager]. */
object FocusInterruption {
    const val FILTER_ALL = 1
    const val FILTER_PRIORITY = 2
    const val FILTER_NONE = 3
    const val FILTER_ALARMS = 4
}

/**
 * Small persistence seam so the DND snapshot state machine is pure JVM
 * testable. Production uses one SharedPreferences file; tests use a map.
 */
interface FocusPrefsStore {
    fun readString(key: String): String?
    fun readInt(key: String): Int?
    fun readLong(key: String): Long?
    fun readBoolean(key: String): Boolean?

    /**
     * Applies all pairs atomically; a `null` value removes the key.
     * Returns true only after the change is durable.
     */
    fun edit(block: (MutableMap<String, Any?>) -> Unit): Boolean
}

data class FocusDndSnapshot(
    val sessionId: String,
    val originalInterruptionFilter: Int,
    val dndAppliedByUs: Boolean,
)

/**
 * DND ownership ledger. Capture is deliberately append-only: once a snapshot
 * exists, neither its original filter nor its owning session can be replaced.
 * Only [clearSnapshot] (called after a verified restore) removes it.
 */
class FocusDndPrefs(private val store: FocusPrefsStore) {
    fun snapshot(): FocusDndSnapshot? {
        val sessionId = store.readString(KEY_SESSION_ID) ?: return null
        val original = store.readInt(KEY_ORIGINAL_FILTER) ?: return null
        return FocusDndSnapshot(
            sessionId = sessionId,
            originalInterruptionFilter = original,
            dndAppliedByUs = store.readBoolean(KEY_APPLIED_BY_US) ?: false,
        )
    }

    fun hasAnySnapshotData(): Boolean =
        store.readString(KEY_SESSION_ID) != null ||
            store.readInt(KEY_ORIGINAL_FILTER) != null ||
            store.readBoolean(KEY_APPLIED_BY_US) != null

    /**
     * Captures the original filter only when no snapshot exists. Returns the
     * existing snapshot unchanged (or null for partial/corrupt residue, which
     * callers must also refuse to overwrite).
     */
    fun capture(
        sessionId: String,
        originalInterruptionFilter: Int,
        appliedByUs: Boolean = false,
    ): FocusDndSnapshot? {
        snapshot()?.let { return it }
        if (hasAnySnapshotData()) return null
        val captured = FocusDndSnapshot(sessionId, originalInterruptionFilter, appliedByUs)
        if (!write(captured)) return null
        return snapshot()
    }

    /** Marks ownership without touching the original filter or session id. */
    fun markAppliedByUs(applied: Boolean, sessionId: String): Boolean {
        val current = snapshot() ?: return false
        if (current.sessionId != sessionId) return false
        val updated = current.copy(dndAppliedByUs = applied)
        if (updated == current) return true
        return write(updated)
    }

    fun clearSnapshot(): Boolean {
        val cleared = store.edit { map ->
            map[KEY_SESSION_ID] = null
            map[KEY_ORIGINAL_FILTER] = null
            map[KEY_APPLIED_BY_US] = null
        }
        return cleared && !hasAnySnapshotData()
    }

    private fun write(snapshot: FocusDndSnapshot): Boolean {
        val committed = store.edit { map ->
            map[KEY_SESSION_ID] = snapshot.sessionId
            map[KEY_ORIGINAL_FILTER] = snapshot.originalInterruptionFilter
            map[KEY_APPLIED_BY_US] = snapshot.dndAppliedByUs
        }
        return committed && snapshot() == snapshot
    }

    private companion object {
        const val KEY_SESSION_ID = "focus_dnd_active_session_id"
        const val KEY_ORIGINAL_FILTER = "focus_dnd_original_interruption_filter"
        const val KEY_APPLIED_BY_US = "focus_dnd_applied_by_us"
    }
}

data class FocusPersistedSession(
    val sessionId: String,
    val startedAtElapsed: Long,
    val startedAtWallClock: Long,
    val plannedMinutes: Int,
    val focusCategoryId: String?,
    val nightVision: Boolean,
    val airplaneModeAtStart: Boolean,
    val starsCreatedCount: Int,
)

/** Persists the live session so process death cannot strand lock task/DND. */
class FocusSessionPrefs(private val store: FocusPrefsStore) {
    fun hasActiveFlag(): Boolean = store.readBoolean(KEY_ACTIVE) == true

    fun load(): FocusPersistedSession? {
        if (!hasActiveFlag()) return null
        val sessionId = store.readString(KEY_SESSION_ID) ?: return null
        val startedElapsed = store.readLong(KEY_STARTED_ELAPSED) ?: return null
        val startedWall = store.readLong(KEY_STARTED_WALL) ?: return null
        val planned = store.readInt(KEY_PLANNED_MINUTES) ?: return null
        if (!FocusDurations.isValidSelection(planned)) return null
        return FocusPersistedSession(
            sessionId = sessionId,
            startedAtElapsed = startedElapsed,
            startedAtWallClock = startedWall,
            plannedMinutes = planned,
            focusCategoryId = store.readString(KEY_CATEGORY_ID),
            nightVision = store.readBoolean(KEY_NIGHT_VISION) ?: false,
            airplaneModeAtStart = store.readBoolean(KEY_AIRPLANE_AT_START) ?: false,
            starsCreatedCount = (store.readInt(KEY_STARS_CREATED) ?: 0).coerceAtLeast(0),
        )
    }

    fun save(session: FocusPersistedSession): Boolean {
        val saved = store.edit { map ->
            map[KEY_ACTIVE] = true
            map[KEY_SESSION_ID] = session.sessionId
            map[KEY_STARTED_ELAPSED] = session.startedAtElapsed
            map[KEY_STARTED_WALL] = session.startedAtWallClock
            map[KEY_PLANNED_MINUTES] = session.plannedMinutes
            map[KEY_CATEGORY_ID] = session.focusCategoryId
            map[KEY_NIGHT_VISION] = session.nightVision
            map[KEY_AIRPLANE_AT_START] = session.airplaneModeAtStart
            map[KEY_STARS_CREATED] = session.starsCreatedCount
        }
        return saved && load() == session
    }

    /** Clears only active-session keys; the DND snapshot has its own ledger. */
    fun clear(): Boolean {
        val cleared = store.edit { map ->
            map[KEY_ACTIVE] = false
            map.remove(KEY_SESSION_ID)
            map.remove(KEY_STARTED_ELAPSED)
            map.remove(KEY_STARTED_WALL)
            map.remove(KEY_PLANNED_MINUTES)
            map.remove(KEY_CATEGORY_ID)
            map.remove(KEY_NIGHT_VISION)
            map.remove(KEY_AIRPLANE_AT_START)
            map.remove(KEY_STARS_CREATED)
        }
        return cleared && !hasActiveFlag() && store.readString(KEY_SESSION_ID) == null
    }

    private companion object {
        const val KEY_ACTIVE = "focus_active_session"
        const val KEY_SESSION_ID = "focus_session_id"
        const val KEY_STARTED_ELAPSED = "focus_started_elapsed"
        const val KEY_STARTED_WALL = "focus_started_wall"
        const val KEY_PLANNED_MINUTES = "focus_planned_minutes"
        const val KEY_CATEGORY_ID = "focus_category_id"
        const val KEY_NIGHT_VISION = "focus_night_vision"
        const val KEY_AIRPLANE_AT_START = "focus_airplane_at_start"
        const val KEY_STARS_CREATED = "focus_stars_created"
    }
}

object FocusDurations {
    const val MIN_MINUTES = 5
    const val MAX_MINUTES = 180
    const val DEFAULT_MINUTES = 25
    /**
     * Room / prefs sentinel for the unlimited mode. The `focus_sessions`
     * schema is untouched: unlimited sessions persist `plannedMinutes = 0`
     * (already a valid non-negative value for export/import) and store the
     * real elapsed minutes in `actualMinutes`.
     */
    const val UNLIMITED_MINUTES = 0
    val presets = listOf(15, 25, 45, 60)

    fun isUnlimited(minutes: Int): Boolean = minutes == UNLIMITED_MINUTES

    fun isValidSelection(minutes: Int): Boolean =
        isUnlimited(minutes) || minutes in MIN_MINUTES..MAX_MINUTES

    fun clampMinutes(minutes: Int): Int =
        if (isUnlimited(minutes)) UNLIMITED_MINUTES else minutes.coerceIn(MIN_MINUTES, MAX_MINUTES)

    fun label(minutes: Int): String =
        if (isUnlimited(minutes)) "无限制" else "$minutes 分钟"
}

interface InterruptionFilterGateway {
    fun isNotificationPolicyAccessGranted(): Boolean
    fun currentInterruptionFilter(): Int
    fun setInterruptionFilter(filter: Int): Boolean
}

sealed interface FocusDndApplyResult {
    data class Applied(val snapshot: FocusDndSnapshot) : FocusDndApplyResult
    data class AlreadyApplied(val snapshot: FocusDndSnapshot) : FocusDndApplyResult
    data object NoAccess : FocusDndApplyResult
    data class StaleSnapshot(val snapshot: FocusDndSnapshot) : FocusDndApplyResult
    data object Failed : FocusDndApplyResult
}

enum class FocusDndDeferredReason { NO_ACCESS, APPLY_FAILED }

sealed interface FocusDndRestoreResult {
    data class Restored(val snapshot: FocusDndSnapshot) : FocusDndRestoreResult
    data object NothingToRestore : FocusDndRestoreResult
    data class Deferred(
        val snapshot: FocusDndSnapshot,
        val reason: FocusDndDeferredReason,
    ) : FocusDndRestoreResult
    data class SessionMismatch(val snapshot: FocusDndSnapshot) : FocusDndRestoreResult
}

/**
 * Crash-safe DND takeover. Invariants:
 * - policy access is re-checked on every apply/restore call;
 * - the original filter is persisted before the first filter write and is
 *   never overwritten while a snapshot exists;
 * - ownership is persisted before writing the filter, so a crash between the
 *   two steps still restores the original value;
 * - the snapshot is cleared only after the original filter is verified (or
 *   when we never changed the filter).
 */
class FocusDndManager(
    private val prefs: FocusDndPrefs,
    private val gateway: InterruptionFilterGateway,
) {
    fun isPolicyAccessGranted(): Boolean = gateway.isNotificationPolicyAccessGranted()

    fun hasPendingSnapshot(): Boolean = prefs.hasAnySnapshotData()

    fun snapshotForSession(sessionId: String): FocusDndSnapshot? =
        prefs.snapshot()?.takeIf { it.sessionId == sessionId }

    fun applyForSession(sessionId: String): FocusDndApplyResult {
        if (!gateway.isNotificationPolicyAccessGranted()) return FocusDndApplyResult.NoAccess

        val existing = prefs.snapshot()
        if (existing != null) {
            if (existing.sessionId != sessionId) {
                return FocusDndApplyResult.StaleSnapshot(existing)
            }
            if (existing.dndAppliedByUs) return FocusDndApplyResult.AlreadyApplied(existing)
            // Captured while DND was already on: we never owned the filter, so
            // retries must stay unowned instead of claiming and later clearing it.
            if (existing.originalInterruptionFilter == FocusInterruption.FILTER_NONE) {
                return FocusDndApplyResult.AlreadyApplied(existing)
            }
            if (!prefs.markAppliedByUs(true, sessionId)) return FocusDndApplyResult.Failed
            val owned = prefs.snapshot()?.takeIf {
                it.sessionId == sessionId && it.dndAppliedByUs
            } ?: return FocusDndApplyResult.Failed
            return if (applyNoneAndVerify()) {
                FocusDndApplyResult.Applied(owned)
            } else {
                FocusDndApplyResult.Failed
            }
        }
        if (prefs.hasAnySnapshotData()) return FocusDndApplyResult.Failed

        val original = gateway.currentInterruptionFilter()
        val needsTakeover = original != FocusInterruption.FILTER_NONE
        // Original filter and ownership are one durable snapshot, committed
        // before the first system filter write.
        val owned = prefs.capture(sessionId, original, appliedByUs = needsTakeover)
            ?: return FocusDndApplyResult.Failed
        if (owned.sessionId != sessionId) {
            return FocusDndApplyResult.StaleSnapshot(owned)
        }
        if (!needsTakeover) return FocusDndApplyResult.AlreadyApplied(owned)
        if (!owned.dndAppliedByUs) return FocusDndApplyResult.Failed
        return if (applyNoneAndVerify()) {
            FocusDndApplyResult.Applied(owned)
        } else {
            FocusDndApplyResult.Failed
        }
    }

    /** Restores only a snapshot owned by [sessionId]; never touches another's. */
    fun restoreForSession(sessionId: String): FocusDndRestoreResult {
        val snapshot = prefs.snapshot()
        if (snapshot == null) {
            if (prefs.hasAnySnapshotData()) prefs.clearSnapshot()
            return FocusDndRestoreResult.NothingToRestore
        }
        if (snapshot.sessionId != sessionId) {
            return FocusDndRestoreResult.SessionMismatch(snapshot)
        }
        return restoreSnapshot(snapshot)
    }

    /**
     * Cold-start / ON_RESUME repair when no session is active. Keeps the
     * snapshot if policy access is unavailable or restoration cannot be
     * verified, so a later resume retries instead of stranding DND.
     */
    fun reconcileResidual(): FocusDndRestoreResult {
        val snapshot = prefs.snapshot()
        if (snapshot == null) {
            if (prefs.hasAnySnapshotData()) prefs.clearSnapshot()
            return FocusDndRestoreResult.NothingToRestore
        }
        return restoreSnapshot(snapshot)
    }

    private fun restoreSnapshot(snapshot: FocusDndSnapshot): FocusDndRestoreResult {
        val accessGranted = gateway.isNotificationPolicyAccessGranted()
        if (!snapshot.dndAppliedByUs) {
            if (!prefs.clearSnapshot()) {
                return FocusDndRestoreResult.Deferred(
                    snapshot,
                    FocusDndDeferredReason.APPLY_FAILED,
                )
            }
            return FocusDndRestoreResult.Restored(snapshot)
        }
        if (!accessGranted) {
            return FocusDndRestoreResult.Deferred(snapshot, FocusDndDeferredReason.NO_ACCESS)
        }
        val restored = try {
            gateway.setInterruptionFilter(snapshot.originalInterruptionFilter) &&
                gateway.currentInterruptionFilter() == snapshot.originalInterruptionFilter
        } catch (_: SecurityException) {
            false
        }
        if (!restored) {
            return FocusDndRestoreResult.Deferred(snapshot, FocusDndDeferredReason.APPLY_FAILED)
        }
        if (!prefs.clearSnapshot()) {
            return FocusDndRestoreResult.Deferred(snapshot, FocusDndDeferredReason.APPLY_FAILED)
        }
        return FocusDndRestoreResult.Restored(snapshot)
    }

    private fun applyNoneAndVerify(): Boolean = try {
        gateway.setInterruptionFilter(FocusInterruption.FILTER_NONE) &&
            gateway.currentInterruptionFilter() == FocusInterruption.FILTER_NONE
    } catch (_: SecurityException) {
        false
    }
}
