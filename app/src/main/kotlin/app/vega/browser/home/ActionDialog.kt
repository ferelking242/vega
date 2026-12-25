package app.vega.browser.home

import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import app.vega.browser.R

/**
 * A D-pad dialog of icon rows: one action per row, a Broken icon on the left, the
 * destructive one in the danger red. The dialog closes before the action runs, so the
 * action may open another dialog or reload the screen behind it.
 */
object ActionDialog {

    class Action(
        val labelRes: Int,
        val iconRes: Int,
        val value: String? = null,
        val danger: Boolean = false,
        val onSelect: () -> Unit
    )

    fun show(context: Context, titleRes: Int, actions: List<Action>) {
        val builder = AlertDialog.Builder(context)
        val ctx = builder.context
        val density = ctx.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()

        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(8), dp(14), dp(4))
            clipChildren = false
            clipToPadding = false
        }
        val dialog = builder
            .setTitle(titleRes)
            .setView(container)
            .setNegativeButton(R.string.cancel, null)
            .create()
        actions.forEach { action ->
            container.addView(row(ctx, action, dp(52), dialog))
        }
        dialog.show()
    }

    private fun row(ctx: Context, action: Action, height: Int, dialog: AlertDialog): LinearLayout {
        val tint = ctx.getColor(if (action.danger) R.color.danger_text else R.color.bar_icon)
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(R.drawable.row_bg)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, height)
                .apply { bottomMargin = height / 8 }
            setPadding(height / 3, 0, height / 3, 0)
            isFocusable = true
            isClickable = true
        }
        val icon = ImageView(ctx).apply {
            setImageResource(action.iconRes)
            imageTintList = ColorStateList.valueOf(tint)
            layoutParams = LinearLayout.LayoutParams(height / 2, height / 2)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val label = TextView(ctx).apply {
            setText(action.labelRes)
            textSize = 16f
            setTextColor(
                ctx.getColorStateList(if (action.danger) R.color.pill_danger_content else R.color.row_primary_text)
            )
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { marginStart = height / 3 }
            isDuplicateParentStateEnabled = true
        }
        row.addView(icon)
        row.addView(label)
        if (action.value != null) {
            row.addView(TextView(ctx).apply {
                setText(action.value)
                textSize = 14f
                setTextColor(ctx.getColorStateList(R.color.row_secondary_text))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = height / 4 }
                isDuplicateParentStateEnabled = true
            })
        }
        row.setOnClickListener {
            dialog.dismiss()
            action.onSelect()
        }
        return row
    }
}
