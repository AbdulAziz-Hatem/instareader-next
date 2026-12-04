package com.instareader.next.extraction

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EpubExtractorTest {

    @Test
    fun extractFromEntries_readsSpineOrderLanguageTitleAndCleansHtml() {
        val containerXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
              <rootfiles>
                <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
              </rootfiles>
            </container>
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val opfXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
              <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                <dc:title>كتاب تجريبي</dc:title>
                <dc:language>ar-EG</dc:language>
              </metadata>
              <manifest>
                <item id="c1" href="text/ch1.xhtml" media-type="application/xhtml+xml"/>
                <item id="c2" href="text/ch2.xhtml" media-type="application/xhtml+xml"/>
              </manifest>
              <spine>
                <itemref idref="c2"/>
                <itemref idref="c1"/>
              </spine>
            </package>
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val ch1 = "<html><body><script>ignoreMe()</script><p>الفصل الأول متأخر في الترتيب.</p></body></html>"
            .toByteArray(Charsets.UTF_8)
        val ch2 = "<html><body><h1>مقدمة</h1><p>الفصل الثاني أولاً في القراءة.</p></body></html>"
            .toByteArray(Charsets.UTF_8)

        val result = EpubExtractor.extractFromEntries(
            entries = mapOf(
                "META-INF/container.xml" to containerXml,
                "OEBPS/content.opf" to opfXml,
                "OEBPS/text/ch1.xhtml" to ch1,
                "OEBPS/text/ch2.xhtml" to ch2
            ),
            fallbackTitle = "Fallback"
        )

        assertEquals("كتاب تجريبي", result.title)
        assertEquals("ar", result.languageCode)
        assertEquals(2, result.pages.size)
        assertTrue(result.pages[0].contains("الفصل الثاني أولاً"))
        assertTrue(result.pages[1].contains("الفصل الأول"))
        assertFalse(result.pages[1].contains("ignoreMe"))
    }
}
