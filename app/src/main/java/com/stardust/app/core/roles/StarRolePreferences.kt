package com.stardust.app.core.roles

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Persistence seam for the two role sets. [writeRoles] receives both complete
 * snapshots so a single commit can publish them together.
 */
interface StarRoleStore {
    fun readMotherRaw(): String?

    fun readWhisperRaw(): String?

    /** Writes both keys atomically; false must leave the previous values available. */
    fun writeRoles(motherRaw: String, whisperRaw: String): Boolean
}

/**
 * Pure-Kotlin codec for role-marked star IDs (one independent set per role).
 *
 * Stored format: `v1:<escapedId1>,<escapedId2>,...` (sorted, percent-escaped
 * for `%` and `,`). Any missing, blank, malformed, oversized or wrong-version
 * payload degrades to an empty set without mutating disk. The capacity is
 * intentionally separate from motif marks (512) so roles never consume or
 * reject motif capacity.
 */
object StarRoleCodec {
    const val FORMAT_PREFIX = "v1:"
    const val MAX_ROLE_IDS = 2048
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
            .take(MAX_ROLE_IDS)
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
        if (parts.size > MAX_ROLE_IDS) return emptySet()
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
 * Local-only mother-star and whisper-star marks, persisted outside Room.
 *
 * Each mutation validates first, commits both role keys in one store call and
 * publishes both flows only after success. A rejected ID, capacity overflow,
 * failed commit or throwing store leaves the previously published sets intact,
 * and corrupt payloads degrade independently to empty sets.
 *
 * Stored in app-private SharedPreferences (`stardust_star_roles`); not part of
 * Room SQLite, backups, export, or LAN. Uninstalling/clearing data drops marks.
 */
class StarRolePreferences(private val store: StarRoleStore) {
    private val _motherIds = MutableStateFlow(StarRoleCodec.decode(readSafely(store::readMotherRaw)))
    val motherIds: StateFlow<Set<String>> = _motherIds.asStateFlow()

    private val _whisperIds = MutableStateFlow(StarRoleCodec.decode(readSafely(store::readWhisperRaw)))
    val whisperIds: StateFlow<Set<String>> = _whisperIds.asStateFlow()

    fun isMother(starId: String): Boolean = starId in _motherIds.value

    fun isWhisper(starId: String): Boolean = starId in _whisperIds.value

    @Synchronized
    fun setRoles(starId: String, mother: Boolean, whisper: Boolean): Boolean {
        if (!StarRoleCodec.isValidId(starId)) return false
        val currentMothers = _motherIds.value
        val currentWhispers = _whisperIds.value
        if ((starId in currentMothers) == mother && (starId in currentWhispers) == whisper) return true
        val nextMothers = updatedSet(currentMothers, starId, mother) ?: return false
        val nextWhispers = updatedSet(currentWhispers, starId, whisper) ?: return false
        return persist(nextMothers, nextWhispers)
    }

    @Synchronized
    fun setMother(starId: String, marked: Boolean): Boolean =
        setRoles(starId, mother = marked, whisper = isWhisper(starId))

    @Synchronized
    fun setWhisper(starId: String, marked: Boolean): Boolean =
        setRoles(starId, mother = isMother(starId), whisper = marked)

    /** Removes confirmed deleted stars (including cascaded subtrees) from both roles. */
    @Synchronized
    fun onStarsDeleted(deletedIds: Collection<String>): Boolean {
        if (deletedIds.isEmpty()) return true
        val currentMothers = _motherIds.value
        val currentWhispers = _whisperIds.value
        val nextMothers = currentMothers.filterTo(LinkedHashSet()) { it !in deletedIds }
        val nextWhispers = currentWhispers.filterTo(LinkedHashSet()) { it !in deletedIds }
        if (nextMothers.size == currentMothers.size && nextWhispers.size == currentWhispers.size) {
            return true
        }
        return persist(nextMothers, nextWhispers)
    }

    /** Explicit cleanup against a confirmed complete snapshot; renders ignore stale IDs. */
    @Synchronized
    fun pruneMissing(existingIds: Set<String>): Boolean {
        val currentMothers = _motherIds.value
        val currentWhispers = _whisperIds.value
        val nextMothers = currentMothers.filterTo(LinkedHashSet()) { it in existingIds }
        val nextWhispers = currentWhispers.filterTo(LinkedHashSet()) { it in existingIds }
        if (nextMothers.size == currentMothers.size && nextWhispers.size == currentWhispers.size) {
            return true
        }
        return persist(nextMothers, nextWhispers)
    }

    private fun updatedSet(current: Set<String>, starId: String, marked: Boolean): Set<String>? {
        val alreadyMarked = starId in current
        if (marked == alreadyMarked) return current
        return if (marked) {
            if (current.size >= StarRoleCodec.MAX_ROLE_IDS) return null
            LinkedHashSet(current).apply { add(starId) }
        } else {
            LinkedHashSet(current).apply { remove(starId) }
        }
    }

    private fun persist(nextMothers: Set<String>, nextWhispers: Set<String>): Boolean {
        val motherRaw = StarRoleCodec.encode(nextMothers)
        val whisperRaw = StarRoleCodec.encode(nextWhispers)
        val written = try {
            store.writeRoles(motherRaw, whisperRaw)
        } catch (_: Exception) {
            false
        }
        if (!written) return false
        _motherIds.value = nextMothers
        _whisperIds.value = nextWhispers
        return true
    }

    private fun readSafely(read: () -> String?): String? =
        try {
            read()
        } catch (_: Exception) {
            null
        }
}

/** SharedPreferences implementation; no Room migration or export-schema change. */
class SharedPreferencesStarRoleStore(context: Context) : StarRoleStore {
    private val prefs: SharedPreferences = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun readMotherRaw(): String? = prefs.getString(KEY_MOTHER_IDS, null)

    override fun readWhisperRaw(): String? = prefs.getString(KEY_WHISPER_IDS, null)

    // 需要检查 commit() 的布尔返回值：落盘失败时不能发布 StateFlow。
    // KTX edit(commit = true) 不返回结果，内存读回无法证明已写入磁盘，因此保留显式 commit()。
    @SuppressLint("ApplySharedPref", "UseKtx")
    override fun writeRoles(motherRaw: String, whisperRaw: String): Boolean {
        val beforeMother = readQuietly(KEY_MOTHER_IDS)
        val beforeWhisper = readQuietly(KEY_WHISPER_IDS)
        val committed = try {
            prefs.edit()
                .putString(KEY_MOTHER_IDS, motherRaw)
                .putString(KEY_WHISPER_IDS, whisperRaw)
                .commit()
        } catch (_: Exception) {
            false
        }
        if (committed) return true

        // Best-effort rollback when the atomic two-key commit fails or throws.
        try {
            prefs.edit(commit = true) {
                restore(KEY_MOTHER_IDS, beforeMother)
                restore(KEY_WHISPER_IDS, beforeWhisper)
            }
        } catch (_: Exception) {
            // The in-memory flows were not published; nothing else is safe here.
        }
        return false
    }

    private fun readQuietly(key: String): String? =
        try {
            prefs.getString(key, null)
        } catch (_: Exception) {
            null
        }

    private fun SharedPreferences.Editor.restore(key: String, previous: String?) {
        if (previous == null) remove(key) else putString(key, previous)
    }

    companion object {
        const val PREFS_NAME = "stardust_star_roles"
        const val KEY_MOTHER_IDS = "mother_star_ids"
        const val KEY_WHISPER_IDS = "whisper_star_ids"
    }
}
