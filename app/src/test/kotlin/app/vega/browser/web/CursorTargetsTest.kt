package app.vega.browser.web

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CursorTargetsTest {

    /** What evaluateJavascript hands back: the script's JSON string, JSON-escaped once more. */
    private fun answer(json: String) = "\"" + json.replace("\"", "\\\"") + "\""

    @Test fun `the script carries the pointer as viewport fractions`() {
        val script = CursorTargets.script(320f, 180f, 640, 360)!!
        assertTrue(script.contains("(0.5,0.5)"))
        assertTrue(script.contains("elementFromPoint"))
    }

    @Test fun `no view means no script`() {
        assertNull(CursorTargets.script(10f, 10f, 0, 100))
        assertNull(CursorTargets.script(10f, 10f, 100, 0))
    }

    @Test fun `a box comes back in view pixels`() {
        val rect = CursorTargets.parse(
            answer("""{"x":0.25,"y":0.5,"w":0.5,"h":0.25,"k":"BUTTON:0,0,10,10"}"""),
            800, 400
        )!!
        assertEquals(200f, rect.left, 0.01f)
        assertEquals(200f, rect.top, 0.01f)
        assertEquals(600f, rect.right, 0.01f)
        assertEquals(300f, rect.bottom, 0.01f)
        assertEquals("BUTTON:0,0,10,10", rect.key)
    }

    @Test fun `nothing under the pointer, and broken answers, parse to null`() {
        assertNull(CursorTargets.parse("null", 800, 400))
        assertNull(CursorTargets.parse(null, 800, 400))
        assertNull(CursorTargets.parse(answer("not json"), 800, 400))
        assertNull(CursorTargets.parse(answer("""{"x":0.1,"y":0.1,"w":0,"h":0.1}"""), 800, 400))
    }

    @Test fun `a box is snapped to only when small, near, and not already used`() {
        val small = TargetRect(100f, 100f, 140f, 130f, "BUTTON:a")
        assertTrue(CursorTargets.shouldSnap(small, 120f, 115f, 200f, 50f, null))
        // Inside the box, so within reach however far its centre is.
        assertTrue(CursorTargets.shouldSnap(small, 101f, 129f, 200f, 50f, null))
        // Near but not inside: the centre is 45px away, inside the 50px radius.
        assertTrue(CursorTargets.shouldSnap(small, 120f, 160f, 200f, 50f, null))
        // Too far to be a deliberate approach.
        assertFalse(CursorTargets.shouldSnap(small, 120f, 400f, 200f, 50f, null))
        // Already snapped to this box on the way here.
        assertFalse(CursorTargets.shouldSnap(small, 120f, 115f, 200f, 50f, "BUTTON:a"))
    }

    @Test fun `the pointer wears the shape the page asks for`() {
        assertEquals(CursorShape.HAND, CursorTargets.shapeOf("pointer"))
        assertEquals(CursorShape.HAND, CursorTargets.shapeOf("grab"))
        assertEquals(CursorShape.TEXT, CursorTargets.shapeOf("text"))
        assertEquals(CursorShape.ARROW, CursorTargets.shapeOf("default"))
        assertEquals(CursorShape.ARROW, CursorTargets.shapeOf(null))
    }

    @Test fun `a hero-sized link keeps the shape and gets no frame`() {
        val hero = TargetRect(0f, 0f, 1600f, 700f, "A:hero", CursorShape.HAND)
        assertFalse(CursorTargets.highlightable(hero, 1920, 1080))
        val icon = TargetRect(100f, 100f, 140f, 140f, "BUTTON:icon", CursorShape.HAND)
        assertTrue(CursorTargets.highlightable(icon, 1920, 1080))
        // One long, thin link (a menu entry) is still a control.
        val line = TargetRect(100f, 100f, 700f, 140f, "A:line", CursorShape.HAND)
        assertTrue(CursorTargets.highlightable(line, 1920, 1080))
    }

    @Test fun `a big box is never snapped to`() {
        val wide = TargetRect(0f, 0f, 800f, 60f, "A:wide")
        assertFalse(CursorTargets.shouldSnap(wide, 400f, 30f, 200f, 50f, null))
        assertNotNull(wide)
    }
}
