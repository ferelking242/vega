package app.vega.browser.web

import java.net.URLEncoder
import org.json.JSONArray
import org.json.JSONException

/**
 * Pure: the URL and the reply format of each engine's search-suggestion endpoint.
 *
 * Google and Bing answer an OpenSearch array (`["query",["a","b"]]`); DuckDuckGo
 * answers a list of objects (`[{"phrase":"a"},…]`). Brave Search and Startpage
 * publish no suggestion endpoint, so they get no dropdown rather than having their
 * keystrokes sent to another engine.
 */
object SearchSuggestions {

    /** At most this many rows: six fit under the bar without covering the page. */
    const val LIMIT = 6

    /** The endpoint for [query], or null when [engine] has none. */
    fun url(engine: SearchEngine, query: String): String? {
        val q = URLEncoder.encode(query, "UTF-8")
        return when (engine) {
            SearchEngine.GOOGLE -> "https://suggestqueries.google.com/complete/search?client=firefox&q=$q"
            SearchEngine.BING -> "https://api.bing.com/osjson.aspx?query=$q"
            SearchEngine.DUCKDUCKGO -> "https://duckduckgo.com/ac/?type=list&q=$q"
            else -> null
        }
    }

    /** The suggestions in [body], cleaned, without blanks, duplicates or the query itself. */
    fun parse(engine: SearchEngine, body: String, query: String): List<String> {
        val raw = if (engine == SearchEngine.DUCKDUCKGO) duckDuckGo(body) else openSearch(body)
        val seen = HashSet<String>()
        return raw.asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && it.length <= 120 }
            .filter { it != query && seen.add(it) }
            .take(LIMIT)
            .toList()
    }

    private fun openSearch(body: String): List<String> = try {
        val arr = JSONArray(body)
        val items = arr.optJSONArray(1) ?: return emptyList()
        (0 until items.length()).mapNotNull { items.opt(it) as? String }
    } catch (e: JSONException) {
        emptyList()
    }

    private fun duckDuckGo(body: String): List<String> = try {
        val arr = JSONArray(body)
        (0 until arr.length()).mapNotNull { (arr.opt(it) as? org.json.JSONObject)?.optString("phrase") }
    } catch (e: JSONException) {
        emptyList()
    }
}
