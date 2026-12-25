package app.vega.browser.data

/** The pointer's drawn radius, in dp. Small by default: the TV pointer must not hide a 20px icon. */
enum class CursorSize(val radiusDp: Float) {
    SMALL(5f),
    NORMAL(7f),
    LARGE(9f)
}

/** How a stream fills the player's screen. */
enum class PlayerResize { FIT, FILL, ZOOM, STRETCH }

/** Subtitle text size on the player, as a multiple of the view's own size. */
enum class SubtitleScale(val fraction: Float) {
    SMALL(0.75f),
    NORMAL(1f),
    LARGE(1.25f),
    HUGE(1.5f)
}
