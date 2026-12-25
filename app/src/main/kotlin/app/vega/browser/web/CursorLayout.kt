package app.vega.browser.web

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.AttributeSet
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.FrameLayout
import app.vega.browser.R

/**
 * Hosts the WebView + chrome bar, routes D-pad input to the cursor / chrome,
 * and paints the cursor. See the control table in the Milestone A spec.
 */
class CursorLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    lateinit var webView: WebView
    lateinit var cursor: CursorController
    lateinit var chrome: ChromeController

    /** Set by the Activity; returns true if it consumed BACK (e.g. exited fullscreen). */
    var onBack: () -> Boolean = { false }

    /** Set by the Activity; fired when BACK is pressed at the first page (no history left). */
    var onExitPage: () -> Unit = {}

    /**
     * Set by the Activity; fired when BACK is held. Summons the chrome bar.
     * Returns true if it consumed the hold — false means "I did nothing with it"
     * (e.g. during HTML5 fullscreen), and the release falls through to handleBack().
     */
    var onLongBack: () -> Boolean = { false }

    var playChip: android.view.View? = null
    var onChipClick: () -> Unit = {}

    /** The download progress chip; OK over it opens the Downloads page. */
    var downloadChip: android.view.View? = null
    var onDownloadChipClick: () -> Unit = {}

    /** The user clicked on the page itself (not a chip), after the click is dispatched. */
    var onPageTap: () -> Unit = {}

    /** BACK is about to take the WebView one page back (the user's own navigation). */
    var onHistoryBack: () -> Unit = {}

    /** The pointer's radius in dp, from Settings: small by default, never hiding a 20px icon. */
    var cursorRadiusDp: () -> Float = { 5f }

    /**
     * The chrome bar, so the pointer can reach it: the tab strip and the capsule are native
     * views, not page content, and without this the pointer could never press one.
     */
    var bar: View? = null

    private val density = resources.displayMetrics.density

    /** The pointer itself: accent fill under a white edge, so it reads on any page colour. */
    private val pointerFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F5E50914") }
    private val pointerEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#F2FFFFFF")
    }
    private val pointerHalo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3.2f * density
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#F2FFFFFF")
    }

    /** The white body under the hand's accent parts: the outline, without any seams. */
    private val pointerHaloFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F2FFFFFF") }

    /** The ring around a small target: a hairline, never a filled block over the page. */
    private val targetStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.6f * density
        color = Color.parseColor("#F2E50914")
    }

    /** The arrow outline, in its own normalised coordinates (tip at 0,0, size 1 tall). */
    private val arrowUnit = Path().apply {
        moveTo(0f, 0f)
        lineTo(0f, 0.846f)
        lineTo(0.318f, 0.667f)
        lineTo(0.591f, 1f)
        lineTo(0.818f, 0.944f)
        lineTo(0.564f, 0.631f)
        lineTo(1f, 0.631f)
        close()
    }
    private val shapePath = Path()
    private val shapeMatrix = Matrix()
    private val caretPaints = arrayOf(pointerHalo, pointerEdge)
    private val ripplePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
        color = Color.parseColor("#E50914")
    }
    private val targetBounds = RectF()
    private var rippleX = 0f
    private var rippleY = 0f
    private var ripple = -1f
    private var rippleAnimator: ValueAnimator? = null

    /**
     * A page is loading: the cursor wears a spinning ring (CURSOR mode only). Setting it
     * redraws once; while true and drawn, the ring keeps itself animating, and it asks for
     * nothing when false or detached.
     */
    var busy = false
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    private val busyArcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = BUSY_STROKE_DP * density
        strokeCap = Paint.Cap.ROUND
        color = context.getColor(R.color.accent)
    }
    private val busyBounds = RectF()

    private val longPressHandler = Handler(Looper.getMainLooper())
    private var okDown = false
    private var longPressed = false
    private val longPress = Runnable { longPressed = true; cursor.toggleMode() }

    private var backDown = false
    private var backLongPressed = false
    // Only a hold that onLongBack actually consumed counts as a long-press; a refused
    // one leaves the flag false so the release still runs the normal BACK chain.
    private val backLongPress = Runnable { backLongPressed = onLongBack() }

    init {
        setWillNotDraw(false)
        isFocusable = true
        isFocusableInTouchMode = true
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK) return handleBackKey(event)
        if (event.keyCode == KeyEvent.KEYCODE_MENU) {
            if (event.action == KeyEvent.ACTION_UP) {
                if (chrome.isVisible) chrome.onPageInteracted() else chrome.requestReveal(atTop = true)
            }
            return true
        }
        // While the bar is up it takes the keys: let focus search move through its buttons
        // and the URL field instead of driving the cursor. The pointer keeps them only when it
        // has been walked onto the bar, which is how a tab pill is pressed from the sofa.
        if (chrome.isVisible && !pointerOnBar()) return super.dispatchKeyEvent(event)

        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> return handleOk(event)
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT ->
                if (cursor.mode == CursorController.Mode.CURSOR) return handleDpad(event)
        }
        return super.dispatchKeyEvent(event)
    }

    private fun handleDpad(event: KeyEvent): Boolean {
        val (dx, dy) = when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> 0 to -1
            KeyEvent.KEYCODE_DPAD_DOWN -> 0 to 1
            KeyEvent.KEYCODE_DPAD_LEFT -> -1 to 0
            else -> 1 to 0
        }
        if (event.action == KeyEvent.ACTION_DOWN && dy < 0 && cursor.y <= TOP_EDGE_PX * density) {
            // Pushed against the top edge: the bar appears and the pointer lands on the tab
            // strip, ready to press a pill or its close cross without a round trip to MENU.
            takeOverBar()
            return true
        }
        when (event.action) {
            KeyEvent.ACTION_DOWN -> cursor.startMove(dx, dy)
            KeyEvent.ACTION_UP -> cursor.stopMove()
        }
        return true
    }

    /**
     * Brings the bar up and hands it to the pointer. A bar that was already up (a peek, or MENU)
     * has the URL field focused, and focus search would keep the keys: the focus is moved off the
     * bar so the pointer can walk it.
     */
    private fun takeOverBar() {
        if (!chrome.isVisible) chrome.revealForPointer()
        if (bar?.findFocus() is android.widget.EditText) webView.requestFocus()
        cursor.placeAt(width / 2f, BAR_POINTER_DP * density)
    }

    /** Whether the pointer is on the bar itself, with no text field focused to hand keys to. */
    private fun pointerOnBar(): Boolean {
        val bar = bar ?: return false
        if (bar.visibility != View.VISIBLE) return false
        if (bar.findFocus() is android.widget.EditText) return false
        val barWidth = if (bar.width > 0) bar.width else width
        val barHeight = if (bar.height > 0) bar.height else (BAR_FALLBACK_DP * density).toInt()
        return cursor.x >= bar.left && cursor.x <= bar.left + barWidth &&
            cursor.y >= bar.top && cursor.y <= bar.top + barHeight
    }

    /** OK on the bar presses the deepest clickable view under the pointer. */
    private fun clickOnBar(): Boolean {
        val bar = bar ?: return false
        if (!pointerOnBar()) return false
        val hit = deepestClickable(bar, cursor.x - bar.left, cursor.y - bar.top) ?: return false
        if (hit is android.widget.EditText) {
            // A text field has no click of its own: being pressed means being focused.
            hit.requestFocus()
            return true
        }
        hit.performClick()
        return true
    }

    private fun deepestClickable(view: View, localX: Float, localY: Float): View? {
        if (view.visibility != View.VISIBLE) return null
        if (localX < 0f || localY < 0f || localX > view.width || localY > view.height) return null
        if (view is ViewGroup) {
            for (i in view.childCount - 1 downTo 0) {
                val child = view.getChildAt(i)
                deepestClickable(child, localX - child.left, localY - child.top)?.let { return it }
            }
        }
        return if (view.isClickable || view.isFocusable) view else null
    }

    private fun handleOk(event: KeyEvent): Boolean {
        when (event.action) {
            KeyEvent.ACTION_DOWN -> if (!okDown) {
                okDown = true
                longPressed = false
                longPressHandler.postDelayed(longPress, LONG_PRESS_MS)
            }
            KeyEvent.ACTION_UP -> {
                okDown = false
                longPressHandler.removeCallbacks(longPress)
                if (!longPressed) {
                    when {
                        clickOnBar() -> Unit
                        chipContains(playChip, cursor.x, cursor.y) -> onChipClick()
                        chipContains(downloadChip, cursor.x, cursor.y) -> onDownloadChipClick()
                        else -> {
                            startRipple()
                            cursor.tap()
                            onPageTap()
                        }
                    }
                }
            }
        }
        return true
    }

    private fun chipContains(chip: android.view.View?, x: Float, y: Float): Boolean {
        if (chip == null) return false
        if (chip.visibility != android.view.View.VISIBLE) return false
        return x >= chip.left && x <= chip.right && y >= chip.top && y <= chip.bottom
    }

    /**
     * BACK tap keeps every meaning it has today (see handleBack); BACK held summons
     * the chrome bar. Most TV remotes have no MENU key, which was the only other way
     * to open it. The routing itself is the pure BackGesture — this is just the
     * applier: it owns the timer, the flags, and the BACK chain.
     */
    private fun handleBackKey(event: KeyEvent): Boolean {
        when (BackGesture.decide(event.action, backDown, backLongPressed, chrome.isVisible)) {
            BackGesture.Decision.ArmLongPress -> {
                backDown = true
                backLongPressed = false
                longPressHandler.postDelayed(backLongPress, LONG_PRESS_MS)
            }
            BackGesture.Decision.BeginWithoutArming -> {
                backDown = true
                backLongPressed = false
            }
            BackGesture.Decision.RunTapChain -> {
                backDown = false
                longPressHandler.removeCallbacks(backLongPress)
                return handleBack()
            }
            BackGesture.Decision.Swallow -> {
                backDown = false
                longPressHandler.removeCallbacks(backLongPress)
            }
            BackGesture.Decision.Ignore -> Unit
        }
        return true
    }

    private fun handleBack(): Boolean {
        if (onBack()) return true
        if (chrome.isVisible) { chrome.onPageInteracted(); return true }
        if (webView.canGoBack()) {
            onHistoryBack()
            webView.goBack()
            return true
        }
        // Root of history. We consume BACK's ACTION_DOWN above without startTracking,
        // so the Activity's back-tracking never fires onBackPressed — handle it here.
        onExitPage()
        return true
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (cursor.mode != CursorController.Mode.CURSOR) return

        // A small target gets a hairline ring, so the user sees what OK will press. Nothing is
        // ever filled in: a link can be a whole hero image, and a plate over it hides the page.
        val t = cursor.target
        if (t != null) {
            val inset = 1.5f * density
            targetBounds.set(t.left - inset, t.top - inset, t.right + inset, t.bottom + inset)
            val radius = (TARGET_CORNER_DP * density).coerceAtMost(targetBounds.height() / 2f)
            canvas.drawRoundRect(targetBounds, radius, radius, targetStrokePaint)
        }

        val size = pointerSize()
        if (ripple in 0f..1f) {
            ripplePaint.alpha = ((1f - ripple) * 200).toInt().coerceIn(0, 255)
            canvas.drawCircle(rippleX, rippleY, size * 0.35f + ripple * RIPPLE_DP * density, ripplePaint)
        }
        drawPointer(canvas, cursor.x, cursor.y, size)

        if (busy && isAttachedToWindow) {
            val ring = size * 0.5f + BUSY_GAP_DP * density
            busyBounds.set(cursor.x - ring, cursor.y - ring, cursor.x + ring, cursor.y + ring)
            val angle = (SystemClock.uptimeMillis() % BUSY_PERIOD_MS) * 360f / BUSY_PERIOD_MS
            canvas.drawArc(busyBounds, angle, BUSY_SWEEP_DEG, false, busyArcPaint)
            postInvalidateOnAnimation()
        }
    }

    /** The pointer's height in px: the Cursor size setting, within bounds that stay precise. */
    private fun pointerSize(): Float =
        (cursorRadiusDp() * POINTER_SCALE * density).coerceIn(MIN_POINTER_DP * density, MAX_POINTER_DP * density)

    private fun drawPointer(canvas: Canvas, x: Float, y: Float, size: Float) {
        when (cursor.shape) {
            CursorShape.HAND -> drawHand(canvas, x, y, size)
            CursorShape.TEXT -> drawCaret(canvas, x, y, size)
            CursorShape.ARROW -> drawArrow(canvas, x, y, size)
        }
    }

    /** A desktop arrow: white halo, accent body, crisp edge. The tip sits on the point. */
    private fun drawArrow(canvas: Canvas, x: Float, y: Float, size: Float) {
        shapeMatrix.setScale(size * ARROW_ASPECT, size)
        shapeMatrix.postTranslate(x, y)
        arrowUnit.transform(shapeMatrix, shapePath)
        canvas.drawPath(shapePath, pointerHalo)
        canvas.drawPath(shapePath, pointerFill)
        canvas.drawPath(shapePath, pointerEdge)
    }

    /**
     * A pointing hand, built from overlapping rounded shapes: each part is drawn once white
     * and slightly grown, then accent at its own size, so the union carries a clean outline
     * with no seams between the fingers.
     */
    private fun drawHand(canvas: Canvas, x: Float, y: Float, size: Float) {
        val s = size * 0.95f
        val pad = 0.8f * density
        // The index fingertip, not the middle of the drawing, is where the click lands.
        val ox = x - FINGERTIP_X * s
        val oy = y - FINGERTIP_Y * s
        for (pass in 0..1) {
            val grow = if (pass == 0) pad else 0f
            val paint = if (pass == 0) pointerHaloFill else pointerFill
            for (part in HAND_PARTS) {
                val l = ox + part[0] * s - grow
                val t = oy + part[1] * s - grow
                val r = ox + (part[0] + part[2]) * s + grow
                val b = oy + (part[1] + part[3]) * s + grow
                canvas.drawRoundRect(l, t, r, b, part[4] * s + grow, part[4] * s + grow, paint)
            }
        }
    }

    /** An I-beam: what a desktop shows over selectable text. */
    private fun drawCaret(canvas: Canvas, x: Float, y: Float, size: Float) {
        val half = size * 0.45f
        val arm = size * 0.28f
        for (paint in caretPaints) {
            canvas.drawLine(x, y - half, x, y + half, paint)
            canvas.drawLine(x - arm, y - half, x + arm, y - half, paint)
            canvas.drawLine(x - arm, y + half, x + arm, y + half, paint)
        }
    }

    /** A press makes a ring ripple out of the pointer: on a TV it is the only click feedback. */
    private fun startRipple() {
        rippleX = cursor.x
        rippleY = cursor.y
        rippleAnimator?.cancel()
        rippleAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = RIPPLE_MS
            addUpdateListener {
                ripple = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        rippleAnimator?.cancel()
        rippleAnimator = null
        if (::cursor.isInitialized) cursor.detach()
    }

    companion object {
        const val LONG_PRESS_MS = 500L

        /** The pointer is this close to the top edge when UP should summon the bar. */
        private const val TOP_EDGE_PX = 1f

        /** Where the pointer lands on the bar: the middle of the 44dp tab strip. */
        private const val BAR_POINTER_DP = 36f

        /** A bar that has never been laid out is still this tall (strip + capsule + margins). */
        private const val BAR_FALLBACK_DP = 130f
        private const val BUSY_GAP_DP = 7f
        private const val BUSY_STROKE_DP = 2.5f
        private const val RIPPLE_DP = 16f
        private const val RIPPLE_MS = 320L
        private const val TARGET_CORNER_DP = 6f
        private const val BUSY_PERIOD_MS = 900L
        private const val BUSY_SWEEP_DEG = 90f

        /** The pointer is sized from the Cursor size setting, kept between these. */
        private const val POINTER_SCALE = 4.2f
        private const val MIN_POINTER_DP = 18f
        private const val MAX_POINTER_DP = 34f

        /** Width over height of the arrow, so it is never stretched. */
        private const val ARROW_ASPECT = 0.564f

        /** The index fingertip of [HAND_PARTS], in its unit space. */
        private const val FINGERTIP_X = 0.435f
        private const val FINGERTIP_Y = 0.02f

        /**
         * A pointing hand in unit space (x, y, width, height, corner radius): index finger,
         * then three folded ones, the palm, and the thumb.
         */
        private val HAND_PARTS = arrayOf(
            floatArrayOf(0.36f, 0.02f, 0.15f, 0.52f, 0.075f),
            floatArrayOf(0.51f, 0.20f, 0.15f, 0.36f, 0.075f),
            floatArrayOf(0.64f, 0.25f, 0.14f, 0.31f, 0.070f),
            floatArrayOf(0.76f, 0.31f, 0.13f, 0.25f, 0.065f),
            floatArrayOf(0.34f, 0.44f, 0.55f, 0.50f, 0.120f),
            floatArrayOf(0.14f, 0.48f, 0.26f, 0.19f, 0.095f)
        )
    }
}
