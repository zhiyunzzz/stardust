package com.stardust.app.ui.starmap

import com.stardust.app.core.settings.CanvasGestureMode

/**
 * Pure mapping from the user's [CanvasGestureMode] to the star-map tap
 * arbiter's outcomes. Star taps always keep selecting their star; only the
 * blank-area single tap and the double-tap reset are governed here.
 */
internal object StarCanvasGesturePolicy {
    /** 空白处单击（双击窗口超时后）是否清空选区。 */
    fun clearsSelectionOnBlankSingleTap(mode: CanvasGestureMode): Boolean =
        mode == CanvasGestureMode.SINGLE_TAP

    /**
     * 双击是否复位视野并清选。[blankPair] 表示两次点击都落在空白处。
     * 默认 SINGLE_TAP 沿用旧行为（任何双击都复位）；DOUBLE_TAP 只认空白双击；
     * OFF 不复位。
     */
    fun resetsViewportOnDoubleTap(mode: CanvasGestureMode, blankPair: Boolean): Boolean =
        when (mode) {
            CanvasGestureMode.SINGLE_TAP -> true
            CanvasGestureMode.DOUBLE_TAP -> blankPair
            CanvasGestureMode.OFF -> false
        }

    /**
     * 非默认模式下双击落在星上时选中的星 id（空白或默认模式返回 null，
     * 默认模式的双击始终走复位）。
     */
    fun selectsStarOnDoubleTap(mode: CanvasGestureMode, hitStarId: String?): String? =
        if (mode != CanvasGestureMode.SINGLE_TAP) hitStarId else null
}
