package com.instareader.next.export

import com.instareader.next.data.model.BookPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

class AudiobookExporterTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun writeDocx_writesEscapedLinesWithoutDuplicatingWholeText() {
        val out = File(tempFolder.root, "book.docx")
        val pages = listOf(BookPage(1, "Line A & B\nLine <C>"))
        AudiobookExporter.writeDocx(pages, out)
        assertTrue(out.exists())

        ZipFile(out).use { zip ->
            val docXml = zip.getInputStream(zip.getEntry("word/document.xml"))
                .bufferedReader()
                .readText()
            assertTrue(docXml.contains("Line A &amp; B"))
            assertTrue(docXml.contains("Line &lt;C&gt;"))
            // Ensure first line wasn't concatenated with second inside one run
            assertFalse(docXml.contains("Line A &amp; B\nLine &lt;C&gt;"))
        }
    }

    @Test
    fun writeEpub_putsStoredMimetypeFirstAndRtlForArabic() {
        val out = File(tempFolder.root, "arabic.epub")
        val pages = listOf(BookPage(1, "نص عربي تجريبي"))
        AudiobookExporter.writeEpub("كتاب تجريبي", "ar", pages, out)
        assertTrue(out.exists())

        ZipFile(out).use { zip ->
            val entries = zip.entries().toList()
            assertEquals("mimetype", entries.first().name)
            assertEquals(ZipEntry.STORED, entries.first().method)
            val pageXhtml = zip.getInputStream(zip.getEntry("OEBPS/page_1.xhtml"))
                .bufferedReader()
                .readText()
            assertTrue(pageXhtml.contains("dir=\"rtl\""))
            assertTrue(pageXhtml.contains("نص عربي تجريبي"))
        }
    }
}
