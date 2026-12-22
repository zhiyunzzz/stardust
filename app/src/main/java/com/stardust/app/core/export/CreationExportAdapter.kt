package com.stardust.app.core.export

/**
 * Contract for downstream creation export (GATE1_PLAN.md §2 `core/export`).
 *
 * The Markdown, JSON and offline-HTML implementations land in Slice 6 and must
 * keep all user content escaped. Slice 1c only freezes the interface.
 */
interface CreationExportAdapter {
    val format: ExportFormat

    suspend fun export(request: ExportRequest): ExportArtifact
}
