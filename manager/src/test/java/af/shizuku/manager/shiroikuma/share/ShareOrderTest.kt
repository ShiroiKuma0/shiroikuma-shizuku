package af.shizuku.manager.shiroikuma.share

import org.junit.Assert.assertEquals
import org.junit.Test

class ShareOrderTest {
    @Test fun whatIsNotShownStaysBehindTheOneItFollowed() {
        assertEquals(listOf("c", "a", "x", "b"), SkShareLinks.merge(listOf("a", "x", "b", "c"), listOf("c", "a", "b")))
        // one that stood before all the others still does
        assertEquals(listOf("x", "b", "a"), SkShareLinks.merge(listOf("x", "a", "b"), listOf("b", "a")))
        assertEquals(listOf("a", "b"), SkShareLinks.merge(emptyList(), listOf("a", "b")))
    }

    @Test fun anotherDestinationKeepsThePlaceAndANewOneStandsFirst() {
        assertEquals(listOf("a", "n", "c"), SkShareLinks.moved(listOf("a", "b", "c"), "b", "n"))
        assertEquals(listOf("n", "a"), SkShareLinks.moved(listOf("a", "n"), null, "n"))
        assertEquals(listOf("a", "b"), SkShareLinks.moved(listOf("a", "b"), "b", "b"))
    }
}
