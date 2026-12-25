package app.vega.browser.web

import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText

/**
 * Drives the address-bar overlay: visibility state, slide/fade animation, and
 * focus handoff. Visibility decisions delegate to ChromeVisibility.
 *
 * The bar opens for interaction (MENU, or a BACK hold) and then stays up while the user
 * types or navigates, closing on BACK, MENU, or submit. A page load may also peek it: shown
 * briefly to say where it lives, taken back unless touched.
 */
class ChromeController(
    private val bar: View,
    private val urlInput: EditText,
    private val webView: View
) {
    private var state = ChromeVisibility.State.HIDDEN
    private val handler = Handler(Looper.getMainLooper())
    private val hideAfterPeek = Runnable { onPageInteracted() }

    /** False for a reveal the pointer asked for: then the bar must not take the keyboard. */
    private var focusFieldOnReveal = true

    val isVisible: Boolean get() = state == ChromeVisibility.State.VISIBLE

    fun requestReveal(atTop: Boolean) {
        focusFieldOnReveal = true
        dispatch(ChromeVisibility.Event.RevealRequested(atTop))
    }

    /**
     * The pointer was pushed against the top edge: show the bar for it to walk on, without
     * focusing the URL field. Focus would hand the D-pad to focus search and the pointer
     * would freeze where it is, which is the opposite of what was asked.
     */
    fun revealForPointer() {
        if (isVisible) return
        focusFieldOnReveal = false
        dispatch(ChromeVisibility.Event.RevealRequested(true))
    }

    fun onInteracted() {
        handler.removeCallbacks(hideAfterPeek)
        dispatch(ChromeVisibility.Event.Interacted)
    }

    fun onPageInteracted() = dispatch(ChromeVisibility.Event.PageInteracted)

    /**
     * Shows the bar for a moment when a page opens. It is otherwise hidden until the pointer
     * finds the top edge, which is not obvious on a TV: without the peek a page looked like it
     * had no header at all. Interaction keeps it up; the timer only takes back an untouched peek.
     */
    fun peek(durationMs: Long = PEEK_MS) {
        if (state == ChromeVisibility.State.VISIBLE) return
        requestReveal(atTop = true)
        if (state != ChromeVisibility.State.VISIBLE) return
        handler.removeCallbacks(hideAfterPeek)
        handler.postDelayed(hideAfterPeek, durationMs)
    }

    /**
     * An overlay is opening over the page. The bar goes at once rather than sliding: the
     * overlay covers it anyway, and while it is still VISIBLE (even mid-animation) the
     * window-global D-pad focus search can land on its buttons, behind the overlay. Focus is
     * left alone — the overlay is taking it, so the page must not.
     */
    fun dismiss() {
        handler.removeCallbacks(hideAfterPeek)
        val next = ChromeVisibility.reduce(state, ChromeVisibility.Event.Dismissed)
        if (next == state) return
        state = next
        bar.animate().cancel()
        bar.visibility = View.GONE
    }

    private companion object {
        /** Long enough to read the strip, short enough not to sit on the page. */
        const val PEEK_MS = 4500L
    }

    private fun dispatch(event: ChromeVisibility.Event) {
        val next = ChromeVisibility.reduce(state, event)
        if (next == state) return
        state = next
        if (next != ChromeVisibility.State.VISIBLE) handler.removeCallbacks(hideAfterPeek)
        if (next == ChromeVisibility.State.VISIBLE) animateIn() else animateOut()
    }

    private fun animateIn() {
        bar.visibility = View.VISIBLE
        bar.translationY = -offscreenOffset()
        bar.alpha = 0f
        bar.animate().translationY(0f).alpha(1f).setDuration(180).start()
        if (focusFieldOnReveal) urlInput.requestFocus()
    }

    private fun animateOut() {
        bar.animate().translationY(-offscreenOffset()).alpha(0f).setDuration(160)
            .withEndAction { bar.visibility = View.GONE }.start()
        webView.requestFocus()
    }

    /** The capsule floats below the top edge, so clearing the screen takes its height plus
     *  that margin. A bar still GONE has never been measured: fall back to its fixed height. */
    private fun offscreenOffset(): Float {
        val lp = bar.layoutParams
        val height = if (bar.height > 0) bar.height else lp.height.coerceAtLeast(0)
        val top = (lp as? ViewGroup.MarginLayoutParams)?.topMargin ?: 0
        return (height + top).toFloat()
    }
}
