package com.stardust.app.core.status

import com.stardust.app.core.category.CategoryRules
import com.stardust.app.data.local.entity.StarStatus
import java.util.Locale

/**
 * Restrained astronomical-instrument glyph icons selectable in status settings.
 *
 * The cluttered crosshair/plus option is deliberately excluded; [DOT] is the
 * default and universal fallback for missing or legacy tokens (including
 * `"CROSSHAIR"`).
 */
enum class StarStatusIcon(val label: String) {
    DOT("实心圆点"),
    RING("空心细环"),
    CORE_RING("环心圆点");

    companion object {
        fun fromStored(raw: String?): StarStatusIcon {
            if (raw.isNullOrBlank()) return DOT
            return entries.firstOrNull { it.name == raw.trim().uppercase(Locale.ROOT) } ?: DOT
        }
    }
}

/**
 * User-defined display status persisted independently from Room.
 *
 * [baseStatus] anchors every custom status to one of the three Room enum
 * values (`RAW` / `INCUBATING` / `LANDED`) so SQLite schema, exports and
 * status filters stay 100% compatible.
 */
data class CustomStarStatus(
    val id: String,
    val name: String,
    val colorHex: String,
    val icon: StarStatusIcon = StarStatusIcon.DOT,
    val baseStatus: StarStatus = StarStatus.RAW,
)

/**
 * Display-only labels, hues, icons, ordering and optional custom statuses.
 *
 * The persisted Room `stars.status` column remains the three-value enum.
 * Built-in statuses can never be deleted; deleting a custom status clears any
 * star bindings pointing to it so affected stars safely fall back to their
 * persisted [StarStatus].
 */
data class StarStatusConfig(
    val order: List<StarStatus>,
    val names: Map<StarStatus, String>,
    val colors: Map<StarStatus, String>,
    val icons: Map<StarStatus, StarStatusIcon> = DEFAULT_ICONS,
    val customStatuses: List<CustomStarStatus> = emptyList(),
    val starCustomStatus: Map<String, String> = emptyMap(),
) {
    init {
        require(order.size == StarStatus.entries.size && order.toSet() == StarStatus.entries.toSet()) {
            "order must contain every star status exactly once"
        }
        require(StarStatus.entries.all { status -> names[status]?.let(::isValidNameShape) == true }) {
            "every status needs a valid display name"
        }
        require(names.values.map(::canonicalName).toSet().size == names.size) {
            "status display names must be unique"
        }
        require(StarStatus.entries.all { status -> CategoryRules.normalizeColorHex(colors[status].orEmpty()) == colors[status] }) {
            "every status needs a canonical #RRGGBB colour"
        }
        require(StarStatus.entries.all { status -> icons[status] != null }) {
            "every built-in status needs an icon"
        }
        require(customStatuses.size <= MAX_CUSTOM_STATUSES) {
            "custom statuses cannot exceed $MAX_CUSTOM_STATUSES"
        }
        require(customStatuses.map { it.id }.toSet().size == customStatuses.size) {
            "custom status ids must be unique"
        }
    }

    fun name(status: StarStatus): String = names.getValue(status)

    fun colorHex(status: StarStatus): String = colors.getValue(status)

    fun icon(status: StarStatus): StarStatusIcon = icons[status] ?: StarStatusIcon.DOT

    fun customStatusById(id: String?): CustomStarStatus? =
        if (id == null) null else customStatuses.firstOrNull { it.id == id }

    /** Active custom status bound to [starId], or null when falling back to built-in. */
    fun customStatusForStar(starId: String): CustomStarStatus? =
        customStatusById(starCustomStatus[starId])

    fun displayNameForStar(starId: String, fallbackStatus: StarStatus): String =
        customStatusForStar(starId)?.name ?: name(fallbackStatus)

    fun displayColorHexForStar(starId: String, fallbackStatus: StarStatus): String =
        customStatusForStar(starId)?.colorHex ?: colorHex(fallbackStatus)

    fun displayIconForStar(starId: String, fallbackStatus: StarStatus): StarStatusIcon =
        customStatusForStar(starId)?.icon ?: icon(fallbackStatus)

    /** Returns null when [input] is a valid, unique display name for [status]. */
    fun nameError(status: StarStatus, input: String): String? {
        val candidate = normalizeName(input)
        val canonical = canonicalName(candidate)
        return when {
            candidate.isEmpty() -> "状态名称不能为空"
            candidate.any(::isControl) -> "状态名称不能含换行或控制字符"
            candidate.codePointCount(0, candidate.length) > MAX_NAME_LENGTH -> "状态名称最多 $MAX_NAME_LENGTH 个字"
            StarStatus.entries.any { it != status && canonicalName(name(it)) == canonical } ->
                "状态名称不能重复"
            customStatuses.any { canonicalName(it.name) == canonical } ->
                "状态名称不能重复"
            else -> null
        }
    }

    /** Returns null when [input] is a valid, unique display name for a custom status. */
    fun customNameError(excludeCustomId: String?, input: String): String? {
        val candidate = normalizeName(input)
        val canonical = canonicalName(candidate)
        return when {
            candidate.isEmpty() -> "状态名称不能为空"
            candidate.any(::isControl) -> "状态名称不能含换行或控制字符"
            candidate.codePointCount(0, candidate.length) > MAX_NAME_LENGTH -> "状态名称最多 $MAX_NAME_LENGTH 个字"
            StarStatus.entries.any { canonicalName(name(it)) == canonical } ->
                "状态名称不能重复"
            customStatuses.any { it.id != excludeCustomId && canonicalName(it.name) == canonical } ->
                "状态名称不能重复"
            else -> null
        }
    }

    fun colorError(input: String): String? =
        if (CategoryRules.normalizeColorHex(input) == null) "色值需为 #RRGGBB" else null

    /** Returns a validated copy, or null when the name is rejected. */
    fun withName(status: StarStatus, input: String): StarStatusConfig? {
        if (nameError(status, input) != null) return null
        val normalized = normalizeName(input)
        if (normalized == name(status)) return this
        return copy(names = names + (status to normalized))
    }

    /** Returns a canonical-colour copy, or null when [input] is not #RRGGBB. */
    fun withColor(status: StarStatus, input: String): StarStatusConfig? {
        val normalized = CategoryRules.normalizeColorHex(input) ?: return null
        if (normalized == colorHex(status)) return this
        return copy(colors = colors + (status to normalized))
    }

    fun withIcon(status: StarStatus, icon: StarStatusIcon): StarStatusConfig {
        if (icons[status] == icon) return this
        return copy(icons = icons + (status to icon))
    }

    fun moved(status: StarStatus, delta: Int): StarStatusConfig {
        val from = order.indexOf(status)
        val to = (from + delta).coerceIn(0, order.lastIndex)
        if (from == to || from < 0) return this
        val reordered = order.toMutableList()
        reordered.removeAt(from)
        reordered.add(to, status)
        return copy(order = reordered)
    }

    fun withAddedCustomStatus(
        id: String,
        rawName: String,
        rawColor: String,
        icon: StarStatusIcon,
        baseStatus: StarStatus,
    ): StarStatusConfig? {
        if (customStatuses.size >= MAX_CUSTOM_STATUSES) return null
        if (!isValidCustomId(id) || customStatuses.any { it.id == id }) return null
        if (customNameError(null, rawName) != null) return null
        val normalizedColor = CategoryRules.normalizeColorHex(rawColor) ?: return null
        val entry = CustomStarStatus(
            id = id,
            name = normalizeName(rawName),
            colorHex = normalizedColor,
            icon = icon,
            baseStatus = baseStatus,
        )
        return copy(customStatuses = customStatuses + entry)
    }

    fun withUpdatedCustomStatus(
        id: String,
        rawName: String,
        rawColor: String,
        icon: StarStatusIcon,
        baseStatus: StarStatus,
    ): StarStatusConfig? {
        val index = customStatuses.indexOfFirst { it.id == id }
        if (index < 0) return null
        if (customNameError(id, rawName) != null) return null
        val normalizedColor = CategoryRules.normalizeColorHex(rawColor) ?: return null
        val updated = customStatuses[index].copy(
            name = normalizeName(rawName),
            colorHex = normalizedColor,
            icon = icon,
            baseStatus = baseStatus,
        )
        if (updated == customStatuses[index]) return this
        val next = customStatuses.toMutableList()
        next[index] = updated
        return copy(customStatuses = next)
    }

    /**
     * Deletes a custom status and removes every star binding referencing it so
     * those stars immediately fall back to their persisted built-in status.
     * Returns this unchanged if [id] does not exist.
     */
    fun withoutCustomStatus(id: String): StarStatusConfig {
        val nextList = customStatuses.filterNot { it.id == id }
        if (nextList.size == customStatuses.size) return this
        val nextMap = starCustomStatus.filterValues { it != id }
        return copy(customStatuses = nextList, starCustomStatus = nextMap)
    }

    /** Binds [starId] to [customStatusId], or clears the binding when null. */
    fun withStarCustomStatus(starId: String, customStatusId: String?): StarStatusConfig? {
        if (!isValidBindingKey(starId)) return null
        if (customStatusId == null) {
            if (starId !in starCustomStatus) return this
            return copy(starCustomStatus = starCustomStatus - starId)
        }
        if (customStatuses.none { it.id == customStatusId }) return null
        if (starCustomStatus[starId] == customStatusId) return this
        return copy(starCustomStatus = starCustomStatus + (starId to customStatusId))
    }

    fun toStored(): Map<String, String> = buildMap {
        put(ORDER_KEY, order.joinToString(",") { it.name })
        for (status in StarStatus.entries) {
            put(nameKey(status), name(status))
            put(colorKey(status), colorHex(status))
            put(iconKey(status), icon(status).name)
        }
        put(CUSTOM_STATUSES_KEY, encodeCustomStatuses(customStatuses))
        put(CUSTOM_STAR_MAP_KEY, encodeStarMap(starCustomStatus))
    }

    companion object {
        const val MAX_NAME_LENGTH = 8
        const val MAX_CUSTOM_STATUSES = 12
        const val MAX_CUSTOM_ID_LENGTH = 32
        const val MAX_STAR_BINDINGS = 2048
        const val ORDER_KEY = "order"
        const val CUSTOM_STATUSES_KEY = "custom_statuses"
        const val CUSTOM_STAR_MAP_KEY = "custom_star_map"
        private const val CODEC_PREFIX = "v1:"

        val DEFAULT_NAMES: Map<StarStatus, String> = mapOf(
            StarStatus.RAW to "原星",
            StarStatus.INCUBATING to "孵化",
            StarStatus.LANDED to "已落地",
        )

        /** Restrained instrument hues; none competes with the category palette. */
        val DEFAULT_COLORS: Map<StarStatus, String> = mapOf(
            StarStatus.RAW to "#C9D1DB",
            StarStatus.INCUBATING to "#C9A36F",
            StarStatus.LANDED to "#8FB7B3",
        )

        /**
         * Solid dot is the default & fallback; crosshair is removed from the
         * status customizer so the map stays calm and uncluttered.
         */
        val DEFAULT_ICONS: Map<StarStatus, StarStatusIcon> = mapOf(
            StarStatus.RAW to StarStatusIcon.DOT,
            StarStatus.INCUBATING to StarStatusIcon.RING,
            StarStatus.LANDED to StarStatusIcon.DOT,
        )

        val STORAGE_KEYS: List<String> = buildList {
            add(ORDER_KEY)
            for (status in StarStatus.entries) {
                add(nameKey(status))
                add(colorKey(status))
                add(iconKey(status))
            }
            add(CUSTOM_STATUSES_KEY)
            add(CUSTOM_STAR_MAP_KEY)
        }

        val DEFAULT = StarStatusConfig(
            order = StarStatus.entries.toList(),
            names = DEFAULT_NAMES,
            colors = DEFAULT_COLORS,
            icons = DEFAULT_ICONS,
        )

        fun nameKey(status: StarStatus): String = "name_${status.name}"

        fun colorKey(status: StarStatus): String = "color_${status.name}"

        fun iconKey(status: StarStatus): String = "icon_${status.name}"

        /**
         * Loads one complete snapshot.
         *
         * Built-in `order`/`name_*`/`color_*` keep strict validation so a
         * half-written core snapshot falls back to [DEFAULT]. Missing or
         * legacy `icon_*` tokens (including `"CROSSHAIR"`) safely degrade to
         * [StarStatusIcon.DOT]. Corrupt custom status payloads degrade to
         * empty lists/maps without breaking built-in statuses, and dangling
         * star bindings are dropped so stars fall back to built-in status.
         */
        fun fromStored(stored: Map<String, String?>): StarStatusConfig {
            val order = parseOrder(stored[ORDER_KEY]) ?: return DEFAULT
            val names = LinkedHashMap<StarStatus, String>()
            val seen = HashSet<String>()
            for (status in order) {
                val raw = stored[nameKey(status)] ?: DEFAULT_NAMES.getValue(status)
                val candidate = normalizeName(raw)
                if (!isValidNameShape(candidate) || !seen.add(canonicalName(candidate))) return DEFAULT
                names[status] = candidate
            }
            val colors = LinkedHashMap<StarStatus, String>()
            for (status in StarStatus.entries) {
                val raw = stored[colorKey(status)] ?: DEFAULT_COLORS.getValue(status)
                colors[status] = CategoryRules.normalizeColorHex(raw) ?: return DEFAULT
            }
            val icons = LinkedHashMap<StarStatus, StarStatusIcon>()
            for (status in StarStatus.entries) {
                val rawIcon = stored[iconKey(status)]
                icons[status] = if (rawIcon == null) {
                    DEFAULT_ICONS.getValue(status)
                } else {
                    StarStatusIcon.fromStored(rawIcon)
                }
            }
            val customStatuses = decodeCustomStatuses(stored[CUSTOM_STATUSES_KEY], seen)
            val validCustomIds = customStatuses.mapTo(HashSet()) { it.id }
            val starMap = decodeStarMap(stored[CUSTOM_STAR_MAP_KEY], validCustomIds)
            return StarStatusConfig(
                order = order,
                names = names,
                colors = colors,
                icons = icons,
                customStatuses = customStatuses,
                starCustomStatus = starMap,
            )
        }

        private fun encodeCustomStatuses(entries: List<CustomStarStatus>): String {
            if (entries.isEmpty()) return CODEC_PREFIX
            return CODEC_PREFIX + entries.joinToString("\n") { entry ->
                listOf(
                    escapeField(entry.id),
                    escapeField(entry.name),
                    entry.colorHex,
                    entry.icon.name,
                    entry.baseStatus.name,
                ).joinToString("|")
            }
        }

        private fun decodeCustomStatuses(
            raw: String?,
            takenNames: MutableSet<String>,
        ): List<CustomStarStatus> {
            if (raw.isNullOrEmpty() || !raw.startsWith(CODEC_PREFIX)) return emptyList()
            val body = raw.removePrefix(CODEC_PREFIX)
            if (body.isEmpty()) return emptyList()
            val lines = body.split("\n")
            if (lines.size > MAX_CUSTOM_STATUSES) return emptyList()
            val result = ArrayList<CustomStarStatus>(lines.size)
            val seenIds = HashSet<String>()
            for (line in lines) {
                val parts = line.split("|")
                if (parts.size != 5) return emptyList()
                val id = unescapeField(parts[0]) ?: return emptyList()
                val name = unescapeField(parts[1])?.let(::normalizeName) ?: return emptyList()
                val color = CategoryRules.normalizeColorHex(parts[2]) ?: return emptyList()
                val icon = StarStatusIcon.fromStored(parts[3])
                val base = StarStatus.entries.firstOrNull { it.name == parts[4] } ?: return emptyList()
                if (!isValidCustomId(id) || !seenIds.add(id)) return emptyList()
                if (!isValidNameShape(name) || !takenNames.add(canonicalName(name))) return emptyList()
                result.add(
                    CustomStarStatus(
                        id = id,
                        name = name,
                        colorHex = color,
                        icon = icon,
                        baseStatus = base,
                    ),
                )
            }
            return result
        }

        private fun encodeStarMap(bindings: Map<String, String>): String {
            if (bindings.isEmpty()) return CODEC_PREFIX
            return CODEC_PREFIX + bindings.entries
                .asSequence()
                .sortedBy { it.key }
                .take(MAX_STAR_BINDINGS)
                .joinToString("\n") { (starId, customId) ->
                    "${escapeField(starId)}=${escapeField(customId)}"
                }
        }

        private fun decodeStarMap(
            raw: String?,
            validCustomIds: Set<String>,
        ): Map<String, String> {
            if (raw.isNullOrEmpty() || validCustomIds.isEmpty() || !raw.startsWith(CODEC_PREFIX)) {
                return emptyMap()
            }
            val body = raw.removePrefix(CODEC_PREFIX)
            if (body.isEmpty()) return emptyMap()
            val lines = body.split("\n")
            if (lines.size > MAX_STAR_BINDINGS) return emptyMap()
            val result = LinkedHashMap<String, String>(lines.size)
            for (line in lines) {
                val eq = line.indexOf('=')
                if (eq <= 0 || eq == line.lastIndex) return emptyMap()
                val starId = unescapeField(line.substring(0, eq)) ?: return emptyListMap()
                val customId = unescapeField(line.substring(eq + 1)) ?: return emptyListMap()
                if (!isValidBindingKey(starId)) return emptyMap()
                if (customId in validCustomIds) {
                    result[starId] = customId
                }
            }
            return result
        }

        private fun emptyListMap(): Map<String, String> = emptyMap()

        private fun escapeField(value: String): String =
            value.replace("%", "%25")
                .replace("|", "%7C")
                .replace("=", "%3D")
                .replace("\n", "%0A")

        private fun unescapeField(token: String): String? {
            if (token.isEmpty()) return null
            val out = StringBuilder(token.length)
            var i = 0
            while (i < token.length) {
                val ch = token[i]
                if (ch == '%') {
                    if (i + 2 >= token.length) return null
                    val code = token.substring(i + 1, i + 3)
                    when (code) {
                        "25" -> out.append('%')
                        "7C" -> out.append('|')
                        "3D" -> out.append('=')
                        "0A" -> out.append('\n')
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

        private fun parseOrder(raw: String?): List<StarStatus>? {
            if (raw == null) return StarStatus.entries.toList()
            val parts = raw.split(",")
            if (parts.size != StarStatus.entries.size) return null
            val parsed = parts.map { token ->
                StarStatus.entries.firstOrNull { it.name == token } ?: return null
            }
            return if (parsed.toSet() == StarStatus.entries.toSet()) parsed else null
        }

        private fun isValidCustomId(id: String): Boolean =
            id.isNotEmpty() &&
                id.length <= MAX_CUSTOM_ID_LENGTH &&
                id.all { it.isLetterOrDigit() || it == '_' || it == '-' }

        private fun isValidBindingKey(starId: String): Boolean =
            starId.isNotEmpty() &&
                starId.length <= 128 &&
                starId.trim() == starId &&
                starId.none(::isControl)

        private fun normalizeName(input: String): String = input.trim()

        private fun canonicalName(input: String): String = normalizeName(input).lowercase(Locale.ROOT)

        private fun isControl(char: Char): Boolean =
            char.isISOControl() || char == '\u2028' || char == '\u2029'

        private fun isValidNameShape(candidate: String): Boolean =
            candidate.isNotEmpty() &&
                candidate.none(::isControl) &&
                candidate.codePointCount(0, candidate.length) <= MAX_NAME_LENGTH
    }
}
