package com.instareader.next.extraction

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.net.URI
import java.util.zip.ZipInputStream
import javax.xml.parsers.SAXParserFactory

data class EpubExtractResult(
    val title: String,
    val languageCode: String,
    val pages: List<String>
)

/**
 * Extracts chapters in spine reading order from EPUB (`application/epub+zip`) archives using
 * Zip-Slip-safe bounded decompression, hardened `SAXParser`, and `Jsoup` block parsing.
 */
object EpubExtractor {

    private const val MAX_ENTRY_BYTES = 15 * 1024 * 1024
    private const val MAX_TOTAL_BYTES = 60L * 1024L * 1024L

    suspend fun extract(file: File, fallbackTitle: String): EpubExtractResult = withContext(Dispatchers.IO) {
        val entries = readBoundedEpubEntries(file)
        extractFromEntries(entries, fallbackTitle)
    }

    internal fun extractFromEntries(
        entries: Map<String, ByteArray>,
        fallbackTitle: String
    ): EpubExtractResult {
        val containerXml = entries["META-INF/container.xml"]
        val opfPath = containerXml?.let { parseContainerRootPath(it) }
            ?: entries.keys.firstOrNull { it.endsWith(".opf", ignoreCase = true) }

        var title = fallbackTitle
        var langCode = ""
        val chapterPaths = mutableListOf<String>()

        if (opfPath != null && entries.containsKey(opfPath)) {
            val opfInfo = parseOpfPackage(entries.getValue(opfPath), opfPath)
            if (!opfInfo.title.isNullOrBlank()) title = opfInfo.title
            if (!opfInfo.language.isNullOrBlank()) langCode = opfInfo.language
            chapterPaths.addAll(opfInfo.spineHrefs.filter { entries.containsKey(it) })
        }

        if (chapterPaths.isEmpty()) {
            // Graceful fallback for non-standard EPUB archives without valid spine links
            entries.keys
                .filter { path ->
                    val low = path.lowercase()
                    (low.endsWith(".xhtml") || low.endsWith(".html") || low.endsWith(".htm")) &&
                        !low.endsWith("nav.xhtml") &&
                        !low.contains("toc.")
                }
                .sorted()
                .forEach { chapterPaths.add(it) }
        }

        val allPages = mutableListOf<String>()
        chapterPaths.forEach { path ->
            val bytes = entries[path] ?: return@forEach
            val charset = TextAndWebExtractor.detectCharset(bytes)
            val html = String(bytes, charset)
            val text = extractReadableHtmlBody(html)
            if (text.isNotBlank()) {
                allPages.addAll(TextAndWebExtractor.paginateText(text))
            }
        }

        return EpubExtractResult(
            title = title.ifBlank { fallbackTitle },
            languageCode = langCode.substringBefore('-').substringBefore('_').lowercase(),
            pages = allPages.ifEmpty { listOf("") }
        )
    }

    private fun extractReadableHtmlBody(html: String): String {
        val doc = Jsoup.parse(html)
        doc.select("script, style, noscript, svg").remove()
        val body = doc.body()
        val blocks = body.select("h1, h2, h3, h4, p, li, blockquote, pre, div")
            .asSequence()
            .filter { el ->
                if (el.tagName() == "div") {
                    el.select("p, h1, h2, h3, h4, li, div").size <= 1
                } else {
                    true
                }
            }
            .map { it.text().trim() }
            .filter { it.isNotEmpty() }
            .toList()
        return if (blocks.isNotEmpty()) {
            blocks.joinToString("\n\n")
        } else {
            body.text().trim()
        }
    }

    private fun readBoundedEpubEntries(file: File): Map<String, ByteArray> {
        val map = LinkedHashMap<String, ByteArray>()
        var cumulative = 0L
        ZipInputStream(FileInputStream(file)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val cleanName = entry.name.replace('\\', '/').trimStart('/')
                val safe = cleanName.isNotEmpty() &&
                    !cleanName.split('/').any { it == ".." } &&
                    isTextOrXmlEpubEntry(cleanName)
                if (!entry.isDirectory && safe) {
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    var entryBytes = 0
                    while (true) {
                        val n = zis.read(buf)
                        if (n <= 0) break
                        entryBytes += n
                        cumulative += n
                        if (entryBytes > MAX_ENTRY_BYTES || cumulative > MAX_TOTAL_BYTES) {
                            throw IllegalStateException("EPUB entry exceeds size safety limit")
                        }
                        out.write(buf, 0, n)
                    }
                    map[cleanName] = out.toByteArray()
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return map
    }

    private fun isTextOrXmlEpubEntry(path: String): Boolean {
        val low = path.lowercase()
        return low.endsWith(".xml") ||
            low.endsWith(".opf") ||
            low.endsWith(".ncx") ||
            low.endsWith(".xhtml") ||
            low.endsWith(".html") ||
            low.endsWith(".htm")
    }

    private data class OpfInfo(
        val title: String?,
        val language: String?,
        val spineHrefs: List<String>
    )

    private fun parseContainerRootPath(xmlBytes: ByteArray): String? {
        var foundPath: String? = null
        runCatching {
            parseSax(xmlBytes, object : DefaultHandler() {
                override fun startElement(uri: String?, localName: String?, qName: String, attributes: Attributes?) {
                    if (qName.substringAfter(':') == "rootfile" && foundPath == null) {
                        val fp = attributes?.getValue("full-path")?.trim()
                        if (!fp.isNullOrEmpty()) foundPath = fp.trimStart('/')
                    }
                }
            })
        }
        return foundPath
    }

    private fun parseOpfPackage(opfBytes: ByteArray, opfPath: String): OpfInfo {
        val opfDir = opfPath.substringBeforeLast('/', "")
        val idToHref = HashMap<String, String>()
        val spineRefs = mutableListOf<String>()
        var title: String? = null
        var language: String? = null
        val textBuf = StringBuilder()
        var captureElement: String? = null

        parseSax(opfBytes, object : DefaultHandler() {
            override fun startElement(uri: String?, localName: String?, qName: String, attributes: Attributes?) {
                val tag = qName.substringAfter(':')
                when (tag) {
                    "title", "language" -> {
                        textBuf.clear()
                        captureElement = tag
                    }
                    "item" -> {
                        val id = attributes?.getValue("id")?.trim()
                        val href = attributes?.getValue("href")?.trim()
                        val mediaType = attributes?.getValue("media-type")?.lowercase().orEmpty()
                        val props = attributes?.getValue("properties")?.lowercase().orEmpty()
                        if (!id.isNullOrEmpty() && !href.isNullOrEmpty() &&
                            (mediaType.contains("html") || href.endsWith(".xhtml", true) || href.endsWith(".html", true)) &&
                            !props.contains("nav")
                        ) {
                            idToHref[id] = resolveRelativeOpfPath(opfDir, href)
                        }
                    }
                    "itemref" -> {
                        val idref = attributes?.getValue("idref")?.trim()
                        val linear = attributes?.getValue("linear")?.lowercase()
                        if (!idref.isNullOrEmpty() && linear != "no") {
                            spineRefs.add(idref)
                        }
                    }
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (captureElement != null) {
                    textBuf.appendRange(ch, start, start + length)
                }
            }

            override fun endElement(uri: String?, localName: String?, qName: String) {
                val tag = qName.substringAfter(':')
                if (tag == captureElement) {
                    val value = textBuf.toString().trim()
                    if (tag == "title" && title.isNullOrBlank() && value.isNotEmpty()) title = value
                    if (tag == "language" && language.isNullOrBlank() && value.isNotEmpty()) language = value
                    captureElement = null
                    textBuf.clear()
                }
            }
        })

        val orderedHrefs = spineRefs.mapNotNull { idToHref[it] }
        return OpfInfo(title = title, language = language, spineHrefs = orderedHrefs)
    }

    private fun resolveRelativeOpfPath(opfDir: String, rawHref: String): String {
        val withoutFragment = rawHref.substringBefore('#').trim()
        val decoded = runCatching { URI(withoutFragment).path }.getOrDefault(withoutFragment)
        val combined = if (opfDir.isEmpty()) decoded else "$opfDir/$decoded"
        return combined.split('/')
            .fold(mutableListOf<String>()) { acc, seg ->
                when (seg) {
                    "", "." -> acc
                    ".." -> {
                        if (acc.isNotEmpty()) acc.removeAt(acc.lastIndex)
                        acc
                    }
                    else -> {
                        acc.add(seg)
                        acc
                    }
                }
            }
            .joinToString("/")
    }

    private fun parseSax(bytes: ByteArray, handler: DefaultHandler) {
        val factory = SAXParserFactory.newInstance().apply {
            isNamespaceAware = false
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        }
        factory.newSAXParser().parse(ByteArrayInputStream(bytes), handler)
    }
}
