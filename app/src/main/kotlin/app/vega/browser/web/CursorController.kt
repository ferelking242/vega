package app.vega.browser.web

import android.animation.ValueAnimator
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.webkit.WebView

/**
 * Cursor state + input synthesis. Moves a virtual pointer with the D-pad and
 * translates OK / edge proximity into MotionEvents dispatched to the WebView.
 * Pure geometry lives in CursorGeometry, element lookup in CursorTargets.
 *
 * When the pointer stops, a page script reports the interactive box under it and the shape
 * it asks for: a hand over a link or a button, a caret over text, an arrow elsewhere. A small
 * box is outlined and the pointer is pulled onto its centre, so a 20px icon can be hit from
 * the sofa; OK then lands on the box's centre instead of on the pixel.
 */
class CursorController(
    private val webView: WebView,
    private val speedMultiplier: () -> Float = { 1f },
    private val snapEnabled: () -> Boolean = { true },
    private val invalidate: () -> Unit
) {
    enum class Mode { CURSOR, FOCUS }

    var mode = Mode.CURSOR
        private set

    var x = 0f
        private set
    var y = 0f
        private set

    /** The interactive box under the pointer, drawn as a highlight; null when there is none. */
    var target: TargetRect? = null
        private set

    /** The shape a desktop would show here: an arrow, a hand over a link, a caret over text. */
    var shape: CursorShape = CursorShape.ARROW
        private set

    private val handler = Handler(Looper.getMainLooper())
    private var dirX = 0
    private var dirY = 0
    private var holdStart = 0L
    private val density get() = webView.resources.displayMetrics.density
    private val edgeZonePx get() = density * 48f

    private var snappedKey: String? = null
    private var snapAnimator: ValueAnimator? = null
    private var detectorPosted = false

    private val mover = object : Runnable {
        override fun run() {
            if (dirX == 0 && dirY == 0) return
            val held = SystemClock.uptimeMillis() - holdStart
            val speed = CursorGeometry.speedForHoldMs(held, speedMultiplier())
            val p = CursorGeometry.step(
                CursorGeometry.Point(x, y), dirX, dirY, speed, webView.width, webView.height
            )
            x = p.x; y = p.y
            val ticks = CursorGeometry.wheelStep(
                dirY, y, webView.height, edgeZonePx, WHEEL_TICKS_PER_FRAME
            )
            if (ticks != 0f) {
                wheel(ticks)
                scrollClippedOverlay(ticks)
                // Scrolling moves the page under the pointer: whatever was found is stale.
                clearTarget()
                snappedKey = null
            }
            hover()
            invalidate()
            handler.postDelayed(this, FRAME_MS)
        }
    }

    /**
     * After a pause, ask the page what is under the pointer. Re-armed while the pointer
     * stays put, so a page that loads a box late still gets one.
     */
    private val detector = object : Runnable {
        override fun run() {
            detectorPosted = false
            if (mode != Mode.CURSOR || dirX != 0 || dirY != 0) return
            pollTarget()
            scheduleDetection()
        }
    }

    fun center(width: Int, height: Int) {
        x = width / 2f; y = height / 2f
        clearTarget()
        snappedKey = null
        invalidate()
        scheduleDetection()
    }

    /** Puts the pointer somewhere at once (the bar appearing under it), with no animation. */
    fun placeAt(px: Float, py: Float) {
        x = px.coerceIn(0f, webView.width.toFloat())
        y = py.coerceIn(0f, webView.height.toFloat())
        clearTarget()
        snappedKey = null
        invalidate()
        scheduleDetection()
    }

    fun startMove(dx: Int, dy: Int) {
        if (dirX == dx && dirY == dy) return
        snapAnimator?.cancel()
        snapAnimator = null
        dirX = dx; dirY = dy; holdStart = SystemClock.uptimeMillis()
        // Moving away is the user's choice: do not pull the pointer back to the same box.
        target?.let { if (!it.contains(x, y)) snappedKey = it.key }
        handler.removeCallbacks(mover); handler.post(mover)
    }

    fun stopMove() {
        dirX = 0; dirY = 0
        handler.removeCallbacks(mover)
        scheduleDetection()
    }

    fun tap() {
        // Landing on the centre of a small box is what makes it clickable at all.
        val t = target
        val onTarget = t != null && t.contains(x, y)
        val tapX = if (t != null && onTarget) t.centerX else x
        val tapY = if (t != null && onTarget) t.centerY else y
        val now = SystemClock.uptimeMillis()
        dispatch(MotionEvent.ACTION_HOVER_MOVE, tapX, tapY)
        dispatch(MotionEvent.ACTION_DOWN, tapX, tapY)
        dispatch(MotionEvent.ACTION_UP, tapX, tapY, now + 1)
        scheduleDetection()
    }

    fun toggleMode() {
        mode = if (mode == Mode.CURSOR) Mode.FOCUS else Mode.CURSOR
        stopMove()
        clearTarget()
        snappedKey = null
        if (mode == Mode.CURSOR) scheduleDetection()
        invalidate()
    }

    /** Whatever was found no longer describes the page (a load, an overlay, the bar). */
    fun clearTarget() {
        if (target == null && shape == CursorShape.ARROW) return
        target = null
        shape = CursorShape.ARROW
        invalidate()
    }

    /** An overlay closed: whatever is under the pointer is worth asking about again. */
    fun resumeDetection() {
        if (mode != Mode.CURSOR) return
        scheduleDetection()
    }

    fun detach() {
        handler.removeCallbacksAndMessages(null)
        snapAnimator?.cancel()
        snapAnimator = null
    }

    private fun scheduleDetection() {
        if (detectorPosted || mode != Mode.CURSOR) return
        // Behind the home, history or settings overlay there is nothing to find, and the
        // poll would keep running (and keep the JS bridge busy) through a whole film.
        if (!webView.isShown) return
        detectorPosted = true
        handler.postDelayed(detector, DETECT_DELAY_MS)
    }

    private fun pollTarget() {
        val width = webView.width
        val height = webView.height
        val script = CursorTargets.script(x, y, width, height) ?: return
        // CSS :hover follows the pointer too, so the page reacts where the user is looking.
        hover()
        webView.evaluateJavascript(script) { result ->
            val rect = CursorTargets.parse(result, width, height)
            // The shape follows whatever is under the pointer, however big it is; the frame
            // only ever rings something small enough to look like a control.
            val nextShape = rect?.shape ?: CursorShape.ARROW
            val shapeChanged = nextShape != shape
            if (shapeChanged) shape = nextShape
            val shown = rect?.takeIf { CursorTargets.highlightable(it, width, height) }
            if (shown?.key == target?.key) {
                if (shapeChanged) invalidate()
                return@evaluateJavascript
            }
            target = shown
            invalidate()
            if (shown != null && snapEnabled() && CursorTargets.shouldSnap(
                    shown, x, y, SNAP_MAX_PX_DP * density, SNAP_RADIUS_DP * density, snappedKey
                )
            ) {
                snappedKey = shown.key
                animateTo(shown.centerX, shown.centerY)
            }
        }
    }

    private fun animateTo(toX: Float, toY: Float) {
        snapAnimator?.cancel()
        val fromX = x
        val fromY = y
        snapAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = SNAP_MS
            addUpdateListener {
                val f = it.animatedValue as Float
                x = fromX + (toX - fromX) * f
                y = fromY + (toY - fromY) * f
                invalidate()
            }
            start()
        }
    }

    /**
     * A mouse wheel at the cursor: positive [ticks] scroll up, negative down.
     *
     * The page, not the WebView, decides what moves. `scrollBy` only ever scrolled
     * the document, so a cookie dialog with its own scroller — fixed, and often in a
     * cross-origin iframe — could not be reached at all (#31). A wheel is hit-tested
     * at the pointer and walks the scroll chain outwards from whatever is under it,
     * exactly as a desktop mouse does, and Chromium clamps it at each end for us.
     */
    private fun wheel(ticks: Float) {
        val t = SystemClock.uptimeMillis()
        // The cursor only hovers on tap, so tell Chromium where the pointer is first:
        // the wheel is hit-tested at that position.
        hover()
        val props = arrayOf(MotionEvent.PointerProperties().apply {
            id = 0
            toolType = MotionEvent.TOOL_TYPE_MOUSE
        })
        val coords = arrayOf(MotionEvent.PointerCoords().apply {
            this.x = this@CursorController.x
            this.y = this@CursorController.y
            setAxisValue(MotionEvent.AXIS_VSCROLL, ticks)
        })
        val e = MotionEvent.obtain(
            t, t, MotionEvent.ACTION_SCROLL, 1, props, coords,
            0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0
        )
        webView.dispatchGenericMotionEvent(e)
        e.recycle()
    }

    /**
     * What the wheel cannot reach: a fixed overlay cut off by `overflow: hidden`,
     * such as a consent dialog taller than the screen (#31). See ClippedOverlayScroll.
     */
    private fun scrollClippedOverlay(ticks: Float) {
        val js = ClippedOverlayScroll.script(
            x, y, webView.width, webView.height,
            ClippedOverlayScroll.cssDelta(ticks, WHEEL_TICK_PX)
        ) ?: return
        webView.evaluateJavascript(js, null)
    }

    /** Tells the page where the pointer is, so CSS :hover and the hit test agree. */
    private fun hover() = dispatch(MotionEvent.ACTION_HOVER_MOVE, x, y)

    private fun dispatch(action: Int, atX: Float, atY: Float, eventTime: Long = SystemClock.uptimeMillis()) {
        val e = MotionEvent.obtain(eventTime, eventTime, action, atX, atY, 0)
        if (action == MotionEvent.ACTION_HOVER_MOVE) webView.dispatchGenericMotionEvent(e)
        else webView.dispatchTouchEvent(e)
        e.recycle()
    }

    companion object {
        const val FRAME_MS = 16L
        const val DETECT_DELAY_MS = 130L
        const val SNAP_MS = 110L

        /** Boxes up to this size are worth snapping to. */
        const val SNAP_MAX_PX_DP = 64f

        /** How near the pointer must be for a box to pull it in. */
        const val SNAP_RADIUS_DP = 46f

        /** What the page scrolled per frame back when this moved the document itself. */
        const val SCROLL_STEP_PX = 24

        /** One wheel tick is 128 CSS px in this WebView (measured on the TV box). */
        const val WHEEL_TICK_PX = 128f

        /** Fractional ticks are honoured, so the old per-frame distance is kept. */
        const val WHEEL_TICKS_PER_FRAME = SCROLL_STEP_PX / WHEEL_TICK_PX
    }
}
