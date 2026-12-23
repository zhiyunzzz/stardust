package com.stardust.app.core.export

import androidx.compose.runtime.Immutable
import com.stardust.app.data.local.entity.CategoryEntity
import com.stardust.app.data.local.entity.FocusSessionEntity
import com.stardust.app.data.local.entity.StarEntity

/**
 * Immutable input for one export run. Exporters are pure with respect to this
 * snapshot: they must not read the database themselves.
 */
@Immutable
data class ExportRequest(
    val stars: List<StarEntity>,
    val categories: List<CategoryEntity>,
    val generatedAtMillis: Long,
    val focusSessions: List<FocusSessionEntity> = emptyList(),
)

/** One rendered export in memory; writing/sharing it is the caller's job. */
@Immutable
data class ExportArtifact(
    val format: ExportFormat,
    val fileName: String,
    val content: String,
) {
    val mimeType: String get() = format.mimeType
}
