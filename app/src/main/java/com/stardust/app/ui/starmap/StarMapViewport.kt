package com.stardust.app.ui.starmap

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.math.abs
import kotlin.math.min

/**
 * Star-map camera. Screen position is always `world * scale + offset`.
 *
 * The Canvas renders with `translate(offset.x, offset.y)` followed by
 * `scale(scale, scale, pivot = Offset.Zero)`; this data class is the pure
 * source of truth for that transform.
 */
@Immutable
data class StarMapViewport(
    val offset: Offset = Offset.Zero,
    val scale: Float = 1f,
)

/**
 * Pure math for the star-map pan / pinch-zoom state machine and its viewport
 * bounds. No Android or Compose UI dependencies beyond geometry value classes,
 * so everything here is covered by fast JVM unit tests.
 */
object StarMapViewportPolicy {
    const val MIN_SCALE = 0.4f
    const val MAX_SCALE = 4.0f
    const val DEFAULT_OFFSET_EPSILON_PX = 0.5f
    const val DEFAULT_SCALE_EPSILON = 0.001f

    /** Extra breathing room around each core radius when fitting the content. */
    const val CONTENT_PADDING_DP = 2f

    /** L0 layout guards: 24dp side gutters, 26dp above the first row of stars. */
    const val CONTENT_SIDE_DP = 24f
    const val CONTENT_TOP_DP = 26f

    /** Reserve for the centred bottom "+" and its navigation-bar inset. */
    const val BOTTOM_BAR_RESERVE_DP = 88f

    /**
     * Safe area the default viewport must fit into, in canvas-local px.
     * Ticks still hug the true canvas edge; the star field stays clear of the
     * top bar divider, the side gutters, the bottom "+" and the nav bar.
     */
    fun contentRect(canvasWidthPx: Int, canvasHeightPx: Int, navBarBottomPx: Float, densityPx: Float): Rect {
        if (canvasWidthPx <= 0 || canvasHeightPx <= 0 || densityPx <= 0f) return Rect.Zero
        val side = CONTENT_SIDE_DP * densityPx
        val top = CONTENT_TOP_DP * densityPx
        val right = (canvasWidthPx - side).coerceAtLeast(side + 1f)
        val bottom = (canvasHeightPx - BOTTOM_BAR_RESERVE_DP * densityPx - navBarBottomPx.coerceAtLeast(0f))
            .coerceAtLeast(top + 1f)
        return Rect(side, top, right, bottom)
    }

    fun clampScale(scale: Float): Float = if (scale.isNaN()) 1f else scale.coerceIn(MIN_SCALE, MAX_SCALE)

    /**
     * World-space bounding box (px) of every star core, padded by 2dp. Returns
     * null when there is nothing to fit (empty tree / invalid positions).
     */
    fun contentBounds(nodes: List<StarRenderNode>, densityPx: Float): Rect? {
        if (nodes.isEmpty()) return null
        var left = Float.POSITIVE_INFINITY
        var top = Float.POSITIVE_INFINITY
        var right = Float.NEGATIVE_INFINITY
        var bottom = Float.NEGATIVE_INFINITY
        var found = false
        for (node in nodes) {
            if (!node.posX.isFinite() || !node.posY.isFinite()) continue
            val cx = node.posX * densityPx
            val cy = node.posY * densityPx
            val radius = (node.effectiveRadiusDp + CONTENT_PADDING_DP) * densityPx
            left = min(left, cx - radius)
            top = min(top, cy - radius)
            right = maxOf(right, cx + radius)
            bottom = maxOf(bottom, cy + radius)
            found = true
        }
        return if (found) Rect(left, top, right, bottom) else null
    }

    /**
     * Default "everything visible" viewport: scale to fit inside [contentRect],
     * capped at 1x so tiny trees are never blown up, clamped to the allowed
     * scale range, then centred. Empty content maps to the identity camera.
     *
     * If even [MIN_SCALE] cannot fit the content (`fitScale < 0.4`), the camera
     * stays at [MIN_SCALE] and the oversized tree is necessarily clipped; Fit
     * All always returns to this same view.
     */
    fun defaultViewport(contentBounds: Rect?, contentRect: Rect): StarMapViewport {
        if (contentBounds == null || contentRect.width <= 0f || contentRect.height <= 0f) {
            return StarMapViewport()
        }
        val contentWidth = contentBounds.width.coerceAtLeast(1f)
        val contentHeight = contentBounds.height.coerceAtLeast(1f)
        val fitScale = min(contentRect.width / contentWidth, contentRect.height / contentHeight)
            .coerceIn(MIN_SCALE, 1f)
        return StarMapViewport(
            offset = Offset(
                x = contentRect.center.x - contentBounds.center.x * fitScale,
                y = contentRect.center.y - contentBounds.center.y * fitScale,
            ),
            scale = fitScale,
        )
    }

    /**
     * S6 fly-to camera: centre [node] inside [viewportRect] and zoom to at least
     * [minimumFocusScale] without zooming out an already closer camera. The
     * offset still obeys [clampOffset] so content cannot be flung off-screen.
     */
    fun focusOn(
        node: StarRenderNode,
        densityPx: Float,
        current: StarMapViewport,
        contentBounds: Rect?,
        viewportRect: Rect,
        keepVisiblePx: Float,
        minimumFocusScale: Float = 1.25f,
    ): StarMapViewport {
        if (!densityPx.isFinite() || densityPx <= 0f ||
            !viewportRect.left.isFinite() || !viewportRect.top.isFinite() ||
            !viewportRect.right.isFinite() || !viewportRect.bottom.isFinite() ||
            viewportRect.width <= 0f || viewportRect.height <= 0f ||
            !node.posX.isFinite() || !node.posY.isFinite()
        ) {
            return current
        }
        val safeBounds = contentBounds?.takeIf {
            it.left.isFinite() && it.top.isFinite() && it.right.isFinite() && it.bottom.isFinite()
        }
        val targetScale = clampScale(maxOf(clampScale(current.scale), clampScale(minimumFocusScale)))
        val worldX = node.posX * densityPx
        val worldY = node.posY * densityPx
        val centered = Offset(
            x = viewportRect.center.x - worldX * targetScale,
            y = viewportRect.center.y - worldY * targetScale,
        )
        return StarMapViewport(
            offset = clampOffset(centered, targetScale, safeBounds, viewportRect, keepVisiblePx),
            scale = targetScale,
        )
    }

    /**
     * Clamp the offset so at least [keepVisiblePx] of the content bounding box
     * remains inside [viewportRect] on both axes. In the degenerate case where
     * the viewport is too small for the guard on an axis (`low > high`), the
     * content is centred on that axis instead.
     */
    fun clampOffset(
        offset: Offset,
        scale: Float,
        contentBounds: Rect?,
        viewportRect: Rect,
        keepVisiblePx: Float,
    ): Offset {
        if (contentBounds == null) return offset
        val s = clampScale(scale)
        val keep = if (keepVisiblePx.isFinite()) keepVisiblePx.coerceAtLeast(0f) else 0f
        val minX = viewportRect.left + keep - contentBounds.right * s
        val maxX = viewportRect.right - keep - contentBounds.left * s
        val minY = viewportRect.top + keep - contentBounds.bottom * s
        val maxY = viewportRect.bottom - keep - contentBounds.top * s
        return Offset(
            x = clampAxis(offset.x, minX, maxX),
            y = clampAxis(offset.y, minY, maxY),
        )
    }

    /**
     * One gesture step of the centroid-anchored camera state machine:
     *
     * ```
     * afterPan  = offset + pan
     * newOffset = afterPan + (centroid - afterPan) * (1 - newScale / scale)
     * ```
     *
     * followed by the scale and offset clamps. [centroid] is in viewport px.
     * Empty content (null bounds) still accepts pan and zoom so the S8a
     * parallax starfield can be explored before the first star lands; only
     * the content-visibility clamp is skipped while there is no content.
     */
    fun transform(
        viewport: StarMapViewport,
        pan: Offset,
        zoom: Float,
        centroid: Offset,
        contentBounds: Rect?,
        viewportRect: Rect,
        keepVisiblePx: Float,
    ): StarMapViewport {
        if (contentBounds == null) {
            val oldScale = clampScale(viewport.scale)
            val newScale = clampScale(oldScale * zoom)
            val afterPan = viewport.offset + pan
            val anchored = afterPan + (centroid - afterPan) * (1f - newScale / oldScale)
            return StarMapViewport(offset = anchored, scale = newScale)
        }
        val oldScale = clampScale(viewport.scale)
        val newScale = clampScale(oldScale * zoom)
        val afterPan = viewport.offset + pan
        val anchored = afterPan + (centroid - afterPan) * (1f - newScale / oldScale)
        return StarMapViewport(
            offset = clampOffset(anchored, newScale, contentBounds, viewportRect, keepVisiblePx),
            scale = newScale,
        )
    }

    /** True when the camera is effectively at its default fit-all view. */
    fun isAtDefaultView(viewport: StarMapViewport, defaultViewport: StarMapViewport): Boolean =
        abs(viewport.scale - defaultViewport.scale) <= DEFAULT_SCALE_EPSILON &&
            (viewport.offset - defaultViewport.offset).getDistance() <= DEFAULT_OFFSET_EPSILON_PX

    /** Fit All is shown only for a non-empty map that has been panned or zoomed. */
    fun isFitAllVisible(isEmpty: Boolean, viewport: StarMapViewport, defaultViewport: StarMapViewport): Boolean =
        !isEmpty && !isAtDefaultView(viewport, defaultViewport)

    fun worldToScreen(world: StarRenderPoint, viewport: StarMapViewport): Offset {
        val s = clampScale(viewport.scale)
        return Offset(world.x * s + viewport.offset.x, world.y * s + viewport.offset.y)
    }

    fun screenToWorld(screen: Offset, viewport: StarMapViewport): StarRenderPoint {
        val s = clampScale(viewport.scale)
        return StarRenderPoint((screen.x - viewport.offset.x) / s, (screen.y - viewport.offset.y) / s)
    }

    /**
     * Drag deltas arrive in screen pixels but a dragged star lives in world
     * coordinates. Divide by the camera scale so the star stays under the
     * finger at every zoom level (0.4x..4x).
     */
    fun dragWorldDelta(screenDelta: Offset, scale: Float): Offset {
        val safeScale = if (scale.isFinite() && scale > 1e-4f) scale else 1f
        return screenDelta / safeScale
    }

    private fun clampAxis(value: Float, low: Float, high: Float): Float =
        if (low > high) (low + high) * 0.5f else value.coerceIn(low, high)
}
