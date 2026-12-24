package com.stardust.app.ui.starmap

import com.stardust.app.core.theme.DormancyMode
import com.stardust.app.core.theme.DormancyParams
import com.stardust.app.data.local.entity.StarEntity
import com.stardust.app.data.local.entity.StarStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM coverage for the strict 30-day dimming rule and the refresh
 * schedule used by the foreground/resume timer.
 */
class StarDimRefreshTest {
    private val day = 24L * 60 * 60 * 1000
    private val dimAfter = StarRenderSnapshot.DEFAULT_DIM_AFTER_MILLIS

    @Test
    fun dimBoundary_isStrictlyAfter30Days_andNextRefreshIsDuePlusOne() {
        val now = 100L * day
        val leaf = star("leaf", last = now - dimAfter)

        val before = StarRenderSnapshot.build(listOf(leaf), now - 1)
        assertFalse(before.byId.getValue("leaf").isDimmed)
        assertEquals(now + 1, StarDimRefresh.nextRefreshAt(before))
        assertEquals(2L, StarDimRefresh.delayMillis(before))

        val atDue = StarRenderSnapshot.build(listOf(leaf), now)
        assertFalse("strict > : the due instant is still bright", atDue.byId.getValue("leaf").isDimmed)
        assertEquals(now + 1, StarDimRefresh.nextRefreshAt(atDue))
        assertEquals(1L, StarDimRefresh.delayMillis(atDue))

        val afterDue = StarRenderSnapshot.build(listOf(leaf), now + 1)
        assertTrue(afterDue.byId.getValue("leaf").isDimmed)
        assertNull(StarDimRefresh.nextRefreshAt(afterDue))
        assertNull(StarDimRefresh.delayMillis(afterDue))
    }

    @Test
    fun nextRefresh_picksEarliestPendingRawLeaf_only() {
        val now = 100L * day
        val soon = star("soon", last = now - dimAfter + 1_000)
        val later = star("later", last = now - dimAfter + 5_000)
        val old = star("old", last = now - dimAfter - 1)
        val parent = star("parent", last = now - dimAfter - 1)
        val child = star("child", last = now, parent = "parent")
        val landed = star("landed", last = now - dimAfter + 500, status = StarStatus.LANDED)

        val snapshot = StarRenderSnapshot.build(
            listOf(soon, later, old, parent, child, landed),
            now,
        )
        val byId = snapshot.byId
        assertTrue(byId.getValue("old").isDimmed)
        assertFalse(byId.getValue("soon").isDimmed)
        assertNull("RAW parent is not a leaf", byId.getValue("parent").dimDueAtMillis)
        assertNull("LANDED never dims", byId.getValue("landed").dimDueAtMillis)
        assertEquals(now + 1_000L, byId.getValue("soon").dimDueAtMillis)
        assertEquals(now + 1_001L, StarDimRefresh.nextRefreshAt(snapshot))
        assertEquals(1_001L, StarDimRefresh.delayMillis(snapshot))
    }

    @Test
    fun applyDimmingFalse_bypassesDimmingAndScheduling_forS6Replay() {
        val now = 100L * day
        val leaf = star("leaf", last = now - dimAfter - 10_000)
        val snapshot = StarRenderSnapshot.build(listOf(leaf), now, applyDimming = false)
        val node = snapshot.byId.getValue("leaf")
        assertFalse(node.isDimmed)
        assertNull(node.dimDueAtMillis)
        assertNull(StarDimRefresh.nextRefreshAt(snapshot))
        assertNull(StarDimRefresh.delayMillis(snapshot))
    }

    @Test
    fun emptyTreeAndAlreadyDimmedTree_haveNoPendingRefresh() {
        val now = 100L * day
        val empty = StarRenderSnapshot.build(emptyList(), now)
        assertNull(StarDimRefresh.nextRefreshAt(empty))
        assertNull(StarDimRefresh.delayMillis(empty))

        val allDimmed = StarRenderSnapshot.build(
            listOf(star("leaf", last = now - dimAfter - 1)),
            now,
        )
        assertNull(StarDimRefresh.nextRefreshAt(allDimmed))
        assertNull(StarDimRefresh.delayMillis(allDimmed))
    }

    private fun star(
        id: String,
        last: Long,
        parent: String? = null,
        status: StarStatus = StarStatus.RAW,
    ): StarEntity = StarEntity(
        id = id,
        content = id,
        parentId = parent,
        status = status,
        createdAt = last,
        updatedAt = last,
        lastInteractedAt = last,
    )

    @Test
    fun rampRefresh_isCappedAtSixHours_andStopsAtTheFloorBoundary() {
        val now = 100L * day
        val ramp = DormancyParams(mode = DormancyMode.RAMP, floor = 0.35f, exponent = 1f, windowDays = 30)
        val far = star("far", last = now - 10L * day) // due = now + 20 days
        val farSnapshot = StarRenderSnapshot.build(listOf(far), now, dormancy = ramp)
        assertEquals(now + StarDimRefresh.RAMP_REFRESH_INTERVAL_MILLIS, StarDimRefresh.nextRefreshAt(farSnapshot))
        assertEquals(StarDimRefresh.RAMP_REFRESH_INTERVAL_MILLIS, StarDimRefresh.delayMillis(farSnapshot))

        val nearing = star("nearing", last = now - 30L * day + 2L * 60 * 60 * 1000) // due = now + 2h
        val nearingSnapshot = StarRenderSnapshot.build(listOf(nearing), now, dormancy = ramp)
        assertEquals(now + 2L * 60 * 60 * 1000, StarDimRefresh.nextRefreshAt(nearingSnapshot))
        assertEquals(2L * 60 * 60 * 1000, StarDimRefresh.delayMillis(nearingSnapshot))

        val atFloor = StarRenderSnapshot.build(
            listOf(star("nearing", last = now - 30L * day + 2L * 60 * 60 * 1000)),
            now + 2L * 60 * 60 * 1000,
            dormancy = ramp,
        )
        assertNull("RAMP is at floor after 30 days; no more frame is needed", StarDimRefresh.nextRefreshAt(atFloor))
        assertNull(StarDimRefresh.delayMillis(atFloor))

        val bypass = StarRenderSnapshot.build(listOf(far), now, applyDimming = false, dormancy = ramp)
        assertNull(StarDimRefresh.nextRefreshAt(bypass))
        assertNull(StarDimRefresh.delayMillis(bypass))
    }
}
