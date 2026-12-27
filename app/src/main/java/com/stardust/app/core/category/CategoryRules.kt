package com.stardust.app.core.category

import com.stardust.app.data.local.entity.CategoryEntity
import java.util.Locale

/** Pure validation / ordering helpers for the S3 category manager. */
object CategoryRules {
    const val MAX_NAME_LENGTH = 20

    /**
     * Twelve restrained mineral swatches in a readable 4-column × 3-row grid:
     * each row sweeps hue left-to-right, while each column darkens top-to-bottom.
     * Row one is the lightest band, row three the deepest. Values are unchanged;
     * all stay low-saturation, with no neon or signal red.
     */
    val PRESET_COLORS = listOf(
        // Light band: gold → sky → lavender → rose.
        "#DFC088",
        "#8AB4C8",
        "#A699C2",
        "#C6888A",
        // Middle band: terracotta → sand → sage → mauve.
        "#C4977C",
        "#B7A78D",
        "#8BAEA2",
        "#B090A6",
        // Deep band: taupe → olive → teal → steel blue.
        "#938A87",
        "#9AA57F",
        "#79A0A8",
        "#7E93B3",
    )

    fun normalizeName(input: String): String = input.trim()

    /** Returns null when the name is invalid; otherwise the trimmed name. */
    fun validName(input: String): String? {
        val name = normalizeName(input)
        return when {
            name.isEmpty() -> null
            name.length > MAX_NAME_LENGTH -> null
            else -> name
        }
    }

    fun nameError(input: String): String? {
        val name = normalizeName(input)
        return when {
            name.isEmpty() -> "分类名称不能为空"
            name.length > MAX_NAME_LENGTH -> "分类名称最多 $MAX_NAME_LENGTH 字"
            else -> null
        }
    }

    /** Accepts `#RRGGBB` / `RRGGBB`; returns canonical uppercase `#RRGGBB`. */
    fun normalizeColorHex(input: String): String? {
        val raw = input.trim().removePrefix("#")
        if (raw.length != 6 || raw.any { it.digitToIntOrNull(16) == null }) return null
        return "#" + raw.uppercase(Locale.ROOT)
    }

    fun nextSortOrder(existing: List<CategoryEntity>): Int =
        (existing.maxOfOrNull { it.sortOrder } ?: -1) + 1
}
