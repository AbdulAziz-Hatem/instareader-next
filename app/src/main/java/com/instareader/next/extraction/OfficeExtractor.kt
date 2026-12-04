package com.instareader.next.extraction

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.poi.hslf.usermodel.HSLFSlideShow
import org.apache.poi.hssf.usermodel.HSSFWorkbook
import org.apache.poi.hwpf.HWPFDocument
import org.apache.poi.hwpf.extractor.WordExtractor
import org.apache.poi.poifs.filesystem.POIFSFileSystem
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.SAXParserFactory

/**
 * Extracts readable text pages from Office documents:
 * - Modern OOXML (`.docx`, `.pptx`, `.xlsx`) via streaming ZIP + hardened `SAXParser` (fast, low memory).
 * - Legacy OLE2 (`.doc`, `.ppt`, `.xls`) via Apache POI scratchpad/core.
 */
object OfficeExtractor {

    private const val MAX_ENTRY_BYTES = 25 * 1024 * 1024
    private const val MAX_TOTAL_XML_BYTES = 60L * 1024L * 1024L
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
        val out = StringBuilder()
        val textBuf = StringBuilder()
        var delDepth = 0
        var inParagraph = false
        var captureText = false

        parseXmlSax(xmlBytes, object : DefaultHandler() {
            override fun startElement(uri: String?, localName: String?, qName: String, attributes: Attributes?) {
                when (qName.substringAfter(':')) {
                    "del" -> delDepth++
                    "p" -> if (delDepth == 0) inParagraph = true
                    "br", "cr" -> if (delDepth == 0) out.append('\n')
                    "tab" -> if (delDepth == 0) out.append('\t')
                    "t" -> if (delDepth == 0) {
                        textBuf.clear()
                        captureText = true
                    }
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (captureText && delDepth == 0) {
                    textBuf.appendRange(ch, start, start + length)
                }
            }

            override fun endElement(uri: String?, localName: String?, qName: String) {
                when (qName.substringAfter(':')) {
                    "del" -> if (delDepth > 0) delDepth--
                    "t" -> if (captureText) {
                        if (delDepth == 0 && textBuf.isNotEmpty()) out.append(textBuf)
                        captureText = false
                        textBuf.clear()
                    }
                    "tc" -> if (delDepth == 0 && out.isNotEmpty() && !out.last().isWhitespace()) out.append(' ')
                    "p" -> if (delDepth == 0 && inParagraph) {
                        out.append('\n')
                        inParagraph = false
                    }
                }
            }
        })
        return out.toString().trim()
    }

    internal fun parseGenericXmlText(xmlBytes: ByteArray): String {
        val out = StringBuilder()
        val textBuf = StringBuilder()
        var captureText = false

        parseXmlSax(xmlBytes, object : DefaultHandler() {
            override fun startElement(uri: String?, localName: String?, qName: String, attributes: Attributes?) {
                when (qName.substringAfter(':')) {
                    "t" -> {
                        textBuf.clear()
                        captureText = true
                    }
                    "br" -> out.append('\n')
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (captureText) textBuf.appendRange(ch, start, start + length)
            }

            override fun endElement(uri: String?, localName: String?, qName: String) {
                when (qName.substringAfter(':')) {
                    "t" -> if (captureText) {
                        if (textBuf.isNotEmpty()) out.append(textBuf)
                        captureText = false
                        textBuf.clear()
                    }
                    "p" -> out.append('\n')
                }
            }
        })
        return out.toString().trim()
    }

    internal fun parseXlsxSharedStrings(xmlBytes: ByteArray): List<String> {
        val strings = mutableListOf<String>()
        val current = StringBuilder()
        var insideSi = false
        var insideT = false

        parseXmlSax(xmlBytes, object : DefaultHandler() {
            override fun startElement(uri: String?, localName: String?, qName: String, attributes: Attributes?) {
                when (qName.substringAfter(':')) {
                    "si" -> {
                        insideSi = true
                        current.clear()
                    }
                    "t" -> if (insideSi) insideT = true
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (insideSi && insideT) current.appendRange(ch, start, start + length)
            }

            override fun endElement(uri: String?, localName: String?, qName: String) {
                when (qName.substringAfter(':')) {
                    "t" -> insideT = false
                    "si" -> if (insideSi) {
                        strings.add(current.toString())
                        insideSi = false
                    }
                }
            }
        })
        return strings
    }

    internal fun parseXlsxSheet(xmlBytes: ByteArray, sharedStrings: List<String>): String {
        val out = StringBuilder()
        val rowValues = mutableListOf<String>()
        val valBuf = StringBuilder()
        var currentType: String? = null
        var captureV = false
        var captureInlineT = false

        parseXmlSax(xmlBytes, object : DefaultHandler() {
            override fun startElement(uri: String?, localName: String?, qName: String, attributes: Attributes?) {
                when (qName.substringAfter(':')) {
                    "row" -> rowValues.clear()
                    "c" -> currentType = attributes?.getValue("t")
                    "v" -> {
                        valBuf.clear()
                        captureV = true
                    }
                    "t" -> if (currentType == "inlineStr") {
                        valBuf.clear()
                        captureInlineT = true
                    }
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (captureV || captureInlineT) {
                    valBuf.appendRange(ch, start, start + length)
                }
            }

            override fun endElement(uri: String?, localName: String?, qName: String) {
                when (qName.substringAfter(':')) {
                    "v" -> if (captureV) {
                        val raw = valBuf.toString()
                        val resolved = if (currentType == "s") {
                            raw.toIntOrNull()?.let { sharedStrings.getOrNull(it) } ?: raw
                        } else {
                            raw
                        }
                        if (resolved.isNotBlank()) rowValues.add(resolved.trim())
                        captureV = false
                        valBuf.clear()
                    }
                    "t" -> if (captureInlineT) {
                        val inline = valBuf.toString().trim()
                        if (inline.isNotEmpty()) rowValues.add(inline)
                        captureInlineT = false
                        valBuf.clear()
                    }
                    "row" -> if (rowValues.isNotEmpty()) {
                        out.append(rowValues.joinToString(", ")).append('\n')
                    }
                }
            }
        })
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

    private fun parseXmlSax(bytes: ByteArray, handler: DefaultHandler) {
        val factory = SAXParserFactory.newInstance().apply {
            isNamespaceAware = false
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        }
        factory.newSAXParser().parse(ByteArrayInputStream(bytes), handler)
    }

    private fun extractTrailingNumber(name: String): Int {
        val digits = TRAILING_XML_NUM_REGEX.find(name)?.groupValues?.getOrNull(1)
        return digits?.toIntOrNull() ?: Int.MAX_VALUE
    }
}
