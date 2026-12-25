package app.vega.browser.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CredentialsTest {

    private val a = Credential("a.example", "ann", "pa", 1L)
    private val b = Credential("b.example", "bob", "pb", 2L)

    @Test fun `save replaces the site's login in place`() {
        val updated = a.copy(password = "new", updatedAt = 9L)
        assertEquals(listOf(updated, b), Credentials.upsert(listOf(a, b), updated))
    }

    @Test fun `save prepends a new site`() {
        assertEquals(listOf(b, a), Credentials.upsert(listOf(a), b))
    }

    @Test fun `find is by site`() {
        assertEquals(b, Credentials.find(listOf(a, b), "b.example"))
        assertNull(Credentials.find(listOf(a), "c.example"))
    }

    @Test fun `remove drops only that site`() {
        assertEquals(listOf(a), Credentials.remove(listOf(a, b), "b.example"))
    }

    @Test fun `a login needs a site and a password`() {
        assertTrue(Credentials.isSavable("a.example", "secret"))
        assertFalse(Credentials.isSavable(" ", "secret"))
        assertFalse(Credentials.isSavable("a.example", ""))
        assertFalse(Credentials.isSavable("a.example", "x".repeat(600)))
    }
}
