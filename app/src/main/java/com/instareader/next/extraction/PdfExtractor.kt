package com.instareader.next.extraction

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.coroutineContext

sealed interface PdfInspectResult {
    data class Ready(val pageCount: Int) : PdfInspectResult
    data class PasswordRequired(val wrongPassword: Boolean) : PdfInspectResult
    data class Failure(val error: Throwable) : PdfInspectResult
}

/**
 * Hybrid PDF extractor: uses PdfBox-Android for embedded text and password decryption, and falls
 * back per page to `PdfRenderer` + [OcrEngine] when a page has no extractable text (scanned PDF).
 */
class PdfExtractor(
    context: Context,
    private val ocrEngine: OcrEngine
) {
    private val appContext = context.applicationContext
    private val resourceInit = AtomicBoolean(false)

    private fun ensurePdfBoxInitialized() {
        if (resourceInit.compareAndSet(false, true)) {
            PDFBoxResourceLoader.init(appContext)
        }
    }

    suspend fun inspectPdf(file: File, password: String? = null): PdfInspectResult =
        withContext(Dispatchers.IO) {
            try {
                ensurePdfBoxInitialized()
                val doc = if (password.isNullOrEmpty()) {
                    PDDocument.load(file)
                } else {
                    PDDocument.load(file, password)
                }
                doc.use {
                    PdfInspectResult.Ready(it.numberOfPages)
                }
            } catch (_: InvalidPasswordException) {
                PdfInspectResult.PasswordRequired(wrongPassword = !password.isNullOrEmpty())
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                PdfInspectResult.Failure(t)
            }
        }

    /**
     * Extracts pages in `[fromPage, toPage]` (1-based inclusive) sequentially and invokes
     * [onPageReady] after every page so playback can begin immediately on Page 1.
     */
    suspend fun extractPages(
        pdfFile: File,
        password: String? = null,
        fromPage: Int,
        toPage: Int,
        includePageNumber: Boolean,
        languageHint: String? = null,
        onMissingOcrConfig: suspend () -> Unit = {},
        onPageReady: suspend (outputPageNumber: Int, totalPages: Int, text: String) -> Unit
    ): Result<Int> = withContext(Dispatchers.IO) {
        var tempDecryptedFile: File? = null
        try {
            ensurePdfBoxInitialized()
            val pdDoc = if (password.isNullOrEmpty()) {
                PDDocument.load(pdfFile)
            } else {
                PDDocument.load(pdfFile, password)
            }

            pdDoc.use { doc ->
                val safeFrom = fromPage.coerceIn(1, doc.numberOfPages)
                val safeTo = toPage.coerceIn(safeFrom, doc.numberOfPages)
                val totalSelected = (safeTo - safeFrom) + 1

                val renderTargetFile = if (doc.isEncrypted) {
                    File.createTempFile("unlocked_", ".pdf", appContext.cacheDir).also { tmp ->
                        tempDecryptedFile = tmp
                        doc.isAllSecurityToBeRemoved = true
                        doc.save(tmp)
                    }
                } else {
                    pdfFile
                }

                var pfd: ParcelFileDescriptor? = null
                var renderer: PdfRenderer? = null
                var warnedMissingOcr = false
                try {
                    val stripper = PDFTextStripper()
                    for (sourcePage in safeFrom..safeTo) {
                        coroutineContext.ensureActive()
                        stripper.startPage = sourcePage
                        stripper.endPage = sourcePage
                        var extracted = stripper.getText(doc).orEmpty().trim()

                        if (isPageLikelyScanned(extracted)) {
                            if (ocrEngine.isConfigured) {
                                val activeRenderer = renderer ?: run {
                                    val openedPfd = ParcelFileDescriptor.open(
                                        renderTargetFile,
                                        ParcelFileDescriptor.MODE_READ_ONLY
                                    )
                                    pfd = openedPfd
                                    PdfRenderer(openedPfd).also { renderer = it }
                                }
                                val imageBytes = renderPageToJpeg(activeRenderer, sourcePage - 1)
                                val ocrResult = ocrEngine.extractText(
                                    imageBytes = imageBytes,
                                    mimeType = "image/jpeg",
                                    languageHint = languageHint
                                )
                                val ocrText = ocrResult.getOrElse { err ->
                                    if (err is OcrNotConfiguredException && !warnedMissingOcr) {
                                        warnedMissingOcr = true
                                        onMissingOcrConfig()
                                        ""
                                    } else if (err is OcrNotConfiguredException) {
                                        ""
                                    } else {
                                        throw err
                                    }
                                }.trim()
                                if (ocrText.isNotEmpty()) {
                                    extracted = ocrText
                                }
                            } else if (!warnedMissingOcr) {
                                warnedMissingOcr = true
                                onMissingOcrConfig()
                            }
                        }

                        val outputPage = (sourcePage - safeFrom) + 1
                        val finalBody = if (includePageNumber && extracted.isNotBlank()) {
                            "Page $outputPage\n$extracted"
                        } else {
                            extracted
                        }
                        onPageReady(outputPage, totalSelected, finalBody)
                    }
                } finally {
                    runCatching { renderer?.close() }
                    runCatching { pfd?.close() }
                }
                Result.success(totalSelected)
            }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            Result.failure(t)
        } finally {
            tempDecryptedFile?.delete()
        }
    }

    private fun isPageLikelyScanned(text: String): Boolean {
        val meaningfulChars = text.count { it.isLetterOrDigit() }
        return meaningfulChars < MIN_TEXT_CHARS_PER_PAGE
    }

    private fun renderPageToJpeg(renderer: PdfRenderer, pageIndex: Int): ByteArray {
        val page = renderer.openPage(pageIndex)
        return page.use {
            val scale = 2.0f
            val width = (page.width * scale).toInt().coerceIn(800, 2200)
            val height = (page.height * scale).toInt().coerceIn(800, 3000)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            try {
                Canvas(bitmap).drawColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                ByteArrayOutputStream().use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
                    out.toByteArray()
                }
            } finally {
                bitmap.recycle()
            }
        }
    }

    companion object {
        private const val MIN_TEXT_CHARS_PER_PAGE = 12
    }
}
