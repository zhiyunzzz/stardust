package com.stardust.app.core.export

import com.stardust.app.data.local.entity.CategoryEntity
import com.stardust.app.data.local.entity.StarEntity
import com.stardust.app.data.local.entity.StarStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportPlannerTest {
    private fun star(
        id: String,
        parent: String? = null,
        category: String? = null,
        content: String = id,
        created: Long = 100,
        version: Int = 1,
    ) = StarEntity(
        id = id,
        content = content,
        categoryId = category,
        parentId = parent,
        status = StarStatus.RAW,
        version = version,
        createdAt = created,
        updatedAt = created,
        lastInteractedAt = created,
    )

    private fun category(id: String, name: String = id) =
        CategoryEntity(id = id, name = name, colorHex = "#DFC088", sortOrder = 0, createdAt = 10)

    private fun planned(
        payload: BackupPayload,
        existingStars: List<StarEntity> = emptyList(),
        existingCategories: List<CategoryEntity> = emptyList(),
        policy: ImportConflictPolicy,
        newId: () -> String = { error("unused id generator") },
    ): ImportPlan {
        val result = ImportPlanner.plan(payload, existingStars, existingCategories, policy, newId)
        assertTrue("expected Planned, got $result", result is ImportPlanResult.Planned)
        return (result as ImportPlanResult.Planned).plan
    }

    private fun rejected(
        payload: BackupPayload,
        existingStars: List<StarEntity> = emptyList(),
        existingCategories: List<CategoryEntity> = emptyList(),
        policy: ImportConflictPolicy,
    ): List<String> {
        val result = ImportPlanner.plan(payload, existingStars, existingCategories, policy) { error("unused") }
        assertTrue("expected Rejected, got $result", result is ImportPlanResult.Rejected)
        return (result as ImportPlanResult.Rejected).errors
    }

    private val payload = BackupPayload(
        exportedAtMillis = 1,
        categories = listOf(category("c1", "工作")),
        stars = listOf(
            star("s1", category = "c1", content = "新的根", version = 5),
            star("s2", parent = "s1", category = "c1", content = "新的子星"),
        ),
    )

    @Test
    fun skip_keepsExistingStar_andStillLetsNewChildrenReferenceIt() {
        val existing = listOf(star("s1", content = "旧的根", version = 2))
        val plan = planned(payload, existingStars = existing, policy = ImportConflictPolicy.SKIP)

        assertEquals(setOf("s1"), plan.skippedStarIds)
        assertTrue(plan.starsToUpdate.isEmpty())
        assertEquals(listOf("s2"), plan.starsToInsert.map { it.id })
        assertEquals("s1", plan.starsToInsert.single().parentId)
        assertEquals("c1", plan.starsToInsert.single().categoryId)
        assertEquals(listOf("c1"), plan.categoriesToInsert.map { it.id })
        assertEquals(1, plan.preview.conflictCount)
        assertEquals(2, plan.preview.starCount)
        assertTrue(plan.preview.canApply)
    }

    @Test
    fun overwrite_replacesConflictingStarAndCategoryWithIncomingRows() {
        val existingStar = listOf(star("s1", content = "旧的根", version = 2))
        val existingCategory = listOf(category("c1", "旧分类"))
        val plan = planned(
            payload,
            existingStars = existingStar,
            existingCategories = existingCategory,
            policy = ImportConflictPolicy.OVERWRITE,
        )

        assertTrue(plan.starsToInsert.map { it.id } == listOf("s2"))
        assertEquals(listOf("s1"), plan.starsToUpdate.map { it.id })
        assertEquals("新的根", plan.starsToUpdate.single().content)
        assertEquals(5, plan.starsToUpdate.single().version)
        assertEquals("工作", plan.categoriesToUpdate.single().name)
        assertTrue(plan.categoriesToInsert.isEmpty())
        assertTrue(plan.skippedStarIds.isEmpty())
    }

    @Test
    fun regenerateIds_remapsStarsParentsAndConflictingCategories() {
        val generated = ArrayDeque(listOf("new-s1", "new-s2", "new-c1"))
        val plan = planned(
            payload = payload.copy(categories = payload.categories + category("c2", "生活")),
            existingStars = listOf(star("s1", content = "旧的根")),
            existingCategories = listOf(category("c1", "旧分类")),
            policy = ImportConflictPolicy.REGENERATE_IDS,
            newId = { generated.removeFirst() },
        )

        assertEquals(mapOf("s1" to "new-s1", "s2" to "new-s2"), plan.generatedStarIds)
        assertEquals(mapOf("c1" to "new-c1"), plan.generatedCategoryIds)
        val byId = plan.starsToInsert.associateBy { it.id }
        assertEquals(setOf("new-s1", "new-s2"), byId.keys)
        assertNull(byId.getValue("new-s1").parentId)
        assertEquals("new-c1", byId.getValue("new-s1").categoryId)
        assertEquals("new-s1", byId.getValue("new-s2").parentId)
        assertEquals("new-c1", byId.getValue("new-s2").categoryId)
        assertEquals(setOf("new-c1", "c2"), plan.categoriesToInsert.map { it.id }.toSet())
        assertTrue(plan.starsToUpdate.isEmpty())
        assertTrue(plan.categoriesToUpdate.isEmpty())
    }

    @Test
    fun missingParentAndCategory_areDetachedAndCountedInPreview() {
        val incoming = BackupPayload(
            exportedAtMillis = 1,
            stars = listOf(star("only", parent = "ghost-parent", category = "ghost-category")),
            categories = emptyList(),
        )
        val plan = planned(incoming, policy = ImportConflictPolicy.SKIP)
        val saved = plan.starsToInsert.single()
        assertNull(saved.parentId)
        assertNull(saved.categoryId)
        assertEquals(1, plan.preview.danglingParentCount)
        assertEquals(1, plan.preview.missingCategoryCount)
        assertTrue(plan.preview.canApply)
    }

    @Test
    fun cyclesInIncomingPayload_areRejectedBeforeWriting() {
        val cycle = BackupPayload(
            exportedAtMillis = 1,
            stars = listOf(
                star("a", parent = "b"),
                star("b", parent = "a"),
            ),
            categories = emptyList(),
        )
        assertTrue(rejected(cycle, policy = ImportConflictPolicy.SKIP).single().contains("循环"))
    }

    @Test
    fun overwriteCannotIntroduceCycleAgainstExistingRows() {
        val existing = listOf(star("a", content = "旧根"))
        val cyclicOverwrite = BackupPayload(
            exportedAtMillis = 1,
            stars = listOf(
                star("a", parent = "b", content = "把 a 挂到 b 下"),
                star("b", parent = "a"),
            ),
            categories = emptyList(),
        )
        assertTrue(
            rejected(cyclicOverwrite, existingStars = existing, policy = ImportConflictPolicy.OVERWRITE)
                .single().contains("循环"),
        )
    }

    @Test
    fun duplicateIncomingStarOrCategoryIds_areRejected() {
        val duplicateStars = BackupPayload(1, listOf(star("dup"), star("dup")), emptyList())
        assertTrue(rejected(duplicateStars, policy = ImportConflictPolicy.SKIP).any { it.contains("重复") })
        val duplicateCategories = BackupPayload(
            1,
            emptyList(),
            listOf(category("dup"), category("dup", "第二个")),
        )
        assertTrue(rejected(duplicateCategories, policy = ImportConflictPolicy.SKIP).any { it.contains("重复") })
    }
}
