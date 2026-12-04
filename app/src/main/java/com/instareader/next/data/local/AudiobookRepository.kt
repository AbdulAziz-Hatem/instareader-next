package com.instareader.next.data.local

import android.content.Context
import com.instareader.next.data.model.Audiobook
import com.instareader.next.data.model.BookPage
import com.instareader.next.data.model.Bookmark
import com.instareader.next.data.model.PartiallyProcessedAudio
import com.instareader.next.data.model.SkipRule
import com.instareader.next.data.model.SourceType
import com.instareader.next.data.model.VoiceNote
import com.instareader.next.data.model.VoicePreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Coordinates SQLite persistence and per-audiobook filesystem storage (`pages/`, `notes/`, `metadata.json`).
 */
class AudiobookRepository(
    context: Context,
    private val dbHelper: InstaVoiceDbHelper = InstaVoiceDbHelper(context)
) {
    private val appContext = context.applicationContext
    private val booksRootDir = File(appContext.filesDir, "audiobooks").apply { mkdirs() }

    private val _audiobooks = MutableStateFlow<List<Audiobook>>(emptyList())
    val audiobooks: StateFlow<List<Audiobook>> = _audiobooks.asStateFlow()

    private val _partialStates = MutableStateFlow<Map<Long, PartiallyProcessedAudio>>(emptyMap())
    val partialStates: StateFlow<Map<Long, PartiallyProcessedAudio>> = _partialStates.asStateFlow()

    suspend fun refreshLibrary() = withContext(Dispatchers.IO) {
        _audiobooks.value = dbHelper.getAllAudiobooks()
        _partialStates.value = dbHelper.getAllPartialStates()
    }

    suspend fun createAudiobookShell(
        name: String,
        sourceType: SourceType,
        languageCode: String = "en",
        isPartiallyProcessed: Boolean = false
    ): Audiobook = withContext(Dispatchers.IO) {
        val dir = File(booksRootDir, "book_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}")
        File(dir, "pages").mkdirs()
        File(dir, "notes/text").mkdirs()
        File(dir, "notes/voice").mkdirs()
        val initial = Audiobook(
            name = name.ifBlank { "Untitled" },
            dirPath = dir.absolutePath,
            languageCode = languageCode,
            pageCount = 0,
            lastReadPage = 1,
            wordSoFar = 0,
            sourceType = sourceType,
            isPartiallyProcessed = isPartiallyProcessed
        )
        val id = dbHelper.insertAudiobook(initial)
        val saved = initial.copy(id = id)
        syncMetadataJson(saved)
        refreshLibrary()
        saved
    }

    suspend fun renameAudiobook(audioId: Long, newName: String): Result<Audiobook> = withContext(Dispatchers.IO) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Name cannot be empty"))
        }
        if (dbHelper.audiobookNameExists(trimmed, excludeId = audioId)) {
            return@withContext Result.failure(IllegalStateException("Audiobook name already exists"))
        }
        val existing = dbHelper.getAudiobookById(audioId)
            ?: return@withContext Result.failure(IllegalStateException("Audiobook not found"))
        val updated = existing.copy(name = trimmed, updatedAt = System.currentTimeMillis())
        dbHelper.updateAudiobook(updated)
        refreshLibrary()
        Result.success(updated)
    }

    suspend fun savePageText(audioId: Long, dirPath: String, pageNumber: Int, text: String) =
        withContext(Dispatchers.IO) {
            val pagesDir = File(dirPath, "pages").apply { mkdirs() }
            val pageFile = File(pagesDir, "page_$pageNumber.txt")
            pageFile.writeText(text, Charsets.UTF_8)
            dbHelper.upsertPage(audioId, pageNumber, pageFile.absolutePath)
        }

    suspend fun updatePageCountAndPartial(
        audioId: Long,
        pageCount: Int,
        isPartial: Boolean,
        refreshLibraryNow: Boolean = true
    ) = withContext(Dispatchers.IO) {
        dbHelper.updatePageCountAndPartial(audioId, pageCount, isPartial)
        if (!isPartial) {
            dbHelper.clearPartialState(audioId)
        }
        if (refreshLibraryNow) {
            refreshLibrary()
        } else {
            _audiobooks.value = _audiobooks.value.map {
                if (it.id == audioId) {
                    it.copy(pageCount = pageCount, isPartiallyProcessed = isPartial)
                } else {
                    it
                }
            }
        }
    }

    suspend fun savePartialState(partial: PartiallyProcessedAudio) = withContext(Dispatchers.IO) {
        dbHelper.savePartialState(partial)
        refreshLibrary()
    }

    suspend fun updateLanguage(audioId: Long, languageCode: String, userSelected: Boolean) =
        withContext(Dispatchers.IO) {
            val existing = dbHelper.getAudiobookById(audioId) ?: return@withContext
            dbHelper.updateAudiobook(
                existing.copy(
                    languageCode = languageCode,
                    isLanguageUserSelected = userSelected,
                    updatedAt = System.currentTimeMillis()
                )
            )
            refreshLibrary()
        }

    suspend fun updateProgress(audioId: Long, pageNumber: Int, wordSoFar: Int, timeLeft: String = "") =
        withContext(Dispatchers.IO) {
            dbHelper.updateReadingProgress(audioId, pageNumber, wordSoFar, timeLeft)
            _audiobooks.value = _audiobooks.value.map {
                if (it.id == audioId) it.copy(lastReadPage = pageNumber, wordSoFar = wordSoFar, timeLeft = timeLeft)
                else it
            }
        }

    suspend fun loadPages(audioId: Long): List<BookPage> = withContext(Dispatchers.IO) {
        dbHelper.getPagePaths(audioId).map { (pageNum, path) ->
            val file = File(path)
            val content = if (file.exists()) file.readText(Charsets.UTF_8) else ""
            BookPage(pageNumber = pageNum, text = content, filePath = path)
        }
    }

    suspend fun getAudiobook(audioId: Long): Audiobook? = withContext(Dispatchers.IO) {
        dbHelper.getAudiobookById(audioId)
    }

    suspend fun deleteAudiobook(audioId: Long) = withContext(Dispatchers.IO) {
        val book = dbHelper.getAudiobookById(audioId)
        dbHelper.deleteAudiobook(audioId)
        if (book != null) {
            File(book.dirPath).deleteRecursively()
        }
        refreshLibrary()
    }

    suspend fun getTextNotes(audioId: Long): String = withContext(Dispatchers.IO) {
        val book = dbHelper.getAudiobookById(audioId) ?: return@withContext ""
        val file = File(book.dirPath, "notes/text/notes.txt")
        if (file.exists()) file.readText(Charsets.UTF_8) else ""
    }

    suspend fun saveTextNotes(audioId: Long, notes: String) = withContext(Dispatchers.IO) {
        val book = dbHelper.getAudiobookById(audioId) ?: return@withContext
        val dir = File(book.dirPath, "notes/text").apply { mkdirs() }
        File(dir, "notes.txt").writeText(notes, Charsets.UTF_8)
    }

    suspend fun getBookmarks(audioId: Long): List<Bookmark> = withContext(Dispatchers.IO) {
        dbHelper.getBookmarks(audioId)
    }

    suspend fun addBookmark(bookmark: Bookmark): Bookmark = withContext(Dispatchers.IO) {
        val id = dbHelper.addBookmark(bookmark)
        val saved = bookmark.copy(id = id)
        dbHelper.getAudiobookById(bookmark.audioId)?.let { syncMetadataJson(it) }
        saved
    }

    suspend fun deleteBookmark(audioId: Long, bookmarkId: Long) = withContext(Dispatchers.IO) {
        dbHelper.deleteBookmark(bookmarkId)
        dbHelper.getAudiobookById(audioId)?.let { syncMetadataJson(it) }
    }

    suspend fun getSkipRules(audioId: Long): List<SkipRule> = withContext(Dispatchers.IO) {
        dbHelper.getSkipRules(audioId)
    }

    suspend fun addSkipRule(rule: SkipRule): SkipRule = withContext(Dispatchers.IO) {
        val id = dbHelper.addSkipRule(rule)
        val saved = rule.copy(id = id)
        dbHelper.getAudiobookById(rule.audioId)?.let { syncMetadataJson(it) }
        saved
    }

    suspend fun deleteSkipRule(audioId: Long, skipId: Long) = withContext(Dispatchers.IO) {
        dbHelper.deleteSkipRule(skipId)
        dbHelper.getAudiobookById(audioId)?.let { syncMetadataJson(it) }
    }

    suspend fun getVoiceNotes(audioId: Long): List<VoiceNote> = withContext(Dispatchers.IO) {
        dbHelper.getVoiceNotes(audioId)
    }

    suspend fun voiceNoteTitleExists(audioId: Long, title: String, excludeNoteId: Long = -1L): Boolean =
        withContext(Dispatchers.IO) {
            dbHelper.voiceNoteTitleExists(audioId, title, excludeNoteId)
        }

    suspend fun renameVoiceNote(audioId: Long, noteId: Long, newTitle: String): Result<String> =
        withContext(Dispatchers.IO) {
            val clean = newTitle.trim()
            if (clean.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("Name cannot be empty"))
            }
            if (dbHelper.voiceNoteTitleExists(audioId, clean, excludeNoteId = noteId)) {
                return@withContext Result.failure(IllegalStateException("Voice note name already exists"))
            }
            dbHelper.renameVoiceNote(noteId, clean)
            Result.success(clean)
        }

    suspend fun addVoiceNote(note: VoiceNote): VoiceNote = withContext(Dispatchers.IO) {
        val id = dbHelper.addVoiceNote(note)
        note.copy(id = id)
    }

    suspend fun deleteVoiceNote(note: VoiceNote) = withContext(Dispatchers.IO) {
        dbHelper.deleteVoiceNote(note.id)
        File(note.filePath).delete()
    }

    suspend fun getVoicePreference(langCode: String): VoicePreference? = withContext(Dispatchers.IO) {
        dbHelper.getVoicePreference(langCode)
    }

    /**
     * Resolves per-language voice settings using exact tag match first (`ar-EG` / `zh-TW`),
     * then normalized base language (`ar` / `zh`), returning `null` to fall back to system default.
     */
    suspend fun getVoicePreferenceResolved(langCode: String): VoicePreference? = withContext(Dispatchers.IO) {
        val normalized = langCode.trim().replace('_', '-')
        if (normalized.isEmpty()) return@withContext null
        dbHelper.getVoicePreference(normalized)?.let { return@withContext it }
        val base = normalized.substringBefore('-')
        if (!base.equals(normalized, ignoreCase = true) && base.isNotEmpty()) {
            dbHelper.getVoicePreference(base)?.let { return@withContext it }
        }
        null
    }

    suspend fun getAllVoicePreferences(): List<VoicePreference> = withContext(Dispatchers.IO) {
        dbHelper.getAllVoicePreferences()
    }

    suspend fun saveVoicePreference(pref: VoicePreference) = withContext(Dispatchers.IO) {
        dbHelper.saveVoicePreference(pref)
    }

    suspend fun deleteVoicePreference(langCode: String) = withContext(Dispatchers.IO) {
        dbHelper.deleteVoicePreference(langCode)
    }

    fun getBookVoiceNotesDir(dirPath: String): File =
        File(dirPath, "notes/voice").apply { mkdirs() }

    fun getUniqueSuggestedName(baseName: String): String {
        val clean = baseName.trim().ifEmpty { "Audiobook" }
        if (!dbHelper.audiobookNameExists(clean)) return clean
        var idx = 2
        while (dbHelper.audiobookNameExists("$clean ($idx)")) {
            idx++
        }
        return "$clean ($idx)"
    }

    /**
     * Persists bookmarks and skip rules into `metadata.json` for portable ZIP backups.
     */
    fun syncMetadataJson(audiobook: Audiobook) {
        val dir = File(audiobook.dirPath).apply { mkdirs() }
        val bookmarks = dbHelper.getBookmarks(audiobook.id)
        val skipRules = dbHelper.getSkipRules(audiobook.id)

        val root = JSONObject().apply {
            put("version", 1)
            put("audioName", audiobook.name)
            put("language", audiobook.languageCode)
            put("pageCount", audiobook.pageCount)
            put("lastReadPage", audiobook.lastReadPage)
            put("wordSoFar", audiobook.wordSoFar)
            put(
                "bookMarks",
                JSONArray().apply {
                    bookmarks.forEach { bm ->
                        put(
                            JSONObject().apply {
                                put("pageNo", bm.pageNumber)
                                put("wordIndex", bm.wordIndex)
                                put("snippet", bm.snippet)
                                put("createdDate", bm.createdAt)
                            }
                        )
                    }
                }
            )
            put(
                "skipWords",
                JSONArray().apply {
                    skipRules.forEach { rule ->
                        put(
                            JSONObject().apply {
                                put("pattern", rule.pattern)
                                put("isRegex", rule.isRegex)
                            }
                        )
                    }
                }
            )
        }
        File(dir, "metadata.json").writeText(root.toString(2), Charsets.UTF_8)
    }
}
