package com.instareader.next.export

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.ContextCompat
import com.instareader.next.data.local.AudiobookRepository
import com.instareader.next.data.model.Audiobook
import com.instareader.next.data.model.BookPage
import com.instareader.next.data.model.VoicePreference
import com.instareader.next.extraction.ZipArchiveHandler
import com.instareader.next.tts.TtsEngineManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.coroutines.coroutineContext

enum class ExportFormat {
    ZIP,
    AUDIO,
    TEXT,
    DOCX,
    EPUB,
    PDF
}

data class ExportOutput(
    val shareFile: File?,
    val displayLocation: String,
    val isMediaStoreDownload: Boolean
)

/**
 * Exports an audiobook (or selected page range) into all 6 InstaReader formats:
 * ZIP backup, Audio (`.wav`), Text (`.txt`), DOCX, EPUB, and PDF.
 */
object AudiobookExporter {

    suspend fun export(
        context: Context,
        repository: AudiobookRepository,
        audiobook: Audiobook,
        pages: List<BookPage>,
        fromPage: Int,
        toPage: Int,
        format: ExportFormat,
        saveToDownloads: Boolean,
        ttsManager: TtsEngineManager? = null,
        voicePreference: VoicePreference? = null,
        speechRate: Float = 1.0f,
        pitch: Float = 1.0f,
        onProgress: (current: Int, total: Int) -> Unit = { _, _ -> }
    ): Result<ExportOutput> = withContext(Dispatchers.IO) {
        val safeName = audiobook.name.replace(Regex("[^a-zA-Z0-9._\\-\\u0600-\\u06FF ]"), "_")
            .trim()
            .ifEmpty { "audiobook" }
        val filteredPages = pages.filter { it.pageNumber in fromPage..toPage }
        if (filteredPages.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("No pages selected for export"))
        }

        val cacheExportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val timestamp = System.currentTimeMillis()
        val ext = format.extension()
        val mime = format.mimeType()
        val fileName = "${safeName}_$timestamp.$ext"
        val stagingFile = File(cacheExportsDir, fileName)

        val generatedResult = when (format) {
            ExportFormat.ZIP -> ZipArchiveHandler.exportAudiobookZip(repository, audiobook, stagingFile)
            ExportFormat.TEXT -> runCatching {
                val combined = filteredPages.joinToString("\n\n") { page ->
                    "--- ${page.pageNumber} ---\n${page.text}"
                }
                stagingFile.writeText(combined, Charsets.UTF_8)
                stagingFile
            }
            ExportFormat.DOCX -> runCatching {
                writeDocx(filteredPages, stagingFile)
                stagingFile
            }
            ExportFormat.EPUB -> runCatching {
                writeEpub(audiobook.name, audiobook.languageCode, filteredPages, stagingFile)
                stagingFile
            }
            ExportFormat.PDF -> runCatching {
                writePdf(filteredPages, stagingFile)
                stagingFile
            }
            ExportFormat.AUDIO -> exportAudio(
                ttsManager = ttsManager,
                audiobook = audiobook,
                voicePreference = voicePreference,
                speechRate = speechRate,
                pitch = pitch,
                pages = filteredPages,
                destFile = stagingFile,
                onProgress = onProgress
            )
        }

        val generatedFile = generatedResult.getOrElse { err ->
            if (err is CancellationException) throw err
            return@withContext Result.failure(err)
        }

        if (!saveToDownloads) {
            return@withContext Result.success(
                ExportOutput(
                    shareFile = generatedFile,
                    displayLocation = generatedFile.absolutePath,
                    isMediaStoreDownload = false
                )
            )
        }

        try {
            Result.success(saveFileToDownloads(context, generatedFile, fileName, mime))
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            Result.failure(t)
        }
    }

    private fun saveFileToDownloads(
        context: Context,
        sourceFile: File,
        fileName: String,
        mimeType: String
    ): ExportOutput {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/InstaReaderNext")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Failed to create MediaStore download entry")
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(sourceFile).use { input ->
                        input.copyTo(out)
                    }
                } ?: throw IllegalStateException("Failed to open download output stream")
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (t: Throwable) {
                resolver.delete(uri, null, null)
                throw t
            }
            sourceFile.delete()
            return ExportOutput(
                shareFile = null,
                displayLocation = "${Environment.DIRECTORY_DOWNLOADS}/InstaReaderNext/$fileName",
                isMediaStoreDownload = true
            )
        }

        val hasWritePerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasWritePerm) {
            throw SecurityException("Storage permission is required to save into Downloads on Android 9 and below")
        }

        @Suppress("DEPRECATION")
        val legacyDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "InstaReaderNext"
        ).apply { mkdirs() }
        val dest = File(legacyDir, fileName)
        sourceFile.copyTo(dest, overwrite = true)
        sourceFile.delete()
        return ExportOutput(
            shareFile = dest,
            displayLocation = dest.absolutePath,
            isMediaStoreDownload = false
        )
    }

    internal fun writeDocx(pages: List<BookPage>, outFile: File) {
        val bodyParagraphs = StringBuilder()
        pages.forEach { page ->
            val lines = page.text.replace("\r\n", "\n").split('\n')
            lines.forEach { line ->
                val escaped = escapeXml(line)
                bodyParagraphs.append("<w:p><w:r><w:rPr><w:sz w:val=\"28\"/></w:rPr><w:t xml:space=\"preserve\">")
                bodyParagraphs.append(escaped)
                bodyParagraphs.append("</w:t></w:r></w:p>")
            }
            bodyParagraphs.append("<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>")
        }

        val documentXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:body>
    $bodyParagraphs
    <w:sectPr/>
  </w:body>
</w:document>"""

        val contentTypesXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
</Types>"""

        val relsXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""

        ZipOutputStream(BufferedOutputStream(FileOutputStream(outFile))).use { zos ->
            putTextEntry(zos, "[Content_Types].xml", contentTypesXml)
            putTextEntry(zos, "_rels/.rels", relsXml)
            putTextEntry(zos, "word/document.xml", documentXml)
        }
    }

    internal fun writeEpub(title: String, langCode: String, pages: List<BookPage>, outFile: File) {
        val bookUid = UUID.randomUUID().toString()
        val safeTitle = escapeXml(title)
        val safeLang = escapeXml(langCode.ifBlank { "en" })
        val isRtl = safeLang.startsWith("ar") || safeLang.startsWith("fa") || safeLang.startsWith("ur")
        val dirAttr = if (isRtl) " dir=\"rtl\"" else ""

        ZipOutputStream(BufferedOutputStream(FileOutputStream(outFile))).use { zos ->
            val mimeBytes = "application/epub+zip".toByteArray(Charsets.US_ASCII)
            val mimeEntry = ZipEntry("mimetype").apply {
                method = ZipEntry.STORED
                size = mimeBytes.size.toLong()
                compressedSize = mimeBytes.size.toLong()
                crc = CRC32().apply { update(mimeBytes) }.value
            }
            zos.putNextEntry(mimeEntry)
            zos.write(mimeBytes)
            zos.closeEntry()

            val containerXml = """<?xml version="1.0" encoding="UTF-8"?>
<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
  <rootfiles>
    <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
  </rootfiles>
</container>"""
            putTextEntry(zos, "META-INF/container.xml", containerXml)

            val manifestItems = StringBuilder()
            val spineItems = StringBuilder()
            val navPoints = StringBuilder()

            pages.forEachIndexed { idx, page ->
                val fileName = "page_${page.pageNumber}.xhtml"
                val id = "page_${page.pageNumber}"
                manifestItems.append("    <item id=\"$id\" href=\"$fileName\" media-type=\"application/xhtml+xml\"/>\n")
                spineItems.append("    <itemref idref=\"$id\"/>\n")
                navPoints.append(
                    """    <navPoint id="nav_$id" playOrder="${idx + 1}">
      <navLabel><text>Page ${page.pageNumber}</text></navLabel>
      <content src="$fileName"/>
    </navPoint>
"""
                )

                val paragraphsHtml = page.text.replace("\r\n", "\n")
                    .split('\n')
                    .joinToString("\n") { "<p>${escapeXml(it)}</p>" }
                val xhtml = """<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE html>
<html xmlns="http://www.w3.org/1999/xhtml" xml:lang="$safeLang"$dirAttr>
<head><title>$safeTitle - ${page.pageNumber}</title></head>
<body>
  <h2>${page.pageNumber}</h2>
  $paragraphsHtml
</body>
</html>"""
                putTextEntry(zos, "OEBPS/$fileName", xhtml)
            }

            val contentOpf = """<?xml version="1.0" encoding="UTF-8"?>
<package xmlns="http://www.idpf.org/2007/opf" unique-identifier="BookId" version="2.0">
  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
    <dc:title>$safeTitle</dc:title>
    <dc:language>$safeLang</dc:language>
    <dc:identifier id="BookId">urn:uuid:$bookUid</dc:identifier>
  </metadata>
  <manifest>
    <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
$manifestItems  </manifest>
  <spine toc="ncx">
$spineItems  </spine>
</package>"""
            putTextEntry(zos, "OEBPS/content.opf", contentOpf)

            val tocNcx = """<?xml version="1.0" encoding="UTF-8"?>
<ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
  <head><meta name="dtb:uid" content="urn:uuid:$bookUid"/></head>
  <docTitle><text>$safeTitle</text></docTitle>
  <navMap>
$navPoints  </navMap>
</ncx>"""
            putTextEntry(zos, "OEBPS/toc.ncx", tocNcx)
        }
    }

    private fun writePdf(pages: List<BookPage>, outFile: File) {
        val pageWidth = 595
        val pageHeight = 842
        val margin = 44
        val contentWidth = pageWidth - margin * 2
        val contentHeight = pageHeight - margin * 2

        val paint = TextPaint().apply {
            color = Color.BLACK
            textSize = 14f
            isAntiAlias = true
        }

        val pdf = PdfDocument()
        try {
            var outPageNum = 1
            for (bookPage in pages) {
                val text = bookPage.text.ifBlank { " " }
                val layout = StaticLayout.Builder
                    .obtain(text, 0, text.length, paint, contentWidth)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(4f, 1.15f)
                    .build()

                var lineIndex = 0
                while (lineIndex < layout.lineCount) {
                    val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, outPageNum++).create()
                    val pdfPage = pdf.startPage(pageInfo)
                    val canvas = pdfPage.canvas
                    canvas.save()
                    canvas.translate(margin.toFloat(), margin.toFloat())

                    val startTop = layout.getLineTop(lineIndex)
                    var lastLine = lineIndex
                    while (lastLine + 1 < layout.lineCount &&
                        layout.getLineBottom(lastLine + 1) - startTop <= contentHeight
                    ) {
                        lastLine++
                    }

                    val startOffset = layout.getLineStart(lineIndex)
                    val endOffset = layout.getLineEnd(lastLine)
                    val chunkText = text.substring(startOffset, endOffset)
                    val chunkLayout = StaticLayout.Builder
                        .obtain(chunkText, 0, chunkText.length, paint, contentWidth)
                        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                        .setLineSpacing(4f, 1.15f)
                        .build()
                    chunkLayout.draw(canvas)
                    canvas.restore()
                    pdf.finishPage(pdfPage)

                    lineIndex = lastLine + 1
                }
            }
            FileOutputStream(outFile).use { fos ->
                pdf.writeTo(fos)
            }
        } finally {
            pdf.close()
        }
    }

    private suspend fun exportAudio(
        ttsManager: TtsEngineManager?,
        audiobook: Audiobook,
        voicePreference: VoicePreference?,
        speechRate: Float,
        pitch: Float,
        pages: List<BookPage>,
        destFile: File,
        onProgress: (Int, Int) -> Unit
    ): Result<File> {
        if (ttsManager == null) {
            return Result.failure(IllegalStateException("TTS engine manager is unavailable"))
        }
        val tempWavFiles = mutableListOf<File>()
        val parentDir = destFile.parentFile ?: File(".")
        return try {
            pages.forEachIndexed { idx, page ->
                coroutineContext.ensureActive()
                onProgress(idx + 1, pages.size)
                val clean = page.text.trim()
                if (clean.isEmpty()) return@forEachIndexed
                val chunks = clean.chunked(3200)
                chunks.forEachIndexed { cIdx, chunk ->
                    coroutineContext.ensureActive()
                    val partFile = File.createTempFile("tts_${page.pageNumber}_$cIdx", ".wav", parentDir)
                    val ok = ttsManager.synthesizeToFile(
                        text = chunk,
                        destFile = partFile,
                        languageCode = audiobook.languageCode,
                        enginePackage = voicePreference?.ttsPackageName,
                        voiceName = voicePreference?.voiceName,
                        localeTag = voicePreference?.localeTag,
                        rate = speechRate,
                        pitch = pitch
                    )
                    if (!ok) throw IllegalStateException("TTS failed synthesizing page ${page.pageNumber}")
                    tempWavFiles.add(partFile)
                }
            }
            if (tempWavFiles.isEmpty()) {
                throw IllegalStateException("Selected pages have no readable text")
            }
            mergeWavFiles(tempWavFiles, destFile)
            Result.success(destFile)
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            Result.failure(t)
        } finally {
            tempWavFiles.forEach { it.delete() }
        }
    }

    private fun mergeWavFiles(inputs: List<File>, output: File) {
        if (inputs.size == 1) {
            inputs.first().copyTo(output, overwrite = true)
            return
        }
        val firstHeader = ByteArray(44)
        FileInputStream(inputs.first()).use { fis ->
            if (fis.read(firstHeader) < 44) {
                inputs.first().copyTo(output, overwrite = true)
                return
            }
        }
        val totalAudioLen = inputs.sumOf { (it.length() - 44L).coerceAtLeast(0L) }
        if (totalAudioLen > Int.MAX_VALUE - 44L) {
            throw IllegalStateException("Combined audio exceeds maximum 2 GB WAV limit; select a smaller page range")
        }
        val totalDataLen = totalAudioLen + 36L

        writeLittleEndianInt(firstHeader, 4, totalDataLen.toInt())
        writeLittleEndianInt(firstHeader, 40, totalAudioLen.toInt())

        BufferedOutputStream(FileOutputStream(output)).use { bos ->
            bos.write(firstHeader)
            val buf = ByteArray(8192)
            for (file in inputs) {
                FileInputStream(file).use { fis ->
                    var skipped = 0L
                    while (skipped < 44L) {
                        val s = fis.skip(44L - skipped)
                        if (s <= 0) break
                        skipped += s
                    }
                    while (true) {
                        val n = fis.read(buf)
                        if (n <= 0) break
                        bos.write(buf, 0, n)
                    }
                }
            }
        }
    }

    private fun writeLittleEndianInt(header: ByteArray, offset: Int, value: Int) {
        header[offset] = (value and 0xff).toByte()
        header[offset + 1] = ((value ushr 8) and 0xff).toByte()
        header[offset + 2] = ((value ushr 16) and 0xff).toByte()
        header[offset + 3] = ((value ushr 24) and 0xff).toByte()
    }

    private fun putTextEntry(zos: ZipOutputStream, entryName: String, content: String) {
        zos.putNextEntry(ZipEntry(entryName))
        zos.write(content.toByteArray(Charsets.UTF_8))
        zos.closeEntry()
    }

    internal fun escapeXml(input: String): String = buildString(input.length) {
        for (ch in input) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> append(ch)
            }
        }
    }

    private fun ExportFormat.extension(): String = when (this) {
        ExportFormat.ZIP -> "zip"
        ExportFormat.AUDIO -> "wav"
        ExportFormat.TEXT -> "txt"
        ExportFormat.DOCX -> "docx"
        ExportFormat.EPUB -> "epub"
        ExportFormat.PDF -> "pdf"
    }

    private fun ExportFormat.mimeType(): String = when (this) {
        ExportFormat.ZIP -> "application/zip"
        ExportFormat.AUDIO -> "audio/wav"
        ExportFormat.TEXT -> "text/plain"
        ExportFormat.DOCX -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        ExportFormat.EPUB -> "application/epub+zip"
        ExportFormat.PDF -> "application/pdf"
    }
}
