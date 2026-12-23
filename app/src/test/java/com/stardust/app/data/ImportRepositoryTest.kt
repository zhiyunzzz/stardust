package com.stardust.app.data

import android.app.Application
import com.stardust.app.core.export.BackupPayload
import com.stardust.app.core.export.ImportConflictPolicy
import com.stardust.app.core.export.ImportPreview
import com.stardust.app.core.export.ImportValidation
import com.stardust.app.core.export.StardustBackupCodec
import com.stardust.app.data.local.StardustDatabase
import com.stardust.app.data.local.entity.CategoryEntity
import com.stardust.app.data.local.entity.StarEntity
import com.stardust.app.data.local.entity.StarStatus
import com.stardust.app.data.repository.ImportRepository
import com.stardust.app.data.repository.ImportApplyResult
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ImportRepositoryTest {
    private lateinit var db: StardustDatabase
    private lateinit var repository: ImportRepository

    @Before
    fun setUp() {
        db = newTestDatabase()
        repository = ImportRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun star(
        id: String,
        content: String = id,
        parent: String? = null,
        category: String? = null,
        status: StarStatus = StarStatus.RAW,
        landedAt: Long? = null,
        version: Int = 1,
        created: Long = 100,
    ) = StarEntity(
        id = id,
        content = content,
        categoryId = category,
        parentId = parent,
        status = status,
        version = version,
        createdAt = created,
        updatedAt = created + 10,
        lastInteractedAt = created + 20,
        landedAt = landedAt,
    )

    private fun category(id: String, name: String, created: Long = 50) =
        CategoryEntity(id = id, name = name, colorHex = "#DFC088", sortOrder = 1, createdAt = created)

    private fun backup(
        stars: List<StarEntity>,
        categories: List<CategoryEntity> = emptyList(),
    ) = StardustBackupCodec.encode(
        BackupPayload(exportedAtMillis = 1_700_000_000_000L, stars = stars, categories = categories),
    )

    private val treeBackup = backup(
        stars = listOf(
            star("s1", content = "新的根", category = "c1", version = 5, created = 10),
            star("s2", content = "新的子星", parent = "s1", category = "c1", created = 20),
        ),
        categories = listOf(category("c1", "工作")),
    )

    @Test
    fun previewIsReadOnly_thenApplyPersistsCategoriesAndParentLinks() = runBlocking {
        val validation = repository.validate(treeBackup, ImportConflictPolicy.SKIP)
        assertTrue(validation is ImportValidation.Ready)
        val preview = (validation as ImportValidation.Ready).preview
        assertEquals(2, preview.starCount)
        assertEquals(1, preview.categoryCount)
        assertEquals(0, preview.conflictCount)
        assertTrue(preview.canApply)
        assertTrue(db.starDao().getAll().isEmpty())
        assertTrue(db.categoryDao().getAll().isEmpty())

        val applied = repository.apply(treeBackup, ImportConflictPolicy.SKIP, nowMillis = 99_999L)
        assertTrue("expected Applied, got $applied", applied is ImportApplyResult.Applied)
        val result = applied as ImportApplyResult.Applied
        assertEquals(2, result.importedStars)
        assertEquals(0, result.overwrittenStars)
        assertEquals(0, result.skippedStars)
        assertEquals(1, result.insertedCategories)
        assertEquals(0, result.overwrittenCategories)
        assertTrue(result.generatedStarIds.isEmpty())

        val root = db.starDao().getById("s1")!!
        val child = db.starDao().getById("s2")!!
        assertEquals("新的根", root.content)
        assertEquals("c1", root.categoryId)
        assertEquals(5, root.version)
        assertEquals(10L, root.createdAt)
        assertEquals(30L, root.lastInteractedAt)
        assertEquals("s1", child.parentId)
        assertEquals("c1", child.categoryId)
        assertEquals("新的子星", child.content)
        assertEquals(20L, child.createdAt)
        assertEquals("工作", db.categoryDao().getById("c1")!!.name)
        // Import preserves the backup rows instead of overwriting them with nowMillis.
        assertEquals(20L, child.createdAt)
    }

    @Test
    fun skip_leavesExistingStarUntouched_andImportsNewChildUnderIt() = runBlocking {
        val old = star("s1", content = "旧的根", version = 2, created = 1)
        db.starDao().insert(old)

        val applied = repository.apply(treeBackup, ImportConflictPolicy.SKIP, nowMillis = 1) as ImportApplyResult.Applied
        assertEquals(1, applied.importedStars)
        assertEquals(0, applied.overwrittenStars)
        assertEquals(1, applied.skippedStars)
        assertEquals(1, applied.insertedCategories)
        assertEquals(old, db.starDao().getById("s1"))
        val child = db.starDao().getById("s2")!!
        assertEquals("s1", child.parentId)
        assertEquals("c1", child.categoryId)
        assertEquals(2, db.starDao().getAll().size)
    }

    @Test
    fun overwrite_replacesConflictingStarAndCategory_butKeepsUnrelatedChildren() = runBlocking {
        val oldCategory = category("c1", "旧分类", created = 1)
        val oldRoot = star("s1", content = "旧的根", category = "c1", version = 2, created = 1)
        val keeper = star("keep", content = "保留的子星", parent = "s1", category = "c1", created = 2)
        db.categoryDao().insert(oldCategory)
        db.starDao().insert(oldRoot)
        db.starDao().insert(keeper)

        val applied = repository.apply(treeBackup, ImportConflictPolicy.OVERWRITE, nowMillis = 1) as ImportApplyResult.Applied
        assertEquals(1, applied.importedStars)
        assertEquals(1, applied.overwrittenStars)
        assertEquals(0, applied.skippedStars)
        assertEquals(0, applied.insertedCategories)
        assertEquals(1, applied.overwrittenCategories)

        val replaced = db.starDao().getById("s1")!!
        assertEquals("新的根", replaced.content)
        assertEquals(5, replaced.version)
        assertEquals(10L, replaced.createdAt)
        assertEquals("工作", db.categoryDao().getById("c1")!!.name)
        assertEquals("s1", db.starDao().getById("s2")!!.parentId)
        assertEquals(keeper, db.starDao().getById("keep"))
        assertEquals(3, db.starDao().getAll().size)
    }

    @Test
    fun regenerateIds_remapsEveryStarAndConflictingCategoryInsideRealDb() = runBlocking {
        db.categoryDao().insert(category("c1", "旧分类", created = 1))
        db.starDao().insert(star("s1", content = "旧的根", category = "c1", created = 1))
        val ids = ArrayDeque(listOf("new-s1", "new-s2", "new-c1"))
        val deterministic = ImportRepository(db, newId = { ids.removeFirst() })

        val applied = deterministic.apply(treeBackup, ImportConflictPolicy.REGENERATE_IDS, nowMillis = 1) as ImportApplyResult.Applied
        assertEquals(mapOf("s1" to "new-s1", "s2" to "new-s2"), applied.generatedStarIds)
        assertEquals(mapOf("c1" to "new-c1"), applied.generatedCategoryIds)
        assertEquals(2, applied.importedStars)
        assertEquals(0, applied.overwrittenStars)
        assertEquals(1, applied.insertedCategories)
        assertEquals(0, applied.overwrittenCategories)

        assertEquals("旧的根", db.starDao().getById("s1")!!.content)
        val newRoot = db.starDao().getById("new-s1")!!
        val newChild = db.starDao().getById("new-s2")!!
        assertEquals("new-c1", newRoot.categoryId)
        assertNull(newRoot.parentId)
        assertEquals("new-s1", newChild.parentId)
        assertEquals("new-c1", newChild.categoryId)
        assertEquals("工作", db.categoryDao().getById("new-c1")!!.name)
        assertEquals("旧分类", db.categoryDao().getById("c1")!!.name)
        assertEquals(3, db.starDao().getAll().size)
    }

    @Test
    fun malformedOrCyclicBackups_areRejectedWithoutMutatingExistingRows() = runBlocking {
        val initial = repository.apply(treeBackup, ImportConflictPolicy.SKIP, 1) as ImportApplyResult.Applied
        assertEquals(2, initial.importedStars)
        val beforeStars = db.starDao().getAll()
        val beforeCategories = db.categoryDao().getAll()

        val malformed = repository.apply("not json", ImportConflictPolicy.SKIP, 2)
        assertTrue(malformed is ImportApplyResult.Rejected)
        assertTrue((malformed as ImportApplyResult.Rejected).errors.isNotEmpty())

        val cyclicJson = backup(
            listOf(
                star("x", parent = "y"),
                star("y", parent = "x", category = "missing-category"),
            ),
        )
        val preview = repository.preview(cyclicJson, ImportConflictPolicy.SKIP)
        assertTrue(preview is ImportValidation.Rejected)
        val cyclic = repository.apply(cyclicJson, ImportConflictPolicy.SKIP, 3)
        assertTrue(cyclic is ImportApplyResult.Rejected)
        assertTrue((cyclic as ImportApplyResult.Rejected).errors.any { it.contains("循环") })

        assertEquals(beforeStars, db.starDao().getAll())
        assertEquals(beforeCategories, db.categoryDao().getAll())
    }

    @Test
    fun previewReflectsConflictsAndPolicyAfterImport() = runBlocking {
        repository.apply(treeBackup, ImportConflictPolicy.SKIP, 1)
        val skip = (repository.preview(treeBackup, ImportConflictPolicy.SKIP) as ImportValidation.Ready).preview
        assertEquals(2, skip.conflictCount)
        assertEquals(ImportConflictPolicy.SKIP, skip.policy)
        assertTrue(skip.canApply)
        val overwrite = (repository.preview(treeBackup, ImportConflictPolicy.OVERWRITE) as ImportValidation.Ready).preview
        assertEquals(2, overwrite.conflictCount)
        assertEquals(ImportConflictPolicy.OVERWRITE, overwrite.policy)
        assertTrue(db.starDao().getAll().isNotEmpty())
        assertNotNull(db.categoryDao().getById("c1"))

        val again = repository.apply(treeBackup, ImportConflictPolicy.OVERWRITE, 2) as ImportApplyResult.Applied
        assertEquals(0, again.importedStars)
        assertEquals(2, again.overwrittenStars)
        assertEquals(0, again.insertedCategories)
        assertEquals(1, again.overwrittenCategories)
        assertEquals(2, db.starDao().getAll().size)
    }
}
