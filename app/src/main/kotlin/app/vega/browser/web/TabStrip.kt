package app.vega.browser.web

import android.content.Context
import android.graphics.Typeface
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import app.vega.browser.R
import app.vega.browser.data.BrowserTab

/**
 * The tab strip above the address bar: one pill per tab (press to switch, the ✕ closes it)
 * and a + at the end. It lives inside the bar overlay, so it slides in with the bar and takes
 * no room from the page. Every pill and ✕ is a focus target, so the whole strip is reachable
 * from the D-pad as well as from a pointer.
 */
class TabStrip @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : HorizontalScrollView(context, attrs) {

    var onSelect: (Int) -> Unit = {}
    var onClose: (Int) -> Unit = {}
    var onNew: () -> Unit = {}

    private val row = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    init {
        isHorizontalScrollBarEnabled = false
        clipToPadding = false
        setPadding(dp(2), 0, dp(2), 0)
        addView(row, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
    }

    /** Redraws the strip; [active] gets the accent pill. The bar keeps the focus it had. */
    fun render(tabs: List<BrowserTab>, active: Int) {
        val focusedIndex = row.indexOfChild(row.findFocus())
        row.removeAllViews()
        tabs.forEachIndexed { index, tab -> row.addView(pill(index, tab, index == active)) }
        row.addView(newTabButton())
        if (focusedIndex in tabs.indices) row.getChildAt(focusedIndex)?.requestFocus()
    }

    private fun pill(index: Int, tab: BrowserTab, active: Boolean): View {
        val text = TextView(context).apply {
            text = tab.label(context.getString(R.string.new_tab))
            setTextColor(context.getColor(if (active) R.color.on_surface else R.color.text_dim))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            maxWidth = dp(170)
            isSingleLine = true
            ellipsize = android.text.TextUtils.TruncateAt.END
            if (active) setTypeface(typeface, Typeface.BOLD)
        }
        // The cross is the pill's own size class: a 26dp target next to the label, tinted like
        // the text so it reads as part of the pill, and a focus stop of its own so the D-pad
        // can reach it without leaving the strip.
        val close = ImageButton(context).apply {
            id = View.generateViewId()
            setImageResource(R.drawable.broken_close_square)
            background = context.getDrawable(R.drawable.bar_icon_bg)
            setColorFilter(context.getColor(if (active) R.color.on_surface else R.color.text_dim))
            contentDescription = context.getString(R.string.tab_close)
            setPadding(dp(6), dp(6), dp(6), dp(6))
            isFocusable = true
            setOnClickListener { onClose(index) }
        }
        val pill = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), 0, dp(6), 0)
            setBackgroundResource(if (active) R.drawable.tab_pill_active else R.drawable.tab_pill_bg)
            isFocusable = true
            isClickable = true
            isLongClickable = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(38)
            ).apply { marginEnd = dp(6) }
            setOnClickListener { onSelect(index) }
            // Holding OK on a pill closes it, the way a long press closes a tab on a phone;
            // the cross stays for a single press and for the pointer.
            setOnLongClickListener { onClose(index); true }
            addView(text, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ))
            addView(close, LinearLayout.LayoutParams(dp(30), dp(30)).apply { marginStart = dp(8) })
        }
        pill.nextFocusRightId = close.id
        close.nextFocusLeftId = pill.id
        return pill
    }

    private fun newTabButton(): View = ImageButton(context).apply {
        setImageResource(R.drawable.broken_add)
        setBackgroundResource(R.drawable.bar_icon_bg)
        setColorFilter(context.getColor(R.color.on_surface))
        contentDescription = context.getString(R.string.new_tab)
        setPadding(dp(7), dp(7), dp(7), dp(7))
        isFocusable = true
        layoutParams = LinearLayout.LayoutParams(dp(36), dp(36))
        setOnClickListener { onNew() }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
