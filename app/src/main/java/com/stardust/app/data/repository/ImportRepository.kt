package com.stardust.app.data.repository

import androidx.room.withTransaction
import com.stardust.app.core.export.BackupDecodeResult
import com.stardust.app.core.export.BackupPayload
import com.stardust.app.core.export.ImportConflictPolicy
import com.stardust.app.core.export.ImportPlan
import com.stardust.app.core.export.ImportPlanResult
import com.stardust.app.core.export.ImportPlanner
import com.stardust.app.core.export.ImportPreview
import com.stardust.app.core.export.ImportValidation
import com.stardust.app.core.export.JsonImportValidator
import com.stardust.app.core.export.StardustBackupCodec
import com.stardust.app.data.local.StardustDatabase
import java.util.UUID

sealed interface ImportApplyResult {
    data class Applied(
        val preview: ImportPreview,
        val importedStars: Int,
        val overwrittenStars: Int,
        val skippedStars: Int,
        val insertedCategories: Int,
        val overwrittenCategories: Int,
        val generatedStarIds: Map<String, String>,
        val generatedCategoryIds: Map<String, String>,
    ) : ImportApplyResult

    data class Rejected(val errors: List<String>) : ImportApplyResult
}

/**
 * JSON backup import boundary. Preview is read-only; apply re-reads and
 * re-plans inside one Room transaction so stale previews can never bypass the
 * cycle check. Star rows are written with parent_id=null first and patched to
 * the final parent in a second pass, keeping the self-referencing FK valid.
 */
class ImportRepository(
    private val database: StardustDatabase,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) : JsonImportValidator {
    override suspend fun validate(json: String, policy: ImportConflictPolicy): ImportValidation =
        preview(json, policy)

    suspend fun preview(json: String, policy: ImportConflictPolicy): ImportValidation {
        val payload = when (val decoded = StardustBackupCodec.decode(json)) {
            is BackupDecodeResult.Failure -> return ImportValidation.Rejected(decoded.errors)
            is BackupDecodeResult.Success -> decoded.payload
        }
        return when (
            val result = ImportPlanner.plan(
                payload = payload,
                existingStars = database.starDao().getAll(),
                existingCategories = database.categoryDao().getAll(),
                policy = policy,
                newId = newId,
            )
        ) {
            is ImportPlanResult.Planned -> ImportValidation.Ready(result.plan.preview)
            is ImportPlanResult.Rejected -> ImportValidation.Rejected(result.errors)
        }
    }

    suspend fun apply(
        json: String,
        policy: ImportConflictPolicy,
        nowMillis: Long,
    ): ImportApplyResult {
        val payload = when (val decoded = StardustBackupCodec.decode(json)) {
            is BackupDecodeResult.Failure -> return ImportApplyResult.Rejected(decoded.errors)
            is BackupDecodeResult.Success -> decoded.payload
        }
        return database.withTransaction {
            val starDao = database.starDao()
            val categoryDao = database.categoryDao()
            val plan = when (
                val result = ImportPlanner.plan(
                    payload = payload,
                    existingStars = starDao.getAll(),
                    existingCategories = categoryDao.getAll(),
                    policy = policy,
                    newId = newId,
                )
            ) {
                is ImportPlanResult.Rejected -> return@withTransaction ImportApplyResult.Rejected(result.errors)
                is ImportPlanResult.Planned -> result.plan
            }
            writePlan(plan)
            ImportApplyResult.Applied(
                preview = plan.preview,
                importedStars = plan.starsToInsert.size,
                overwrittenStars = plan.starsToUpdate.size,
                skippedStars = plan.skippedStarIds.size,
                insertedCategories = plan.categoriesToInsert.size,
                overwrittenCategories = plan.categoriesToUpdate.size,
                generatedStarIds = plan.generatedStarIds,
                generatedCategoryIds = plan.generatedCategoryIds,
            )
        }
    }

    private suspend fun writePlan(plan: ImportPlan) {
        val starDao = database.starDao()
        val categoryDao = database.categoryDao()
        for (category in plan.categoriesToUpdate) {
            check(categoryDao.updateEntity(category) == 1) {
                "Import category disappeared inside transaction: ${category.id}"
            }
        }
        for (category in plan.categoriesToInsert) {
            categoryDao.insert(category)
        }
        // Pass 1: every imported row exists with parent_id = NULL.
        for (star in plan.starsToInsert) {
            starDao.insert(star.copy(parentId = null))
        }
        for (star in plan.starsToUpdate) {
            check(starDao.update(star.copy(parentId = null)) == 1) {
                "Import star disappeared inside transaction: ${star.id}"
            }
        }
        // Pass 2: every parent now exists, so self-referencing FKs can be set.
        for (star in plan.starsToInsert) {
            check(starDao.update(star) == 1) {
                "Imported star disappeared before parent bind: ${star.id}"
            }
        }
        for (star in plan.starsToUpdate) {
            check(starDao.update(star) == 1) {
                "Overwritten star disappeared before parent bind: ${star.id}"
            }
        }
    }
}
