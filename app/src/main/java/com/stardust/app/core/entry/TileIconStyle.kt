package com.stardust.app.core.entry

/** Selectable control-center tile icon; persisted by stable storage key, never by ordinal. */
enum class TileIconStyle(val storageKey: String, val displayName: String) {
    PEN_STAR("pen_star", "钢笔落星"),
    LOGBOOK_STAR("logbook_star", "星记日志本"),
    MEMO_STAR("memo_star", "折角便签");

    companion object {
        val DEFAULT: TileIconStyle = PEN_STAR

        /** Missing, unknown or malformed values fall back to [DEFAULT] without touching disk. */
        fun fromStored(raw: String?): TileIconStyle =
            entries.firstOrNull { it.storageKey == raw } ?: DEFAULT
    }
}
