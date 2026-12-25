package app.vega.browser.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CredentialsJsonTest {

    @Test fun `logins survive a round trip`() {
        val items = listOf(
            Credential("a.example", "ann", "p@ss\"word", 11L),
            Credential("b.example", "", "pb", 12L)
        )
        assertEquals(items, CredentialsJson.fromJson(CredentialsJson.toJson(items)))
    }

    @Test fun `an entry without a site is skipped, not fatal`() {
        val json = """[{"site":"a.example","username":"ann","password":"pa","updatedAt":1},
                      {"username":"x","password":"y"},
                      "junk"]"""
        assertEquals(listOf("a.example"), CredentialsJson.fromJson(json).map { it.site })
    }

    @Test fun `a broken file reads as empty`() {
        assertTrue(CredentialsJson.fromJson("not json").isEmpty())
        assertTrue(CredentialsJson.fromJson("").isEmpty())
    }
}
