package com.stardust.app.core.status

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.stardust.app.data.local.entity.StarStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Tiny persistence seam so validation and rollback can be tested without Android. */
interface StarStatusStore {
    fun readAll(): Map<String, String?>

    /** Writes one complete snapshot; false must leave the previous snapshot available. */
    fun writeAll(values: Map<String, String>): Boolean
}

/**
 * Preferences-backed display configuration for the star map.
 *
 * Every edit validates first, commits one complete snapshot, and only then
 * publishes it to [config]. A rejected edit or failed commit leaves the
 * previously published snapshot untouched.
 */
class StarStatusPreferences(private val store: StarStatusStore) {
    private val _config = MutableStateFlow(StarStatusConfig.fromStored(store.readAll()))
    val config: StateFlow<StarStatusConfig> = _config.asStateFlow()

    @Synchronized
    fun update(
        status: StarStatus,
        rawName: String,
        rawColor: String,
        icon: StarStatusIcon = _config.value.icon(status),
    ): Boolean {
        val current = _config.value
        val renamed = current.withName(status, rawName) ?: return false
        val recolored = renamed.withColor(status, rawColor) ?: return false
        val candidate = recolored.withIcon(status, icon)
        return persist(candidate)
    }

    @Synchronized
    fun addCustomStatus(
        rawName: String,
        rawColor: String,
        icon: StarStatusIcon = StarStatusIcon.DOT,
        baseStatus: StarStatus = StarStatus.RAW,
        id: String = nextCustomId(_config.value),
    ): Boolean {
        val candidate = _config.value.withAddedCustomStatus(
            id = id,
            rawName = rawName,
            rawColor = rawColor,
            icon = icon,
            baseStatus = baseStatus,
        ) ?: return false
        return persist(candidate)
    }

    @Synchronized
    fun updateCustomStatus(
        id: String,
        rawName: String,
        rawColor: String,
        icon: StarStatusIcon,
        baseStatus: StarStatus,
    ): Boolean {
        val candidate = _config.value.withUpdatedCustomStatus(
            id = id,
            rawName = rawName,
            rawColor = rawColor,
            icon = icon,
            baseStatus = baseStatus,
        ) ?: return false
        return persist(candidate)
    }

    @Synchronized
    fun deleteCustomStatus(id: String): Boolean {
        val current = _config.value
        val candidate = current.withoutCustomStatus(id)
        if (candidate == current) return true
        return persist(candidate)
    }

    @Synchronized
    fun assignCustomStatus(starId: String, customStatusId: String?): Boolean {
        val candidate = _config.value.withStarCustomStatus(starId, customStatusId) ?: return false
        return persist(candidate)
    }

    private fun nextCustomId(config: StarStatusConfig): String {
        val existing = config.customStatuses.mapTo(HashSet()) { it.id }
        var index = 1
        while ("custom_$index" in existing) index += 1
        return "custom_$index"
    }

    @Synchronized
    fun move(status: StarStatus, delta: Int): Boolean {
        val current = _config.value
        val candidate = current.moved(status, delta)
        if (candidate == current) return true
        return persist(candidate)
    }

    @Synchronized
    fun reset(): Boolean = persist(StarStatusConfig.DEFAULT)

    private fun persist(candidate: StarStatusConfig): Boolean {
        if (candidate == _config.value) return true
        if (!store.writeAll(candidate.toStored())) return false
        _config.value = candidate
        return true
    }
}

/** SharedPreferences implementation; no Room migration or export-schema change. */
class SharedPreferencesStarStatusStore(context: Context) : StarStatusStore {
    private val prefs: SharedPreferences = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun readAll(): Map<String, String?> =
        StarStatusConfig.STORAGE_KEYS.associateWith { prefs.getString(it, null) }

    @SuppressLint("ApplySharedPref")
    override fun writeAll(values: Map<String, String>): Boolean {
        val before = readAll()
        val editor = prefs.edit()
        for ((key, value) in values) editor.putString(key, value)
        if (editor.commit()) return true

        // Best-effort disk rollback when the atomic commit reports failure.
        prefs.edit(commit = true) {
            for (key in StarStatusConfig.STORAGE_KEYS) {
                val previous = before[key]
                if (previous == null) remove(key) else putString(key, previous)
            }
        }
        return false
    }

    companion object {
        const val PREFS_NAME = "stardust_status_prefs"
    }
}
