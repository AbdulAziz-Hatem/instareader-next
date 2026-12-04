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
    fun writeDocx_writesEscapedLinesAndOptionalArabicRtlWithPageNumbers() {
        val out = File(tempFolder.root, "book.docx")
        val pages = listOf(BookPage(1, "Line A & B\nLine <C>"))
        AudiobookExporter.writeDocx("en", pages, out, includePageNumber = false)
        assertTrue(out.exists())

        ZipFile(out).use { zip ->
            val docXml = zip.getInputStream(zip.getEntry("word/document.xml"))
                .bufferedReader()
                .readText()
            assertTrue(docXml.contains("Line A &amp; B"))
            assertTrue(docXml.contains("Line &lt;C&gt;"))
            assertFalse(docXml.contains("Line A &amp; B\nLine &lt;C&gt;"))
            assertFalse(docXml.contains("Page 1"))
            assertFalse(docXml.contains("<w:bidi/>"))
        }

        val rtlOut = File(tempFolder.root, "book_ar.docx")
        AudiobookExporter.writeDocx("ar", listOf(BookPage(2, "سطر عربي")), rtlOut, includePageNumber = true)
        ZipFile(rtlOut).use { zip ->
            val docXml = zip.getInputStream(zip.getEntry("word/document.xml"))
                .bufferedReader()
                .readText()
            assertTrue(docXml.contains("<w:bidi/>"))
            assertTrue(docXml.contains("<w:rtl/>"))
            assertTrue(docXml.contains("صفحة 2"))
        }
    }

    @Test
    fun writeEpub_putsStoredMimetypeFirstRespectsPageNumAndRtlForArabic() {
        val out = File(tempFolder.root, "arabic.epub")
        val pages = listOf(BookPage(1, "نص عربي تجريبي"))
        AudiobookExporter.writeEpub("كتاب تجريبي", "ar", pages, out, includePageNumber = false)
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
            assertFalse(pageXhtml.contains("<h2>1</h2>"))
        }
    }

    @Test
    fun mergeWavFiles_parsesNonStandardJunkSubchunkAndPreservesAllPcmSamples() {
        val pcm1 = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)
        val pcm2 = byteArrayOf(9, 10, 11, 12)
        val junkBytes = byteArrayOf(99, 99, 99, 99) // Extra OEM subchunk before data

        val wav1 = File(tempFolder.root, "chunk1.wav")
        val wav2 = File(tempFolder.root, "chunk2.wav")
        val out = File(tempFolder.root, "merged.wav")

        writeTestWav(wav1, pcm1, extraSubchunkId = "JUNK", extraPayload = junkBytes)
        writeTestWav(wav2, pcm2)

        AudiobookExporter.mergeWavFiles(listOf(wav1, wav2), out)
        val bytes = out.readBytes()
        assertEquals("RIFF", String(bytes, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(bytes, 8, 4, Charsets.US_ASCII))
        assertEquals(44 + pcm1.size + pcm2.size, bytes.size)
        val mergedPcm = bytes.copyOfRange(44, bytes.size)
        assertEquals((pcm1 + pcm2).toList(), mergedPcm.toList())
    }

    private fun writeTestWav(
        file: File,
        pcm: ByteArray,
        extraSubchunkId: String? = null,
        extraPayload: ByteArray = ByteArray(0)
    ) {
        val extraSize = if (extraSubchunkId != null) 8 + extraPayload.size else 0
        val fmtChunkSize = 16
        val totalPayload = 4 + 8 + fmtChunkSize + extraSize + 8 + pcm.size
        val buf = ByteArray(8 + totalPayload)
        "RIFF".toByteArray(Charsets.US_ASCII).copyInto(buf, 0)
        putLeInt(buf, 4, totalPayload)
        "WAVE".toByteArray(Charsets.US_ASCII).copyInto(buf, 8)
        "fmt ".toByteArray(Charsets.US_ASCII).copyInto(buf, 12)
        putLeInt(buf, 16, fmtChunkSize)
        buf[20] = 1; buf[22] = 1
        putLeInt(buf, 24, 22050)
        putLeInt(buf, 28, 44100)
        buf[32] = 2; buf[34] = 16
        var cursor = 36
        if (extraSubchunkId != null) {
            extraSubchunkId.toByteArray(Charsets.US_ASCII).copyInto(buf, cursor)
            putLeInt(buf, cursor + 4, extraPayload.size)
            extraPayload.copyInto(buf, cursor + 8)
            cursor += 8 + extraPayload.size
        }
        "data".toByteArray(Charsets.US_ASCII).copyInto(buf, cursor)
        putLeInt(buf, cursor + 4, pcm.size)
        pcm.copyInto(buf, cursor + 8)
        file.writeBytes(buf)
    }

    private fun putLeInt(dest: ByteArray, offset: Int, value: Int) {
        dest[offset] = (value and 0xFF).toByte()
        dest[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        dest[offset + 2] = ((value ushr 16) and 0xFF).toByte()
        dest[offset + 3] = ((value ushr 24) and 0xFF).toByte()
    }
}
