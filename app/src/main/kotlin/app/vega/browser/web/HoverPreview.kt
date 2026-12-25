package app.vega.browser.web

/**
 * Hover previews, the desktop way. A card on the sites this browser is built for keeps a
 * muted `<video>` next to the cover and plays it while the pointer rests on it; the cursor
 * here is a real mouse pointer, so the only thing missing is the play call. Resting on a card
 * for [REST_MS] starts its video muted and looped; moving off pauses it. Anything pinned with
 * `position: fixed` is an overlay ad, so a video inside one is never started — that is how a
 * floating ad ended up opening the player.
 */
object HoverPreview {

    private const val REST_MS = 420

    fun script(): String = """
        (function () {
          if (window.__vegaHover) return;
          window.__vegaHover = true;
          var current = null;
          var timer = 0;
          function videoFor(el) {
            var node = el;
            for (var i = 0; node && i < 6; i++, node = node.parentElement) {
              if (node.tagName === 'VIDEO') return node;
              var inner = node.querySelector ? node.querySelector('video') : null;
              if (inner) return inner;
            }
            return null;
          }
          function pinned(el) {
            for (var node = el; node; node = node.parentElement) {
              if (getComputedStyle(node).position === 'fixed') return true;
            }
            return false;
          }
          function stop() {
            clearTimeout(timer);
            if (!current) return;
            try { current.pause(); } catch (e) {}
            current = null;
          }
          document.addEventListener('mousemove', function (event) {
            var hit = document.elementFromPoint(event.clientX, event.clientY);
            var video = hit ? videoFor(hit) : null;
            if (!video || video === current || pinned(hit)) { stop(); return; }
            stop();
            timer = setTimeout(function () {
              current = video;
              video.muted = true;
              video.loop = true;
              video.playsInline = true;
              var playing = video.play();
              if (playing && playing.catch) playing.catch(function () {});
            }, $REST_MS);
          }, true);
        })();
    """.trimIndent()
}
