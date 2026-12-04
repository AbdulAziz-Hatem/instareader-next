package com.instareader.next.extraction

import com.instareader.next.data.local.AudiobookRepository
import com.instareader.next.data.model.Audiobook
import com.instareader.next.data.model.Bookmark
import com.instareader.next.data.model.SkipRule
import com.instareader.next.data.model.SourceType
import com.instareader.next.data.model.VoiceNote
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class ZipImportResult(
    val audiobook: Audiobook,
    val metadataCorrupted: Boolean = false
)

/**
 * Exports and restores complete audiobook backup `.zip` archives including pages, `metadata.json`
 * (bookmarks & skip rules), text notes, and voice notes, with strict Zip-Slip protection.
 */
object ZipArchiveHandler {

    private const val MAX_ENTRY_BYTES = 50L * 1024L * 1024L
    private val PAGE_NUMBER_REGEX = Regex("(\\d+)")

    suspend fun exportAudiobookZip(
        repository: AudiobookRepository,
        audiobook: Audiobook,
        destZipFile: File
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            repository.syncMetadataJson(audiobook)
            val bookDir = File(audiobook.dirPath)
            destZipFile.parentFile?.mkdirs()

            ZipOutputStream(BufferedOutputStream(FileOutputStream(destZipFile))).use { zos ->
                bookDir.walkTopDown()
                    .filter { it.isFile && it.name != "source.pdf" }
                    .forEach { file ->
                        val rel = file.relativeTo(bookDir).path.replace(File.separatorChar, '/')
                        zos.putNextEntry(ZipEntry(rel))
                        BufferedInputStream(FileInputStream(file)).use { bis ->
                            bis.copyTo(zos)
                        }
                        zos.closeEntry()
                    }
            }
            destZipFile
        }
    }

    suspend fun importAudiobookZip(
        repository: AudiobookRepository,
        zipFile: File,
        fallbackName: String
    ): Result<ZipImportResult> = withContext(Dispatchers.IO) {
        var createdBook: Audiobook? = null
        try {
            val shell = repository.createAudiobookShell(
                name = repository.getUniqueSuggestedName(fallbackName.removeSuffix(".zip")),
                sourceType = SourceType.ZIP
            )
            createdBook = shell
            val destRoot = File(shell.dirPath)
            val canonicalDest = destRoot.canonicalPath + File.separator

            ZipInputStream(BufferedInputStream(FileInputStream(zipFile))).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val outFile = File(destRoot, entry.name)
                        val canonicalOut = outFile.canonicalPath
                        if (!canonicalOut.startsWith(canonicalDest)) {
                            throw SecurityException("Invalid ZIP entry path: ${entry.name}")
                        }
                        outFile.parentFile?.mkdirs()
                        FileOutputStream(outFile).use { fos ->
                            val buffer = ByteArray(8192)
                            var total = 0L
                            while (true) {
                                val read = zis.read(buffer)
                                if (read <= 0) break
                                total += read
                                if (total > MAX_ENTRY_BYTES) {
                                    throw IllegalStateException("ZIP entry too large: ${entry.name}")
                                }
                                fos.write(buffer, 0, read)
                            }
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }

            val pageFiles = collectRestoredPageFiles(destRoot)
            if (pageFiles.isEmpty()) {
                throw IllegalStateException("Invalid audiobook zip: no pages found")
            }

            pageFiles.forEachIndexed { index, file ->
                val pageNum = index + 1
                val text = file.readText(Charsets.UTF_8)
                repository.savePageText(shell.id, shell.dirPath, pageNum, text)
            }
            repository.updatePageCountAndPartial(shell.id, pageFiles.size, isPartial = false)

            var metadataCorrupted = false
            val metaFile = File(destRoot, "metadata.json")
            if (metaFile.exists()) {
                metadataCorrupted = !restoreMetadata(repository, shell.id, metaFile)
            }

            val voiceDir = File(destRoot, "notes/voice")
            if (voiceDir.exists()) {
                voiceDir.listFiles()?.filter { it.isFile }?.forEach { vf ->
                    repository.addVoiceNote(
                        VoiceNote(
                            audioId = shell.id,
                            title = vf.nameWithoutExtension,
                            filePath = vf.absolutePath
                        )
                    )
                }
            }

            val finalBook = repository.getAudiobook(shell.id) ?: shell
            Result.success(ZipImportResult(finalBook, metadataCorrupted))
        } catch (t: Throwable) {
            createdBook?.let { runCatching { repository.deleteAudiobook(it.id) } }
            if (t is CancellationException) throw t
            Result.failure(t)
        }
    }

    private fun collectRestoredPageFiles(destRoot: File): List<File> {
        val pagesDir = File(destRoot, "pages")
        val candidates = if (pagesDir.exists()) {
            pagesDir.listFiles()?.filter { it.isFile && it.extension.equals("txt", ignoreCase = true) }.orEmpty()
        } else {
            destRoot.listFiles()?.filter { it.isFile && it.extension.equals("txt", ignoreCase = true) }.orEmpty()
        }
        return candidates.sortedBy { file ->
            PAGE_NUMBER_REGEX.find(file.nameWithoutExtension)?.value?.toIntOrNull() ?: Int.MAX_VALUE
        }
    }

    private suspend fun restoreMetadata(
        repository: AudiobookRepository,
        audioId: Long,
        metaFile: File
    ): Boolean = runCatching {
        val json = JSONObject(metaFile.readText(Charsets.UTF_8))
        val preferredName = json.optString("audioName").trim()
        if (preferredName.isNotEmpty()) {
            repository.renameAudiobook(audioId, repository.getUniqueSuggestedName(preferredName))
        }
        val lang = json.optString("language").trim()
        if (lang.isNotEmpty()) {
            repository.updateLanguage(audioId, lang, userSelected = false)
        }
        val lastPage = json.optInt("lastReadPage", 1).coerceAtLeast(1)
        val wordSoFar = json.optInt("wordSoFar", 0).coerceAtLeast(0)
        repository.updateProgress(audioId, lastPage, wordSoFar)

        val bookmarks = json.optJSONArray("bookMarks")
        if (bookmarks != null) {
            for (i in 0 until bookmarks.length()) {
                val item = bookmarks.optJSONObject(i) ?: continue
                repository.addBookmark(
                    Bookmark(
                        audioId = audioId,
                        pageNumber = item.optInt("pageNo", 1).coerceAtLeast(1),
                        wordIndex = item.optInt("wordIndex", 0).coerceAtLeast(0),
                        snippet = item.optString("snippet", ""),
                        createdAt = item.optLong("createdDate", System.currentTimeMillis())
                    )
                )
            }
        }

        val skips = json.optJSONArray("skipWords")
        if (skips != null) {
            for (i in 0 until skips.length()) {
                val item = skips.opt(i)
                when (item) {
                    is JSONObject -> {
                        val pat = item.optString("pattern").trim()
                        if (pat.isNotEmpty()) {
                            repository.addSkipRule(
                                SkipRule(
                                    audioId = audioId,
                                    pattern = pat,
                                    isRegex = item.optBoolean("isRegex", false)
                                )
                            )
                        }
                    }
                    is String -> {
                        if (item.isNotBlank()) {
                            repository.addSkipRule(SkipRule(audioId = audioId, pattern = item.trim()))
                        }
                    }
                }
            }
        }
    }.isSuccess
}
