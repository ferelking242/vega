package app.vega.browser.web

import org.json.JSONObject
import org.json.JSONTokener

/** How the pointer is drawn, the way a desktop shows what a click would do. */
enum class CursorShape { ARROW, HAND, TEXT }

/**
 * What sits under the pointer: a box in view pixels, a shape to wear, plus a key that
 * survives a re-poll.
 */
data class TargetRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val key: String,
    val shape: CursorShape = CursorShape.ARROW
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f

    fun contains(x: Float, y: Float): Boolean = x >= left && x <= right && y >= top && y <= bottom

    /** A button or icon small enough that landing on it from the sofa needs help. */
    fun isSmall(maxPx: Float): Boolean = width <= maxPx && height <= maxPx
}

/**
 * Pure: finding the interactive box under the pointer, deciding when to snap to it, and
 * which pointer shape to wear.
 *
 * The page script answers fractions of its visual viewport, the way the cursor goes in:
 * the WebView's own scale, page zoom and scrolling then need no arithmetic here.
 */
object CursorTargets {

    private const val WALK = 6

    /**
     * The script for a pointer at ([x],[y]) in a [width]x[height] view; null when nothing to ask.
     *
     * It reports the *deepest* interactive element under the point - a link, a button, a
     * pointer-styled box - and the CSS cursor in force there. It never climbs to a wrapper
     * just because that wrapper is a click target: a page-wide `cursor:pointer` container
     * would otherwise turn every pixel into a target and paint the whole screen.
     */
    fun script(x: Float, y: Float, width: Int, height: Int): String? {
        if (width <= 0 || height <= 0) return null
        return "(function(fx,fy){" +
            "var v=window.visualViewport;" +
            "var x=v?v.offsetLeft+fx*v.width:fx*window.innerWidth;" +
            "var y=v?v.offsetTop+fy*v.height:fy*window.innerHeight;" +
            "var el=document.elementFromPoint(Math.floor(x),Math.floor(y));" +
            "if(!el)return null;" +
            "function hit(n){" +
            "var tag=n.tagName,s=getComputedStyle(n),role=n.getAttribute('role');" +
            "if(tag==='A'||tag==='BUTTON'||tag==='INPUT'||tag==='SELECT'||tag==='TEXTAREA'||" +
            "tag==='SUMMARY'||tag==='LABEL')return true;" +
            "if(role==='button'||role==='link'||role==='menuitem'||role==='tab'||" +
            "role==='option'||role==='switch'||role==='checkbox')return true;" +
            "if(n.hasAttribute('onclick')||n.getAttribute('tabindex')==='0')return true;" +
            "return s.cursor==='pointer'||s.cursor==='grab'||s.cursor==='move';}" +
            "var cur='';" +
            "for(var c=el;c&&c.nodeType===1&&!cur;c=c.parentElement){" +
            "var cc=getComputedStyle(c).cursor;if(cc&&cc!=='auto')cur=cc;}" +
            "var t=el,i=0;" +
            "for(;t&&i<$WALK;i++,t=t.parentElement){if(hit(t))break;}" +
            "if(!t)t=el;" +
            "var r=t.getBoundingClientRect();" +
            "if(!r||r.width<1||r.height<1)return null;" +
            "var vw=(v?v.width:window.innerWidth)||1,vh=(v?v.height:window.innerHeight)||1;" +
            "return JSON.stringify({x:r.left/vw,y:r.top/vh,w:r.width/vw,h:r.height/vh," +
            "k:(t.tagName||'?')+':'+Math.round(r.left)+','+Math.round(r.top)+','+" +
            "Math.round(r.width)+','+Math.round(r.height),c:cur});" +
            "})(${x / width},${y / height})"
    }

    /** The box in view pixels from the script's answer, or null for nothing / a broken answer. */
    fun parse(result: String?, width: Int, height: Int): TargetRect? {
        if (result.isNullOrBlank() || result == "null") return null
        val body = try {
            // evaluateJavascript answers the returned string as a JSON string: unwrap it first.
            (JSONTokener(result).nextValue() as? String) ?: return null
        } catch (e: Exception) {
            return null
        }
        return try {
            val o = JSONObject(body)
            val x = o.optDouble("x", Double.NaN)
            val y = o.optDouble("y", Double.NaN)
            val w = o.optDouble("w", Double.NaN)
            val h = o.optDouble("h", Double.NaN)
            if (x.isNaN() || y.isNaN() || w.isNaN() || h.isNaN() || w <= 0.0 || h <= 0.0) return null
            val left = (x * width).toFloat().coerceIn(0f, width.toFloat())
            val top = (y * height).toFloat().coerceIn(0f, height.toFloat())
            val right = ((x + w) * width).toFloat().coerceIn(0f, width.toFloat())
            val bottom = ((y + h) * height).toFloat().coerceIn(0f, height.toFloat())
            if (right - left < 1f || bottom - top < 1f) return null
            TargetRect(left, top, right, bottom, o.optString("k"), shapeOf(o.optString("c")))
        } catch (e: Exception) {
            null
        }
    }

    /** The pointer shape for a CSS `cursor` value. */
    fun shapeOf(css: String?): CursorShape = when (css?.trim()?.lowercase()) {
        "pointer", "grab", "grabbing", "hand" -> CursorShape.HAND
        "text", "vertical-text", "cell" -> CursorShape.TEXT
        else -> CursorShape.ARROW
    }

    /**
     * Whether a box is small enough to outline. A link may legitimately be a whole hero
     * image; ringing it would paint a red block over the page, which is the one thing the
     * outline must never do. Anything larger keeps the right pointer shape and no frame.
     */
    fun highlightable(rect: TargetRect, viewWidth: Int, viewHeight: Int): Boolean {
        if (viewWidth <= 0 || viewHeight <= 0) return false
        return rect.width <= viewWidth * MAX_WIDTH_FRACTION &&
            rect.height <= viewHeight * MAX_HEIGHT_FRACTION
    }

    /**
     * Whether to pull the pointer onto [target]: the box is small, the pointer is already
     * inside or close to it, and this box has not been snapped to on the way here.
     */
    fun shouldSnap(
        target: TargetRect,
        x: Float,
        y: Float,
        smallMaxPx: Float,
        radiusPx: Float,
        lastSnappedKey: String?
    ): Boolean {
        if (target.key == lastSnappedKey) return false
        if (!target.isSmall(smallMaxPx)) return false
        if (target.contains(x, y)) return true
        val dx = target.centerX - x
        val dy = target.centerY - y
        return dx * dx + dy * dy <= radiusPx * radiusPx
    }

    private const val MAX_WIDTH_FRACTION = 0.45f
    private const val MAX_HEIGHT_FRACTION = 0.3f
}
