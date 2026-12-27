package com.stardust.app.core.entry

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Tiny persistence seam so fallback and rollback can be tested without Android. */
interface TileIconStore {
    fun readRaw(): String?

    /** Writes one complete value; false must leave the previous value available. */
    fun writeRaw(value: String): Boolean
}

/**
 * Preferences-backed control-center tile icon choice.
 *
 * Any missing, unknown or malformed value degrades to [TileIconStyle.DEFAULT]
 * without rewriting disk. Only local app-private SharedPreferences are used:
 * no Room schema, export, or LAN payload changes.
 */
class TileIconPreferences(private val store: TileIconStore) {
    private val _style = MutableStateFlow(TileIconStyle.fromStored(store.readRaw()))
    val style: StateFlow<TileIconStyle> = _style.asStateFlow()

    /** Re-reads the persisted choice, e.g. when the tile service is connected again. */
    @Synchronized
    fun refresh() {
        _style.value = TileIconStyle.fromStored(store.readRaw())
    }

    /** Commits the new choice before publishing it; a failed write keeps the old icon. */
    @Synchronized
    fun select(style: TileIconStyle): Boolean {
        if (style == _style.value) return true
        if (!store.writeRaw(style.storageKey)) return false
        _style.value = style
        return true
    }
}

/** SharedPreferences implementation; callers never need to touch Room or exports. */
class SharedPreferencesTileIconStore(context: Context) : TileIconStore {
    private val prefs: SharedPreferences = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun readRaw(): String? =
        runCatching { prefs.getString(KEY_TILE_ICON, null) }.getOrNull()

    @SuppressLint("ApplySharedPref")
    override fun writeRaw(value: String): Boolean {
        val before = readRaw()
        val committed = prefs.edit().putString(KEY_TILE_ICON, value).commit()
        if (committed) return true
        // Best-effort rollback when the atomic commit reports failure.
        prefs.edit(commit = true) {
            if (before == null) remove(KEY_TILE_ICON) else putString(KEY_TILE_ICON, before)
        }
        return false
    }

    companion object {
        const val PREFS_NAME = "stardust_tile_prefs"
        const val KEY_TILE_ICON = "tile_icon_style"
    }
}
