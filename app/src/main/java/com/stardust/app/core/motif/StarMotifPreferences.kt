package com.stardust.app.core.motif

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Tiny persistence seam so validation and rollback can be tested without Android. */
interface StarMotifStore {
    fun readRaw(): String?

    /** Writes one complete snapshot; false must leave the previous snapshot available. */
    fun writeRaw(value: String): Boolean
}

/**
 * Pure-Kotlin versioned codec for motif-marked star IDs.
 *
 * Stored format: `v1:<escapedId1>,<escapedId2>,...` (sorted, percent-escaped
 * for `%` and `,`). Any missing, blank, malformed, oversized or wrong-version
 * payload degrades to an empty set without mutating disk.
 */
object StarMotifCodec {
    const val FORMAT_PREFIX = "v1:"
    const val MAX_MOTIF_IDS = 512
    const val MAX_ID_LENGTH = 128

    fun isValidId(id: String): Boolean =
        id.isNotEmpty() &&
            id.length <= MAX_ID_LENGTH &&
            id.trim() == id &&
            id.none(::isControl)

    fun encode(ids: Set<String>): String {
        val valid = ids
            .asSequence()
            .filter(::isValidId)
            .sorted()
            .take(MAX_MOTIF_IDS)
            .map(::escape)
            .toList()
        return FORMAT_PREFIX + valid.joinToString(",")
    }

    fun decode(raw: String?): Set<String> {
        if (raw == null || raw.isEmpty()) return emptySet()
        if (!raw.startsWith(FORMAT_PREFIX)) return emptySet()
        val body = raw.removePrefix(FORMAT_PREFIX)
        if (body.isEmpty()) return emptySet()
        val parts = body.split(",")
        if (parts.size > MAX_MOTIF_IDS) return emptySet()
        val result = LinkedHashSet<String>(parts.size)
        for (part in parts) {
            val decoded = unescape(part) ?: return emptySet()
            if (!isValidId(decoded)) return emptySet()
            result.add(decoded)
        }
        return result
    }

    private fun escape(id: String): String =
        id.replace("%", "%25").replace(",", "%2C")

    private fun unescape(token: String): String? {
        if (token.isEmpty()) return null
        val out = StringBuilder(token.length)
        var i = 0
        while (i < token.length) {
            val ch = token[i]
            if (ch == '%') {
                if (i + 2 >= token.length) return null
                val hi = token[i + 1]
                val lo = token[i + 2]
                when {
                    hi == '2' && lo == '5' -> out.append('%')
                    hi == '2' && lo == 'C' -> out.append(',')
                    else -> return null
                }
                i += 3
            } else {
                out.append(ch)
                i += 1
            }
        }
        return out.toString()
    }

    private fun isControl(char: Char): Boolean =
        char.isISOControl() || char == '\u2028' || char == '\u2029'
}

/**
 * Preferences-backed motif marks for stars; keeps Room schema untouched.
 *
 * Every mutation validates first, commits one complete snapshot, and only then
 * publishes it to [motifIds]. A rejected ID, capacity overflow, or failed commit
 * leaves the previously published set untouched.
 *
 * Degradation boundaries:
 * - Stored only in local app-private SharedPreferences (`stardust_motif_prefs`).
 * - Not included in Room SQLite backups, JSON/Markdown export, or LAN workbench.
 * - Clearing app data or uninstalling drops motif marks.
 * - Corrupt payloads degrade to `emptySet()` without overwriting disk.
 * - Deleted star IDs are safely ignored during rendering and are not auto-purged
 *   during transient empty loading emissions; call [pruneMissing] explicitly
 *   only against a confirmed complete snapshot.
 */
class StarMotifPreferences(private val store: StarMotifStore) {
    private val _motifIds = MutableStateFlow(StarMotifCodec.decode(store.readRaw()))
    val motifIds: StateFlow<Set<String>> = _motifIds.asStateFlow()

    fun isMotif(starId: String): Boolean = starId in _motifIds.value

    @Synchronized
    fun setMotif(starId: String, marked: Boolean): Boolean {
        if (!StarMotifCodec.isValidId(starId)) return false
        val current = _motifIds.value
        val alreadyMarked = starId in current
        if (marked == alreadyMarked) return true
        val candidate = if (marked) {
            if (current.size >= StarMotifCodec.MAX_MOTIF_IDS) return false
            LinkedHashSet(current).apply { add(starId) }
        } else {
            LinkedHashSet(current).apply { remove(starId) }
        }
        return persist(candidate)
    }

    @Synchronized
    fun toggle(starId: String): Boolean = setMotif(starId, marked = !isMotif(starId))

    @Synchronized
    fun pruneMissing(existingIds: Set<String>): Boolean {
        val current = _motifIds.value
        val retained = current.filterTo(LinkedHashSet()) { it in existingIds }
        if (retained.size == current.size) return true
        return persist(retained)
    }

    private fun persist(candidate: Set<String>): Boolean {
        val encoded = StarMotifCodec.encode(candidate)
        if (!store.writeRaw(encoded)) return false
        _motifIds.value = candidate
        return true
    }
}

/** SharedPreferences implementation; no Room migration or export-schema change. */
class SharedPreferencesStarMotifStore(context: Context) : StarMotifStore {
    private val prefs: SharedPreferences = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun readRaw(): String? = prefs.getString(KEY_MOTIF_IDS, null)

    @SuppressLint("ApplySharedPref")
    override fun writeRaw(value: String): Boolean {
        val before = readRaw()
        val committed = prefs.edit().putString(KEY_MOTIF_IDS, value).commit()
        if (committed) return true

        // Best-effort rollback when the atomic commit reports failure.
        prefs.edit(commit = true) {
            if (before == null) remove(KEY_MOTIF_IDS) else putString(KEY_MOTIF_IDS, before)
        }
        return false
    }

    companion object {
        const val PREFS_NAME = "stardust_motif_prefs"
        const val KEY_MOTIF_IDS = "motif_star_ids"
    }
}
