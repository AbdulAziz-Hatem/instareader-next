package com.instareader.next.data.model

/**
 * Supported reading navigation granularities matching the original InstaReader modes.
 */
enum class ReadingNavMode(val key: String) {
    PAGE("pageNavMode"),
    PARAGRAPH("paraNavMode"),
    WORD("wordNavMode"),
    WORD_WITH_SPELLING("wordWithSpellingNavMode");

    companion object {
        fun fromKey(key: String?): ReadingNavMode =
            entries.firstOrNull { it.key == key } ?: PARAGRAPH
    }
}

/**
 * Input source types supported by InstaReader Next.
 */
enum class SourceType {
    PDF,
    IMAGE,
    DOCX,
    DOC,
    PPTX,
    PPT,
    XLSX,
    XLS,
    EPUB,
    TXT,
    URL,
    HTML,
    PLAIN_TEXT,
    ZIP
}

/**
 * Core audiobook entity stored in SQLite (`audio` table) and backed by a directory on disk.
 */
data class Audiobook(
    val id: Long = 0L,
    val name: String,
    val dirPath: String,
    val isLanguageUserSelected: Boolean = false,
    val languageCode: String = "en",
    val pageCount: Int = 0,
    val lastReadPage: Int = 1,
    val wordSoFar: Int = 0,
    val timeLeft: String = "",
    val sourceType: SourceType = SourceType.PDF,
    val isPartiallyProcessed: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * Tracks an interrupted PDF/image ingestion job so remaining pages can be resumed later.
 */
data class PartiallyProcessedAudio(
    val audioId: Long,
    val filePath: String,
    val audiobookName: String,
    val range: String,
    val password: String? = null,
    val includePageNumber: Boolean = false
)

/**
 * A single page within an audiobook.
 */
data class BookPage(
    val pageNumber: Int,
    val text: String,
    val filePath: String = ""
)

/**
 * Bookmark pointing to an exact 1-based page number and 0-based word index.
 */
data class Bookmark(
    val id: Long = 0L,
    val audioId: Long,
    val pageNumber: Int,
    val wordIndex: Int,
    val snippet: String,
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * Text or regex pattern skipped automatically during TTS playback.
 */
data class SkipRule(
    val id: Long = 0L,
    val audioId: Long,
    val pattern: String,
    val isRegex: Boolean = false
)

/**
 * Recorded voice note attached to an audiobook.
 */
data class VoiceNote(
    val id: Long = 0L,
    val audioId: Long,
    val title: String,
    val filePath: String,
    val durationMs: Long = 0L,
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * Per-language TTS engine and voice selection stored in the `voice` table.
 */
data class VoicePreference(
    val langCode: String,
    val ttsPackageName: String,
    val voiceName: String,
    val localeTag: String
)

/**
 * Match produced when searching across audiobook pages.
 */
data class SearchMatch(
    val pageNumber: Int,
    val sentenceIndex: Int,
    val wordIndex: Int,
    val snippet: String
)

/**
 * Reading statistics computed across an audiobook and current page.
 */
data class AudiobookStats(
    val totalWords: Int,
    val wordsRead: Int,
    val totalReadingSeconds: Long,
    val remainingSeconds: Long,
    val currentPageWords: Int,
    val currentPageWordIndex: Int,
    val currentPageParagraphs: Int,
    val currentPageParagraphIndex: Int
)
