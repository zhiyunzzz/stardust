package com.stardust.app.ui.starmap

/** Maximum upward slot searches after the preferred label position. */
internal const val MAX_CONSTELLATION_LABEL_SHIFTS = 3

/** Vertical air kept between two stacked constellation labels. */
internal const val LABEL_AVOID_GAP_DP = 3f

/**
 * Reusable, allocation-free 2D AABB list for label placement on the S8a draw
 * path. Only primitive floats are touched; the backing [FloatArray] is
 * allocated once per scene size and [placeLabel] never creates a Rect/List.
 */
internal class LabelAabbScratch(maxOccupied: Int) {
    private val rects = FloatArray(maxOccupied.coerceAtLeast(1) * 4)

    var count: Int = 0
        private set

    fun clear() {
        count = 0
    }

    fun add(left: Float, top: Float, right: Float, bottom: Float) {
        val base = count * 4
        if (base + 4 > rects.size) return
        rects[base] = left
        rects[base + 1] = top
        rects[base + 2] = right
        rects[base + 3] = bottom
        count++
    }

    /** True only when both the x and y intervals strictly overlap. */
    fun overlaps(left: Float, top: Float, right: Float, bottom: Float): Boolean {
        for (index in 0 until count) {
            val base = index * 4
            val otherLeft = rects[base]
            val otherTop = rects[base + 1]
            val otherRight = rects[base + 2]
            val otherBottom = rects[base + 3]
            if (left < otherRight && right > otherLeft && top < otherBottom && bottom > otherTop) {
                return true
            }
        }
        return false
    }

    /**
     * Tries [preferredBottom] first, then up to [maxShifts] upward shifts by
     * `height + gap`. On success the accepted rect is recorded and its top is
     * returned; if every slot collides or leaves the viewport, returns NaN so
     * the caller skips the label for this frame.
     */
    fun placeLabel(
        left: Float,
        preferredBottom: Float,
        width: Float,
        height: Float,
        gap: Float,
        viewportWidth: Float,
        viewportHeight: Float,
        maxShifts: Int = MAX_CONSTELLATION_LABEL_SHIFTS,
    ): Float {
        if (width <= 0f || height <= 0f) return Float.NaN
        val right = left + width
        if (right <= 0f || left >= viewportWidth) return Float.NaN
        val spacing = gap.coerceAtLeast(0f)
        val limit = maxShifts.coerceAtLeast(0)
        var bottom = preferredBottom
        var attempt = 0
        while (attempt <= limit) {
            val top = bottom - height
            if (bottom <= 0f) return Float.NaN
            if (top < viewportHeight && !overlaps(left, top, right, bottom)) {
                add(left, top, right, bottom)
                return top
            }
            bottom -= height + spacing
            attempt++
        }
        return Float.NaN
    }
}
