package com.stardust.app.lan

import android.app.Application
import com.stardust.app.data.local.StardustDatabase
import com.stardust.app.data.local.entity.CategoryEntity
import com.stardust.app.data.local.entity.StarEntity
import com.stardust.app.data.local.entity.StarStatus
import com.stardust.app.data.newTestDatabase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Real Room/Robolectric coverage for the LAN write store: the pure-JVM
 * [LanStarMutationServiceTest] fake bumps once per call, so this locks the
 * optimistic-lock contract to the production SQLite implementation as well.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class RoomLanStarStoreTest {
    private lateinit var db: StardustDatabase
    private lateinit var service: LanStarMutationService
    private var now = 1_000L

    @Before
    fun setUp() {
        db = newTestDatabase()
        service = LanStarMutationService(RoomLanStarStore(db), nowMillis = { now })
    }

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun createStar(): StarEntity {
        val result = service.createStar(LanCreateStarRequest(content = "初始灵感"))
        assertTrue(result is LanMutationResult.Success)
        return (result as LanMutationResult.Success).value
    }

    private suspend fun update(id: String, expectedVersion: Int, req: LanUpdateStarRequest): StarEntity {
        val result = service.updateStar(id, req.copy(expectedVersion = expectedVersion))
        assertTrue("expected Success but was $result", result is LanMutationResult.Success)
        return (result as LanMutationResult.Success).value
    }

    @Test
    fun multiFieldPatchBumpsVersionOnceAndMergesAllFields() = runBlocking {
        db.categoryDao().insert(
            CategoryEntity(id = "c1", name = "分类", colorHex = "#DFC088", sortOrder = 0, createdAt = 100L),
        )
        val created = createStar()

        now = 2_000L
        val updated = update(
            created.id,
            expectedVersion = 1,
            req = LanUpdateStarRequest(
                expectedVersion = 1,
                content = "更新后的灵感",
                hasCategoryId = true,
                categoryId = "c1",
                status = StarStatus.INCUBATING,
                hasConstellationName = true,
                constellationName = " 北辰 ",
                hasPosition = true,
                posX = 12.5,
                posY = -8.0,
                isManualPos = true,
            ),
        )

        assertEquals(2, updated.version)
        assertEquals("更新后的灵感", updated.content)
        assertEquals("c1", updated.categoryId)
        assertEquals("北辰", updated.constellationName)
        assertEquals(StarStatus.INCUBATING, updated.status)
        assertEquals(12.5, updated.posX, 0.0)
        assertEquals(-8.0, updated.posY, 0.0)
        assertTrue(updated.isManualPos)
        assertNull(updated.landedAt)
        assertEquals(created.createdAt, updated.createdAt)
        assertEquals(2_000L, updated.updatedAt)
        assertEquals(2_000L, updated.lastInteractedAt)
        assertEquals(updated, service.getStar(created.id))
    }

    @Test
    fun staleMultiFieldPatchIsRejectedWithoutPartialWrite() = runBlocking {
        val created = createStar()
        now = 2_000L
        val first = update(created.id, 1, LanUpdateStarRequest(expectedVersion = 1, content = "v2"))

        now = 3_000L
        val stale = service.updateStar(
            created.id,
            LanUpdateStarRequest(
                expectedVersion = 1,
                content = "stale",
                status = StarStatus.LANDED,
            ),
        )

        assertTrue(stale is LanMutationResult.Conflict)
        val conflict = stale as LanMutationResult.Conflict
        assertEquals(1, conflict.expectedVersion)
        assertEquals(2, conflict.actualVersion)
        assertEquals(first, conflict.serverSnapshot)
        val persisted = service.getStar(created.id)!!
        assertEquals(2, persisted.version)
        assertEquals("v2", persisted.content)
        assertEquals(StarStatus.RAW, persisted.status)
        assertEquals(2_000L, persisted.updatedAt)
        assertNull(persisted.landedAt)
    }

    @Test
    fun landedTimestampSemanticsSurvivePartialUpdates() = runBlocking {
        val created = createStar()

        now = 2_000L
        val landed = update(created.id, 1, LanUpdateStarRequest(expectedVersion = 1, status = StarStatus.LANDED))
        assertEquals(2, landed.version)
        assertEquals(2_000L, landed.landedAt)

        now = 3_000L
        val editedWhileLanded = update(
            created.id,
            2,
            LanUpdateStarRequest(expectedVersion = 2, content = "落地后编辑"),
        )
        assertEquals(3, editedWhileLanded.version)
        assertEquals(2_000L, editedWhileLanded.landedAt)
        assertEquals(3_000L, editedWhileLanded.updatedAt)

        now = 4_000L
        val incubating = update(
            created.id,
            3,
            LanUpdateStarRequest(expectedVersion = 3, status = StarStatus.INCUBATING),
        )
        assertEquals(4, incubating.version)
        assertNull(incubating.landedAt)

        now = 5_000L
        val landedAgain = update(created.id, 4, LanUpdateStarRequest(expectedVersion = 4, status = StarStatus.LANDED))
        assertEquals(5, landedAgain.version)
        assertEquals(5_000L, landedAgain.landedAt)

        now = 6_000L
        val landedNoop = update(created.id, 5, LanUpdateStarRequest(expectedVersion = 5, status = StarStatus.LANDED))
        assertEquals(6, landedNoop.version)
        assertEquals(5_000L, landedNoop.landedAt)
    }

    @Test
    fun nullablePatchFieldsClearAndUntouchedFieldsRemain() = runBlocking {
        db.categoryDao().insert(
            CategoryEntity(id = "c1", name = "分类", colorHex = "#DFC088", sortOrder = 0, createdAt = 100L),
        )
        val created = createStar()
        update(
            created.id,
            1,
            LanUpdateStarRequest(
                expectedVersion = 1,
                hasCategoryId = true,
                categoryId = "c1",
                hasConstellationName = true,
                constellationName = "北辰",
                hasPosition = true,
                posX = 5.0,
                posY = 6.0,
                isManualPos = true,
            ),
        )

        now = 2_000L
        val cleared = update(
            created.id,
            2,
            LanUpdateStarRequest(
                expectedVersion = 2,
                hasCategoryId = true,
                categoryId = null,
                hasConstellationName = true,
                constellationName = "   ",
            ),
        )

        assertEquals(3, cleared.version)
        assertNull(cleared.categoryId)
        assertNull(cleared.constellationName)
        assertEquals(5.0, cleared.posX, 0.0)
        assertEquals(6.0, cleared.posY, 0.0)
        assertTrue(cleared.isManualPos)
        assertEquals(cleared, service.getStar(created.id))
    }
}
