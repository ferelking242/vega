package app.vega.browser.data

interface SettingsRepository {
    fun get(): Settings
    fun update(settings: Settings)
}
