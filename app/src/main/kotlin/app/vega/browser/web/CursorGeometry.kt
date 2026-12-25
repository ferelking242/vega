package app.vega.browser.web

/** Pure cursor math: no Android types, fully unit-testable. */
object CursorGeometry {

    /** Slow enough to place the pointer on a 20px icon; the hold ramp covers the screen. */
    const val BASE_SPEED_PX = 3.6f
    const val MAX_SPEED_PX = 14f
    const val ACCEL_MS = 850L

    data class Point(val x: Float, val y: Float)

    /**
     * Keeps the cursor on the view's last pixel, not one past it: `y == height` is
     * outside the page, so a wheel there is hit-tested onto nothing and falls through
     * to the document. That is where edge scrolling pins the cursor (#31).
     */
    fun clamp(x: Float, y: Float, width: Int, height: Int): Point = Point(
        x.coerceIn(0f, (width - 1).coerceAtLeast(0).toFloat()),
        y.coerceIn(0f, (height - 1).coerceAtLeast(0).toFloat())
    )

    fun step(current: Point, dirX: Int, dirY: Int, speedPx: Float, width: Int, height: Int): Point =
        clamp(current.x + dirX * speedPx, current.y + dirY * speedPx, width, height)

    /** Ramps base -> max linearly over ACCEL_MS, then holds at max; scaled by [multiplier]. */
    fun speedForHoldMs(heldMs: Long, multiplier: Float = 1f): Float {
        val base = when {
            heldMs <= 0L -> BASE_SPEED_PX
            heldMs >= ACCEL_MS -> MAX_SPEED_PX
            else -> {
                val t = heldMs.toFloat() / ACCEL_MS
                BASE_SPEED_PX + (MAX_SPEED_PX - BASE_SPEED_PX) * t
            }
        }
        return base * multiplier
    }

    fun isAtTopEdge(y: Float, zonePx: Float): Boolean = y <= zonePx

    fun isAtBottomEdge(y: Float, height: Int, zonePx: Float): Boolean = y >= height - zonePx

    /**
     * Wheel ticks to send at the cursor for one frame, or 0 when nothing should
     * scroll. Positive scrolls up, matching `MotionEvent.AXIS_VSCROLL`.
     *
     * Unlike the `scrollBy` this replaced there is no "can the page still scroll"
     * gate: the wheel is aimed at the cursor, and what sits under it may be a fixed
     * overlay or a cross-origin iframe the document knows nothing about (#31).
     * Chromium clamps each scroller at its own end, so the cursor pinned against a
     * screen edge simply keeps asking, and nothing overshoots.
     */
    fun wheelStep(dirY: Int, y: Float, height: Int, zonePx: Float, ticksPerFrame: Float): Float = when {
        dirY < 0 && isAtTopEdge(y, zonePx) -> ticksPerFrame
        dirY > 0 && isAtBottomEdge(y, height, zonePx) -> -ticksPerFrame
        else -> 0f
    }
}
