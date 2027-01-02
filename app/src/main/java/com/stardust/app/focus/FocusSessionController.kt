package com.stardust.app.focus

import com.stardust.app.data.local.entity.CategoryEntity
import com.stardust.app.data.local.entity.FocusSessionEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class FocusPhase {
    IDLE,
    SETUP,
    PREFLIGHT,
    ACTIVE,
    ESCAPE_CONFIRM,
    METEOR,
    ENDING,
    SUMMARY,
}

data class FocusDraft(
    val plannedMinutes: Int = FocusDurations.DEFAULT_MINUTES,
    val categoryId: String? = null,
    val nightVision: Boolean = false,
)

data class FocusPreflightInfo(
    val airplaneModeOn: Boolean,
    val dndAccessGranted: Boolean,
)

data class ActiveFocus(
    val sessionId: String,
    val startedAtElapsed: Long,
    val startedAtWallClock: Long,
    val plannedMinutes: Int,
    val focusCategoryId: String?,
    val nightVision: Boolean,
    val airplaneModeAtStart: Boolean,
    val starsCreatedCount: Int = 0,
    val dndTakenOver: Boolean = false,
) {
    /** `plannedMinutes == 0` is the persisted unlimited-mode sentinel. */
    val isUnlimited: Boolean get() = FocusDurations.isUnlimited(plannedMinutes)

    fun remainingMillis(nowElapsed: Long): Long {
        if (isUnlimited) return Long.MAX_VALUE
        val plannedMillis = plannedMinutes.toLong() * 60_000L
        val elapsed = (nowElapsed - startedAtElapsed).coerceAtLeast(0L)
        return (plannedMillis - elapsed).coerceAtLeast(0L)
    }

    fun elapsedMillis(nowElapsed: Long): Long =
        (nowElapsed - startedAtElapsed).coerceAtLeast(0L)

    fun toPersisted(): FocusPersistedSession = FocusPersistedSession(
        sessionId = sessionId,
        startedAtElapsed = startedAtElapsed,
        startedAtWallClock = startedAtWallClock,
        plannedMinutes = plannedMinutes,
        focusCategoryId = focusCategoryId,
        nightVision = nightVision,
        airplaneModeAtStart = airplaneModeAtStart,
        starsCreatedCount = starsCreatedCount,
    )
}

data class FocusSummary(
    val sessionId: String,
    val plannedMinutes: Int,
    val actualMinutes: Int,
    val starsCreatedCount: Int,
    val completed: Boolean,
    val airplaneModeStillOn: Boolean,
    val dndRestorePending: Boolean,
    val recordSaved: Boolean = true,
)

data class FocusUiState(
    val phase: FocusPhase = FocusPhase.IDLE,
    val draft: FocusDraft = FocusDraft(),
    val preflight: FocusPreflightInfo? = null,
    val active: ActiveFocus? = null,
    val summary: FocusSummary? = null,
)

/**
 * Process-scoped focus state machine. Lock task and window effects are applied
 * by the UI only when [FocusPhase.ACTIVE] / [FocusPhase.ENDING] are observed,
 * so `startLockTask()` can never fire before the explicit post-preflight tap.
 */
class FocusSessionController(
    private val dndManager: FocusDndManager,
    private val sessionPrefs: FocusSessionPrefs,
    private val sessionIdFactory: () -> String,
    private val elapsedRealtime: () -> Long,
    private val wallClock: () -> Long,
    private val airplaneModeOn: () -> Boolean,
    private val loadCategory: suspend (String) -> CategoryEntity?,
    private val loadFocusRecord: suspend (String) -> FocusSessionEntity?,
    private val insertFocusRecord: suspend (FocusSessionEntity) -> Unit,
    /** 新会话的默认夜视（来自独立设置；缺省 false 与旧行为一致）。 */
    private val defaultNightVision: () -> Boolean = { false },
) {
    private val _state = MutableStateFlow(buildInitialState())
    val state: StateFlow<FocusUiState> = _state.asStateFlow()
    private var pendingCompleted: Boolean? = null
    private var beginInFlight = false
    private val settlementMutex = Mutex()

    private fun buildInitialState(): FocusUiState {
        val persisted = sessionPrefs.load()
        if (persisted != null) return restoreState(persisted)
        if (sessionPrefs.hasActiveFlag()) sessionPrefs.clear()
        return FocusUiState()
    }

    private fun restoreState(persisted: FocusPersistedSession): FocusUiState {
        val now = elapsedRealtime()
        val realtimeElapsed = now - persisted.startedAtElapsed
        val elapsed = if (realtimeElapsed >= 0L) {
            realtimeElapsed
        } else {
            // Reboot resets elapsedRealtime; fall back to wall time.
            (wallClock() - persisted.startedAtWallClock).coerceAtLeast(0L)
        }
        val active = ActiveFocus(
            sessionId = persisted.sessionId,
            startedAtElapsed = now - elapsed,
            startedAtWallClock = persisted.startedAtWallClock,
            plannedMinutes = persisted.plannedMinutes,
            focusCategoryId = persisted.focusCategoryId,
            nightVision = persisted.nightVision,
            airplaneModeAtStart = persisted.airplaneModeAtStart,
            starsCreatedCount = persisted.starsCreatedCount.coerceAtLeast(0),
            dndTakenOver = dndManager.snapshotForSession(persisted.sessionId)?.dndAppliedByUs == true,
        )
        val plannedMillis = persisted.plannedMinutes.toLong() * 60_000L
        val unlimited = FocusDurations.isUnlimited(persisted.plannedMinutes)
        return FocusUiState(
            phase = if (!unlimited && elapsed >= plannedMillis) {
                FocusPhase.METEOR
            } else {
                FocusPhase.ACTIVE
            },
            draft = FocusDraft(
                plannedMinutes = persisted.plannedMinutes,
                categoryId = persisted.focusCategoryId,
                nightVision = persisted.nightVision,
            ),
            active = active,
        )
    }

    /** MainActivity.onCreate + ON_RESUME: repair stale DND when nothing is active. */
    fun onAppForegrounded() {
        if (_state.value.active != null) return
        val persisted = sessionPrefs.load()
        if (persisted != null) {
            _state.value = restoreState(persisted)
            return
        }
        if (sessionPrefs.hasActiveFlag()) sessionPrefs.clear()
        if (dndManager.hasPendingSnapshot()) dndManager.reconcileResidual()
        refreshSummaryFlags()
    }

    fun nowElapsedMillis(): Long = elapsedRealtime()

    fun openSetup() {
        if (_state.value.active != null) return
        _state.value = FocusUiState(
            phase = FocusPhase.SETUP,
            draft = FocusDraft(nightVision = defaultNightVision()),
        )
    }

    fun dismissSetup() {
        if (_state.value.phase == FocusPhase.SETUP) {
            _state.value = FocusUiState()
        }
    }

    fun updateDraftMinutes(minutes: Int) {
        val current = _state.value
        if (current.phase != FocusPhase.SETUP) return
        _state.value = current.copy(
            draft = current.draft.copy(plannedMinutes = FocusDurations.clampMinutes(minutes)),
        )
    }

    fun updateDraftCategory(categoryId: String?) {
        val current = _state.value
        if (current.phase != FocusPhase.SETUP) return
        _state.value = current.copy(draft = current.draft.copy(categoryId = categoryId))
    }

    fun updateDraftNightVision(enabled: Boolean) {
        val current = _state.value
        if (current.phase != FocusPhase.SETUP) return
        _state.value = current.copy(draft = current.draft.copy(nightVision = enabled))
    }

    fun continueToPreflight() {
        val current = _state.value
        if (current.phase != FocusPhase.SETUP) return
        _state.value = current.copy(
            phase = FocusPhase.PREFLIGHT,
            preflight = readPreflight(),
        )
    }

    fun backToSetup() {
        val current = _state.value
        if (current.phase == FocusPhase.PREFLIGHT) {
            _state.value = current.copy(phase = FocusPhase.SETUP, preflight = null)
        }
    }

    /** Re-checks airplane mode and policy access when returning from Settings. */
    fun refreshPreflight() {
        val current = _state.value
        if (current.phase != FocusPhase.PREFLIGHT) return
        _state.value = current.copy(preflight = readPreflight())
    }

    private fun readPreflight(): FocusPreflightInfo = FocusPreflightInfo(
        airplaneModeOn = airplaneModeOn(),
        dndAccessGranted = dndManager.isPolicyAccessGranted(),
    )

    /**
     * Called only by the explicit "开始专注" button on PREFLIGHT. Captures DND
     * ownership, persists the session, then enters ACTIVE; the UI observes
     * ACTIVE to request lock task.
     */
    suspend fun beginFocus() {
        val current = _state.value
        if (current.phase != FocusPhase.PREFLIGHT || beginInFlight) return
        beginInFlight = true
        try {
            val draft = current.draft
            val sessionId = sessionIdFactory()
            val validCategoryId = draft.categoryId?.takeIf { loadCategory(it) != null }
            val airplaneAtStart = airplaneModeOn()

            if (dndManager.hasPendingSnapshot()) {
                // Never overwrite a residual snapshot: try to return it first.
                dndManager.reconcileResidual()
            }
            val dndResult = dndManager.applyForSession(sessionId)
            val takenOver = when (dndResult) {
                is FocusDndApplyResult.Applied -> dndResult.snapshot.dndAppliedByUs
                is FocusDndApplyResult.AlreadyApplied -> dndResult.snapshot.dndAppliedByUs
                is FocusDndApplyResult.StaleSnapshot,
                FocusDndApplyResult.NoAccess,
                FocusDndApplyResult.Failed,
                -> false
            }
            val now = elapsedRealtime()
            val active = ActiveFocus(
                sessionId = sessionId,
                startedAtElapsed = now,
                startedAtWallClock = wallClock(),
                plannedMinutes = draft.plannedMinutes,
                focusCategoryId = validCategoryId,
                nightVision = draft.nightVision,
                airplaneModeAtStart = airplaneAtStart,
                starsCreatedCount = 0,
                dndTakenOver = takenOver,
            )
            val saved = try {
                sessionPrefs.save(active.toPersisted())
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                false
            }
            if (!saved) {
                if (takenOver) dndManager.restoreForSession(sessionId)
                return
            }
            _state.value = FocusUiState(
                phase = FocusPhase.ACTIVE,
                draft = draft.copy(categoryId = validCategoryId),
                active = active,
            )
        } finally {
            beginInFlight = false
        }
    }

    /** Called by the UI timer; the transition to METEOR freezes input. */
    fun tick() {
        val current = _state.value
        val active = current.active ?: return
        if (current.phase != FocusPhase.ACTIVE && current.phase != FocusPhase.ESCAPE_CONFIRM) return
        // Unlimited sessions never auto-complete; only the user ends them.
        if (active.isUnlimited) return
        if (active.remainingMillis(elapsedRealtime()) <= 0L) {
            _state.value = current.copy(phase = FocusPhase.METEOR)
        }
    }

    suspend fun finishAfterMeteor() {
        if (_state.value.phase != FocusPhase.METEOR) return
        settle(completed = true)
    }

    /**
     * Re-enters settlement after an Activity recreation cancelled the original
     * coroutine while the controller was already in ENDING. Idempotent.
     */
    suspend fun resumeEnding() {
        val active = _state.value.active ?: return
        if (_state.value.phase != FocusPhase.ENDING) return
        pendingCompleted = pendingCompleted ?: (
            !active.isUnlimited && active.remainingMillis(elapsedRealtime()) <= 0L
            )
        settlePending(active)
    }

    fun requestEscapeConfirm() {
        val current = _state.value
        if (current.phase != FocusPhase.ACTIVE) return
        val active = current.active ?: return
        if (!active.isUnlimited && active.remainingMillis(elapsedRealtime()) <= 0L) {
            _state.value = current.copy(phase = FocusPhase.METEOR)
            return
        }
        _state.value = current.copy(phase = FocusPhase.ESCAPE_CONFIRM)
    }

    fun cancelEscapeConfirm() {
        val current = _state.value
        if (current.phase == FocusPhase.ESCAPE_CONFIRM) {
            _state.value = current.copy(phase = FocusPhase.ACTIVE)
        }
    }

    suspend fun confirmEndEarly() {
        if (_state.value.phase != FocusPhase.ESCAPE_CONFIRM) return
        settle(completed = false)
    }

    private suspend fun settle(completed: Boolean) {
        val current = _state.value
        val active = current.active ?: return
        if (current.phase != FocusPhase.METEOR && current.phase != FocusPhase.ESCAPE_CONFIRM) return
        pendingCompleted = completed
        _state.value = current.copy(phase = FocusPhase.ENDING)
        settlePending(active)
    }

    private suspend fun settlePending(active: ActiveFocus) = withContext(NonCancellable) {
        settlementMutex.withLock {
            val start = _state.value
            if (start.phase != FocusPhase.ENDING || start.active?.sessionId != active.sessionId) {
                return@withLock
            }
            val completed = pendingCompleted
                ?: (!active.isUnlimited && active.remainingMillis(elapsedRealtime()) <= 0L)
            val nowElapsed = elapsedRealtime()
            val endedAt = wallClock()

            // The snapshot is the durable source of truth: even if this call
            // throws, settle still reaches SUMMARY with dndRestorePending so
            // the user can re-grant access and trigger reconcileResidual().
            try {
                dndManager.restoreForSession(active.sessionId)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                // pending flag below reflects the retained snapshot
            }
            // A snapshot left behind by an earlier session (or one this
            // session never owned) is not covered by restoreForSession():
            // with no other focus session running it is a residual that
            // must be returned now, otherwise DND would stay stuck in
            // FILTER_NONE after leaving focus.
            try {
                if (dndManager.hasPendingSnapshot()) {
                    dndManager.reconcileResidual()
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                // retained snapshot is reported through dndRestorePending
            }
            val dndPending = try {
                dndManager.hasPendingSnapshot()
            } catch (_: Exception) {
                true
            }

            // Unlimited sessions have no "early" end: finishing by confirming
            // end is a completed session. `planned_minutes = 0` keeps the
            // schema untouched; `actual_minutes` records the real elapsed span.
            val finished = if (active.isUnlimited) true else completed
            val actualMinutes = when {
                active.isUnlimited -> (active.elapsedMillis(nowElapsed) / 60_000L).toInt()
                    .coerceAtLeast(0)
                completed -> active.plannedMinutes
                else -> (active.elapsedMillis(nowElapsed) / 60_000L).toInt()
                    .coerceIn(0, active.plannedMinutes)
            }
            var recordSaved = true
            try {
                // Idempotent across a crash/restart between INSERT and clearing
                // the persisted-session flag: the session id is the primary key.
                if (loadFocusRecord(active.sessionId) == null) {
                    val validCategoryId = active.focusCategoryId?.takeIf {
                        loadCategory(it) != null
                    }
                    insertFocusRecord(
                        FocusSessionEntity(
                            id = active.sessionId,
                            startedAt = active.startedAtWallClock,
                            endedAt = endedAt,
                            plannedMinutes = active.plannedMinutes,
                            actualMinutes = actualMinutes,
                            completed = finished,
                            focusCategoryId = validCategoryId,
                            starsCreatedCount = active.starsCreatedCount,
                            airplaneModeAtStart = active.airplaneModeAtStart,
                        ),
                    )
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                recordSaved = false
            }
            sessionPrefs.clear()
            pendingCompleted = null
            _state.value = FocusUiState(
                phase = FocusPhase.SUMMARY,
                draft = start.draft.copy(
                    plannedMinutes = active.plannedMinutes,
                    categoryId = active.focusCategoryId,
                    nightVision = active.nightVision,
                ),
                summary = FocusSummary(
                    sessionId = active.sessionId,
                    plannedMinutes = active.plannedMinutes,
                    actualMinutes = actualMinutes,
                    starsCreatedCount = active.starsCreatedCount,
                    completed = finished,
                    airplaneModeStillOn = airplaneModeOn(),
                    dndRestorePending = dndPending,
                    recordSaved = recordSaved,
                ),
            )
        }
    }

    fun dismissSummary() {
        if (_state.value.phase == FocusPhase.SUMMARY) {
            // Last chance before the summary UI goes away: if DND access was
            // re-granted while the summary was visible (and ON_RESUME did not
            // run again), retry returning the residual snapshot here.
            try {
                if (dndManager.hasPendingSnapshot()) {
                    dndManager.reconcileResidual()
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                // onAppForegrounded() will retry on the next foreground
            }
            _state.value = FocusUiState()
        }
    }

    fun toggleNightVision() {
        val current = _state.value
        if (current.phase != FocusPhase.ACTIVE) return
        val active = current.active ?: return
        val updated = active.copy(nightVision = !active.nightVision)
        sessionPrefs.save(updated.toPersisted())
        _state.value = current.copy(
            active = updated,
            draft = current.draft.copy(nightVision = updated.nightVision),
        )
    }

    fun registerStarCreated() {
        val current = _state.value
        if (current.phase != FocusPhase.ACTIVE) return
        val active = current.active ?: return
        val updated = active.copy(starsCreatedCount = active.starsCreatedCount + 1)
        sessionPrefs.save(updated.toPersisted())
        _state.value = current.copy(active = updated)
    }

    private fun refreshSummaryFlags() {
        val current = _state.value
        val summary = current.summary ?: return
        if (current.phase != FocusPhase.SUMMARY) return
        _state.value = current.copy(
            summary = summary.copy(
                dndRestorePending = dndManager.hasPendingSnapshot(),
                airplaneModeStillOn = airplaneModeOn(),
            ),
        )
    }
}

object FocusClockFormat {
    fun format(remainingMillis: Long, showSeconds: Boolean): String {
        val totalSeconds = ((remainingMillis.coerceAtLeast(0L) + 999L) / 1000L)
        return if (showSeconds) {
            val minutes = totalSeconds / 60L
            val seconds = totalSeconds % 60L
            "%02d:%02d".format(minutes, seconds)
        } else {
            val hours = totalSeconds / 3600L
            val minutes = (totalSeconds % 3600L) / 60L
            "%02d:%02d".format(hours, minutes)
        }
    }

    /** Count-up format for unlimited mode: floors elapsed seconds, `MM:SS`. */
    fun formatElapsed(elapsedMillis: Long): String {
        val totalSeconds = elapsedMillis.coerceAtLeast(0L) / 1000L
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        return "%02d:%02d".format(minutes, seconds)
    }

    /** Secondary timer line: `剩余 MM:SS` (timed) or `已专注 MM:SS` (unlimited). */
    fun timerText(active: ActiveFocus, nowElapsedMillis: Long): String =
        if (active.isUnlimited) {
            "已专注 ${formatElapsed(active.elapsedMillis(nowElapsedMillis))}"
        } else {
            "剩余 ${format(active.remainingMillis(nowElapsedMillis), showSeconds = true)}"
        }
}

/** Wall-clock formatting for the L3 running page's hero time and date line. */
object FocusWallClockFormat {
    fun time(epochMillis: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String =
        java.time.format.DateTimeFormatter.ofPattern("HH:mm", java.util.Locale.ROOT)
            .format(java.time.Instant.ofEpochMilli(epochMillis).atZone(zone))

    /** Top-bar mode tag: `UNLIMITED` for open-ended focus, `45M` for timed. */
    fun modeTag(active: ActiveFocus): String =
        if (active.isUnlimited) "UNLIMITED" else "${active.plannedMinutes}M"

    /**
     * Quiet date line under the hero clock, e.g. `2026 / 12 / 25 · 周五`.
     * Locale is fixed to Simplified Chinese so the weekday stays `周五` on
     * every device locale.
     */
    fun date(epochMillis: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String =
        java.time.format.DateTimeFormatter.ofPattern("yyyy / MM / dd · EEE", java.util.Locale.SIMPLIFIED_CHINESE)
            .format(java.time.Instant.ofEpochMilli(epochMillis).atZone(zone))
}
