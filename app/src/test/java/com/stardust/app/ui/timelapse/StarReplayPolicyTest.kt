package com.stardust.app.ui.timelapse

import com.stardust.app.data.local.entity.StarEntity
import com.stardust.app.data.local.entity.StarStatus
import com.stardust.app.ui.starmap.StarRenderSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StarReplayPolicyTest {
    private fun star(
        id: String,
        created: Long,
        status: StarStatus = StarStatus.RAW,
        landedAt: Long? = null,
        last: Long = created,
    ) = StarEntity(
        id = id,
        content = id,
        status = status,
        createdAt = created,
        updatedAt = created,
        lastInteractedAt = last,
        landedAt = landedAt,
    )

    @Test
    fun rangeOf_emptyIsNull_andSingleStarStillHasPositiveWindow() {
        assertNull(StarReplayPolicy.rangeOf(emptyList()))
        val range = StarReplayPolicy.rangeOf(listOf(star("solo", 1_000)))!!
        assertEquals(1_000L, range.startMillis)
        assertEquals(1_001L, range.endMillis)
        assertEquals(1L, range.durationMillis)
        val inverted = StarReplayRange(500, 500)
        assertEquals(1L, inverted.durationMillis)
    }

    @Test
    fun rangeOf_spansBirthsAndLandings() {
        val range = StarReplayPolicy.rangeOf(
            listOf(
                star("a", created = 100, status = StarStatus.LANDED, landedAt = 500),
                star("b", created = 300, status = StarStatus.LANDED, landedAt = 800),
            ),
        )!!
        assertEquals(100L, range.startMillis)
        assertEquals(800L, range.endMillis)
        assertEquals(700L, range.durationMillis)
    }

    @Test
    fun starsAt_hidesUnbornStars_andIncubatesLandedBeforeLanding() {
        val raw = star("raw", created = 100)
        val landed = star("landed", created = 200, status = StarStatus.LANDED, landedAt = 400)
        val input = listOf(raw, landed)

        assertTrue(StarReplayPolicy.starsAt(input, 99).isEmpty())
        assertEquals(listOf("raw"), StarReplayPolicy.starsAt(input, 100).map { it.id })
        val beforeLanding = StarReplayPolicy.starsAt(input, 399)
        assertEquals(listOf("raw", "landed"), beforeLanding.map { it.id })
        val unbornLanded = beforeLanding[1]
        assertEquals(StarStatus.INCUBATING, unbornLanded.status)
        assertNull(unbornLanded.landedAt)
        assertEquals(200L, unbornLanded.createdAt)

        val atLanding = StarReplayPolicy.starsAt(input, 400)
        assertEquals(StarStatus.LANDED, atLanding[1].status)
        assertEquals(400L, atLanding[1].landedAt)
        assertEquals(input, atLanding)
    }

    @Test
    fun starsAt_landedWithoutTimestamp_staysLanded() {
        val landed = star("legacy", created = 10, status = StarStatus.LANDED, landedAt = null)
        assertEquals(listOf(landed), StarReplayPolicy.starsAt(listOf(landed), 10))
    }

    @Test
    fun snapshotAt_neverAppliesThirtyDayDimming() {
        val day = 24L * 60 * 60 * 1000
        val ancientLeaf = star("old", created = 0, last = 0)
        val at = 60 * day
        val replay = StarReplayPolicy.snapshotAt(listOf(ancientLeaf), at)
        val live = StarRenderSnapshot.build(listOf(ancientLeaf), nowMillis = at)

        assertEquals(at, replay.generatedAtMillis)
        assertFalse(replay.isEmpty)
        assertFalse(replay.byId.getValue("old").isDimmed)
        assertNull(replay.byId.getValue("old").dimDueAtMillis)
        assertTrue(live.byId.getValue("old").isDimmed)
        assertNotNull(live.byId.getValue("old").dimDueAtMillis)
        assertTrue(StarReplayPolicy.snapshotAt(emptyList(), at).isEmpty)
    }

    @Test
    fun progressAndTimeAt_clampAndRoundTrip() {
        val range = StarReplayRange(1_000, 3_000)
        assertEquals(0f, StarReplayPolicy.progress(0, range))
        assertEquals(0f, StarReplayPolicy.progress(1_000, range))
        assertEquals(0.5f, StarReplayPolicy.progress(2_000, range))
        assertEquals(1f, StarReplayPolicy.progress(9_999, range))
        assertEquals(1_000L, StarReplayPolicy.timeAt(-1f, range))
        assertEquals(1_500L, StarReplayPolicy.timeAt(0.25f, range))
        assertEquals(3_000L, StarReplayPolicy.timeAt(1f, range))
        assertEquals(3_000L, StarReplayPolicy.timeAt(2f, range))
        val single = StarReplayRange(Long.MAX_VALUE - 1, Long.MAX_VALUE - 1)
        assertEquals(0f, StarReplayPolicy.progress(Long.MAX_VALUE - 1, single))
        assertEquals(1f, StarReplayPolicy.progress(Long.MAX_VALUE, single))
        assertEquals(Long.MAX_VALUE - 1, StarReplayPolicy.timeAt(0f, single))
        assertEquals(Long.MAX_VALUE, StarReplayPolicy.timeAt(1f, single))
    }
}
