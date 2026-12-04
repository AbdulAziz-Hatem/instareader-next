package com.instareader.next.extraction

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.poi.hslf.usermodel.HSLFSlideShow
import org.apache.poi.hssf.usermodel.HSSFWorkbook
import org.apache.poi.hwpf.HWPFDocument
import org.apache.poi.hwpf.extractor.WordExtractor
import org.apache.poi.poifs.filesystem.POIFSFileSystem
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.util.zip.ZipInputStream

/**
 * Extracts readable text pages from Office documents:
 * - Modern OOXML (`.docx`, `.pptx`, `.xlsx`) via streaming ZIP + `XmlPullParser` (fast, low memory).
 * - Legacy OLE2 (`.doc`, `.ppt`, `.xls`) via Apache POI scratchpad/core.
 */
object OfficeExtractor {

    private const val MAX_ENTRY_BYTES = 25 * 1024 * 1024
    private const val MAX_TOTAL_XML_BYTES = 60 * 1024 * 1024L
    private val TRAILING_XML_NUM_REGEX = Regex("(\\d+)\\.xml$")

    suspend fun extractDocx(file: File): List<String> = withContext(Dispatchers.IO) {
        val entries = readZipXmlEntries(file) { name -> name == "word/document.xml" }
        val xmlBytes = entries["word/document.xml"] ?: return@withContext emptyList()
        val text = parseDocxDocumentXml(xmlBytes)
        TextAndWebExtractor.paginateText(text)
    }

    suspend fun extractPptx(file: File): List<String> = withContext(Dispatchers.IO) {
        val entries = readZipXmlEntries(file) { name ->
            name.startsWith("ppt/slides/slide") && name.endsWith(".xml")
        }
        entries.entries
            .sortedBy { extractTrailingNumber(it.key) }
            .map { parseGenericXmlText(it.value) }
            .ifEmpty { listOf("") }
    }

    suspend fun extractXlsx(file: File): List<String> = withContext(Dispatchers.IO) {
        val entries = readZipXmlEntries(file) { name ->
            name == "xl/sharedStrings.xml" ||
                (name.startsWith("xl/worksheets/sheet") && name.endsWith(".xml"))
        }
        val sharedStrings = entries["xl/sharedStrings.xml"]?.let { parseXlsxSharedStrings(it) }.orEmpty()
        entries.entries
            .filter { it.key.startsWith("xl/worksheets/sheet") }
            .sortedBy { extractTrailingNumber(it.key) }
            .mapIndexed { index, entry ->
                val body = parseXlsxSheet(entry.value, sharedStrings)
                "Sheet ${index + 1}\n$body".trim()
            }
            .ifEmpty { listOf("") }
    }

    private inline fun <T> guardLegacyPoi(formatName: String, block: () -> T): T =
        try {
            block()
        } catch (err: LinkageError) {
            throw IllegalStateException("Legacy $formatName format is not supported for this document", err)
        }

    suspend fun extractLegacyDoc(file: File): List<String> = withContext(Dispatchers.IO) {
        guardLegacyPoi("DOC") {
            FileInputStream(file).use { fis ->
                HWPFDocument(fis).use { doc ->
                    WordExtractor(doc).use { extractor ->
                        val text = extractor.paragraphText.joinToString("\n") { it.trimEnd() }
                        TextAndWebExtractor.paginateText(text)
                    }
                }
            }
        }
    }

    suspend fun extractLegacyPpt(file: File): List<String> = withContext(Dispatchers.IO) {
        guardLegacyPoi("PPT") {
            FileInputStream(file).use { fis ->
                HSLFSlideShow(fis).use { ppt ->
                    ppt.slides.map { slide ->
                        slide.textParagraphs.joinToString("\n") { paraList ->
                            paraList.joinToString("") { para ->
                                para.textRuns.joinToString("") { it.rawText.orEmpty() }
                            }
                        }.trim()
                    }.ifEmpty { listOf("") }
                }
            }
        }
    }

    suspend fun extractLegacyXls(file: File): List<String> = withContext(Dispatchers.IO) {
        guardLegacyPoi("XLS") {
            FileInputStream(file).use { fis ->
                HSSFWorkbook(POIFSFileSystem(fis)).use { wb ->
                    (0 until wb.numberOfSheets).map { i ->
                        val sheet = wb.getSheetAt(i)
                        val sb = StringBuilder("Sheet ${i + 1}: ${sheet.sheetName}\n\n")
                        val rows = sheet.rowIterator()
                        while (rows.hasNext()) {
                            val row = rows.next()
                            val cells = row.cellIterator()
                            val line = StringBuilder()
                            while (cells.hasNext()) {
                                val cellStr = cells.next().toString().trim()
                                if (cellStr.isNotEmpty()) {
                                    if (line.isNotEmpty()) line.append(", ")
                                    line.append(cellStr)
                                }
                            }
                            if (line.isNotEmpty()) sb.append(line).append('\n')
                        }
                        sb.toString().trim()
                    }.ifEmpty { listOf("") }
                }
            }
        }
    }

    internal fun parseDocxDocumentXml(xmlBytes: ByteArray): String {
        val parser = newXmlParser(xmlBytes)
        val out = StringBuilder()
        var inParagraph = false
        var delDepth = 0
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "del", "w:del" -> delDepth++
                        "p", "w:p" -> if (delDepth == 0) inParagraph = true
                        "br", "w:br", "cr", "w:cr" -> if (delDepth == 0) out.append('\n')
                        "tab", "w:tab" -> if (delDepth == 0) out.append('\t')
                        "t", "w:t" -> {
                            val text = parser.nextText()
                            if (delDepth == 0 && text.isNotEmpty()) out.append(text)
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "del", "w:del" -> if (delDepth > 0) delDepth--
                        "tc", "w:tc" -> if (delDepth == 0 && out.isNotEmpty() && !out.last().isWhitespace()) out.append(' ')
                        "p", "w:p" -> if (delDepth == 0 && inParagraph) {
                            out.append('\n')
                            inParagraph = false
                        }
                    }
                }
            }
            event = parser.next()
        }
        return out.toString().trim()
    }

    internal fun parseGenericXmlText(xmlBytes: ByteArray): String {
        val parser = newXmlParser(xmlBytes)
        val out = StringBuilder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    if (parser.name == "t") {
                        val text = parser.nextText()
                        if (text.isNotEmpty()) out.append(text)
                    } else if (parser.name == "br") {
                        out.append('\n')
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "p") {
                        out.append('\n')
                    }
                }
            }
            event = parser.next()
        }
        return out.toString().trim()
    }

    internal fun parseXlsxSharedStrings(xmlBytes: ByteArray): List<String> {
        val parser = newXmlParser(xmlBytes)
        val strings = mutableListOf<String>()
        val current = StringBuilder()
        var insideSi = false
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    if (parser.name == "si") {
                        insideSi = true
                        current.clear()
                    } else if (insideSi && parser.name == "t") {
                        current.append(parser.nextText())
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "si" && insideSi) {
                        strings.add(current.toString())
                        insideSi = false
                    }
                }
            }
            event = parser.next()
        }
        return strings
    }

    internal fun parseXlsxSheet(xmlBytes: ByteArray, sharedStrings: List<String>): String {
        val parser = newXmlParser(xmlBytes)
        val out = StringBuilder()
        val rowValues = mutableListOf<String>()
        var currentType: String? = null
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "row" -> rowValues.clear()
                        "c" -> currentType = parser.getAttributeValue(null, "t")
                        "v" -> {
                            val raw = parser.nextText()
                            val resolved = if (currentType == "s") {
                                raw.toIntOrNull()?.let { sharedStrings.getOrNull(it) } ?: raw
                            } else {
                                raw
                            }
                            if (resolved.isNotBlank()) rowValues.add(resolved.trim())
                        }
                        "t" -> {
                            if (currentType == "inlineStr") {
                                val inline = parser.nextText().trim()
                                if (inline.isNotEmpty()) rowValues.add(inline)
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "row" && rowValues.isNotEmpty()) {
                        out.append(rowValues.joinToString(", ")).append('\n')
                    }
                }
            }
            event = parser.next()
        }
        return out.toString().trim()
    }

    private fun readZipXmlEntries(file: File, predicate: (String) -> Boolean): Map<String, ByteArray> {
        val map = mutableMapOf<String, ByteArray>()
        var cumulativeBytes = 0L
        ZipInputStream(FileInputStream(file)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val safeName = entry.name
                val isSafeEntry = !safeName.contains("..") && !safeName.startsWith("/") && !safeName.startsWith("\\")
                if (!entry.isDirectory && isSafeEntry && predicate(safeName)) {
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val n = zis.read(buf)
                        if (n <= 0) break
                        total += n
                        cumulativeBytes += n
                        if (total > MAX_ENTRY_BYTES || cumulativeBytes > MAX_TOTAL_XML_BYTES) {
                            throw IllegalStateException("ZIP entry exceeds size limit: $safeName")
                        }
                        out.write(buf, 0, n)
                    }
                    map[safeName] = out.toByteArray()
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return map
    }

    private fun newXmlParser(bytes: ByteArray): XmlPullParser {
        val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }
        return factory.newPullParser().apply {
            setInput(ByteArrayInputStream(bytes), "UTF-8")
        }
    }

    private fun extractTrailingNumber(name: String): Int {
        val digits = TRAILING_XML_NUM_REGEX.find(name)?.groupValues?.getOrNull(1)
        return digits?.toIntOrNull() ?: Int.MAX_VALUE
    }
}
