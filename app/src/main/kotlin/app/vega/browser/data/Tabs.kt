package app.vega.browser.data

import android.util.Log
import java.io.File
import java.util.concurrent.Executors
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import app.vega.browser.web.UrlHost

/** One tab's last known page: what switching back to it reopens. */
data class BrowserTab(val url: String = "", val title: String = "") {

    /** The pill's text: the page title when it has one, else the site. */
    fun label(fallback: String): String =
        title.trim().ifBlank { UrlHost.of(url) ?: "" }.ifBlank { fallback }

    val isBlank: Boolean get() = url.isBlank()
}

/** What the file held: the tabs and which one was showing. */
data class RestoredTabs(val tabs: List<BrowserTab>, val active: Int = 0)

/** Pure JSON for the tab list; a torn or hand-edited file gives no tabs. */
object TabsJson {

    fun toJson(tabs: List<BrowserTab>, active: Int): String =
        JSONObject()
            .put("active", active)
            .put("tabs", JSONArray().apply {
                tabs.forEach { tab -> put(JSONObject().put("url", tab.url).put("title", tab.title)) }
            })
            .toString()

    fun fromJson(text: String): RestoredTabs {
        if (text.isBlank()) return RestoredTabs(emptyList())
        return try {
            val root = JSONObject(text)
            val array = root.optJSONArray("tabs") ?: return RestoredTabs(emptyList())
            val tabs = (0 until array.length()).mapNotNull { i ->
                val entry = array.optJSONObject(i) ?: return@mapNotNull null
                val url = entry.optString("url")
                if (!isWebPage(url)) null else BrowserTab(url, entry.optString("title"))
            }
            RestoredTabs(tabs, root.optInt("active", 0))
        } catch (e: JSONException) {
            RestoredTabs(emptyList())
        }
    }

    /** Pages only: a file: or javascript: URL in the file would be reopened at launch. */
    private fun isWebPage(url: String): Boolean =
        url.startsWith("http://") || url.startsWith("https://")
}

/** The tab list in one JSON file; writes are serialized off the UI thread. */
class JsonTabsStore(private val file: File) {

    private val io = Executors.newSingleThreadExecutor()

    fun load(): RestoredTabs =
        if (file.exists()) TabsJson.fromJson(file.readText()) else RestoredTabs(emptyList())

    /** Blank tabs are dropped: a new tab that never loaded is not worth reopening. */
    fun save(tabs: List<BrowserTab>, active: Int) {
        val pages = tabs.filter { !it.isBlank }
        if (pages.isEmpty()) {
            io.execute { runCatching { file.delete() } }
            return
        }
        val snapshot = TabsJson.toJson(pages, active)
        io.execute {
            runCatching { file.writeText(snapshot) }
                .onFailure { Log.w(TAG, "save failed: ${file.name}", it) }
        }
    }

    private companion object {
        private const val TAG = "JsonTabsStore"
    }
}
