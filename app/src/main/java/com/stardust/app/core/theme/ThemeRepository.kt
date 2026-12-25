package com.stardust.app.core.theme

import com.stardust.app.core.export.JsonValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class ThemeState(
    val version: Long,
    val spec: ThemeSpec,
    val diagnostic: ThemeDiagnostic? = null,
)

sealed interface ThemeWriteResult {
    data class Success(val state: ThemeState) : ThemeWriteResult
    data class Conflict(val current: ThemeState) : ThemeWriteResult
    data class Invalid(val violations: List<ThemeViolation>) : ThemeWriteResult
    data class Failure(val message: String) : ThemeWriteResult
}

/**
 * Single-writer theme state machine. All mutations run under one Mutex, check
 * expectedVersion inside the lock, validate completely, persist atomically,
 * and only then publish a new StateFlow value. StateFlow collectors (LAN SSE)
 * therefore never observe uncommitted or failed saves.
 */
class ThemeRepository(
    val defaults: ThemeDefaults,
    private val store: ThemeFileStore,
) {
    private val mutex = Mutex()
    private val _state: MutableStateFlow<ThemeState>
    val state: StateFlow<ThemeState>

    init {
        val loaded = store.load()
        val initial = if (loaded.record != null) {
            ThemeState(loaded.record.revision, loaded.record.spec, loaded.diagnostic)
        } else {
            ThemeState(0L, defaults.baseline, loaded.diagnostic)
        }
        _state = MutableStateFlow(initial)
        state = _state.asStateFlow()
    }

    fun current(): ThemeState = _state.value

    suspend fun save(expectedVersion: Long, raw: JsonValue): ThemeWriteResult = mutex.withLock {
        val current = _state.value
        if (expectedVersion != current.version) return@withLock ThemeWriteResult.Conflict(current)
        val validated = ThemeValidator.validate(raw, defaults)
        if (!validated.ok || validated.spec == null) {
            return@withLock ThemeWriteResult.Invalid(validated.violations)
        }
        commitLocked(current, validated.spec)
    }

    suspend fun applyPreset(presetId: String, expectedVersion: Long): ThemeWriteResult {
        val preset = defaults.preset(presetId)
            ?: return ThemeWriteResult.Failure("未知主题预设")
        return save(expectedVersion, preset.spec.toJson())
    }

    /**
     * Reset always targets the immutable Obsidian baseline (including its
     * default guards) and is serialized with saves through the same Mutex.
     * A stale expectedVersion is a conflict: nothing is written or published.
     */
    suspend fun reset(expectedVersion: Long): ThemeWriteResult = mutex.withLock {
        val current = _state.value
        if (expectedVersion != current.version) return@withLock ThemeWriteResult.Conflict(current)
        commitLocked(current, defaults.baseline)
    }

    private suspend fun commitLocked(current: ThemeState, spec: ThemeSpec): ThemeWriteResult {
        val next = ThemeState(version = current.version + 1L, spec = spec, diagnostic = current.diagnostic)
        try {
            withContext(Dispatchers.IO) {
                store.write(ThemeRecord(next.version, spec))
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            return ThemeWriteResult.Failure("主题原子保存失败，当前版本未改变")
        }
        _state.value = next
        return ThemeWriteResult.Success(next)
    }
}
