package com.instareader.next.data.local

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.instareader.next.data.model.Audiobook
import com.instareader.next.data.model.Bookmark
import com.instareader.next.data.model.PartiallyProcessedAudio
import com.instareader.next.data.model.SkipRule
import com.instareader.next.data.model.SourceType
import com.instareader.next.data.model.VoiceNote
import com.instareader.next.data.model.VoicePreference

/**
 * SQLite database helper preserving InstaReader's core relational tables while adding structured
 * persistence for bookmarks, skip rules, and voice notes.
 */
class InstaVoiceDbHelper(context: Context) : SQLiteOpenHelper(
    context.applicationContext,
    DATABASE_NAME,
    null,
    DATABASE_VERSION
) {
    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE audio(
                audioId INTEGER PRIMARY KEY AUTOINCREMENT,
                audioName TEXT NOT NULL,
                audioPath TEXT NOT NULL,
                selectedLanguage INTEGER NOT NULL DEFAULT 0,
                language TEXT NOT NULL DEFAULT 'en',
                pageCount INTEGER NOT NULL DEFAULT 0,
                lastReadPage INTEGER NOT NULL DEFAULT 1,
                wordSoFar INTEGER NOT NULL DEFAULT 0,
                timeLeft TEXT NOT NULL DEFAULT '',
                sourceType TEXT NOT NULL DEFAULT 'PDF',
                isPartial INTEGER NOT NULL DEFAULT 0,
                updatedAt INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE Page(
                pageId INTEGER PRIMARY KEY AUTOINCREMENT,
                pageNumber INTEGER NOT NULL,
                pagePath TEXT NOT NULL,
                pageType TEXT NOT NULL DEFAULT 'text',
                audioId INTEGER NOT NULL,
                FOREIGN KEY (audioId) REFERENCES audio(audioId) ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_page_audio ON Page(audioId, pageNumber)")
        db.execSQL(
            """
            CREATE TABLE PartiallyProcessedAudio(
                audioId INTEGER PRIMARY KEY,
                filePath TEXT NOT NULL,
                audiobookName TEXT NOT NULL,
                range TEXT NOT NULL,
                password TEXT,
                includePageNumber INTEGER NOT NULL DEFAULT 0,
                FOREIGN KEY (audioId) REFERENCES audio(audioId) ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE voice(
                langCode TEXT PRIMARY KEY,
                ttsPackageName TEXT NOT NULL,
                voiceCode TEXT NOT NULL,
                locale TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE bookmarks(
                bookmarkId INTEGER PRIMARY KEY AUTOINCREMENT,
                audioId INTEGER NOT NULL,
                pageNumber INTEGER NOT NULL,
                wordIndex INTEGER NOT NULL,
                snippet TEXT NOT NULL,
                createdAt INTEGER NOT NULL,
                FOREIGN KEY (audioId) REFERENCES audio(audioId) ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE skip_words(
                skipId INTEGER PRIMARY KEY AUTOINCREMENT,
                audioId INTEGER NOT NULL,
                pattern TEXT NOT NULL,
                isRegex INTEGER NOT NULL DEFAULT 0,
                FOREIGN KEY (audioId) REFERENCES audio(audioId) ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE voice_notes(
                noteId INTEGER PRIMARY KEY AUTOINCREMENT,
                audioId INTEGER NOT NULL,
                title TEXT NOT NULL,
                filePath TEXT NOT NULL,
                durationMs INTEGER NOT NULL DEFAULT 0,
                createdAt INTEGER NOT NULL,
                FOREIGN KEY (audioId) REFERENCES audio(audioId) ON DELETE CASCADE
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Initial schema version 1
    }

    fun insertAudiobook(audiobook: Audiobook): Long {
        val cv = ContentValues().apply {
            put("audioName", audiobook.name)
            put("audioPath", audiobook.dirPath)
            put("selectedLanguage", if (audiobook.isLanguageUserSelected) 1 else 0)
            put("language", audiobook.languageCode)
            put("pageCount", audiobook.pageCount)
            put("lastReadPage", audiobook.lastReadPage)
            put("wordSoFar", audiobook.wordSoFar)
            put("timeLeft", audiobook.timeLeft)
            put("sourceType", audiobook.sourceType.name)
            put("isPartial", if (audiobook.isPartiallyProcessed) 1 else 0)
            put("updatedAt", audiobook.updatedAt)
        }
        return writableDatabase.insertOrThrow("audio", null, cv)
    }

    fun updateAudiobook(audiobook: Audiobook) {
        val cv = ContentValues().apply {
            put("audioName", audiobook.name)
            put("audioPath", audiobook.dirPath)
            put("selectedLanguage", if (audiobook.isLanguageUserSelected) 1 else 0)
            put("language", audiobook.languageCode)
            put("pageCount", audiobook.pageCount)
            put("lastReadPage", audiobook.lastReadPage)
            put("wordSoFar", audiobook.wordSoFar)
            put("timeLeft", audiobook.timeLeft)
            put("sourceType", audiobook.sourceType.name)
            put("isPartial", if (audiobook.isPartiallyProcessed) 1 else 0)
            put("updatedAt", System.currentTimeMillis())
        }
        writableDatabase.update("audio", cv, "audioId = ?", arrayOf(audiobook.id.toString()))
    }

    fun updateReadingProgress(audioId: Long, lastReadPage: Int, wordSoFar: Int, timeLeft: String) {
        val cv = ContentValues().apply {
            put("lastReadPage", lastReadPage)
            put("wordSoFar", wordSoFar)
            put("timeLeft", timeLeft)
            put("updatedAt", System.currentTimeMillis())
        }
        writableDatabase.update("audio", cv, "audioId = ?", arrayOf(audioId.toString()))
    }

    fun updatePageCountAndPartial(audioId: Long, pageCount: Int, isPartial: Boolean) {
        val cv = ContentValues().apply {
            put("pageCount", pageCount)
            put("isPartial", if (isPartial) 1 else 0)
            put("updatedAt", System.currentTimeMillis())
        }
        writableDatabase.update("audio", cv, "audioId = ?", arrayOf(audioId.toString()))
    }

    fun deleteAudiobook(audioId: Long) {
        writableDatabase.delete("audio", "audioId = ?", arrayOf(audioId.toString()))
    }

    fun getAllAudiobooks(): List<Audiobook> {
        val list = mutableListOf<Audiobook>()
        readableDatabase.rawQuery(
            "SELECT audioId, audioName, audioPath, selectedLanguage, language, pageCount, lastReadPage, wordSoFar, timeLeft, sourceType, isPartial, updatedAt FROM audio ORDER BY updatedAt DESC, audioId DESC",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(cursor.toAudiobook())
            }
        }
        return list
    }

    fun getAudiobookById(audioId: Long): Audiobook? {
        readableDatabase.rawQuery(
            "SELECT audioId, audioName, audioPath, selectedLanguage, language, pageCount, lastReadPage, wordSoFar, timeLeft, sourceType, isPartial, updatedAt FROM audio WHERE audioId = ?",
            arrayOf(audioId.toString())
        ).use { cursor ->
            return if (cursor.moveToFirst()) cursor.toAudiobook() else null
        }
    }

    private fun android.database.Cursor.toAudiobook(): Audiobook {
        val srcName = getString(9)
        val sourceType = runCatching { SourceType.valueOf(srcName) }.getOrDefault(SourceType.PDF)
        return Audiobook(
            id = getLong(0),
            name = getString(1),
            dirPath = getString(2),
            isLanguageUserSelected = getInt(3) == 1,
            languageCode = getString(4),
            pageCount = getInt(5),
            lastReadPage = getInt(6),
            wordSoFar = getInt(7),
            timeLeft = getString(8),
            sourceType = sourceType,
            isPartiallyProcessed = getInt(10) == 1,
            updatedAt = getLong(11)
        )
    }

    fun audiobookNameExists(name: String, excludeId: Long = -1L): Boolean {
        readableDatabase.rawQuery(
            "SELECT 1 FROM audio WHERE LOWER(audioName) = LOWER(?) AND audioId != ? LIMIT 1",
            arrayOf(name.trim(), excludeId.toString())
        ).use { cursor ->
            return cursor.moveToFirst()
        }
    }

    fun upsertPage(audioId: Long, pageNumber: Int, pagePath: String, pageType: String = "text") {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("Page", "audioId = ? AND pageNumber = ?", arrayOf(audioId.toString(), pageNumber.toString()))
            val cv = ContentValues().apply {
                put("pageNumber", pageNumber)
                put("pagePath", pagePath)
                put("pageType", pageType)
                put("audioId", audioId)
            }
            db.insertOrThrow("Page", null, cv)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun getPagePaths(audioId: Long): List<Pair<Int, String>> {
        val pages = mutableListOf<Pair<Int, String>>()
        readableDatabase.rawQuery(
            "SELECT pageNumber, pagePath FROM Page WHERE audioId = ? ORDER BY pageNumber ASC",
            arrayOf(audioId.toString())
        ).use { cursor ->
            while (cursor.moveToNext()) {
                pages.add(cursor.getInt(0) to cursor.getString(1))
            }
        }
        return pages
    }

    fun savePartialState(partial: PartiallyProcessedAudio) {
        val cv = ContentValues().apply {
            put("audioId", partial.audioId)
            put("filePath", partial.filePath)
            put("audiobookName", partial.audiobookName)
            put("range", partial.range)
            put("password", partial.password)
            put("includePageNumber", if (partial.includePageNumber) 1 else 0)
        }
        writableDatabase.insertWithOnConflict("PartiallyProcessedAudio", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun clearPartialState(audioId: Long) {
        writableDatabase.delete("PartiallyProcessedAudio", "audioId = ?", arrayOf(audioId.toString()))
    }

    fun getAllPartialStates(): Map<Long, PartiallyProcessedAudio> {
        val map = mutableMapOf<Long, PartiallyProcessedAudio>()
        readableDatabase.rawQuery(
            "SELECT audioId, filePath, audiobookName, range, password, includePageNumber FROM PartiallyProcessedAudio",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getLong(0)
                map[id] = PartiallyProcessedAudio(
                    audioId = id,
                    filePath = cursor.getString(1),
                    audiobookName = cursor.getString(2),
                    range = cursor.getString(3),
                    password = cursor.getString(4),
                    includePageNumber = cursor.getInt(5) == 1
                )
            }
        }
        return map
    }

    fun saveVoicePreference(pref: VoicePreference) {
        val cv = ContentValues().apply {
            put("langCode", pref.langCode)
            put("ttsPackageName", pref.ttsPackageName)
            put("voiceCode", pref.voiceName)
            put("locale", pref.localeTag)
        }
        writableDatabase.insertWithOnConflict("voice", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun deleteVoicePreference(langCode: String) {
        writableDatabase.delete("voice", "LOWER(langCode) = LOWER(?)", arrayOf(langCode.trim()))
    }

    fun getVoicePreference(langCode: String): VoicePreference? {
        readableDatabase.rawQuery(
            "SELECT langCode, ttsPackageName, voiceCode, locale FROM voice WHERE LOWER(langCode) = LOWER(?)",
            arrayOf(langCode.trim())
        ).use { cursor ->
            return if (cursor.moveToFirst()) cursor.toVoicePreference() else null
        }
    }

    fun getAllVoicePreferences(): List<VoicePreference> {
        val list = mutableListOf<VoicePreference>()
        readableDatabase.rawQuery("SELECT langCode, ttsPackageName, voiceCode, locale FROM voice", null).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(cursor.toVoicePreference())
            }
        }
        return list
    }

    private fun android.database.Cursor.toVoicePreference() = VoicePreference(
        langCode = getString(0),
        ttsPackageName = getString(1),
        voiceName = getString(2),
        localeTag = getString(3)
    )

    fun addBookmark(bookmark: Bookmark): Long {
        val cv = ContentValues().apply {
            put("audioId", bookmark.audioId)
            put("pageNumber", bookmark.pageNumber)
            put("wordIndex", bookmark.wordIndex)
            put("snippet", bookmark.snippet)
            put("createdAt", bookmark.createdAt)
        }
        return writableDatabase.insertOrThrow("bookmarks", null, cv)
    }

    fun getBookmarks(audioId: Long): List<Bookmark> {
        val list = mutableListOf<Bookmark>()
        readableDatabase.rawQuery(
            "SELECT bookmarkId, audioId, pageNumber, wordIndex, snippet, createdAt FROM bookmarks WHERE audioId = ? ORDER BY pageNumber ASC, wordIndex ASC",
            arrayOf(audioId.toString())
        ).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(
                    Bookmark(
                        id = cursor.getLong(0),
                        audioId = cursor.getLong(1),
                        pageNumber = cursor.getInt(2),
                        wordIndex = cursor.getInt(3),
                        snippet = cursor.getString(4),
                        createdAt = cursor.getLong(5)
                    )
                )
            }
        }
        return list
    }

    fun deleteBookmark(bookmarkId: Long) {
        writableDatabase.delete("bookmarks", "bookmarkId = ?", arrayOf(bookmarkId.toString()))
    }

    fun addSkipRule(rule: SkipRule): Long {
        val cv = ContentValues().apply {
            put("audioId", rule.audioId)
            put("pattern", rule.pattern)
            put("isRegex", if (rule.isRegex) 1 else 0)
        }
        return writableDatabase.insertOrThrow("skip_words", null, cv)
    }

    fun getSkipRules(audioId: Long): List<SkipRule> {
        val list = mutableListOf<SkipRule>()
        readableDatabase.rawQuery(
            "SELECT skipId, audioId, pattern, isRegex FROM skip_words WHERE audioId = ? ORDER BY skipId DESC",
            arrayOf(audioId.toString())
        ).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(
                    SkipRule(
                        id = cursor.getLong(0),
                        audioId = cursor.getLong(1),
                        pattern = cursor.getString(2),
                        isRegex = cursor.getInt(3) == 1
                    )
                )
            }
        }
        return list
    }

    fun deleteSkipRule(skipId: Long) {
        writableDatabase.delete("skip_words", "skipId = ?", arrayOf(skipId.toString()))
    }

    fun addVoiceNote(note: VoiceNote): Long {
        val cv = ContentValues().apply {
            put("audioId", note.audioId)
            put("title", note.title)
            put("filePath", note.filePath)
            put("durationMs", note.durationMs)
            put("createdAt", note.createdAt)
        }
        return writableDatabase.insertOrThrow("voice_notes", null, cv)
    }

    fun getVoiceNotes(audioId: Long): List<VoiceNote> {
        val list = mutableListOf<VoiceNote>()
        readableDatabase.rawQuery(
            "SELECT noteId, audioId, title, filePath, durationMs, createdAt FROM voice_notes WHERE audioId = ? ORDER BY createdAt DESC",
            arrayOf(audioId.toString())
        ).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(
                    VoiceNote(
                        id = cursor.getLong(0),
                        audioId = cursor.getLong(1),
                        title = cursor.getString(2),
                        filePath = cursor.getString(3),
                        durationMs = cursor.getLong(4),
                        createdAt = cursor.getLong(5)
                    )
                )
            }
        }
        return list
    }

    fun voiceNoteTitleExists(audioId: Long, title: String, excludeNoteId: Long = -1L): Boolean {
        readableDatabase.rawQuery(
            "SELECT 1 FROM voice_notes WHERE audioId = ? AND LOWER(title) = LOWER(?) AND noteId != ? LIMIT 1",
            arrayOf(audioId.toString(), title.trim(), excludeNoteId.toString())
        ).use { cursor ->
            return cursor.moveToFirst()
        }
    }

    fun renameVoiceNote(noteId: Long, newTitle: String) {
        val cv = ContentValues().apply {
            put("title", newTitle.trim())
        }
        writableDatabase.update("voice_notes", cv, "noteId = ?", arrayOf(noteId.toString()))
    }

    fun deleteVoiceNote(noteId: Long) {
        writableDatabase.delete("voice_notes", "noteId = ?", arrayOf(noteId.toString()))
    }

    companion object {
        private const val DATABASE_NAME = "instareader_next.db"
        private const val DATABASE_VERSION = 1
    }
}
