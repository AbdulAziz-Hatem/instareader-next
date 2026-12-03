package com.instareader.next.extraction

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.mozilla.universalchardet.UniversalDetector
import java.io.File
import java.nio.charset.Charset
import java.util.concurrent.TimeUnit

/**
 * Extracts text from `.txt` files (with automatic charset detection), web pages, and raw strings,
 * splitting long bodies into comfortable ~2000-character reading pages on paragraph boundaries.
 */
object TextAndWebExtractor {

    private const val MAX_WEB_BYTES = 5 * 1024 * 1024L
    private const val MAX_TEXT_FILE_BYTES = 10 * 1024 * 1024L
    private const val DEFAULT_PAGE_CHARS = 2000
    private val PARAGRAPH_BREAK_REGEX = Regex("\n{2,}")
    private val RFC1918_172_REGEX = Regex("^172\\.(\\d+)\\.")

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    suspend fun extractTextFile(file: File): List<String> = withContext(Dispatchers.IO) {
        if (file.length() > MAX_TEXT_FILE_BYTES) {
            throw IllegalStateException("Text file exceeds 10 MB limit")
        }
        val bytes = file.readBytes()
        val charset = detectCharset(bytes)
        val decoded = String(bytes, charset)
        paginateText(decoded)
    }

    suspend fun extractFromUrl(rawUrl: String): Result<Pair<String, List<String>>> =
        withContext(Dispatchers.IO) {
            val normalized = normalizeUrl(rawUrl)
                ?: return@withContext Result.failure(IllegalArgumentException("Invalid web page URL"))

            try {
                val request = Request.Builder()
                    .url(normalized)
                    .header("User-Agent", "Mozilla/5.0 (Android; Mobile) InstaReaderNext/1.0")
                    .build()

                val html = httpClient.newCall(request).execute().use { response ->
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
                    String(rawBytes, charset)
                }

                val doc = Jsoup.parse(html, normalized)
                val title = doc.title().trim().ifEmpty { normalized }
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
                Result.success(title to paginateText(fullText))
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                Result.failure(t)
            }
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
        if (host == "localhost" || host == "::1" || host.endsWith(".local")) return true
        if (host.startsWith("127.") || host.startsWith("10.") || host.startsWith("192.168.") ||
            host.startsWith("169.254.") || host.startsWith("0.")
        ) {
            return true
        }
        val match172 = RFC1918_172_REGEX.find(host)?.groupValues?.getOrNull(1)?.toIntOrNull()
        return match172 != null && match172 in 16..31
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

    private fun readBoundedBytes(input: java.io.InputStream, maxBytes: Long): ByteArray {
        val out = java.io.ByteArrayOutputStream()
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
