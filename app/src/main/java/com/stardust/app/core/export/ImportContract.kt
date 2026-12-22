package com.stardust.app.core.export

import androidx.compose.runtime.Immutable

/** The three conflict strategies offered before a JSON import is applied. */
enum class ImportConflictPolicy {
    /** Keep the existing star, skip the incoming one. */
    SKIP,

    /** Replace the existing star with the incoming one. */
    OVERWRITE,

    /** Import everything with fresh UUIDs and remapped parent links. */
    REGENERATE_IDS,
}

/**
 * Everything the import confirmation UI needs to know after validation, before
 * any row is written. Counts are previews only; no import logic runs in S1c.
 */
@Immutable
data class ImportPreview(
    val policy: ImportConflictPolicy,
    val starCount: Int,
    val categoryCount: Int,
    val conflictCount: Int,
    val danglingParentCount: Int,
    val missingCategoryCount: Int,
    val issues: List<String> = emptyList(),
) {
    val canApply: Boolean get() = issues.isEmpty()
}

/** Result of read-only import validation. */
sealed interface ImportValidation {
    data class Ready(val preview: ImportPreview) : ImportValidation

    data class Rejected(val errors: List<String>) : ImportValidation
}

/**
 * Contract for the JSON import validator named in GATE1_PLAN.md §2 `core/export`.
 * Parsing, cycle checks and the two-phase import transaction land in Slice 6.
 */
interface JsonImportValidator {
    suspend fun validate(json: String, policy: ImportConflictPolicy): ImportValidation
}
