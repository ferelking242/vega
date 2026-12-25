package app.vega.browser.web

import org.json.JSONObject
import org.json.JSONTokener

/** What sits under the pointer: a box in view pixels, plus a key that survives a re-poll. */
data class TargetRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val key: String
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
 * Pure: finding the interactive box under the pointer, and deciding when to snap to it.
 *
 * The page script answers fractions of its visual viewport, the way the cursor goes in:
 * the WebView's own scale, page zoom and scrolling then need no arithmetic here.
 */
object CursorTargets {

    private const val WALK = 6

    /** The script for a pointer at ([x],[y]) in a [width]×[height] view; null when nothing to ask. */
    fun script(x: Float, y: Float, width: Int, height: Int): String? {
        if (width <= 0 || height <= 0) return null
        return "(function(fx,fy){" +
            "var v=window.visualViewport;" +
            "var x=v?v.offsetLeft+fx*v.width:fx*window.innerWidth;" +
            "var y=v?v.offsetTop+fy*v.height:fy*window.innerHeight;" +
            "var el=document.elementFromPoint(Math.floor(x),Math.floor(y));" +
            "if(!el)return null;" +
            "var t=el,i=0;" +
            "for(;t&&i<$WALK;i++,t=t.parentElement){" +
            "var s=getComputedStyle(t),tag=t.tagName;" +
            "if(tag==='A'||tag==='BUTTON'||tag==='INPUT'||tag==='SELECT'||tag==='TEXTAREA'||" +
            "tag==='LABEL'||tag==='SUMMARY'||t.hasAttribute('onclick')||" +
            "t.getAttribute('role')==='button'||t.getAttribute('role')==='link'||" +
            "t.getAttribute('role')==='menuitem'||t.getAttribute('tabindex')==='0'||" +
            "s.cursor==='pointer')break;}" +
            "if(!t)t=el;" +
            "var r=t.getBoundingClientRect();" +
            "if(!r||r.width<1||r.height<1)return null;" +
            "var vw=(v?v.width:window.innerWidth)||1,vh=(v?v.height:window.innerHeight)||1;" +
            "return JSON.stringify({x:r.left/vw,y:r.top/vh,w:r.width/vw,h:r.height/vh," +
            "k:(t.tagName||'?')+':'+Math.round(r.left)+','+Math.round(r.top)+','+" +
            "Math.round(r.width)+','+Math.round(r.height)});" +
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
            TargetRect(left, top, right, bottom, o.optString("k"))
        } catch (e: Exception) {
            null
        }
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
}
