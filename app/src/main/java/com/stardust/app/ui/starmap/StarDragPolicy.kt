package com.stardust.app.ui.starmap

import android.view.MotionEvent
import androidx.compose.ui.geometry.Offset
import kotlin.math.max

/**
 * Pure thresholds and target resolution for long-press star dragging.
 *
 * All distances are physical pixels in world space (density already applied).
 * The resolver only reads the snapshot captured when the drag began, so a
 * dragged glyph never rebuilds the Room snapshot or reflows unrelated nodes.
 */
internal object StarDragPolicy {
    /** Hold still this long before the glyph lifts under the finger. */
    const val DWELL_MS = 350L

    /** More than this much screen drift during the hold yields to canvas pan. */
    const val MAX_DWELL_DRIFT_DP = 6f

    /** Once acquired, a target ring must be left by this much extra travel. */
    const val SNAP_HYSTERESIS_DP = 8f

    /** Minimum acquisition radius, measured from the target star's centre. */
    const val MIN_SNAP_RADIUS_DP = 24f

    /** Extra acquisition radius outside the target's own hit glyph. */
    const val SNAP_RADIUS_PAD_DP = 8f

    /** A release without at least this much screen travel is not a drop. */
    const val MOVE_COMMIT_DP = 1f

    data class SnapAnchor(
        val id: String,
        val world: Offset,
        val effectiveRadiusDp: Float,
    )

    sealed interface SnapResolution {
        data object None : SnapResolution
        data class Valid(val anchor: SnapAnchor) : SnapResolution
        data class Invalid(val anchor: SnapAnchor) : SnapResolution
    }

    /** What a released drag is allowed to do to the tree. */
    enum class DropOutcome {
        /** Not enough travel: clear the lifted preview, write nothing. */
        Cancel,

        /**
         * Released away from every star: keep the parent and only persist the
         * new manual coordinates.
         */
        Move,

        /**
         * A legal target: persist the new parent (the lifted glyph returns to
         * its own coordinates), then reveal undo.
         */
        Attach,

        /** Self or descendant: light reject, keep parent and coordinates. */
        Reject,
    }

    /** Mutual-exclusion outcome when a held (`>= DWELL_MS`, drift `<= 6dp`) star gesture ends. */
    sealed interface HeldReleaseOutcome {
        /** Cancelled, consumed, or synthetic reset: write nothing and open nothing. */
        data object Discard : HeldReleaseOutcome

        /** Clean stationary release (`<= 1dp` travel): open the edit card instead of dragging. */
        data object OpenEdit : HeldReleaseOutcome

        /** Travelled `> 1dp` on screen: complete the drag outcome without opening the edit card. */
        data class Drop(val outcome: DropOutcome) : HeldReleaseOutcome
    }

    fun dropOutcome(moved: Boolean, resolution: SnapResolution): DropOutcome = when {
        !moved -> DropOutcome.Cancel
        resolution is SnapResolution.Valid -> DropOutcome.Attach
        resolution is SnapResolution.Invalid -> DropOutcome.Reject
        else -> DropOutcome.Move
    }

    /**
     * Resolves a completed long-press gesture so editing and dragging never
     * compete: moving past `MOVE_COMMIT_DP` commits the drag outcome, while a
     * clean stationary release opens the edit card.
     */
    fun resolveHeldReleaseOutcome(
        moved: Boolean,
        cancelled: Boolean,
        resolution: SnapResolution,
    ): HeldReleaseOutcome = when {
        cancelled -> HeldReleaseOutcome.Discard
        !moved -> HeldReleaseOutcome.OpenEdit
        else -> HeldReleaseOutcome.Drop(dropOutcome(moved = true, resolution = resolution))
    }

    fun targetId(resolution: SnapResolution): String? = when (resolution) {
        SnapResolution.None -> null
        is SnapResolution.Valid -> resolution.anchor.id
        is SnapResolution.Invalid -> resolution.anchor.id
    }

    fun baseSnapRadiusDp(anchor: SnapAnchor): Float = max(
        MIN_SNAP_RADIUS_DP,
        anchor.effectiveRadiusDp.coerceAtLeast(0f) + SNAP_RADIUS_PAD_DP,
    )

    fun snapRadiusPx(anchor: SnapAnchor, active: Boolean, densityPx: Float): Float =
        (baseSnapRadiusDp(anchor) + if (active) SNAP_HYSTERESIS_DP else 0f) * safeDensity(densityPx)

    fun withinDwellDrift(start: Offset, current: Offset, densityPx: Float): Boolean =
        finite(start) && finite(current) &&
            (current - start).getDistance() <= MAX_DWELL_DRIFT_DP * safeDensity(densityPx) + 1e-3f

    fun dwellSatisfied(
        heldMillis: Long,
        start: Offset,
        current: Offset,
        densityPx: Float,
    ): Boolean = heldMillis >= DWELL_MS && withinDwellDrift(start, current, densityPx)

    fun commitDistancePx(densityPx: Float): Float = MOVE_COMMIT_DP * safeDensity(densityPx)

    /** The 1dp travel guard is on-screen: world distance must clear it after camera scale. */
    fun hasMoved(
        worldDistancePx: Float,
        densityPx: Float,
        viewportScale: Float,
    ): Boolean = worldDistancePx.isFinite() &&
        worldDistancePx * safeScale(viewportScale) > commitDistancePx(densityPx)

    /** One physical preview pixel expressed in camera-scaled world units. */
    fun overlayHairlineWorldPx(cameraScale: Float): Float = 1f / safeScale(cameraScale)

    /**
     * Compose synthesizes a pressed=false change with no MotionEvent when the
     * system or a pointer-input reset cancels a gesture. A real ACTION_CANCEL
     * also means "discard", never "drop".
     */
    fun isCancelEvent(hasPlatformEvent: Boolean, actionMasked: Int?): Boolean =
        !hasPlatformEvent || actionMasked == MotionEvent.ACTION_CANCEL

    /**
     * Strict descendants of [rootId], iterative with a visited set so a broken
     * pre-existing cycle cannot hang the gesture loop.
     */
    fun descendantIdsOf(rootId: String, parentById: Map<String, String?>): Set<String> {
        val children = HashMap<String, MutableList<String>>()
        for ((id, parentId) in parentById) {
            if (parentId != null) children.getOrPut(parentId) { ArrayList() }.add(id)
        }
        val result = LinkedHashSet<String>()
        val stack = ArrayDeque<String>()
        for (child in children[rootId].orEmpty()) {
            if (child != rootId && result.add(child)) stack.addLast(child)
        }
        while (stack.isNotEmpty()) {
            val current = stack.removeLast()
            for (child in children[current].orEmpty()) {
                if (child != rootId && result.add(child)) stack.addLast(child)
            }
        }
        return result
    }

    /**
     * Resolves the ring under [draggedWorld]. An [activeTargetId] that is still
     * inside its exit radius (base + 8dp) keeps ownership, preventing border
     * flicker when two snap circles overlap. Otherwise the nearest target whose
     * acquisition radius contains the pointer wins.
     *
     * Self and descendants are invalid targets: they can own a muted ring but
     * are never written. Returning None means the drop fell on blank space.
     */
    fun resolveTarget(
        draggedId: String,
        draggedWorld: Offset,
        anchors: List<SnapAnchor>,
        descendantIds: Set<String>,
        activeTargetId: String?,
        densityPx: Float,
    ): SnapResolution {
        if (!finite(draggedWorld)) return SnapResolution.None
        val density = safeDensity(densityPx)

        if (activeTargetId != null) {
            val active = anchors.firstOrNull { it.id == activeTargetId }
            if (active != null && finite(active.world)) {
                val exitRadiusPx = (baseSnapRadiusDp(active) + SNAP_HYSTERESIS_DP) * density
                if (within(draggedWorld, active.world, exitRadiusPx)) {
                    return classify(active, draggedId, descendantIds)
                }
            }
        }

        var best: SnapAnchor? = null
        var bestNormalizedDistanceSq = Float.POSITIVE_INFINITY
        for (anchor in anchors) {
            if (!finite(anchor.world)) continue
            val radiusPx = baseSnapRadiusDp(anchor) * density
            if (radiusPx <= 0f) continue
            val dx = draggedWorld.x - anchor.world.x
            val dy = draggedWorld.y - anchor.world.y
            val distanceSq = dx * dx + dy * dy
            val radiusSq = radiusPx * radiusPx
            if (distanceSq > radiusSq) continue
            val normalized = distanceSq / radiusSq
            if (normalized < bestNormalizedDistanceSq) {
                best = anchor
                bestNormalizedDistanceSq = normalized
            }
        }
        return if (best == null) {
            SnapResolution.None
        } else {
            classify(best, draggedId, descendantIds)
        }
    }

    private fun classify(
        anchor: SnapAnchor,
        draggedId: String,
        descendantIds: Set<String>,
    ): SnapResolution = if (anchor.id == draggedId || anchor.id in descendantIds) {
        SnapResolution.Invalid(anchor)
    } else {
        SnapResolution.Valid(anchor)
    }

    private fun within(point: Offset, center: Offset, radiusPx: Float): Boolean {
        if (!finite(point) || !finite(center) || !radiusPx.isFinite() || radiusPx < 0f) return false
        val dx = point.x - center.x
        val dy = point.y - center.y
        return dx * dx + dy * dy <= radiusPx * radiusPx
    }

    private fun finite(offset: Offset): Boolean = offset.x.isFinite() && offset.y.isFinite()

    private fun safeDensity(densityPx: Float): Float =
        if (densityPx.isFinite() && densityPx > 0f) densityPx else 1f

    private fun safeScale(scale: Float): Float =
        if (scale.isFinite() && scale > 0f) scale else 1f
}

/**
 * Pure, event-timed arbiter for the single pointer handler.
 *
 * A single tap is held as pending for [timeoutMillis] after its first UP so a
 * second DOWN inside the platform window can claim it as a double tap instead
 * of opening a detail dialog. The caller owns the clock: [onDown] and
 * [onTapUp] take event uptime, while [onTimeout] must be called with the
 * injected clock's current uptime once the deadline has passed.
 *
 * A second tap only resets the view after its own clean UP ([onTapUp] returns
 * [TapUpResolution.DoubleTap]). Dragging, panning, multi-touch or cancellation
 * calls [reset], dropping both a pending single tap and a second-tap candidate.
 */
internal class StarTapArbiter(
    private val timeoutMillis: Long,
    private val slopPx: Float,
) {
    data class PendingTap(
        val hitStarId: String?,
        val upPosition: Offset,
        val upUptimeMillis: Long,
        val token: Long,
    )

    sealed interface DownResolution {
        /** No earlier tap was pending; this gesture starts a fresh tap candidate. */
        data object Fresh : DownResolution

        /** The earlier tap can no longer pair; dispatch it immediately as a single tap. */
        data class PreviousSingle(val tap: PendingTap) : DownResolution

        /** This DOWN pairs with the pending tap. Its single action stays cancelled. */
        data object SecondTapCandidate : DownResolution
    }

    sealed interface TapUpResolution {
        /** A new single tap awaits [onTimeout] before it may dispatch. */
        data class PendingSingle(val tap: PendingTap) : TapUpResolution

        /** A clean second UP completed a double tap; reset the view, never the single. */
        data object DoubleTap : TapUpResolution
    }

    var pendingTap: PendingTap? = null
        private set

    /**
     * Hit star id of the first tap while a second DOWN is pairing with it
     * (null means the first tap was on blank space, or no pair is pending).
     */
    var firstTapHitStarId: String? = null
        private set

    private var awaitingSecondUp = false
    private var nextToken = 0L

    fun onDown(position: Offset, uptimeMillis: Long): DownResolution {
        if (awaitingSecondUp) return DownResolution.Fresh
        val earlier = pendingTap ?: return DownResolution.Fresh
        pendingTap = null
        val elapsed = uptimeMillis - earlier.upUptimeMillis
        val withinTime = elapsed >= 0L && elapsed <= timeoutMillis.coerceAtLeast(0L)
        val withinSlop = finiteOffset(position) && finiteOffset(earlier.upPosition) &&
            (position - earlier.upPosition).getDistance() <= slopPx.coerceAtLeast(0f) + 1e-3f
        return if (withinTime && withinSlop) {
            awaitingSecondUp = true
            firstTapHitStarId = earlier.hitStarId
            DownResolution.SecondTapCandidate
        } else {
            DownResolution.PreviousSingle(earlier)
        }
    }

    fun onTapUp(
        hitStarId: String?,
        upPosition: Offset,
        upUptimeMillis: Long,
    ): TapUpResolution {
        if (awaitingSecondUp) {
            awaitingSecondUp = false
            firstTapHitStarId = null
            pendingTap = null
            return TapUpResolution.DoubleTap
        }
        val tap = PendingTap(
            hitStarId = hitStarId,
            upPosition = upPosition,
            upUptimeMillis = upUptimeMillis,
            token = ++nextToken,
        )
        pendingTap = tap
        return TapUpResolution.PendingSingle(tap)
    }

    /**
     * Dispatches the pending single tap at most once if [token] still owns it
     * and the injected clock has reached its deadline. Returns null while early
     * or after cancellation/replacement/double-tap consumption.
     */
    fun onTimeout(token: Long, nowUptimeMillis: Long): PendingTap? {
        val current = pendingTap ?: return null
        if (current.token != token) return null
        val deadline = current.upUptimeMillis + timeoutMillis.coerceAtLeast(0L)
        if (nowUptimeMillis < deadline) return null
        pendingTap = null
        return current
    }

    /** Dragging, panning, multi-touch, cancellation, or a held-still release. */
    fun reset() {
        pendingTap = null
        awaitingSecondUp = false
        firstTapHitStarId = null
    }

    private fun finiteOffset(offset: Offset): Boolean =
        offset.x.isFinite() && offset.y.isFinite()
}

/** Transient, non-glow target frame handed to the canvas while a drag is live. */
internal data class StarDragTargetOverlay(
    val targetId: String,
    val world: Offset,
    val radiusPx: Float,
    val valid: Boolean,
)

/** One-shot confirmation ring drawn after a successful attach is persisted. */
internal data class StarSnapConfirmation(
    val world: Offset,
    val radiusPx: Float,
    val token: Long,
)
