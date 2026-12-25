package app.vega.browser.web

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.AttributeSet
import android.view.KeyEvent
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

    private val density = resources.displayMetrics.density
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#E50914") }
    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.4f * density
        color = Color.parseColor("#E6FFFFFF")
    }
    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.4f * density
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#B3FFFFFF")
    }
    private val targetFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#1FE50914")
    }
    private val targetStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
        color = Color.parseColor("#F2E50914")
    }
    private val cornerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#FFFFFFFF")
    }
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
        // and the URL field instead of driving the cursor.
        if (chrome.isVisible) return super.dispatchKeyEvent(event)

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
        when (event.action) {
            KeyEvent.ACTION_DOWN -> cursor.startMove(dx, dy)
            KeyEvent.ACTION_UP -> cursor.stopMove()
        }
        return true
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

        // The box under the pointer: a soft accent plate, a ring, and four corner ticks, so
        // the user can see exactly what OK will press before pressing it.
        val t = cursor.target
        if (t != null) {
            val inset = 2f * density
            targetBounds.set(
                t.left + inset, t.top + inset,
                (t.right - inset).coerceAtLeast(t.left + inset),
                (t.bottom - inset).coerceAtLeast(t.top + inset)
            )
            val radius = TARGET_CORNER_DP * density
            canvas.drawRoundRect(targetBounds, radius, radius, targetFillPaint)
            canvas.drawRoundRect(targetBounds, radius, radius, targetStrokePaint)
            drawCorners(canvas, targetBounds)
        }

        val r = cursorRadiusDp() * density
        if (ripple in 0f..1f) {
            ripplePaint.alpha = ((1f - ripple) * 200).toInt().coerceIn(0, 255)
            canvas.drawCircle(rippleX, rippleY, r + ripple * RIPPLE_DP * density, ripplePaint)
        }
        canvas.drawCircle(cursor.x, cursor.y, r, dotPaint)
        canvas.drawCircle(cursor.x, cursor.y, r, outlinePaint)
        drawTicks(canvas, cursor.x, cursor.y, r)

        if (busy && isAttachedToWindow) {
            val ring = r + BUSY_GAP_DP * density
            busyBounds.set(cursor.x - ring, cursor.y - ring, cursor.x + ring, cursor.y + ring)
            val angle = (SystemClock.uptimeMillis() % BUSY_PERIOD_MS) * 360f / BUSY_PERIOD_MS
            canvas.drawArc(busyBounds, angle, BUSY_SWEEP_DEG, false, busyArcPaint)
            postInvalidateOnAnimation()
        }
    }

    /** Four short strokes outside the dot: the pointer stays visible on any page colour. */
    private fun drawTicks(canvas: Canvas, x: Float, y: Float, r: Float) {
        val near = r + 2.5f * density
        val far = r + 5.5f * density
        canvas.drawLine(x, y - near, x, y - far, tickPaint)
        canvas.drawLine(x, y + near, x, y + far, tickPaint)
        canvas.drawLine(x - near, y, x - far, y, tickPaint)
        canvas.drawLine(x + near, y, x + far, y, tickPaint)
    }

    private fun drawCorners(canvas: Canvas, bounds: RectF) {
        val l = CORNER_LEN_DP * density
        val gap = 1.5f * density
        val left = bounds.left - gap
        val top = bounds.top - gap
        val right = bounds.right + gap
        val bottom = bounds.bottom + gap
        canvas.drawLine(left, top, left + l, top, cornerPaint)
        canvas.drawLine(left, top, left, top + l, cornerPaint)
        canvas.drawLine(right, top, right - l, top, cornerPaint)
        canvas.drawLine(right, top, right, top + l, cornerPaint)
        canvas.drawLine(left, bottom, left + l, bottom, cornerPaint)
        canvas.drawLine(left, bottom, left, bottom - l, cornerPaint)
        canvas.drawLine(right, bottom, right - l, bottom, cornerPaint)
        canvas.drawLine(right, bottom, right, bottom - l, cornerPaint)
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
        private const val BUSY_GAP_DP = 7f
        private const val BUSY_STROKE_DP = 2.5f
        private const val RIPPLE_DP = 16f
        private const val RIPPLE_MS = 320L
        private const val TARGET_CORNER_DP = 8f
        private const val CORNER_LEN_DP = 7f
        private const val BUSY_PERIOD_MS = 900L
        private const val BUSY_SWEEP_DEG = 90f
    }
}
