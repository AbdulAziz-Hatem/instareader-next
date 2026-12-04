package com.instareader.next.extraction

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class TextAndWebExtractorTest {

    @Test
    fun normalizeUrl_acceptsPublicUrlsAndRejectsSsrfForms() {
        assertEquals("https://example.com/article", TextAndWebExtractor.normalizeUrl("https://example.com/article"))
        assertEquals("https://example.org", TextAndWebExtractor.normalizeUrl("example.org"))
        assertNull(TextAndWebExtractor.normalizeUrl("not a url"))
        assertNull(TextAndWebExtractor.normalizeUrl("javascript:alert(1)"))
        assertNull(TextAndWebExtractor.normalizeUrl("http://127.0.0.1/admin"))
        assertNull(TextAndWebExtractor.normalizeUrl("http://localhost:8080/"))
        assertNull(TextAndWebExtractor.normalizeUrl("http://192.168.1.1/"))
        assertNull(TextAndWebExtractor.normalizeUrl("http://2130706433/"))
        assertNull(TextAndWebExtractor.normalizeUrl("http://0177.0.0.1/"))
        assertNull(TextAndWebExtractor.normalizeUrl("http://0x7f000001/"))
        assertNull(TextAndWebExtractor.normalizeUrl("http://[fd00::1]/"))
        assertNull(TextAndWebExtractor.normalizeUrl("http://[fe80::1]/"))
        assertNull(TextAndWebExtractor.normalizeUrl("http://[::ffff:127.0.0.1]/"))
    }

    @Test
    fun isPublicIpBytes_blocksPrivateLoopbackCgnatAndUla() {
        assertFalse(TextAndWebExtractor.isPublicIpBytes(InetAddress.getByName("127.0.0.1").address))
        assertFalse(TextAndWebExtractor.isPublicIpBytes(InetAddress.getByName("10.0.0.5").address))
        assertFalse(TextAndWebExtractor.isPublicIpBytes(InetAddress.getByName("100.64.0.1").address))
        assertFalse(TextAndWebExtractor.isPublicIpBytes(InetAddress.getByName("172.16.0.1").address))
        assertFalse(TextAndWebExtractor.isPublicIpBytes(InetAddress.getByName("192.168.1.1").address))
        assertFalse(TextAndWebExtractor.isPublicIpBytes(InetAddress.getByName("::1").address))
        assertFalse(TextAndWebExtractor.isPublicIpBytes(InetAddress.getByName("fc00::1").address))
        assertFalse(TextAndWebExtractor.isPublicIpBytes(InetAddress.getByName("fe80::1").address))
        assertTrue(TextAndWebExtractor.isPublicIpBytes(InetAddress.getByName("93.184.216.34").address))
        assertTrue(TextAndWebExtractor.isPublicIpBytes(InetAddress.getByName("8.8.8.8").address))
    }

    @Test
    fun htmlToTitleAndPages_stripsNavigationAndScripts() {
        val html = """
            <html><head><title>Article Title</title><script>bad()</script></head>
            <body><nav>Home Menu</nav><main><h1>Heading</h1><p>Readable body text.</p></main><footer>Copyright</footer></body></html>
        """.trimIndent()
        val (title, pages) = TextAndWebExtractor.htmlToTitleAndPages(html, "fallback")
        assertEquals("Article Title", title)
        assertTrue(pages.first().contains("Readable body text."))
        assertFalse(pages.first().contains("Home Menu"))
        assertFalse(pages.first().contains("bad()"))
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
