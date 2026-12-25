package app.vega.browser.home

import android.app.AlertDialog
import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import java.text.NumberFormat
import app.vega.browser.R
import app.vega.browser.adblock.BlockList
import app.vega.browser.data.CursorSize
import app.vega.browser.data.CursorSpeed
import app.vega.browser.data.Settings
import app.vega.browser.data.SettingsRepository
import app.vega.browser.web.SearchEngine
import app.vega.browser.web.SiteSettings

/** Settings overlay: auto-open, display-mode matching, search engine, desktop-by-default, pop-up blocker, ad blocker, cursor speed,
 *  block-list info, favorites export/import. */
class SettingsView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    private val autoOpenRow: View
    private val frameRateRow: View
    private val resolutionRow: View
    private val desktopRow: View
    private val popupRow: View
    private val adsRow: View
    private val cosmeticRow: View
    private val searchRow: View
    private val suggestionsRow: View
    private val restoreTabsRow: View
    private val autofillRow: View
    private val passwordsRow: View
    private val cursorRow: View
    private val cursorSizeRow: View
    private val cursorSnapRow: View
    private val cookiesRow: View
    private val cacheRow: View
    private val listsRow: View
    private val searchValue: TextView
    private val passwordsValue: TextView
    private val cursorValue: TextView
    private val cursorSizeValue: TextView
    private val listsValue: TextView

    private var repository: SettingsRepository? = null
    private var blockList: () -> BlockList = { BlockList.EMPTY }

    // The file work needs the Activity (permissions, the picker's result), so it lives there.
    private var onExportFavorites: () -> Unit = {}
    private var onImportFavorites: () -> Unit = {}
    private var onManagePasswords: () -> Unit = {}
    private var onClearCookies: () -> Unit = {}
    private var onClearCache: () -> Unit = {}
    private var savedPasswordCount: () -> Int = { 0 }

    init {
        LayoutInflater.from(context).inflate(R.layout.settings_view, this, true)
        autoOpenRow = findViewById(R.id.settingsAutoOpenRow)
        frameRateRow = findViewById(R.id.settingsFrameRateRow)
        resolutionRow = findViewById(R.id.settingsResolutionRow)
        desktopRow = findViewById(R.id.settingsDesktopRow)
        popupRow = findViewById(R.id.settingsPopupRow)
        adsRow = findViewById(R.id.settingsAdsRow)
        cosmeticRow = findViewById(R.id.settingsCosmeticRow)
        searchRow = findViewById(R.id.settingsSearchRow)
        suggestionsRow = findViewById(R.id.settingsSuggestionsRow)
        restoreTabsRow = findViewById(R.id.settingsRestoreTabsRow)
        autofillRow = findViewById(R.id.settingsAutofillRow)
        passwordsRow = findViewById(R.id.settingsPasswordsRow)
        cursorRow = findViewById(R.id.settingsCursorRow)
        cursorSizeRow = findViewById(R.id.settingsCursorSizeRow)
        cursorSnapRow = findViewById(R.id.settingsCursorSnapRow)
        cookiesRow = findViewById(R.id.settingsCookiesRow)
        cacheRow = findViewById(R.id.settingsCacheRow)
        listsRow = findViewById(R.id.settingsListsRow)
        searchValue = findViewById(R.id.settingsSearchValue)
        passwordsValue = findViewById(R.id.settingsPasswordsValue)
        cursorValue = findViewById(R.id.settingsCursorValue)
        cursorSizeValue = findViewById(R.id.settingsCursorSizeValue)
        listsValue = findViewById(R.id.settingsListsValue)

        autoOpenRow.setOnClickListener { toggleAutoOpen() }
        frameRateRow.setOnClickListener { toggleMatchFrameRate() }
        resolutionRow.setOnClickListener { toggleMatchResolution() }
        desktopRow.setOnClickListener { toggleDesktopByDefault() }
        popupRow.setOnClickListener { toggleBlockPopups() }
        adsRow.setOnClickListener { toggleBlockAds() }
        cosmeticRow.setOnClickListener { toggleCosmeticAds() }
        searchRow.setOnClickListener { pickSearchEngine() }
        suggestionsRow.setOnClickListener { toggleSuggestions() }
        restoreTabsRow.setOnClickListener { toggleRestoreTabs() }
        autofillRow.setOnClickListener { toggleAutofill() }
        passwordsRow.setOnClickListener { onManagePasswords() }
        cursorRow.setOnClickListener { pickCursor() }
        cursorSizeRow.setOnClickListener { pickCursorSize() }
        cursorSnapRow.setOnClickListener { toggleCursorSnap() }
        listsRow.setOnClickListener { showLists() }
        findViewById<View>(R.id.settingsExportRow).setOnClickListener { onExportFavorites() }
        findViewById<View>(R.id.settingsImportRow).setOnClickListener { onImportFavorites() }
        cookiesRow.setOnClickListener { onClearCookies() }
        cacheRow.setOnClickListener { onClearCache() }
    }

    /** [blockList] is a provider because the list loads on a background thread after launch. */
    fun bind(repository: SettingsRepository, blockList: () -> BlockList) {
        this.repository = repository
        this.blockList = blockList
    }

    fun bindFavorites(onExport: () -> Unit, onImport: () -> Unit) {
        onExportFavorites = onExport
        onImportFavorites = onImport
    }

    /** Both ask the Activity: it owns the WebView whose data they clear. */
    fun bindPrivacy(onClearCookies: () -> Unit, onClearCache: () -> Unit) {
        this.onClearCookies = onClearCookies
        this.onClearCache = onClearCache
    }

    /** [count] is read when the screen is shown: logins are added from pages, not from here. */
    fun bindPasswords(onManage: () -> Unit, count: () -> Int) {
        onManagePasswords = onManage
        savedPasswordCount = count
    }

    fun show() {
        visibility = View.VISIBLE
        render()
        // Post: a synchronous requestFocus right after VISIBLE can fail before the layout
        // pass, leaving nothing focused (matches HomeView/HistoryView).
        post { restoreFocus() }
    }

    fun hide() {
        visibility = View.GONE
    }

    /** Re-seat D-pad focus on the first row. Returns false if it couldn't take focus. */
    fun restoreFocus(): Boolean = autoOpenRow.requestFocus()

    private fun current(): Settings = repository?.get() ?: Settings()

    private fun render() {
        val s = current()
        showToggle(autoOpenRow, R.string.auto_open_title, s.autoOpenPlayer)
        showToggle(frameRateRow, R.string.match_frame_rate_title, s.matchFrameRate)
        showToggle(resolutionRow, R.string.match_resolution_title, s.matchResolution)
        showToggle(desktopRow, R.string.desktop_by_default_title, s.desktopByDefault)
        showToggle(popupRow, R.string.block_popups_title, s.blockPopups)
        showToggle(adsRow, R.string.block_ads_title, s.blockAds)
        showToggle(cosmeticRow, R.string.hide_ad_banners_title, s.cosmeticAds)
        showToggle(suggestionsRow, R.string.search_suggestions_title, s.suggestionsEnabled)
        showToggle(restoreTabsRow, R.string.restore_tabs_title, s.restoreTabs)
        showToggle(autofillRow, R.string.autofill_title, s.autofillEnabled)
        showToggle(cursorSnapRow, R.string.cursor_snap_title, s.cursorSnap)
        searchValue.text = s.searchEngine.label
        val logins = savedPasswordCount()
        passwordsValue.text = if (logins == 0) {
            context.getString(R.string.passwords_none)
        } else {
            context.getString(R.string.passwords_count, logins)
        }
        cursorValue.setText(cursorLabelRes(s.cursorSpeed))
        cursorSizeValue.setText(cursorSizeLabelRes(s.cursorSize))
        listsValue.text = grouped(blockList().size)
    }

    /** The row is activated for "on"; its switch copies the row's state (activated, and focused
     *  for the lighter off track), and the row, the only focus target, says "On"/"Off". */
    private fun showToggle(row: View, title: Int, on: Boolean) {
        row.isActivated = on
        row.contentDescription = context.getString(
            R.string.settings_toggle_state,
            context.getString(title),
            context.getString(if (on) R.string.on else R.string.off)
        )
    }

    private fun toggleAutoOpen() {
        val s = current()
        repository?.update(s.copy(autoOpenPlayer = !s.autoOpenPlayer))
        render()
    }

    private fun toggleMatchFrameRate() {
        val s = current()
        repository?.update(s.copy(matchFrameRate = !s.matchFrameRate))
        render()
    }

    private fun toggleMatchResolution() {
        val s = current()
        repository?.update(s.copy(matchResolution = !s.matchResolution))
        render()
    }

    /** Changing the default prunes the per-site choices that now equal it, so they cannot shadow it. */
    private fun toggleDesktopByDefault() {
        val s = current()
        val on = !s.desktopByDefault
        repository?.update(s.copy(desktopByDefault = on, desktopOverride = SiteSettings.pruneDesktop(s.desktopOverride, on)))
        render()
    }

    private fun toggleBlockPopups() {
        val s = current()
        repository?.update(s.copy(blockPopups = !s.blockPopups))
        render()
    }

    private fun toggleBlockAds() {
        val s = current()
        repository?.update(s.copy(blockAds = !s.blockAds))
        render()
    }

    private fun toggleCosmeticAds() {
        val s = current()
        repository?.update(s.copy(cosmeticAds = !s.cosmeticAds))
        render()
    }

    private fun toggleSuggestions() {
        val s = current()
        repository?.update(s.copy(suggestionsEnabled = !s.suggestionsEnabled))
        render()
    }

    private fun toggleRestoreTabs() {
        val s = current()
        repository?.update(s.copy(restoreTabs = !s.restoreTabs))
        render()
    }

    private fun toggleAutofill() {
        val s = current()
        repository?.update(s.copy(autofillEnabled = !s.autofillEnabled))
        render()
    }

    private fun toggleCursorSnap() {
        val s = current()
        repository?.update(s.copy(cursorSnap = !s.cursorSnap))
        render()
    }

    private fun pickCursorSize() {
        val options = CursorSize.values().toList()
        val labels = options.map { context.getString(cursorSizeLabelRes(it)) }.toTypedArray()
        AlertDialog.Builder(context)
            .setTitle(R.string.cursor_size_title)
            .setSingleChoiceItems(labels, options.indexOf(current().cursorSize)) { dialog, which ->
                repository?.update(current().copy(cursorSize = options[which]))
                render()
                dialog.dismiss()
            }
            .show()
    }

    private fun pickSearchEngine() {
        val options = SearchEngine.values()
        val labels = options.map { it.label }.toTypedArray()
        // Single-choice, as pickCursor: the current engine carries the checked dot.
        AlertDialog.Builder(context)
            .setTitle(R.string.search_engine_title)
            .setSingleChoiceItems(labels, options.indexOf(current().searchEngine)) { dialog, which ->
                repository?.update(current().copy(searchEngine = options[which]))
                render()
                dialog.dismiss()
            }
            .show()
    }

    private fun pickCursor() {
        val options = listOf(CursorSpeed.SLOW, CursorSpeed.NORMAL, CursorSpeed.FAST)
        val labels = options.map { context.getString(cursorLabelRes(it)) }.toTypedArray()
        // Single-choice so the current speed carries the dialog's checked dot and the D-pad
        // starts on it; a pick still closes the dialog at once.
        AlertDialog.Builder(context)
            .setTitle(R.string.cursor_speed_title)
            .setSingleChoiceItems(labels, options.indexOf(current().cursorSpeed)) { dialog, which ->
                repository?.update(current().copy(cursorSpeed = options[which]))
                render()
                dialog.dismiss()
            }
            .show()
    }

    /** A domain count with the locale's grouping: "92,745", not "92745". */
    private fun grouped(n: Int): String = NumberFormat.getIntegerInstance().format(n)

    /** Attribution for the bundled lists: name, entries, licence and URL per source. */
    private fun showLists() {
        val list = blockList()
        val body = buildString {
            for (s in list.info.sources) {
                append(s.name).append('\n')
                s.entries?.let { append("  ").append(grouped(it)).append(" domains · ") } ?: append("  ")
                append(s.licence).append('\n')
                append("  ").append(s.url).append("\n\n")
            }
            append(context.getString(R.string.ad_block_lists_generated, list.info.generated ?: "—", grouped(list.size)))
        }
        AlertDialog.Builder(context)
            .setTitle(R.string.ad_block_lists_title)
            .setMessage(body)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun cursorSizeLabelRes(c: CursorSize): Int = when (c) {
        CursorSize.SMALL -> R.string.cursor_size_small
        CursorSize.NORMAL -> R.string.cursor_size_normal
        CursorSize.LARGE -> R.string.cursor_size_large
    }

    private fun cursorLabelRes(c: CursorSpeed): Int = when (c) {
        CursorSpeed.SLOW -> R.string.cursor_slow
        CursorSpeed.NORMAL -> R.string.cursor_normal
        CursorSpeed.FAST -> R.string.cursor_fast
    }
}
