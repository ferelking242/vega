package app.vega.browser.adblock

/**
 * Pure: the ad URLs a domain list cannot see.
 *
 * A DNS list only knows hosts, and the sites that show the most ads serve them from their own
 * name — `site.example/ads/prebid.js`, `site.example/adserver/tag`. Those requests are
 * first-party, so the host lookup lets them through by design. These are the path shapes that
 * give them away, checked before the first-party rule and after the media carve-out, so a
 * stream's own `/ads/`-free manifests are never touched.
 */
object AdPathRules {

    /** Directory markers: a path segment that only an ad server uses. */
    private val DIRECTORIES = listOf(
        "/ads/", "/adserver/", "/adserv/", "/adservice/", "/adservices/", "/advert/",
        "/adverts/", "/advertisement/", "/advertising/", "/adzone/", "/adsense/",
        "/pagead/", "/prebid/", "/vast/", "/adx/", "/bannerads/", "/popunder/", "/popups/"
    )

    /** File markers: an ad script or tag by name, anywhere in the path. */
    private val FILES = listOf(
        "popunder.", "popunder_", "adframe.", "prebid.js", "prebid.min.js", "adsbygoogle.js",
        "advertisement.js", "advert.js", "ads-loader.js", "ad-loader.js", "adscript.",
        "sponsored-ad.", "banner-ad."
    )

    /** Query markers: an ad slot asked for by parameter. */
    private val QUERIES = listOf(
        "ad_type=", "ad_unit=", "adzone=", "ad_zone=", "ad_slot=", "adsize=", "ad_type_id=",
        "zoneid=", "zones=", "popunder=", "adserver=", "vast_tag="
    )

    /** True when the address itself says "ad", whatever host serves it. */
    fun blocked(url: String): Boolean {
        val lower = url.lowercase()
        val authorityEnd = lower.indexOf("://").let { if (it < 0) 0 else it + 3 }
        val pathStart = lower.indexOf('/', authorityEnd).let { if (it < 0) lower.length else it }
        val path = lower.substring(pathStart)
        if (DIRECTORIES.any { path.contains(it) }) return true
        if (FILES.any { path.contains(it) }) return true
        val query = path.indexOf('?').let { if (it < 0) "" else path.substring(it + 1) }
        return query.isNotEmpty() && QUERIES.any { query.contains(it) }
    }
}
