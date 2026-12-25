package app.vega.browser.web

/**
 * Stops the page's own players.
 *
 * The TV player opens *on top of* the page it came from, and the `<video>` that was playing
 * there keeps decoding (and sounding) behind it: two films at once. Handing off is the moment
 * to pause every media element, same-origin iframes included, since the page cannot be asked
 * to notice that another Activity is now in front.
 */
object PageMedia {

    /** Pauses every video and audio element. Returns how many it found. */
    val PAUSE: String =
        "(function(){" +
            "var n=0;" +
            "function stop(d){" +
            "try{var m=d.querySelectorAll('video,audio');" +
            "for(var i=0;i<m.length;i++){var e=m[i];n++;try{if(!e.paused)e.pause()}catch(x){}}}" +
            "catch(x){}" +
            "try{var f=d.querySelectorAll('iframe');" +
            "for(var j=0;j<f.length;j++){try{var c=f[j].contentDocument;if(c)stop(c)}catch(x){}}}" +
            "catch(x){}" +
            "}" +
            "stop(document);" +
            "return n;})()"
}
