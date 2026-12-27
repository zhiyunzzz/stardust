package com.stardust.app.ui.starmap

import android.view.MotionEvent
import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure JVM coverage for the settle-to-lift, snap-ring and drop policy. */
class StarDragPolicyTest {
    private val anchorA = StarDragPolicy.SnapAnchor(
        id = "a",
        world = Offset(0f, 0f),
        effectiveRadiusDp = 4f,
    )
    private val anchorB = StarDragPolicy.SnapAnchor(
        id = "b",
        world = Offset(30f, 0f),
        effectiveRadiusDp = 12f,
    )

    @Test
    fun dwell_requires350msAndAtMost6dpScreenDrift() {
        val density = 3f
        val origin = Offset(100f, 100f)
        val edge = Offset(118f, 100f) // exactly 6dp at 3x density

        assertEquals(350L, StarDragPolicy.DWELL_MS)
        assertEquals(6f, StarDragPolicy.MAX_DWELL_DRIFT_DP, 0f)
        assertTrue(StarDragPolicy.withinDwellDrift(origin, edge, density))
        assertFalse(StarDragPolicy.withinDwellDrift(origin, Offset(118.01f, 100f), density))
        assertFalse("diagonal drift uses Euclidean distance", StarDragPolicy.withinDwellDrift(origin, Offset(113f, 113f), density))

        assertTrue(StarDragPolicy.dwellSatisfied(350L, origin, edge, density))
        assertFalse(StarDragPolicy.dwellSatisfied(349L, origin, origin, density))
        assertFalse(
            "moving beyond 6dp before the deadline still yields to pan after 350ms",
            StarDragPolicy.dwellSatisfied(600L, origin, Offset(118.5f, 100f), density),
        )
    }

    @Test
    fun commitDistance_isMeasuredInDpNotRawPixels() {
        assertEquals(1f, StarDragPolicy.commitDistancePx(1f), 0f)
        assertEquals(3f, StarDragPolicy.commitDistancePx(3f), 0f)
        assertEquals(2.625f, StarDragPolicy.commitDistancePx(2.625f), 0f)
    }

    @Test
    fun snapRadius_usesLiveGlyphWithFloor_andAdds8dpOnlyForActiveExit() {
        assertEquals(24f, StarDragPolicy.baseSnapRadiusDp(anchorA), 0f)
        // B's glyph (12dp + 8dp) is still under the 24dp minimum hit ring.
        assertEquals(24f, StarDragPolicy.baseSnapRadiusDp(anchorB), 0f)
        val aboveFloor = StarDragPolicy.SnapAnchor("large", Offset.Zero, effectiveRadiusDp = 20f)
        assertEquals(28f, StarDragPolicy.baseSnapRadiusDp(aboveFloor), 0f)
        val activeBase = StarDragPolicy.SnapAnchor("live", Offset.Zero, effectiveRadiusDp = 31f)
        assertEquals(39f, StarDragPolicy.baseSnapRadiusDp(activeBase), 0f)
        assertEquals(72f, StarDragPolicy.snapRadiusPx(anchorA, active = false, densityPx = 3f), 0f)
        assertEquals(96f, StarDragPolicy.snapRadiusPx(anchorA, active = true, densityPx = 3f), 0f)
        assertEquals(8f, StarDragPolicy.SNAP_HYSTERESIS_DP, 0f)
    }

    @Test
    fun targetResolution_insideBaseRingAcquires_andExactBoundaryIsInclusive() {
        val inside = StarDragPolicy.resolveTarget(
            draggedId = "drag",
            draggedWorld = Offset(71.9f, 0f),
            anchors = listOf(anchorA),
            descendantIds = emptySet(),
            activeTargetId = null,
            densityPx = 3f,
        )
        assertEquals(StarDragPolicy.SnapResolution.Valid(anchorA), inside)

        val boundary = StarDragPolicy.resolveTarget(
            draggedId = "drag",
            draggedWorld = Offset(72f, 0f),
            anchors = listOf(anchorA),
            descendantIds = emptySet(),
            activeTargetId = null,
            densityPx = 3f,
        )
        assertEquals(StarDragPolicy.SnapResolution.Valid(anchorA), boundary)

        val outside = StarDragPolicy.resolveTarget(
            draggedId = "drag",
            draggedWorld = Offset(72.1f, 0f),
            anchors = listOf(anchorA),
            descendantIds = emptySet(),
            activeTargetId = null,
            densityPx = 3f,
        )
        assertEquals(StarDragPolicy.SnapResolution.None, outside)
    }

    @Test
    fun activeTarget_keepsOwnershipAcross8dpBand_andReleasesOnlyPastExit() {
        // At 3x density: base 24dp = 72px, exit 32dp = 96px.
        val keptAcquired = StarDragPolicy.resolveTarget(
            draggedId = "drag",
            draggedWorld = Offset(72.5f, 0f),
            anchors = listOf(anchorA),
            descendantIds = emptySet(),
            activeTargetId = "a",
            densityPx = 3f,
        )
        assertEquals(StarDragPolicy.SnapResolution.Valid(anchorA), keptAcquired)

        val keptFarEdge = StarDragPolicy.resolveTarget(
            draggedId = "drag",
            draggedWorld = Offset(0f, 96f),
            anchors = listOf(anchorA),
            descendantIds = emptySet(),
            activeTargetId = "a",
            densityPx = 3f,
        )
        assertEquals(StarDragPolicy.SnapResolution.Valid(anchorA), keptFarEdge)

        val released = StarDragPolicy.resolveTarget(
            draggedId = "drag",
            draggedWorld = Offset(96.1f, 0f),
            anchors = listOf(anchorA),
            descendantIds = emptySet(),
            activeTargetId = "a",
            densityPx = 3f,
        )
        assertEquals(StarDragPolicy.SnapResolution.None, released)

        // Entering the same 8dp outer band without prior ownership never acquires.
        val notYetOwned = StarDragPolicy.resolveTarget(
            draggedId = "drag",
            draggedWorld = Offset(80f, 0f),
            anchors = listOf(anchorA),
            descendantIds = emptySet(),
            activeTargetId = null,
            densityPx = 3f,
        )
        assertEquals(StarDragPolicy.SnapResolution.None, notYetOwned)
    }

    @Test
    fun activeOwnership_doesNotFlickerTowardADifferentRingInsideTheHysteresisBand() {
        // A is active at its 72px edge + 4px. B's centre is 90px away; world x=76
        // is inside B's 72px base ring too, but the owned A must not flicker.
        val held = StarDragPolicy.resolveTarget(
            draggedId = "drag",
            draggedWorld = Offset(76f, 0f),
            anchors = listOf(anchorA, anchorB.copy(world = Offset(90f, 0f))),
            descendantIds = emptySet(),
            activeTargetId = "a",
            densityPx = 3f,
        )
        assertEquals(StarDragPolicy.SnapResolution.Valid(anchorA), held)
    }

    @Test
    fun nearestRingWinsWhenNoTargetIsActive() {
        val resolved = StarDragPolicy.resolveTarget(
            draggedId = "drag",
            draggedWorld = Offset(24f, 0f),
            anchors = listOf(anchorA, anchorB),
            descendantIds = emptySet(),
            activeTargetId = null,
            densityPx = 1f,
        )
        // A is exactly on its 24dp ring; B is 6dp from its centre and dominates
        // the normalized distance.
        assertEquals(StarDragPolicy.SnapResolution.Valid(anchorB), resolved)
    }

    @Test
    fun selfAndDescendants_areInvalidTargets_neverAttachCandidates() {
        val self = StarDragPolicy.resolveTarget(
            draggedId = "a",
            draggedWorld = Offset(10f, 0f),
            anchors = listOf(anchorA),
            descendantIds = emptySet(),
            activeTargetId = null,
            densityPx = 1f,
        )
        assertTrue(self is StarDragPolicy.SnapResolution.Invalid)
        assertEquals("a", StarDragPolicy.targetId(self))
        assertEquals(
            StarDragPolicy.DropOutcome.Reject,
            StarDragPolicy.dropOutcome(moved = true, resolution = self),
        )

        val descendant = StarDragPolicy.resolveTarget(
            draggedId = "a",
            draggedWorld = Offset(10f, 0f),
            anchors = listOf(anchorA),
            descendantIds = setOf("a"),
            activeTargetId = null,
            densityPx = 1f,
        )
        assertEquals(StarDragPolicy.SnapResolution.Invalid(anchorA), descendant)
        assertEquals(
            StarDragPolicy.DropOutcome.Reject,
            StarDragPolicy.dropOutcome(moved = true, resolution = descendant),
        )
    }

    @Test
    fun blankReleaseMoves_stationaryReleaseCancels_andLegalTargetAttaches() {
        val blank = StarDragPolicy.resolveTarget(
            draggedId = "drag",
            draggedWorld = Offset(500f, 0f),
            anchors = listOf(anchorA, anchorB),
            descendantIds = emptySet(),
            activeTargetId = "a",
            densityPx = 1f,
        )
        assertEquals(StarDragPolicy.SnapResolution.None, blank)
        assertNull(StarDragPolicy.targetId(blank))
        assertEquals(
            "blank-space release keeps the parent and only moves coordinates",
            StarDragPolicy.DropOutcome.Move,
            StarDragPolicy.dropOutcome(moved = true, resolution = blank),
        )
        assertEquals(
            "lifting without travel is not a drop",
            StarDragPolicy.DropOutcome.Cancel,
            StarDragPolicy.dropOutcome(moved = false, resolution = StarDragPolicy.SnapResolution.Valid(anchorA)),
        )
        assertEquals(
            StarDragPolicy.DropOutcome.Attach,
            StarDragPolicy.dropOutcome(moved = true, resolution = StarDragPolicy.SnapResolution.Valid(anchorA)),
        )
    }

    @Test
    fun movedAwayFromEveryStar_isMove_notReject() {
        // Leaving the candidate's hysteresis ring resolves back to None; the
        // release must become a pure move rather than an invalid drop.
        val none = StarDragPolicy.resolveTarget(
            draggedId = "drag",
            draggedWorld = Offset(500f, 0f),
            anchors = listOf(anchorA, anchorB),
            descendantIds = emptySet(),
            activeTargetId = "a",
            densityPx = 1f,
        )
        assertEquals(StarDragPolicy.SnapResolution.None, none)
        assertEquals(
            StarDragPolicy.DropOutcome.Move,
            StarDragPolicy.dropOutcome(moved = true, resolution = none),
        )
        assertNull(StarDragPolicy.targetId(none))
    }

    @Test
    fun descendantIds_areStrict_iterative_andSurviveCorruptCycles() {
        val tree = mapOf(
            "root" to null,
            "child" to "root",
            "grand" to "child",
            "sibling" to "root",
            "other" to null,
        )
        assertEquals(
            setOf("child", "grand", "sibling"),
            StarDragPolicy.descendantIdsOf("root", tree),
        )
        assertEquals(setOf("grand"), StarDragPolicy.descendantIdsOf("child", tree))
        assertEquals(emptySet<String>(), StarDragPolicy.descendantIdsOf("other", tree))

        val corruptCycle = mapOf("r" to "c", "c" to "r", "d" to "c", "o" to null)
        assertEquals(
            "a pre-existing r<->c cycle must terminate and never list r as its own descendant",
            setOf("c", "d"),
            StarDragPolicy.descendantIdsOf("r", corruptCycle),
        )
        val selfParent = mapOf("x" to "x", "y" to "x", "z" to "y")
        assertEquals(setOf("y", "z"), StarDragPolicy.descendantIdsOf("x", selfParent))
    }

    @Test
    fun moveCommit_isOneDpOnScreen_soCameraScaleChangesTheWorldGuard() {
        val densityPx = 3f // 1dp guard = 3 physical px on screen
        assertFalse(
            "2.8px on screen is below the 1dp guard",
            StarDragPolicy.hasMoved(worldDistancePx = 7f, densityPx = densityPx, viewportScale = 0.4f),
        )
        assertTrue(
            "4px on screen clears the guard at 0.4x zoom",
            StarDragPolicy.hasMoved(worldDistancePx = 10f, densityPx = densityPx, viewportScale = 0.4f),
        )
        assertFalse(
            "exactly 1dp is not enough travel",
            StarDragPolicy.hasMoved(worldDistancePx = 3f, densityPx = densityPx, viewportScale = 1f),
        )
        assertTrue(
            "at 4x zoom a sub-world-pixel 0.76px movement is 3.04px on screen",
            StarDragPolicy.hasMoved(worldDistancePx = 0.76f, densityPx = densityPx, viewportScale = 4f),
        )
        assertFalse(
            "at 4x zoom 0.74 world px is still only 2.96px on screen",
            StarDragPolicy.hasMoved(worldDistancePx = 0.74f, densityPx = densityPx, viewportScale = 4f),
        )
        assertFalse(StarDragPolicy.hasMoved(Float.NaN, densityPx, 1f))
        assertFalse(StarDragPolicy.hasMoved(Float.POSITIVE_INFINITY, densityPx, 1f))
    }

    @Test
    fun overlayHairline_convertsOnePhysicalPixelIntoCameraScaledWorldUnits() {
        assertEquals(2f, StarDragPolicy.overlayHairlineWorldPx(0.5f), 1e-6f)
        assertEquals(1f, StarDragPolicy.overlayHairlineWorldPx(1f), 1e-6f)
        assertEquals(0.25f, StarDragPolicy.overlayHairlineWorldPx(4f), 1e-6f)
        assertEquals(1f, StarDragPolicy.overlayHairlineWorldPx(0f), 1e-6f)
        assertEquals(1f, StarDragPolicy.overlayHairlineWorldPx(Float.NaN), 1e-6f)
        assertEquals(1f, StarDragPolicy.overlayHairlineWorldPx(-2f), 1e-6f)
    }

    @Test
    fun cancelWithoutPlatformEvent_orAndroidActionCancel_isNotAnUp() {
        assertTrue(
            "synthetic pressed=false without MotionEvent is a Compose reset, never a drop",
            StarDragPolicy.isCancelEvent(hasPlatformEvent = false, actionMasked = MotionEvent.ACTION_UP),
        )
        assertTrue(
            StarDragPolicy.isCancelEvent(
                hasPlatformEvent = true,
                actionMasked = MotionEvent.ACTION_CANCEL,
            ),
        )
        assertFalse(
            StarDragPolicy.isCancelEvent(
                hasPlatformEvent = true,
                actionMasked = MotionEvent.ACTION_UP,
            ),
        )
    }

    private fun pendingSingle(
        arbiter: StarTapArbiter,
        starId: String?,
        upPosition: Offset,
        upUptimeMillis: Long,
    ): StarTapArbiter.PendingTap =
        (arbiter.onTapUp(starId, upPosition, upUptimeMillis) as
            StarTapArbiter.TapUpResolution.PendingSingle).tap

    @Test
    fun tapArbiter_singleTapIsHeldUntilDeadline_thenFiresExactlyOnce() {
        val arbiter = StarTapArbiter(timeoutMillis = 300L, slopPx = 16f)
        assertEquals(StarTapArbiter.DownResolution.Fresh, arbiter.onDown(Offset.Zero, 1_000L))
        val pending = pendingSingle(arbiter, "star-a", Offset(8f, 8f), 1_120L)
        assertEquals("star-a", pending.hitStarId)
        assertNull("the single must not be due 1ms before its deadline", arbiter.onTimeout(pending.token, 1_419L))
        assertEquals("deadline is firstUp + doubleTapTimeout", pending, arbiter.onTimeout(pending.token, 1_420L))
        assertNull("a fired single cannot fire twice", arbiter.onTimeout(pending.token, 5_000L))
        assertNull(arbiter.pendingTap)
    }

    @Test
    fun tapArbiter_secondDownInsideWindowAndSlop_cancelsSingle_andNeedsCleanSecondUp() {
        val arbiter = StarTapArbiter(timeoutMillis = 300L, slopPx = 16f)
        val first = pendingSingle(arbiter, "star-a", Offset(10f, 10f), 1_100L)
        assertEquals(
            "firstUp to secondDown uses the platform timeout, independent of secondUp",
            StarTapArbiter.DownResolution.SecondTapCandidate,
            arbiter.onDown(Offset(20f, 15f), 1_400L),
        )
        assertNull("a paired DOWN has already cancelled the first single", arbiter.pendingTap)
        assertNull(
            "a double tap on a star must never mature into a single-tap detail",
            arbiter.onTimeout(first.token, 5_000L),
        )
        assertEquals(
            StarTapArbiter.TapUpResolution.DoubleTap,
            arbiter.onTapUp("star-a", Offset(20f, 15f), 1_800L),
        )
        assertNull(arbiter.pendingTap)
        assertNull("the second clean UP is not re-queued as a single", arbiter.onTimeout(first.token, 6_000L))
    }

    @Test
    fun tapArbiter_boundarySecondDownAtExactTimeoutAndSlopPairs() {
        val arbiter = StarTapArbiter(timeoutMillis = 300L, slopPx = 16f)
        pendingSingle(arbiter, "star-a", Offset(10f, 10f), 1_000L)
        assertEquals(
            StarTapArbiter.DownResolution.SecondTapCandidate,
            arbiter.onDown(Offset(26f, 10f), 1_300L),
        )
        assertEquals(
            StarTapArbiter.TapUpResolution.DoubleTap,
            arbiter.onTapUp("star-a", Offset(26f, 10f), 1_350L),
        )
    }

    @Test
    fun tapArbiter_lateOrDistantSecondDown_flushesFirstSingle_andStartsFreshGesture() {
        val late = StarTapArbiter(timeoutMillis = 300L, slopPx = 16f)
        val lateFirst = pendingSingle(late, "star-a", Offset(10f, 10f), 1_000L)
        assertEquals(
            "1ms past the window cannot pair",
            StarTapArbiter.DownResolution.PreviousSingle(lateFirst),
            late.onDown(Offset(10f, 10f), 1_301L),
        )
        assertNull("the flushed single is consumed once", late.onTimeout(lateFirst.token, 5_000L))
        val fresh = pendingSingle(late, "star-b", Offset(10f, 10f), 1_360L)
        assertTrue("the new gesture owns a new token", fresh.token != lateFirst.token)
        assertEquals(fresh, late.onTimeout(fresh.token, 1_660L))

        val far = StarTapArbiter(timeoutMillis = 300L, slopPx = 16f)
        val farFirst = pendingSingle(far, "star-a", Offset(0f, 0f), 2_000L)
        assertEquals(
            "16.01px exceeds the 16px slop",
            StarTapArbiter.DownResolution.PreviousSingle(farFirst),
            far.onDown(Offset(16.01f, 0f), 2_100L),
        )
        assertNull(far.onTimeout(farFirst.token, 5_000L))
    }

    @Test
    fun tapArbiter_resetForDragPanOrCancel_dropsPendingAndSecondCandidate() {
        val arbiter = StarTapArbiter(timeoutMillis = 300L, slopPx = 16f)
        val first = pendingSingle(arbiter, "star-a", Offset.Zero, 1_000L)
        assertEquals(
            StarTapArbiter.DownResolution.SecondTapCandidate,
            arbiter.onDown(Offset.Zero, 1_100L),
        )
        arbiter.reset()
        assertNull("drag acquisition discards the paired candidate", arbiter.pendingTap)
        assertNull(arbiter.onTimeout(first.token, 5_000L))
        assertTrue(
            "a lifted held-still gesture after reset is a new single, never a double tap",
            arbiter.onTapUp("star-a", Offset.Zero, 1_800L) is
                StarTapArbiter.TapUpResolution.PendingSingle,
        )
        assertNull(arbiter.onTimeout(first.token, 5_500L))

        arbiter.reset()
        val cancelled = pendingSingle(arbiter, "star-a", Offset.Zero, 2_000L)
        arbiter.reset()
        assertNull("pan or cancellation discards a plain pending single", arbiter.pendingTap)
        assertNull(arbiter.onTimeout(cancelled.token, 5_000L))
    }

    @Test
    fun tapArbiter_staleTokenCannotFireAReplacementTap() {
        val arbiter = StarTapArbiter(timeoutMillis = 300L, slopPx = 16f)
        val first = pendingSingle(arbiter, "star-a", Offset.Zero, 1_000L)
        arbiter.reset()
        val replacement = pendingSingle(arbiter, "star-b", Offset.Zero, 1_200L)
        assertNull(
            "the stale token must not consume the replacement it no longer owns",
            arbiter.onTimeout(first.token, 5_000L),
        )
        assertEquals(replacement, arbiter.pendingTap)
        assertEquals(replacement, arbiter.onTimeout(replacement.token, 1_500L))
        assertNull(arbiter.pendingTap)
    }

    @Test
    fun heldReleaseOutcome_separatesStationaryEdit_fromDragDrop_andCancel() {
        assertEquals(
            StarDragPolicy.HeldReleaseOutcome.OpenEdit,
            StarDragPolicy.resolveHeldReleaseOutcome(
                moved = false,
                cancelled = false,
                resolution = StarDragPolicy.SnapResolution.None,
            ),
        )
        assertEquals(
            StarDragPolicy.HeldReleaseOutcome.OpenEdit,
            StarDragPolicy.resolveHeldReleaseOutcome(
                moved = false,
                cancelled = false,
                resolution = StarDragPolicy.SnapResolution.Valid(anchorA),
            ),
        )
        assertEquals(
            StarDragPolicy.HeldReleaseOutcome.Discard,
            StarDragPolicy.resolveHeldReleaseOutcome(
                moved = false,
                cancelled = true,
                resolution = StarDragPolicy.SnapResolution.None,
            ),
        )
        assertEquals(
            StarDragPolicy.HeldReleaseOutcome.Discard,
            StarDragPolicy.resolveHeldReleaseOutcome(
                moved = true,
                cancelled = true,
                resolution = StarDragPolicy.SnapResolution.Valid(anchorA),
            ),
        )
        assertEquals(
            StarDragPolicy.HeldReleaseOutcome.Drop(StarDragPolicy.DropOutcome.Attach),
            StarDragPolicy.resolveHeldReleaseOutcome(
                moved = true,
                cancelled = false,
                resolution = StarDragPolicy.SnapResolution.Valid(anchorA),
            ),
        )
        assertEquals(
            StarDragPolicy.HeldReleaseOutcome.Drop(StarDragPolicy.DropOutcome.Reject),
            StarDragPolicy.resolveHeldReleaseOutcome(
                moved = true,
                cancelled = false,
                resolution = StarDragPolicy.SnapResolution.Invalid(anchorA),
            ),
        )
        assertEquals(
            StarDragPolicy.HeldReleaseOutcome.Drop(StarDragPolicy.DropOutcome.Move),
            StarDragPolicy.resolveHeldReleaseOutcome(
                moved = true,
                cancelled = false,
                resolution = StarDragPolicy.SnapResolution.None,
            ),
        )
    }
}
