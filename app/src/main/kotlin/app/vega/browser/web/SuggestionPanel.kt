package app.vega.browser.web

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.util.AttributeSet
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import app.vega.browser.R

/**
 * The dropdown of search suggestions under an address field. Rows are focusable, so a
 * D-pad reaches them with DOWN and leaves them with UP; OK takes the suggestion.
 */
class SuggestionPanel @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    private var onPick: (String) -> Unit = {}
    private var onDismiss: () -> Unit = {}
    private var field: EditText? = null

    val isShowing: Boolean get() = visibility == View.VISIBLE

    init {
        orientation = VERTICAL
        visibility = GONE
        setBackgroundResource(R.drawable.suggestion_panel_bg)
        elevation = 12f * resources.displayMetrics.density
        clipToPadding = false
        setPadding(dp(6), dp(6), dp(6), dp(6))
    }

    /** Binds the field the panel belongs to; [onPick] gets the chosen suggestion. */
    fun bind(field: EditText, onPick: (String) -> Unit, onDismiss: (() -> Unit)? = null) {
        this.field = field
        this.onPick = onPick
        if (onDismiss != null) this.onDismiss = onDismiss
        // Losing focus to anything but the field (a BACK that closes the bar, an overlay
        // opening) takes the dropdown with it, so it can never float over a live page. The
        // check is delayed and re-read: closing the soft keyboard moves focus for a frame or
        // two, and the dropdown used to vanish under the finger that was about to press it.
        setOnFocusChangeListener { _, _ -> hideIfAbandoned() }
    }

    fun show(items: List<String>) {
        removeAllViews()
        if (items.isEmpty()) {
            hide()
            return
        }
        items.forEachIndexed { index, text -> addView(row(text, index)) }
        visibility = View.VISIBLE
        // DOWN from the field lands on the first suggestion, not on the page behind it.
        field?.let { f -> firstRow()?.let { f.nextFocusDownId = it.id } }
    }

    fun hide() {
        if (visibility == View.GONE) return
        visibility = GONE
        removeAllViews()
    }

    /** Drops the dropdown only once neither the field nor the dropdown itself holds focus. */
    fun hideIfAbandoned() {
        if (!isShowing) return
        postDelayed({
            val f = field
            if (!hasFocus() && (f == null || !f.hasFocus())) hide()
        }, FOCUS_LOSS_MS)
    }

    fun focusFirst(): Boolean = firstRow()?.requestFocus() ?: false

    private fun firstRow(): View? = if (childCount > 0) getChildAt(0) else null

    private fun row(text: String, index: Int): TextView = TextView(context).apply {
        id = View.generateViewId()
        layoutParams = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)).apply {
            bottomMargin = dp(2)
        }
        this.text = text
        textSize = 15f
        gravity = android.view.Gravity.CENTER_VERTICAL
        setTextColor(context.getColorStateList(R.color.row_primary_text))
        setBackgroundResource(R.drawable.row_bg)
        setPadding(dp(14), 0, dp(14), 0)
        isFocusable = true
        isClickable = true
        compoundDrawablePadding = dp(12)
        setCompoundDrawablesRelativeWithIntrinsicBounds(
            R.drawable.broken_search_status, 0, R.drawable.broken_arrow_right_2, 0
        )
        compoundDrawableTintList = context.getColorStateList(R.color.row_secondary_text)
        setOnClickListener { pick(text) }
        setOnKeyListener { _, keyCode, event ->
            if (event.action != KeyEvent.ACTION_DOWN) return@setOnKeyListener false
            when {
                keyCode == KeyEvent.KEYCODE_DPAD_UP && index == 0 -> {
                    dismiss()
                    true
                }
                keyCode == KeyEvent.KEYCODE_BACK -> {
                    dismiss()
                    true
                }
                else -> false
            }
        }
        setOnFocusChangeListener { v, hasFocus ->
            (v as TextView).typeface = if (hasFocus) MEDIUM else Typeface.DEFAULT
        }
    }

    private fun pick(text: String) {
        val f = field
        hide()
        if (f != null) {
            f.setText(text)
            f.setSelection(text.length)
            f.requestFocus()
        }
        onPick(text)
    }

    private fun dismiss() {
        hide()
        field?.requestFocus()
        onDismiss()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private companion object {
        const val FOCUS_LOSS_MS = 320L
        val MEDIUM: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
}

/**
 * Wires an address field to a [SuggestionPanel]: debounces keystrokes, fetches the
 * engine's suggestions and shows them only while the field is being edited. A URL
 * being typed gets no dropdown; neither does text under [MIN_CHARS].
 */
class SuggestionController(
    private val field: EditText,
    private val panel: SuggestionPanel,
    private val engine: () -> SearchEngine,
    private val onPick: (String) -> Unit,
    private val extraKeys: (keyCode: Int, event: KeyEvent) -> Boolean = { _, _ -> false },
    private val enabled: () -> Boolean = { true }
) {
    private val handler = Handler(Looper.getMainLooper())
    private val fetcher = SuggestionFetcher { _, suggestions -> handler.post { deliver(suggestions) } }
    private var pending: Runnable? = null

    init {
        panel.bind(
            field = field,
            onPick = { query -> onPick(query) },
            onDismiss = { fetcher.cancel() }
        )
        field.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable) {
                // A page's own URL written into the field (or a chosen suggestion) is not a query.
                if (!field.hasFocus()) return
                schedule(s.toString())
            }
        })
        field.setOnKeyListener { v, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN) {
                when {
                    keyCode == KeyEvent.KEYCODE_DPAD_DOWN && panel.isShowing -> panel.focusFirst()
                    keyCode == KeyEvent.KEYCODE_BACK && panel.isShowing -> {
                        panel.hide()
                        fetcher.cancel()
                        true
                    }
                    else -> extraKeys(keyCode, event)
                }
            } else {
                false
            }
        }
        field.setOnFocusChangeListener { _, _ -> panel.hideIfAbandoned() }
    }

    /** Ends any pending request: the field is going away, or its text was replaced. */
    fun cancel() {
        pending?.let { handler.removeCallbacks(it) }
        pending = null
        panel.hide()
        fetcher.cancel()
    }

    private fun schedule(text: String) {
        pending?.let { handler.removeCallbacks(it) }
        val query = text.trim()
        if (!enabled() || query.length < MIN_CHARS || UrlNormalizer.normalize(query) != null) {
            panel.hide()
            fetcher.cancel()
            return
        }
        pending = Runnable { fetcher.fetch(engine(), query) }.also { handler.postDelayed(it, DELAY_MS) }
    }

    private fun deliver(suggestions: List<String>) {
        // Still shown while the user is in the dropdown itself, which is where focus goes when
        // the keyboard is dismissed: the answer must not be thrown away at that moment.
        if (suggestions.isEmpty() || !(field.hasFocus() || panel.hasFocus())) {
            panel.hide()
            return
        }
        panel.show(suggestions)
    }

    private companion object {
        const val MIN_CHARS = 2
        const val DELAY_MS = 260L
    }
}
