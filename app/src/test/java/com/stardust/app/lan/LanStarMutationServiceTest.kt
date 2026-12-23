package com.stardust.app.lan

import com.stardust.app.data.local.entity.CategoryEntity
import com.stardust.app.data.local.entity.StarEntity
import com.stardust.app.data.local.entity.StarStatus
import com.stardust.app.data.repository.StarDeleteMode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LanStarMutationServiceTest {
    private var now = 1_000L
    private val fakeStore = FakeLanStarStore()
    private val service = LanStarMutationService(
        store = fakeStore,
        nowMillis = { now },
        newId = { "star-created" },
    )

    @Test
    fun createAndUpdateWithMatchingExpectedVersionBumpVersion() = runBlocking {
        val created = service.createStar(LanCreateStarRequest(content = "  初始灵感  "))
        assertTrue(created is LanMutationResult.Success)
        val star = (created as LanMutationResult.Success).value
        assertEquals("star-created", star.id)
        assertEquals("初始灵感", star.content)
        assertEquals(1, star.version)

        now = 2_000L
        val updated = service.updateStar(
            id = star.id,
            req = LanUpdateStarRequest(
                expectedVersion = 1,
                content = "更新后的灵感",
                status = StarStatus.INCUBATING,
            ),
        )
        assertTrue(updated is LanMutationResult.Success)
        val next = (updated as LanMutationResult.Success).value
        assertEquals(2, next.version)
        assertEquals("更新后的灵感", next.content)
        assertEquals(StarStatus.INCUBATING, next.status)
        assertEquals(2_000L, next.updatedAt)
    }

    @Test
    fun staleExpectedVersionReturnsConflictWithLatestServerSnapshot() = runBlocking {
        val created = (service.createStar(LanCreateStarRequest(id = "s1", content = "v1")) as LanMutationResult.Success).value
        now = 2_000L
        val firstUpdate = service.updateStar("s1", LanUpdateStarRequest(expectedVersion = created.version, content = "v2"))
        assertTrue(firstUpdate is LanMutationResult.Success)

        now = 3_000L
        val staleUpdate = service.updateStar("s1", LanUpdateStarRequest(expectedVersion = 1, content = "stale"))
        assertTrue(staleUpdate is LanMutationResult.Conflict)
        val conflict = staleUpdate as LanMutationResult.Conflict
        assertEquals("s1", conflict.starId)
        assertEquals(1, conflict.expectedVersion)
        assertEquals(2, conflict.actualVersion)
        assertNotNull(conflict.serverSnapshot)
        assertEquals("v2", conflict.serverSnapshot?.content)
        assertEquals(2, conflict.serverSnapshot?.version)

        val conflictJson = LanJsonCodec.encodeConflict(conflict)
        assertTrue(conflictJson.contains("\"error\":\"VERSION_CONFLICT\""))
        assertTrue(conflictJson.contains("\"serverSnapshot\""))
        assertTrue(conflictJson.contains("\"actualVersion\":2"))
    }

    @Test
    fun deleteEnforcesExpectedVersionAndReparentsChildren() = runBlocking {
        service.createStar(LanCreateStarRequest(id = "parent", content = "父星"))
        service.createStar(LanCreateStarRequest(id = "child", content = "子星", parentId = "parent"))

        now = 2_000L
        service.updateStar("parent", LanUpdateStarRequest(expectedVersion = 1, content = "父星 v2"))

        val staleDelete = service.deleteStar(
            "parent",
            LanDeleteStarRequest(expectedVersion = 1, mode = StarDeleteMode.REPARENT_CHILDREN),
        )
        assertTrue(staleDelete is LanMutationResult.Conflict)
        assertEquals(2, (staleDelete as LanMutationResult.Conflict).actualVersion)
        assertNotNull(service.getStar("parent"))

        val okDelete = service.deleteStar(
            "parent",
            LanDeleteStarRequest(expectedVersion = 2, mode = StarDeleteMode.REPARENT_CHILDREN),
        )
        assertTrue(okDelete is LanMutationResult.Success)
        assertEquals(1, (okDelete as LanMutationResult.Success).value.deletedCount)
        assertNull(service.getStar("parent"))
        val child = service.getStar("child")
        assertNotNull(child)
        assertNull(child?.parentId)
        assertEquals(2, child?.version)
    }

    @Test
    fun updateDecodeAcceptsExplicitNullToClearCategoryAndConstellation() {
        val decoded = LanJsonCodec.decodeUpdateStar(
            """{"expectedVersion":3,"categoryId":null,"constellationName":null}""",
        )
        assertTrue(decoded is DecodeResult.Ok)
        val req = (decoded as DecodeResult.Ok).value
        assertEquals(3, req.expectedVersion)
        assertTrue(req.hasCategoryId)
        assertNull(req.categoryId)
        assertTrue(req.hasConstellationName)
        assertNull(req.constellationName)
    }

    @Test
    fun writeDecodersRejectMissingExpectedVersion() {
        assertTrue(LanJsonCodec.decodeUpdateStar("""{"content":"hi"}""") is DecodeResult.Error)
        assertTrue(LanJsonCodec.decodeMoveStar("""{"parentId":null}""") is DecodeResult.Error)
        assertTrue(LanJsonCodec.decodeReignite("""{}""") is DecodeResult.Error)
        assertTrue(LanJsonCodec.decodeDeleteStar("""{"mode":"REPARENT_CHILDREN"}""") is DecodeResult.Error)
    }

    @Test
    fun decodersRejectInvalidCoordinatesAndNonStringDeleteMode() {
        assertTrue(LanJsonCodec.decodeCreateStar("""{"content":"hi","posX":"bad"}""") is DecodeResult.Error)
        assertTrue(LanJsonCodec.decodeCreateStar("""{"content":"hi","posY":null}""") is DecodeResult.Error)
        assertTrue(LanJsonCodec.decodeDeleteStar("""{"expectedVersion":1,"mode":null}""") is DecodeResult.Error)
        assertTrue(LanJsonCodec.decodeDeleteStar("""{"expectedVersion":1,"mode":123}""") is DecodeResult.Error)
    }

    @Test
    fun reigniteChecksExpectedVersionWithoutBumpingVersion() = runBlocking {
        service.createStar(LanCreateStarRequest(id = "r1", content = "星"))
        val bad = service.reigniteStar("r1", LanReigniteRequest(expectedVersion = 2))
        assertTrue(bad is LanMutationResult.Conflict)

        now = 5_000L
        val ok = service.reigniteStar("r1", LanReigniteRequest(expectedVersion = 1))
        assertTrue(ok is LanMutationResult.Success)
        val star = (ok as LanMutationResult.Success).value
        assertEquals(1, star.version)
        assertEquals(5_000L, star.lastInteractedAt)
    }

    private class FakeLanStarStore : LanStarStore {
        private val stars = LinkedHashMap<String, StarEntity>()
        private val categories = LinkedHashMap<String, CategoryEntity>()

        override suspend fun getAllStars(): List<StarEntity> = stars.values.toList()
        override suspend fun getStarById(id: String): StarEntity? = stars[id]
        override suspend fun getAllCategories(): List<CategoryEntity> = categories.values.toList()

        override suspend fun createStar(
            req: LanCreateStarRequest,
            id: String,
            now: Long,
        ): LanMutationResult<StarEntity> {
            val star = StarEntity(
                id = id,
                content = req.content,
                categoryId = req.categoryId,
                parentId = req.parentId,
                constellationName = req.constellationName,
                status = req.status,
                posX = req.posX,
                posY = req.posY,
                isManualPos = req.isManualPos,
                version = 1,
                createdAt = now,
                updatedAt = now,
                lastInteractedAt = now,
                landedAt = if (req.status == StarStatus.LANDED) now else null,
                externalRef = req.externalRef,
            )
            stars[id] = star
            return LanMutationResult.Success(star)
        }

        override suspend fun updateStar(
            id: String,
            req: LanUpdateStarRequest,
            now: Long,
        ): LanMutationResult<StarEntity> {
            val current = stars[id] ?: return LanMutationResult.NotFound("not found")
            if (current.version != req.expectedVersion) {
                return LanMutationResult.Conflict(id, req.expectedVersion, current.version, current)
            }
            val updated = current.copy(
                content = req.content ?: current.content,
                categoryId = if (req.hasCategoryId) req.categoryId else current.categoryId,
                status = req.status ?: current.status,
                constellationName = if (req.hasConstellationName) req.constellationName else current.constellationName,
                posX = req.posX ?: current.posX,
                posY = req.posY ?: current.posY,
                isManualPos = req.isManualPos ?: current.isManualPos,
                version = current.version + 1,
                updatedAt = now,
                lastInteractedAt = now,
            )
            stars[id] = updated
            return LanMutationResult.Success(updated)
        }

        override suspend fun moveStar(
            id: String,
            req: LanMoveStarRequest,
            now: Long,
        ): LanMutationResult<StarEntity> {
            val current = stars[id] ?: return LanMutationResult.NotFound("not found")
            if (current.version != req.expectedVersion) {
                return LanMutationResult.Conflict(id, req.expectedVersion, current.version, current)
            }
            val updated = current.copy(
                parentId = req.parentId,
                version = current.version + 1,
                updatedAt = now,
                lastInteractedAt = now,
            )
            stars[id] = updated
            return LanMutationResult.Success(updated)
        }

        override suspend fun reigniteStar(
            id: String,
            req: LanReigniteRequest,
            now: Long,
        ): LanMutationResult<StarEntity> {
            val current = stars[id] ?: return LanMutationResult.NotFound("not found")
            if (current.version != req.expectedVersion) {
                return LanMutationResult.Conflict(id, req.expectedVersion, current.version, current)
            }
            val updated = current.copy(lastInteractedAt = now)
            stars[id] = updated
            return LanMutationResult.Success(updated)
        }

        override suspend fun deleteStar(
            id: String,
            req: LanDeleteStarRequest,
            now: Long,
        ): LanMutationResult<LanDeleteOutcome> {
            val current = stars[id] ?: return LanMutationResult.NotFound("not found")
            if (current.version != req.expectedVersion) {
                return LanMutationResult.Conflict(id, req.expectedVersion, current.version, current)
            }
            if (req.mode == StarDeleteMode.REPARENT_CHILDREN) {
                stars.values.filter { it.parentId == id }.forEach { child ->
                    stars[child.id] = child.copy(
                        parentId = current.parentId,
                        version = child.version + 1,
                        updatedAt = now,
                    )
                }
                stars.remove(id)
                return LanMutationResult.Success(LanDeleteOutcome(id, req.mode, 1))
            }
            stars.remove(id)
            return LanMutationResult.Success(LanDeleteOutcome(id, req.mode, 1))
        }
    }
}
