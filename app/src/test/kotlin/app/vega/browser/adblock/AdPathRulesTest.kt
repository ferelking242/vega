package app.vega.browser.adblock

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdPathRulesTest {

    @Test fun `a first-party ad directory is an ad, whatever the host`() {
        assertTrue(AdPathRules.blocked("https://site.example/ads/prebid.js"))
        assertTrue(AdPathRules.blocked("https://site.example/adserver/tag?x=1"))
        assertTrue(AdPathRules.blocked("https://site.example/a/b/advertisement/loader.js"))
    }

    @Test fun `ad scripts are recognised by name`() {
        assertTrue(AdPathRules.blocked("https://site.example/js/popunder.js"))
        assertTrue(AdPathRules.blocked("https://cdn.site.example/prebid.min.js"))
        assertTrue(AdPathRules.blocked("https://site.example/vendor/adsbygoogle.js"))
    }

    @Test fun `an ad slot in the query is enough`() {
        assertTrue(AdPathRules.blocked("https://site.example/page?ad_unit=1234"))
        assertTrue(AdPathRules.blocked("https://site.example/tag?vast_tag=abc"))
    }

    @Test fun `the page's own files are not ads`() {
        assertFalse(AdPathRules.blocked("https://site.example/"))
        assertFalse(AdPathRules.blocked("https://site.example/watch/movie.mp4?token=1"))
        assertFalse(AdPathRules.blocked("https://cdn.site.example/app.js"))
        assertFalse(AdPathRules.blocked("https://static.site.example/ad.js"))
        assertFalse(AdPathRules.blocked("https://site.example/loading/screen.js"))
    }
}
