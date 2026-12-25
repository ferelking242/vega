package app.vega.browser.data

import android.util.Log
import app.vega.browser.web.SearchEngine
import java.io.File
import java.util.concurrent.Executors

/** SettingsRepository backed by a JSON file; pure logic delegated to SettingsJson. */
class JsonSettingsStore(private val file: File) : SettingsRepository {

    private val io = Executors.newSingleThreadExecutor()

    // Volatile: AdBlocker's settings-provider lambdas call get() from WebView worker threads on
    // every intercepted request, while the UI thread writes via update() (SettingsView,
    // toggleAdsForSite). The Settings record itself is an immutable snapshot, but the *reference*
    // still needs a JMM guarantee to be visible across threads, or a toggle could go unseen
    // until relaunch.
    @Volatile
    private var current: Settings = load()

    override fun get(): Settings = current

    override fun update(settings: Settings) {
        current = settings
        persist()
    }

    /**
     * Reads the file, then applies the one migration a file from an older build needs: Google,
     * suggestions and ad blocking on. A user who had turned the blocker off (or never saw it on)
     * still gets a blocker that blocks, and a search box that searches on Google, until they
     * choose otherwise - after that the flag is written and their choices are kept.
     */
    private fun load(): Settings {
        val stored = if (file.exists()) {
            runCatching { SettingsJson.fromJson(file.readText()) }
                .onFailure { Log.w(TAG, "read failed: ${file.name}", it) }
                .getOrElse { Settings() }
        } else {
            Settings()
        }
        if (stored.googleDefaultsApplied) return stored
        val migrated = stored.copy(
            searchEngine = SearchEngine.DEFAULT,
            suggestionsEnabled = true,
            blockAds = true,
            cosmeticAds = true,
            googleDefaultsApplied = true
        )
        persist(migrated)
        return migrated
    }

    private fun persist() = persist(current)

    /** Serialize the (immutable) snapshot on the caller, then write off the UI thread.
     *  The single-thread executor preserves write order; failures are logged, not swallowed. */
    private fun persist(settings: Settings) {
        val snapshot = SettingsJson.toJson(settings)
        io.execute {
            runCatching { file.writeText(snapshot) }
                .onFailure { Log.w(TAG, "persist failed: ${file.name}", it) }
        }
    }

    private companion object {
        private const val TAG = "JsonSettingsStore"
    }
}
