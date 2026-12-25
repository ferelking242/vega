package app.vega.browser.home

import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.text.InputType
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import app.vega.browser.R
import app.vega.browser.data.Favorite
import app.vega.browser.data.FavoritesOps
import app.vega.browser.data.FavoritesRepository
import app.vega.browser.web.UrlHost
import app.vega.browser.web.UrlNormalizer

/**
 * Edit (title + url), reorder, or delete a favorite. onChanged gets the url of the card that
 * should hold focus once the grid is rebuilt, or null when there is none (deleted).
 */
object FavoriteDialog {

    /** The per-bookmark actions, each with its Broken icon: what a held OK on a card opens. */
    fun showActions(
        context: Context,
        repository: FavoritesRepository,
        fav: Favorite,
        onOpen: () -> Unit,
        onChanged: (String?) -> Unit
    ) {
        val items = repository.findAll()
        val actions = mutableListOf(
            ActionDialog.Action(R.string.open_bookmark, R.drawable.broken_global, onSelect = onOpen),
            ActionDialog.Action(R.string.edit_bookmark, R.drawable.broken_edit_2) {
                show(context, repository, fav, onChanged)
            }
        )
        if (items.size > 1) {
            actions += ActionDialog.Action(R.string.move_left, R.drawable.broken_arrow_left_2) {
                repository.move(fav.url, -1)
                onChanged(fav.url)
            }
            actions += ActionDialog.Action(R.string.move_right, R.drawable.broken_arrow_right_2) {
                repository.move(fav.url, 1)
                onChanged(fav.url)
            }
        }
        actions += ActionDialog.Action(R.string.delete_bookmark, R.drawable.broken_trash, danger = true) {
            confirmDelete(context, repository, fav, onChanged)
        }
        ActionDialog.show(context, R.string.bookmark_actions, actions)
    }

    private fun confirmDelete(
        context: Context,
        repository: FavoritesRepository,
        fav: Favorite,
        onChanged: (String?) -> Unit
    ) {
        AlertDialog.Builder(context)
            .setTitle(R.string.delete_bookmark_title)
            .setMessage(context.getString(R.string.delete_bookmark_message, fav.title.ifBlank { fav.url }))
            .setPositiveButton(R.string.delete) { _, _ ->
                repository.remove(fav.url)
                onChanged(null)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
            .also { DestructiveButton.apply(it, AlertDialog.BUTTON_POSITIVE) }
    }

    /** Add a bookmark by hand: the title is optional, the address is not. */
    fun showAdd(context: Context, repository: FavoritesRepository, onAdded: (String) -> Unit) {
        val builder = AlertDialog.Builder(context)
        val ctx = builder.context
        val density = ctx.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()
        val titleField = EditText(ctx).apply { hint = ctx.getString(R.string.title_hint) }
        val urlField = EditText(ctx).apply {
            hint = ctx.getString(R.string.bookmark_url_hint)
            inputType = InputType.TYPE_TEXT_VARIATION_URI
        }
        val error = TextView(ctx).apply {
            setTextColor(ctx.getColor(R.color.danger_text))
            textSize = 13f
            visibility = View.GONE
            setPadding(dp(4), dp(4), dp(4), 0)
        }
        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(26), dp(12), dp(26), dp(4))
            clipChildren = false
            clipToPadding = false
            fun spaced(bottom: Int) = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(bottom) }
            addView(titleField, spaced(10))
            addView(urlField, spaced(6))
            addView(error, spaced(4))
        }
        val dialog = builder
            .setTitle(R.string.add_bookmark)
            .setView(container)
            .setPositiveButton(R.string.save, null)
            .setNegativeButton(R.string.cancel, null)
            .create()
        dialog.setOnShowListener {
            // Validate here so a bad address keeps the dialog open instead of closing it.
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val url = UrlNormalizer.normalize(urlField.text.toString())
                if (url == null) {
                    error.text = ctx.getString(R.string.bookmark_url_invalid)
                    error.visibility = View.VISIBLE
                    urlField.requestFocus()
                    return@setOnClickListener
                }
                val title = titleField.text.toString().trim()
                    .ifBlank { UrlHost.of(url)?.removePrefix("www.") ?: url }
                repository.add(Favorite(title, url))
                dialog.dismiss()
                onAdded(url)
            }
        }
        dialog.show()
    }

    fun show(context: Context, repository: FavoritesRepository, fav: Favorite, onChanged: (String?) -> Unit) {
        val builder = AlertDialog.Builder(context)
        // The dialog theme's context, so the fields and the move pills pick up its styles.
        val ctx = builder.context
        val density = ctx.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()
        val titleField = EditText(ctx).apply {
            setText(fav.title); hint = ctx.getString(R.string.title_hint)
        }
        val urlField = EditText(ctx).apply {
            setText(fav.url); hint = ctx.getString(R.string.url_hint)
        }
        // Built by hand, so given the dialog buttons' pill style explicitly.
        fun moveButton(icon: Int, text: Int) =
            Button(ctx, null, 0, R.style.Widget_Vega_DialogButton).apply {
                setText(text)
                setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0)
                compoundDrawableTintList = ColorStateList.valueOf(ctx.getColor(R.color.bar_icon))
                compoundDrawablePadding = dp(8)
            }
        val moveLeft = moveButton(R.drawable.broken_arrow_left_2, R.string.move_left)
        val moveRight = moveButton(R.drawable.broken_arrow_right_2, R.string.move_right)
        val moveRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            clipChildren = false // a focused pill scales up past the row's edge
            listOf(moveLeft, moveRight).forEachIndexed { i, button ->
                addView(button, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (i > 0) marginStart = dp(8)
                })
            }
        }

        // Moves are keyed by the original url, which only Save can change, so pending
        // field edits survive any number of moves and Save still finds the entry.
        fun syncMoveButtons() {
            val items = repository.findAll()
            moveRow.visibility = if (items.size < 2) View.GONE else View.VISIBLE
            val leftHadFocus = moveLeft.isFocused
            val rightHadFocus = moveRight.isFocused
            moveLeft.isEnabled = FavoritesOps.canMove(items, fav.url, -1)
            moveRight.isEnabled = FavoritesOps.canMove(items, fav.url, 1)
            // The pill has no disabled state, so dim an end-of-list button by hand.
            listOf(moveLeft, moveRight).forEach { it.alpha = if (it.isEnabled) 1f else DISABLED_ALPHA }
            // A button disabled under the D-pad would strand focus; hand it to its twin.
            if (leftHadFocus && !moveLeft.isEnabled) moveRight.requestFocus()
            if (rightHadFocus && !moveRight.isEnabled) moveLeft.requestFocus()
        }

        fun move(delta: Int) {
            repository.move(fav.url, delta)
            // The grid behind the dialog follows each press, and focus rides along on the
            // moved card so it is there when the dialog closes, whichever way it closes.
            onChanged(fav.url)
            syncMoveButtons()
        }
        moveLeft.setOnClickListener { move(-1) }
        moveRight.setOnClickListener { move(1) }
        syncMoveButtons()

        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            // The dialog's 26dp content inset; the move pills' focus scale spills into it.
            setPadding(dp(26), dp(12), dp(26), dp(4))
            clipChildren = false
            clipToPadding = false
            fun spaced(bottom: Int) = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(bottom) }
            addView(titleField, spaced(10))
            addView(urlField, spaced(10))
            addView(moveRow, spaced(4))
        }
        // Delete is the neutral button so it sits alone at the far left, away from Save.
        builder
            .setTitle(R.string.edit_favorite)
            .setView(container)
            .setPositiveButton(R.string.save) { _, _ ->
                val edited = Favorite(titleField.text.toString(), urlField.text.toString())
                repository.update(fav.url, edited)
                onChanged(edited.url)
            }
            .setNeutralButton(R.string.delete) { _, _ ->
                repository.remove(fav.url)
                onChanged(null)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
            .also { DestructiveButton.apply(it, AlertDialog.BUTTON_NEUTRAL) }
    }

    private const val DISABLED_ALPHA = 0.35f
}
