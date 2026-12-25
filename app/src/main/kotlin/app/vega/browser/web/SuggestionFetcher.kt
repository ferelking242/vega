package app.vega.browser.web

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Fetches an engine's suggestions off the UI thread. [fetch] may be called for every
 * keystroke: each answer carries the request number, and [deliver] drops an answer
 * that a later keystroke has made stale.
 */
class SuggestionFetcher(
    private val deliver: (request: Int, suggestions: List<String>) -> Unit
) {
    private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "suggestions").apply { isDaemon = true } }
    private val sequence = AtomicInteger()

    /** Returns the request number, which its answer will carry. */
    fun fetch(engine: SearchEngine, query: String): Int {
        val request = sequence.incrementAndGet()
        val url = SearchSuggestions.url(engine, query)
        if (url == null || query.isBlank()) {
            deliver(request, emptyList())
            return request
        }
        io.execute {
            val body = try {
                get(url)
            } catch (e: IOException) {
                null
            }
            if (request == sequence.get()) {
                deliver(request, body?.let { SearchSuggestions.parse(engine, it, query) }.orEmpty())
            }
        }
        return request
    }

    /** Forget any answer still in flight (Escape, a submitted query, a hidden field). */
    fun cancel() {
        sequence.incrementAndGet()
    }

    private fun get(url: String): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            connection.setRequestProperty("User-Agent", USER_AGENT)
            connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val TIMEOUT_MS = 4000
        const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 10; Android TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36"
    }
}
