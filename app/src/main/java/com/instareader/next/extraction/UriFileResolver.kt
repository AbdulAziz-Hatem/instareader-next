package com.instareader.next.extraction

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.instareader.next.data.model.SourceType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

data class ResolvedInputFile(
    val file: File,
    val displayName: String,
    val sourceType: SourceType
)

/**
 * Resolves Android `content://` and `file://` URIs safely using `ContentResolver.openInputStream`,
 * avoiding fragile `_data` path assumptions on Android 11+.
 */
object UriFileResolver {

    suspend fun copyUriToCache(context: Context, uri: Uri, mimeHint: String? = null): Result<ResolvedInputFile> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cr = context.contentResolver
                val resolvedName = queryDisplayName(context, uri)
                    ?: uri.lastPathSegment?.substringAfterLast('/')
                    ?: "document_${System.currentTimeMillis()}"
                val sanitized = resolvedName.replace(Regex("[^a-zA-Z0-9._\\-\\u0600-\\u06FF ]"), "_")
                val mime = (mimeHint ?: cr.getType(uri)).orEmpty().lowercase()
                val type = detectSourceType(sanitized, mime)

                val cacheDir = File(context.cacheDir, "imports").apply { mkdirs() }
                val targetFile = File(cacheDir, "${System.currentTimeMillis()}_$sanitized")

                cr.openInputStream(uri)?.use { input ->
                    FileOutputStream(targetFile).use { output ->
                        input.copyTo(output)
                    }
                } ?: throw IllegalStateException("Unable to open selected file stream")

                ResolvedInputFile(
                    file = targetFile,
                    displayName = sanitized.substringBeforeLast('.').ifBlank { sanitized },
                    sourceType = type
                )
            }
        }

    private const val STALE_CACHE_AGE_MS = 24L * 60L * 60L * 1000L
    private val SUPPORTED_IMAGE_EXTS = setOf("jpg", "jpeg", "png", "webp", "bmp", "gif", "heic", "tif", "tiff")

    fun cleanupStaleCacheFiles(context: Context) {
        val cutoff = System.currentTimeMillis() - STALE_CACHE_AGE_MS
        listOf("imports", "camera", "exports").forEach { folder ->
            val dir = File(context.cacheDir, folder)
            if (dir.exists()) {
                dir.listFiles()?.forEach { f ->
                    if (f.isFile && f.lastModified() < cutoff) {
                        runCatching { f.delete() }
                    }
                }
            }
        }
    }

    fun detectSourceType(fileName: String, mime: String): SourceType {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return when {
            ext == "pdf" || mime == "application/pdf" -> SourceType.PDF
            ext == "docx" || mime.contains("wordprocessingml") -> SourceType.DOCX
            ext == "doc" || mime == "application/msword" -> SourceType.DOC
            ext == "pptx" || mime.contains("presentationml") -> SourceType.PPTX
            ext == "ppt" || mime.contains("ms-powerpoint") -> SourceType.PPT
            ext == "xlsx" || mime.contains("spreadsheetml") -> SourceType.XLSX
            ext == "xls" || mime.contains("ms-excel") -> SourceType.XLS
            ext == "epub" || mime == "application/epub+zip" || mime.contains("epub") -> SourceType.EPUB
            ext == "zip" || mime.contains("zip") -> SourceType.ZIP
            ext in listOf("html", "htm", "xhtml") || mime == "text/html" || mime == "application/xhtml+xml" -> SourceType.HTML
            ext in SUPPORTED_IMAGE_EXTS || mime.startsWith("image/") -> SourceType.IMAGE
            ext == "txt" || mime.startsWith("text/") -> SourceType.TXT
            else -> SourceType.TXT
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        if (uri.scheme != "content") return null
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) cursor.getString(idx) else null
                    } else null
                }
        }.getOrNull()
    }
}
