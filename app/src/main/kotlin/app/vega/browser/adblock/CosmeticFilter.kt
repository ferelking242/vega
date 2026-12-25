package app.vega.browser.adblock

/**
 * The half of ad blocking that has nothing to do with requests: the banners already in the
 * page's markup.
 *
 * A DNS list and a path rule both answer requests. The box left empty at the top of a page is
 * usually an `<ins class="adsbygoogle">` that loaded fine and was told to render nothing, or an
 * `[id^="div-gpt-ad"]` waiting for a slot. Hiding them gives the page its space back, and the
 * observer re-applies after a script drops a fresh banner in — the style tag itself is enough
 * for that, so it is only re-inserted when the page replaces `<head>`.
 */
object CosmeticFilter {

    /** Element hiding rules: specific enough that no site's own layout matches by accident. */
    private val SELECTORS = listOf(
        "ins.adsbygoogle",
        ".adsbygoogle",
        "[id^=\"google_ads\"]",
        "[id^=\"div-gpt-ad\"]",
        "[id^=\"aswift_\"]",
        "[id^=\"google_ads_iframe\"]",
        "iframe[src*=\"doubleclick.net\"]",
        "iframe[src*=\"googlesyndication.com\"]",
        "iframe[src*=\"adservice.google\"]",
        "iframe[src*=\"popunder\"]",
        "[class*=\"advertisement\"]",
        "[id*=\"advertisement\"]",
        "[class*=\"advert-\"]",
        "[class*=\"sponsored-ad\"]",
        "[class*=\"ad-banner\"]",
        "[class*=\"ad_banner\"]",
        "[id*=\"ad-banner\"]",
        "[id*=\"ad_banner\"]",
        "[class*=\"banner-ad\"]",
        "[class*=\"adsbox\"]",
        "[class*=\"ad-slot\"]",
        "[id*=\"ad-slot\"]",
        "[class*=\"popunder\"]",
        "[id*=\"popunder\"]",
        "[class*=\"pushdown\"]",
        "[class*=\"sticky-ad\"]",
        "[class*=\"taboola\"]",
        "[id*=\"taboola\"]",
        "[class*=\"outbrain\"]",
        "[id*=\"outbrain\"]",
        "[data-ad-slot]",
        "[data-ad-unit]"
    )

    /** The CSS the page gets, with the selectors in one rule. */
    val css: String = SELECTORS.joinToString(",") + "{display:none!important}"

    /** Injects the style once per document, and keeps it there. Safe to run repeatedly. */
    val script: String
        get() = "(function(){" +
            "if(window.__vegaCosmetic)return 'once';" +
            "window.__vegaCosmetic=1;" +
            "var css=${jsString(css)};" +
            "function add(){" +
            "if(document.getElementById('vega-cosmetic'))return;" +
            "var s=document.createElement('style');" +
            "s.id='vega-cosmetic';s.textContent=css;" +
            "(document.head||document.documentElement).appendChild(s);}" +
            "add();" +
            "try{var mo=new MutationObserver(add);" +
            "mo.observe(document.documentElement,{childList:true,subtree:true});}catch(e){}" +
            "return 'ok';})()"

    /** A JS string literal for [text]; the CSS has quotes and braces, so escape properly. */
    private fun jsString(text: String): String {
        val out = StringBuilder("\"")
        for (ch in text) {
            when (ch) {
                '"' -> out.append("\\\"")
                '\\' -> out.append("\\\\")
                '\n' -> out.append("\\n")
                else -> out.append(ch)
            }
        }
        return out.append('"').toString()
    }
}
