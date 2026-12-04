package com.instareader.next.extraction

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.mozilla.universalchardet.UniversalDetector
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.UnknownHostException
import java.nio.charset.Charset
import java.util.concurrent.TimeUnit

/**
 * Extracts readable text from `.txt` files, `.html`/`.htm` files, web pages, and raw strings,
 * enforcing charset detection, SSRF/redirect hardening, and clean ~2000-character pagination.
 */
object TextAndWebExtractor {

    private const val MAX_WEB_BYTES = 5 * 1024 * 1024L
    private const val MAX_TEXT_FILE_BYTES = 10 * 1024 * 1024L
    private const val MAX_REDIRECT_HOPS = 5
    private const val DEFAULT_PAGE_CHARS = 2000
    private val PARAGRAPH_BREAK_REGEX = Regex("\n{2,}")
    private val RFC1918_172_REGEX = Regex("^172\\.(\\d+)\\.")
    private val ALL_DIGITS_HOST_REGEX = Regex("^\\d+$")

    private val ssrfSafeDns = Dns { hostname ->
        val resolved = Dns.SYSTEM.lookup(hostname)
        val filtered = resolved.filter { isPublicIpBytes(it.address) }
        if (filtered.isEmpty()) {
            throw UnknownHostException("Blocked non-public host address: $hostname")
        }
        filtered
    }

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .dns(ssrfSafeDns)
            .build()
    }

    suspend fun extractTextFile(file: File): List<String> = withContext(Dispatchers.IO) {
        if (file.length() > MAX_TEXT_FILE_BYTES) {
            throw IllegalStateException("Text file exceeds 10 MB limit")
        }
        val bytes = file.readBytes()
        val charset = detectCharset(bytes)
        paginateText(String(bytes, charset))
    }

    suspend fun extractHtmlFile(file: File): Pair<String, List<String>> = withContext(Dispatchers.IO) {
        if (file.length() > MAX_TEXT_FILE_BYTES) {
            throw IllegalStateException("HTML file exceeds 10 MB limit")
        }
        val bytes = file.readBytes()
        val charset = detectCharset(bytes)
        htmlToTitleAndPages(String(bytes, charset), file.nameWithoutExtension)
    }

    suspend fun extractFromUrl(rawUrl: String): Result<Pair<String, List<String>>> =
        withContext(Dispatchers.IO) {
            val initialUrl = normalizeUrl(rawUrl)
                ?: return@withContext Result.failure(IllegalArgumentException("Invalid or restricted web page URL"))

            try {
                val (finalUrl, html) = fetchWithSafeRedirects(initialUrl)
                Result.success(htmlToTitleAndPages(html, finalUrl))
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                Result.failure(t)
            }
        }

    private fun fetchWithSafeRedirects(startUrl: String): Pair<String, String> {
        var currentUrl = startUrl
        for (hop in 0..MAX_REDIRECT_HOPS) {
            val request = Request.Builder()
                .url(currentUrl)
                .header("User-Agent", "Mozilla/5.0 (Android; Mobile) InstaReaderNext/1.1")
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (response.isRedirect) {
                    val location = response.header("Location").orEmpty().trim()
                    if (location.isEmpty()) {
                        throw IllegalStateException("Redirect missing Location header")
                    }
                    val resolvedNext = runCatching {
                        java.net.URI(currentUrl).resolve(location).toString()
                    }.getOrNull() ?: throw IllegalStateException("Invalid redirect target")
                    currentUrl = normalizeUrl(resolvedNext)
                        ?: throw IllegalStateException("Blocked redirect to unsafe URL")
                    return@use
                }
                if (!response.isSuccessful) {
                    throw IllegalStateException("HTTP ${response.code}")
                }
                val body = response.body
                val contentLength = body.contentLength()
                if (contentLength > MAX_WEB_BYTES) {
                    throw IllegalStateException("Web page is too large")
                }
                val rawBytes = readBoundedBytes(body.byteStream(), MAX_WEB_BYTES)
                val headerCharset = body.contentType()?.charset()
                val charset = headerCharset ?: detectCharset(rawBytes)
                return currentUrl to String(rawBytes, charset)
            }
        }
        throw IllegalStateException("Too many redirects while loading web page")
    }

    internal fun htmlToTitleAndPages(html: String, fallbackTitle: String): Pair<String, List<String>> {
        val doc = Jsoup.parse(html, fallbackTitle)
        val title = doc.title().trim().ifEmpty { fallbackTitle }
        doc.select("script, style, noscript, iframe, svg, nav, footer, aside").remove()

        val mainContainer = doc.selectFirst("article, main, [role=main]") ?: doc.body()
        val blocks = mainContainer.select("h1, h2, h3, h4, p, li, blockquote, pre")
            .map { it.text().trim() }
            .filter { it.isNotEmpty() }

        val fullText = if (blocks.isNotEmpty()) {
            blocks.joinToString("\n\n")
        } else {
            mainContainer.text().trim()
        }
        return title to paginateText(fullText)
    }

    fun normalizeUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val candidate = if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else if (trimmed.contains('.') && !trimmed.contains(' ') && !trimmed.contains(':')) {
            "https://$trimmed"
        } else {
            return null
        }
        return runCatching {
            val uri = java.net.URI(candidate)
            val scheme = uri.scheme?.lowercase()
            val host = uri.host?.lowercase()?.trim('[', ']')
            if (scheme in listOf("http", "https") && !host.isNullOrBlank() && !isPrivateOrLocalHost(host)) {
                candidate
            } else {
                null
            }
        }.getOrNull()
    }

    private fun isPrivateOrLocalHost(host: String): Boolean {
        val clean = host.substringBefore('%').lowercase()
        if (clean == "localhost" || clean.endsWith(".localhost") || clean.endsWith(".local") ||
            clean.endsWith(".internal") || ALL_DIGITS_HOST_REGEX.matches(clean)
        ) {
            return true
        }
        if (clean == "::" || clean == "::1" || clean.startsWith("::ffff:") ||
            clean.startsWith("fc") || clean.startsWith("fd") || clean.startsWith("fe80:")
        ) {
            return true
        }
        if (clean.startsWith("127.") || clean.startsWith("10.") || clean.startsWith("192.168.") ||
            clean.startsWith("169.254.") || clean.startsWith("0.")
        ) {
            return true
        }
        if (clean.startsWith("0x", ignoreCase = true) ||
            clean.split('.').let { segs -> segs.size == 4 && segs.any { it.length > 1 && it.startsWith('0') } }
        ) {
            return true
        }
        val match172 = RFC1918_172_REGEX.find(clean)?.groupValues?.getOrNull(1)?.toIntOrNull()
        return match172 != null && match172 in 16..31
    }

    /**
     * Evaluates raw resolved IPv4 or IPv6 address bytes and returns `true` only for globally
     * routable public addresses, blocking loopback, RFC1918, link-local, CGNAT, and IPv6 ULA/mapped v4.
     */
    internal fun isPublicIpBytes(bytes: ByteArray): Boolean {
        if (bytes.size == 4) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            return when {
                b0 == 0 || b0 == 10 || b0 == 127 -> false
                b0 == 100 && b1 in 64..127 -> false // CGNAT 100.64.0.0/10
                b0 == 169 && b1 == 254 -> false // Link-local
                b0 == 172 && b1 in 16..31 -> false // RFC 1918
                b0 == 192 && b1 == 168 -> false // RFC 1918
                b0 >= 224 -> false // Multicast / Reserved
                else -> true
            }
        }
        if (bytes.size == 16) {
            val isAllZero = bytes.all { it.toInt() == 0 }
            val isLoopback = bytes.dropLast(1).all { it.toInt() == 0 } && bytes.last().toInt() == 1
            if (isAllZero || isLoopback) return false

            val isV4Mapped = (0..9).all { bytes[it].toInt() == 0 } &&
                (bytes[10].toInt() and 0xFF) == 0xFF &&
                (bytes[11].toInt() and 0xFF) == 0xFF
            if (isV4Mapped) {
                return isPublicIpBytes(bytes.copyOfRange(12, 16))
            }

            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            if ((b0 and 0xFE) == 0xFC) return false // ULA fc00::/7
            if (b0 == 0xFE && (b1 and 0xC0) == 0x80) return false // Link-local fe80::/10
            if (b0 == 0xFF) return false // Multicast
            return true
        }
        return false
    }

    fun detectCharset(bytes: ByteArray): Charset {
        val detector = UniversalDetector(null)
        detector.handleData(bytes, 0, bytes.size.coerceAtMost(65536))
        detector.dataEnd()
        val detected = detector.detectedCharset
        detector.reset()
        return runCatching {
            if (!detected.isNullOrBlank()) Charset.forName(detected) else Charsets.UTF_8
        }.getOrDefault(Charsets.UTF_8)
    }

    fun paginateText(text: String, maxCharsPerPage: Int = DEFAULT_PAGE_CHARS): List<String> {
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n').trim()
        if (normalized.isEmpty()) return listOf("")
        if (normalized.length <= maxCharsPerPage) return listOf(normalized)

        val paragraphs = normalized.split(PARAGRAPH_BREAK_REGEX)
        val pages = mutableListOf<String>()
        val current = StringBuilder()

        for (para in paragraphs) {
            val trimmedPara = para.trim()
            if (trimmedPara.isEmpty()) continue

            if (trimmedPara.length > maxCharsPerPage) {
                if (current.isNotEmpty()) {
                    pages.add(current.toString().trim())
                    current.clear()
                }
                var start = 0
                while (start < trimmedPara.length) {
                    val end = findWordBoundaryEnd(trimmedPara, start, maxCharsPerPage)
                    pages.add(trimmedPara.substring(start, end).trim())
                    start = end
                }
                continue
            }

            if (current.isNotEmpty() && current.length + trimmedPara.length + 2 > maxCharsPerPage) {
                pages.add(current.toString().trim())
                current.clear()
            }
            if (current.isNotEmpty()) current.append("\n\n")
            current.append(trimmedPara)
        }
        if (current.isNotEmpty()) {
            pages.add(current.toString().trim())
        }
        return pages.ifEmpty { listOf("") }
    }

    private fun findWordBoundaryEnd(text: String, start: Int, maxChars: Int): Int {
        val hardEnd = (start + maxChars).coerceAtMost(text.length)
        if (hardEnd == text.length) return hardEnd
        val lastSpace = text.lastIndexOf(' ', hardEnd)
        return if (lastSpace > start + maxChars / 2) lastSpace + 1 else hardEnd
    }

    private fun readBoundedBytes(input: InputStream, maxBytes: Long): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            total += n
            if (total > maxBytes) {
                throw IllegalStateException("Web page exceeds maximum allowed size")
            }
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}
