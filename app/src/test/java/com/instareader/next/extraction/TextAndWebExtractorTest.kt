package com.instareader.next.extraction

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TextAndWebExtractorTest {

    @Test
    fun normalizeUrl_acceptsHttpsAndRejectsInvalid() {
        assertEquals("https://example.com/article", TextAndWebExtractor.normalizeUrl("https://example.com/article"))
        assertEquals("https://example.org", TextAndWebExtractor.normalizeUrl("example.org"))
        assertNull(TextAndWebExtractor.normalizeUrl("not a url"))
        assertNull(TextAndWebExtractor.normalizeUrl("javascript:alert(1)"))
        assertNull(TextAndWebExtractor.normalizeUrl("http://127.0.0.1/admin"))
        assertNull(TextAndWebExtractor.normalizeUrl("http://localhost:8080/"))
        assertNull(TextAndWebExtractor.normalizeUrl("http://192.168.1.1/"))
    }

    @Test
    fun paginateText_splitsLongBodyAtParagraphOrWordBoundary() {
        val para = "Word ".repeat(100).trim()
        val body = "$para\n\n$para\n\n$para"
        val pages = TextAndWebExtractor.paginateText(body, maxCharsPerPage = 600)
        assertTrue(pages.size >= 3)
        assertTrue(pages.all { it.isNotBlank() })
    }

    @Test
    fun detectCharset_handlesUtf8Arabic() {
        val bytes = "مرحبا بكم في القارئ الصوتي".toByteArray(Charsets.UTF_8)
        val cs = TextAndWebExtractor.detectCharset(bytes)
        assertNotNull(cs)
        assertEquals("مرحبا بكم في القارئ الصوتي", String(bytes, cs))
    }
}
