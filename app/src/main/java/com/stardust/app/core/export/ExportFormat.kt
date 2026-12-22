package com.stardust.app.core.export

/** The three offline export formats required by GATE1_PLAN.md (Slice 6). */
enum class ExportFormat(val mimeType: String, val fileExtension: String) {
    MARKDOWN("text/markdown", "md"),
    JSON("application/json", "json"),
    OFFLINE_HTML("text/html", "html"),
}
