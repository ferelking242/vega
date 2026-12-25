package app.vega.browser.data

import app.vega.browser.web.SearchEngine

/** App-wide settings. Defaults are the shipped values. Immutable — update via copy(). */
data class Settings(
    val autoOpenPlayer: Boolean = true,
    val cursorSpeed: CursorSpeed = CursorSpeed.NORMAL,
    /**
     * Refuse a window the page opens whose destination is on the block list. On a browser with
     * no tabs a new window replaces the page, which is how streaming sites turn a click on
     * their video into an ad. Off opens whatever was clicked with no list check.
     */
    val blockPopups: Boolean = true,
    /** Answer requests to listed ad hosts with an empty stand-in, and refuse in-page
     *  navigations to them. Sub-resources only; see AdBlockPolicy for what is never blocked. */
    val blockAds: Boolean = true,
    /** Hide the ad boxes a page renders itself (`.adsbygoogle`, `[id^="div-gpt-ad"]`). */
    val cosmeticAds: Boolean = true,
    /** Registrable domains (`site.example`) on which the user has allowed ads. */
    val adsAllowedOn: Set<String> = emptySet(),
    /** Switch the display's refresh rate to the video's frame rate (or a multiple) while
     *  playing. Off by default: most TVs blank for a moment on every switch. */
    val matchFrameRate: Boolean = false,
    /** Switch the display's resolution to the video's while playing. Off by default, as above. */
    val matchResolution: Boolean = false,
    /** The engine the URL bar sends free text (anything that is not a web address) to. */
    val searchEngine: SearchEngine = SearchEngine.DEFAULT,
    /** Ask the engine for search suggestions under the address field while typing. */
    val suggestionsEnabled: Boolean = true,
    /** Reopen the tabs of the last session at launch, instead of the home screen. */
    val restoreTabs: Boolean = true,
    /** Fill saved logins into password forms, and offer to save new ones. */
    val autofillEnabled: Boolean = true,
    /** How big the D-pad pointer is drawn. */
    val cursorSize: CursorSize = CursorSize.SMALL,
    /** Pull the pointer onto a small button under it, so a 20px icon can be hit from the sofa. */
    val cursorSnap: Boolean = true,
    /** Ask sites for their desktop layout (a desktop User-Agent) unless a site says otherwise. */
    val desktopByDefault: Boolean = false,
    /** Sites whose choice differs from [desktopByDefault], by registrable domain; true = desktop. */
    val desktopOverride: Map<String, Boolean> = emptyMap(),
    /** Page zoom in percent (a [app.vega.browser.web.PageZoom] step) for the sites not at 100, by registrable domain. */
    val zoomBySite: Map<String, Int> = emptyMap(),
    /** Internal bookkeeping, not a user preference: default favorites written once. */
    val seeded: Boolean = false,
    /** How a stream fills the screen. */
    val playerResize: PlayerResize = PlayerResize.FIT,
    /** Subtitle text size on the player. */
    val subtitleScale: SubtitleScale = SubtitleScale.NORMAL,
    /** Draw a translucent plate behind subtitles, the way TV apps do. */
    val subtitleBackground: Boolean = true,
    /** Show subtitles at all. Off keeps the sync box away and renders no cue. */
    val subtitlesEnabled: Boolean = true,
    /** What the player's rewind/forward buttons skip, in seconds. */
    val seekStepSeconds: Int = 30,
    /** Internal bookkeeping, not a user preference: hold-BACK hint shown once. */
    val navHintShown: Boolean = false,

    /**
     * Written by the build that made Google, suggestions and ad blocking the defaults; an older
     * file has it unset and [JsonSettingsStore] brings it up to them once.
     */
    val googleDefaultsApplied: Boolean = false
)
