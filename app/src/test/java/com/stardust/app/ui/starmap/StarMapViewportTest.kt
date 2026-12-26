package com.stardust.app.ui.starmap

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.stardust.app.data.local.entity.StarStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure JVM coverage for the centroid-anchored pan / pinch camera math. */
class StarMapViewportTest {
    private val viewportRect = Rect(0f, 0f, 1080f, 1920f)
    private val hugeContent = Rect(-10_000f, -10_000f, 10_000f, 10_000f)

    @Test
    fun contentRect_reservesL0GuttersBottomBarAndNavInset() {
        val rect = StarMapViewportPolicy.contentRect(1080, 1920, 0f, 3f)
        assertEquals(Rect(72f, 78f, 1008f, 1656f), rect)
        val withNav = StarMapViewportPolicy.contentRect(1080, 1920, 48f, 3f)
        assertClose(1608f, withNav.bottom)

        val tiny = StarMapViewportPolicy.contentRect(100, 100, 0f, 3f)
        assertEquals(Rect(72f, 78f, 73f, 79f), tiny)
        assertEquals(Rect.Zero, StarMapViewportPolicy.contentRect(0, 1920, 0f, 3f))
    }

    @Test
    fun clampScale_locksBoundsAndSanitisesNaN() {
        assertEquals(StarMapViewportPolicy.MIN_SCALE, StarMapViewportPolicy.clampScale(0.01f), 0f)
        assertEquals(StarMapViewportPolicy.MAX_SCALE, StarMapViewportPolicy.clampScale(99f), 0f)
        assertEquals(1f, StarMapViewportPolicy.clampScale(Float.NaN), 0f)
        assertEquals(1.25f, StarMapViewportPolicy.clampScale(1.25f), 0f)
    }

    @Test
    fun centroidZoom_keepsThePointUnderTheCentroidAtTheCentroid() {
        val initial = StarMapViewport(offset = Offset(40f, -20f), scale = 1f)
        val centroid = Offset(200f, 300f)
        val pan = Offset(10f, -5f)
        val afterPanOffset = initial.offset + pan
        val anchorWorld = StarMapViewportPolicy.screenToWorld(
            centroid,
            initial.copy(offset = afterPanOffset),
        )

        val next = StarMapViewportPolicy.transform(
            viewport = initial,
            pan = pan,
            zoom = 1.5f,
            centroid = centroid,
            contentBounds = hugeContent,
            viewportRect = viewportRect,
            keepVisiblePx = 48f,
        )

        assertClose(1.5f, next.scale, 0f)
        // afterPan=(50,-25); 50 + (200-50)*(1-1.5) = -25; -25 + (300+25)*(-.5) = -187.5
        assertClose(-25f, next.offset.x)
        assertClose(-187.5f, next.offset.y)
        val mapped = StarMapViewportPolicy.worldToScreen(anchorWorld, next)
        assertClose(centroid.x, mapped.x)
        assertClose(centroid.y, mapped.y)
    }

    @Test
    fun transform_clampsScaleAndTreatsNaNAsIdentityZoom() {
        val initial = StarMapViewport(offset = Offset.Zero, scale = 1f)
        val zoomedOut = StarMapViewportPolicy.transform(
            initial, Offset.Zero, 0.01f, Offset(200f, 300f), hugeContent, viewportRect, 48f,
        )
        assertEquals(StarMapViewportPolicy.MIN_SCALE, zoomedOut.scale, 0f)
        assertTrue(zoomedOut.offset.x.isFinite() && zoomedOut.offset.y.isFinite())

        val zoomedIn = StarMapViewportPolicy.transform(
            initial, Offset.Zero, 100f, Offset(200f, 300f), hugeContent, viewportRect, 48f,
        )
        assertEquals(StarMapViewportPolicy.MAX_SCALE, zoomedIn.scale, 0f)

        val nanZoom = StarMapViewportPolicy.transform(
            initial, Offset.Zero, Float.NaN, Offset(200f, 300f), hugeContent, viewportRect, 48f,
        )
        assertEquals(1f, nanZoom.scale, 0f)
    }

    @Test
    fun panClamp_alwaysKeepsAtLeastKeepVisiblePxOfContentOnScreen() {
        val content = Rect(0f, 0f, 400f, 400f)
        val farNegative = StarMapViewportPolicy.transform(
            StarMapViewport(Offset(100f, 100f), 1f),
            pan = Offset(-5000f, -4000f),
            zoom = 1f,
            centroid = Offset.Zero,
            contentBounds = content,
            viewportRect = viewportRect,
            keepVisiblePx = 48f,
        )
        assertClose(-352f, farNegative.offset.x)
        assertClose(-352f, farNegative.offset.y)
        val bottomRight = StarMapViewportPolicy.worldToScreen(StarRenderPoint(400f, 400f), farNegative)
        assertClose(48f, bottomRight.x)
        assertClose(48f, bottomRight.y)

        val farPositive = StarMapViewportPolicy.transform(
            StarMapViewport(Offset.Zero, 1f),
            pan = Offset(5000f, 5000f),
            zoom = 1f,
            centroid = Offset.Zero,
            contentBounds = content,
            viewportRect = viewportRect,
            keepVisiblePx = 48f,
        )
        assertClose(1032f, farPositive.offset.x)
        assertClose(1872f, farPositive.offset.y)
        val topLeft = StarMapViewportPolicy.worldToScreen(StarRenderPoint(0f, 0f), farPositive)
        assertClose(1032f, topLeft.x)
        assertClose(1872f, topLeft.y)
    }

    @Test
    fun clampOffset_whenViewportIsTooSmallForGuard_centresOnThatAxis() {
        // 80px viewport, 4px content, 48px guard -> min 44 > max 32 on both axes.
        val offset = StarMapViewportPolicy.clampOffset(
            offset = Offset(-999f, 999f),
            scale = 1f,
            contentBounds = Rect(0f, 0f, 4f, 4f),
            viewportRect = Rect(0f, 0f, 80f, 80f),
            keepVisiblePx = 48f,
        )
        assertClose(38f, offset.x)
        assertClose(38f, offset.y)
        val centre = StarMapViewportPolicy.worldToScreen(
            StarRenderPoint(2f, 2f),
            StarMapViewport(offset, 1f),
        )
        assertClose(40f, centre.x)
        assertClose(40f, centre.y)
    }

    @Test
    fun transform_withNullBounds_stillAllowsPanAndZoom() {
        val viewport = StarMapViewport(Offset(5f, 6f), 1.8f)
        // Empty map: pan passes straight through, so the parallax starfield can
        // be explored before the first star lands.
        val panned = StarMapViewportPolicy.transform(
            viewport, Offset(100f, 100f), 1f, Offset(10f, 10f), null, viewportRect, 48f,
        )
        assertEquals(Offset(105f, 106f), panned.offset)
        assertEquals(1.8f, panned.scale, 0.0001f)

        // Empty map: zoom is anchored at the centroid and clamped to scale limits.
        val zoomed = StarMapViewportPolicy.transform(
            viewport, Offset(100f, 100f), 2f, Offset(10f, 10f), null, viewportRect, 48f,
        )
        assertEquals(3.6f, zoomed.scale, 0.0001f)
        // afterPan = (105,106); anchored = afterPan + (centroid - afterPan) * (1 - 2)
        assertEquals(Offset(200f, 202f), zoomed.offset)
    }

    @Test
    fun transform_withNullBounds_stillClampsScale() {
        val tiny = StarMapViewport(Offset.Zero, 0.5f)
        val zoomedOut = StarMapViewportPolicy.transform(
            tiny, Offset.Zero, 0.1f, Offset.Zero, null, viewportRect, 48f,
        )
        assertEquals(StarMapViewportPolicy.MIN_SCALE, zoomedOut.scale, 0.0001f)
        val huge = StarMapViewport(Offset.Zero, 3.0f)
        val zoomedIn = StarMapViewportPolicy.transform(
            huge, Offset.Zero, 10f, Offset.Zero, null, viewportRect, 48f,
        )
        assertEquals(StarMapViewportPolicy.MAX_SCALE, zoomedIn.scale, 0.0001f)
    }

    @Test
    fun contentBounds_padsCoreRadiiAndIgnoresNonFinitePositions() {
        val node = renderNode("a", posX = 10f, posY = 20f, radiusDp = 6f)
        assertEquals(Rect(4f, 24f, 36f, 56f), StarMapViewportPolicy.contentBounds(listOf(node), 2f))
        // S10i: bounds pad the painted M1..M4 effective radius, not the raw core radius.
        val tiered = renderNode("tiered", posX = 10f, posY = 20f, radiusDp = 6f).copy(effectiveRadiusDp = 2f)
        assertEquals(Rect(12f, 32f, 28f, 48f), StarMapViewportPolicy.contentBounds(listOf(tiered), 2f))

        val invalid = renderNode("nan", posX = Float.NaN, posY = 20f)
        assertNull(StarMapViewportPolicy.contentBounds(listOf(invalid), 2f))
        assertNull(StarMapViewportPolicy.contentBounds(emptyList(), 2f))
    }

    @Test
    fun defaultViewport_fitsCapsAtOneAndCentresInsideTheContentRect() {
        val contentRect = StarMapViewportPolicy.contentRect(1080, 1920, 0f, 3f)
        val small = StarMapViewportPolicy.defaultViewport(Rect(100f, 100f, 300f, 200f), contentRect)
        assertEquals(1f, small.scale, 0f)
        assertClose(340f, small.offset.x)
        assertClose(717f, small.offset.y)
        val centre = StarMapViewportPolicy.worldToScreen(StarRenderPoint(200f, 150f), small)
        assertClose(540f, centre.x)
        assertClose(867f, centre.y)

        val fitted = StarMapViewportPolicy.defaultViewport(Rect(-600f, -400f, 600f, 400f), contentRect)
        assertClose(0.78f, fitted.scale)
        assertClose(540f, fitted.offset.x)
        assertClose(867f, fitted.offset.y)

        val tiny = StarMapViewportPolicy.defaultViewport(Rect(-2000f, -2000f, 2000f, 2000f), contentRect)
        assertEquals(StarMapViewportPolicy.MIN_SCALE, tiny.scale, 0f)
        assertClose(540f, tiny.offset.x)
        assertClose(867f, tiny.offset.y)

        assertEquals(StarMapViewport(), StarMapViewportPolicy.defaultViewport(null, contentRect))
    }

    @Test
    fun fitAllVisibility_tracksDeviationWithToleranceAndHidesForEmptyTrees() {
        val base = StarMapViewport(Offset(10f, 20f), 0.8f)
        assertTrue(StarMapViewportPolicy.isAtDefaultView(StarMapViewport(Offset(10.3f, 20.3f), 0.8004f), base))
        assertTrue(StarMapViewportPolicy.isAtDefaultView(base, base))
        assertFalse(StarMapViewportPolicy.isAtDefaultView(base.copy(offset = Offset(11f, 20f)), base))
        assertFalse(StarMapViewportPolicy.isAtDefaultView(base.copy(scale = 0.802f), base))

        assertFalse(StarMapViewportPolicy.isFitAllVisible(true, base.copy(scale = 0.9f), base))
        assertFalse(StarMapViewportPolicy.isFitAllVisible(false, base, base))
        assertTrue(StarMapViewportPolicy.isFitAllVisible(false, base.copy(scale = 0.9f), base))
        assertTrue(StarMapViewportPolicy.isFitAllVisible(false, base.copy(offset = Offset(12f, 20f)), base))
    }

    @Test
    fun worldAndScreenConversions_roundTrip() {
        val viewport = StarMapViewport(Offset(40f, 60f), 2.5f)
        val world = StarRenderPoint(-12f, 8f)
        val screen = StarMapViewportPolicy.worldToScreen(world, viewport)
        assertClose(10f, screen.x)
        assertClose(80f, screen.y)
        val back = StarMapViewportPolicy.screenToWorld(screen, viewport)
        assertClose(-12f, back.x)
        assertClose(8f, back.y)
    }

    @Test
    fun dragWorldDelta_dividesScreenPixelsByZoomToStayUnderTheFinger() {
        assertEquals(Offset(20f, 10f), StarMapViewportPolicy.dragWorldDelta(Offset(20f, 10f), 1f))
        assertEquals(Offset(40f, -20f), StarMapViewportPolicy.dragWorldDelta(Offset(20f, -10f), 0.5f))
        assertEquals(Offset(10f, -5f), StarMapViewportPolicy.dragWorldDelta(Offset(20f, -10f), 2f))
        assertEquals(Offset(20f, -10f), StarMapViewportPolicy.dragWorldDelta(Offset(20f, -10f), 0f))
        assertEquals(Offset(20f, -10f), StarMapViewportPolicy.dragWorldDelta(Offset(20f, -10f), Float.NaN))
    }

    @Test
    fun focusOn_centresNodeAtMinimumFocusScale() {
        val node = renderNode("target", posX = 100f, posY = 100f)
        val current = StarMapViewport(offset = Offset(15f, -20f), scale = 0.8f)
        val focused = StarMapViewportPolicy.focusOn(
            node = node,
            densityPx = 2f,
            current = current,
            contentBounds = hugeContent,
            viewportRect = viewportRect,
            keepVisiblePx = 48f,
        )

        assertClose(1.25f, focused.scale, 0f)
        assertClose(290f, focused.offset.x)
        assertClose(710f, focused.offset.y)
        val screen = StarMapViewportPolicy.worldToScreen(StarRenderPoint(200f, 200f), focused)
        assertClose(viewportRect.center.x, screen.x)
        assertClose(viewportRect.center.y, screen.y)
    }

    @Test
    fun focusOn_neverZoomsOutAnAlreadyCloserCamera() {
        val node = renderNode("target", posX = 100f, posY = 100f)
        val focused = StarMapViewportPolicy.focusOn(
            node = node,
            densityPx = 2f,
            current = StarMapViewport(offset = Offset(10f, 20f), scale = 2.5f),
            contentBounds = hugeContent,
            viewportRect = viewportRect,
            keepVisiblePx = 48f,
            minimumFocusScale = 1.25f,
        )

        assertClose(2.5f, focused.scale, 0f)
        assertClose(40f, focused.offset.x)
        assertClose(460f, focused.offset.y)
        val screen = StarMapViewportPolicy.worldToScreen(StarRenderPoint(200f, 200f), focused)
        assertClose(viewportRect.center.x, screen.x)
        assertClose(viewportRect.center.y, screen.y)
    }

    @Test
    fun focusOn_appliesVisibilityClampToCentredOffset() {
        // Deliberately feed bounds that do not contain the node so centring
        // would push the guarded content edge outside the viewport.
        val node = renderNode("target", posX = 500f, posY = 20f)
        val content = Rect(0f, 0f, 40f, 40f)
        val focused = StarMapViewportPolicy.focusOn(
            node = node,
            densityPx = 1f,
            current = StarMapViewport(),
            contentBounds = content,
            viewportRect = viewportRect,
            keepVisiblePx = 48f,
        )

        assertClose(1.25f, focused.scale, 0f)
        // Centring would put x at -85, but the guard keeps the 40px content
        // boundary at least 48px inside the left edge: 48 - 40 * 1.25 = -2.
        assertClose(-2f, focused.offset.x)
        assertClose(935f, focused.offset.y)
    }

    @Test
    fun focusOn_invalidRectOrCoordinatesReturnsCurrentViewport() {
        val node = renderNode("target", posX = 100f, posY = 100f)
        val current = StarMapViewport(offset = Offset(12f, 34f), scale = 1.6f)
        val invalidCalls = listOf(
            StarMapViewportPolicy.focusOn(node, 2f, current, hugeContent, Rect.Zero, 48f),
            StarMapViewportPolicy.focusOn(node, 2f, current, hugeContent, Rect(0f, 0f, Float.NaN, 1920f), 48f),
            StarMapViewportPolicy.focusOn(node, 0f, current, hugeContent, viewportRect, 48f),
            StarMapViewportPolicy.focusOn(node, Float.NaN, current, hugeContent, viewportRect, 48f),
            StarMapViewportPolicy.focusOn(
                renderNode("bad", posX = Float.NaN, posY = 1f),
                2f,
                current,
                hugeContent,
                viewportRect,
                48f,
            ),
        )

        invalidCalls.forEach { result -> assertEquals(current, result) }
    }

    private fun renderNode(
        id: String,
        posX: Float,
        posY: Float,
        radiusDp: Float = 3f,
    ): StarRenderNode = StarRenderNode(
        id = id,
        parentId = null,
        categoryId = null,
        shortTitle = id,
        constellationName = null,
        constellationCentroid = null,
        status = StarStatus.RAW,
        depth = 0,
        descendantCount = 0,
        coreRadiusDp = radiusDp,
        isDimmed = false,
        posX = posX,
        posY = posY,
        isManualPos = false,
    )

    private fun assertClose(expected: Float, actual: Float, delta: Float = 1e-3f) {
        assertEquals(expected, actual, delta)
    }
}
