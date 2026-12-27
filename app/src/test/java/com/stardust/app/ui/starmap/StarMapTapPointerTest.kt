package com.stardust.app.ui.starmap

import android.app.Application
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsOwner
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.stardust.app.MainActivity
import com.stardust.app.StardustApp
import java.time.Duration
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/**
 * Real Compose pointer dispatch on a one-star map:
 * - The first clean single tap waits out the double-tap timeout and then opens
 *   the read-only preview card (never the edit dialog).
 * - A double tap on the star cancels that pending single tap and opens neither.
 * - A stationary long press (>= DWELL_MS, <= 1dp travel) opens the edit dialog;
 *   a long press followed by a drag (> 1dp) commits drag mode and never opens it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = StardustApp::class, qualifiers = "w360dp-h800dp-xxhdpi")
class StarMapTapPointerTest {
    private val looper get() = shadowOf(Looper.getMainLooper())

    @Test
    fun singleTapWaitsForDoubleTapWindow_opensPreviewCard_andDoubleTapOpensNothing() {
        val app = RuntimeEnvironment.getApplication() as StardustApp
        runBlocking {
            app.container.starRepository.create(id = "pointer-star", content = "指针测试星", now = 100L)
        }
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()

        val composeView = waitForComposeView(activity.window.decorView)
        val canvasBounds = waitForMap(composeView)
        val target = starCenterOnCanvas(canvasBounds, composeView)

        // Baseline: nothing is showing yet.
        assertFalse(currentDialogShowing())
        assertFalse(previewCardShowing(composeView))

        // A double tap on the star: DOWN1 / UP1 / DOWN2 / UP2 inside the timeout.
        tap(composeView, target.x, target.y)
        looper.idleFor(Duration.ofMillis(70))
        tap(composeView, target.x, target.y)
        val doubleTapDeadline = System.currentTimeMillis() + 600L
        while (System.currentTimeMillis() < doubleTapDeadline) {
            looper.idleFor(Duration.ofMillis(25))
            Thread.sleep(20)
        }
        assertFalse("double tap must not open the edit dialog", currentDialogShowing())
        assertFalse("double tap must not open the preview card", previewCardShowing(composeView))

        // A single tap defers until the full double-tap timeout, then opens preview only.
        tap(composeView, target.x, target.y)
        looper.idleFor(Duration.ofMillis(180))
        Thread.sleep(180)
        looper.idleFor(Duration.ofMillis(1))
        assertFalse("single tap must stay pending before the double-tap timeout", previewCardShowing(composeView))
        assertTrue("single tap must open the read-only preview card after timeout", waitForPreviewCard(composeView, 900L))
        assertFalse("single tap must not open the edit dialog directly", currentDialogShowing())
    }

    @Test
    fun stationaryLongPressOpensEditDialog_whileDraggedLongPressDoesNot() {
        val app = RuntimeEnvironment.getApplication() as StardustApp
        runBlocking {
            app.container.starRepository.create(id = "hold-star", content = "长按测试星", now = 100L)
        }
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()

        val composeView = waitForComposeView(activity.window.decorView)
        val canvasBounds = waitForMap(composeView)
        val target = starCenterOnCanvas(canvasBounds, composeView)

        // Long press with drag (> 1dp) commits move/drag, never opens edit dialog.
        longPress(composeView, target.x, target.y, dragDx = 80f)
        val dragWait = System.currentTimeMillis() + 500L
        while (System.currentTimeMillis() < dragWait) {
            looper.idleFor(Duration.ofMillis(25))
            Thread.sleep(20)
        }
        assertFalse("dragging past 1dp after dwell must not open the edit dialog", currentDialogShowing())

        // Re-locate after blank-space move, then hold still (>= DWELL_MS, <= 1dp) and release.
        val movedCanvas = waitForMap(composeView)
        val movedTarget = starCenterOnCanvas(movedCanvas, composeView)
        longPress(composeView, movedTarget.x, movedTarget.y, dragDx = 0f)
        assertTrue("stationary long press must open the edit dialog", waitForDialog(900L))
    }

    private fun tap(composeView: View, x: Float, y: Float) {
        val down = SystemClock.uptimeMillis()
        val downEvent = MotionEvent.obtain(down, down, MotionEvent.ACTION_DOWN, x, y, 0)
        composeView.dispatchTouchEvent(downEvent)
        downEvent.recycle()
        looper.idleFor(Duration.ofMillis(24))
        val up = SystemClock.uptimeMillis()
        val upEvent = MotionEvent.obtain(down, up, MotionEvent.ACTION_UP, x, y, 0)
        composeView.dispatchTouchEvent(upEvent)
        upEvent.recycle()
        looper.idleFor(Duration.ofMillis(16))
    }

    private fun longPress(composeView: View, x: Float, y: Float, dragDx: Float) {
        val down = SystemClock.uptimeMillis()
        val downEvent = MotionEvent.obtain(down, down, MotionEvent.ACTION_DOWN, x, y, 0)
        composeView.dispatchTouchEvent(downEvent)
        downEvent.recycle()
        val holdDeadline = System.currentTimeMillis() + StarDragPolicy.DWELL_MS + 70L
        while (System.currentTimeMillis() < holdDeadline) {
            looper.idleFor(Duration.ofMillis(25))
            Thread.sleep(20)
        }
        if (dragDx != 0f) {
            val moveAt = SystemClock.uptimeMillis()
            val moveEvent = MotionEvent.obtain(down, moveAt, MotionEvent.ACTION_MOVE, x + dragDx, y, 0)
            composeView.dispatchTouchEvent(moveEvent)
            moveEvent.recycle()
            looper.idleFor(Duration.ofMillis(32))
        }
        val up = SystemClock.uptimeMillis()
        val upEvent = MotionEvent.obtain(down, up, MotionEvent.ACTION_UP, x + dragDx, y, 0)
        composeView.dispatchTouchEvent(upEvent)
        upEvent.recycle()
        looper.idleFor(Duration.ofMillis(25))
    }

    private fun currentDialogShowing(): Boolean = ShadowDialog.getLatestDialog()?.isShowing == true

    private fun previewCardShowing(composeView: View): Boolean {
        val owner = composeView.javaClass.getMethod("getSemanticsOwner")
            .invoke(composeView) as SemanticsOwner
        return owner.unmergedRootSemanticsNode.allNodes().any { node ->
            node.config.contains(SemanticsProperties.TestTag) &&
                node.config[SemanticsProperties.TestTag] == "star-preview-card"
        }
    }

    private fun waitForPreviewCard(composeView: View, timeoutMillis: Long): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (System.currentTimeMillis() < deadline) {
            looper.idleFor(Duration.ofMillis(25))
            if (previewCardShowing(composeView)) return true
            Thread.sleep(20)
        }
        return previewCardShowing(composeView)
    }

    private fun waitForDialog(timeoutMillis: Long): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (System.currentTimeMillis() < deadline) {
            looper.idleFor(Duration.ofMillis(25))
            if (currentDialogShowing()) return true
            Thread.sleep(20)
        }
        return currentDialogShowing()
    }

    private fun waitForComposeView(root: View): View {
        repeat(80) {
            looper.idleFor(Duration.ofMillis(25))
            findComposeView(root)?.let { return it }
        }
        error("AndroidComposeView was not attached")
    }

    private fun waitForMap(composeView: View): Rect {
        repeat(120) {
            looper.idleFor(Duration.ofMillis(25))
            // AndroidComposeView is Kotlin-internal; the JVM getter is public.
            val owner = composeView.javaClass.getMethod("getSemanticsOwner")
                .invoke(composeView) as SemanticsOwner
            val nodes = owner.unmergedRootSemanticsNode.allNodes()
            val canvas = nodes.firstOrNull {
                it.config.contains(SemanticsProperties.TestTag) &&
                    it.config[SemanticsProperties.TestTag] == "star-map-canvas"
            }?.boundsInRoot
            val showsOneStar = nodes.any { node ->
                node.config.contains(SemanticsProperties.Text) &&
                    node.config[SemanticsProperties.Text].any { it.text == "1 颗星" }
            }
            if (canvas != null && canvas.width > 0f && canvas.height > 0f && showsOneStar) {
                return canvas
            }
            // Background Room/Flow work needs real wall time as well as looper frames.
            Thread.sleep(10)
        }
        error("star map did not render its one seeded star")
    }

    /**
     * One star sits at the centre of the default fit viewport's safe content rect.
     */
    private fun starCenterOnCanvas(canvas: Rect, composeView: View): androidx.compose.ui.geometry.Offset {
        val density = composeView.resources.displayMetrics.density
        val insets = ViewCompat.getRootWindowInsets(composeView)
        val navBottomPx = insets?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom?.toFloat() ?: 0f
        val content = StarMapViewportPolicy.contentRect(
            canvasWidthPx = canvas.width.toInt(),
            canvasHeightPx = canvas.height.toInt(),
            navBarBottomPx = navBottomPx,
            densityPx = density,
        )
        return androidx.compose.ui.geometry.Offset(
            canvas.left + content.center.x,
            canvas.top + content.center.y,
        )
    }

    private fun findComposeView(view: View): View? {
        // AndroidComposeView is Kotlin-internal, so identify it by its JVM name.
        if (view.javaClass.name == "androidx.compose.ui.platform.AndroidComposeView") return view
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                findComposeView(view.getChildAt(index))?.let { return it }
            }
        }
        return null
    }

    private fun SemanticsNode.allNodes(): List<SemanticsNode> = buildList {
        add(this@allNodes)
        for (child in this@allNodes.children) addAll(child.allNodes())
    }
}
