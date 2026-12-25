package app.vega.browser.web

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchSuggestionsTest {

    @Test fun `google and bing answer an opensearch array`() {
        val body = """["wea",["weather","weather paris","weather radar"]]"""
        assertEquals(
            listOf("weather", "weather paris", "weather radar"),
            SearchSuggestions.parse(SearchEngine.GOOGLE, body, "wea")
        )
        assertEquals(
            listOf("weather", "weather paris", "weather radar"),
            SearchSuggestions.parse(SearchEngine.BING, body, "wea")
        )
    }

    @Test fun `duckduckgo answers objects with a phrase`() {
        val body = """[{"phrase":"weather"},{"phrase":"weather tomorrow"}]"""
        assertEquals(
            listOf("weather", "weather tomorrow"),
            SearchSuggestions.parse(SearchEngine.DUCKDUCKGO, body, "wea")
        )
    }

    @Test fun `the typed query itself is not a suggestion`() {
        assertEquals(
            listOf("weather radar"),
            SearchSuggestions.parse(SearchEngine.GOOGLE, """["weather",["weather","weather radar"]]""", "weather")
        )
    }

    @Test fun `blanks and duplicates are dropped and the list is capped`() {
        val body = """["x",["", "  ", "a", "a", "b", "c", "d", "e", "f", "g"]]"""
        val parsed = SearchSuggestions.parse(SearchEngine.GOOGLE, body, "x")
        assertEquals(listOf("a", "b", "c", "d", "e", "f"), parsed)
        assertEquals(SearchSuggestions.LIMIT, parsed.size)
    }

    @Test fun `a broken or empty body yields nothing`() {
        assertTrue(SearchSuggestions.parse(SearchEngine.GOOGLE, "", "q").isEmpty())
        assertTrue(SearchSuggestions.parse(SearchEngine.GOOGLE, "<html>", "q").isEmpty())
        assertTrue(SearchSuggestions.parse(SearchEngine.DUCKDUCKGO, "{}", "q").isEmpty())
    }

    @Test fun `engines without an endpoint have no url`() {
        assertNull(SearchSuggestions.url(SearchEngine.BRAVE, "q"))
        assertNull(SearchSuggestions.url(SearchEngine.STARTPAGE, "q"))
        assertTrue(SearchSuggestions.url(SearchEngine.GOOGLE, "a b")!!.contains("a+b"))
    }
}
