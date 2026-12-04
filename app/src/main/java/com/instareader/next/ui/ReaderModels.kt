package com.instareader.next.ui

import com.instareader.next.data.model.Audiobook
import com.instareader.next.data.model.BookPage
import com.instareader.next.data.model.Bookmark
import com.instareader.next.data.model.SearchMatch
import com.instareader.next.data.model.SkipRule
import com.instareader.next.data.model.VoiceNote
import com.instareader.next.tts.SpeechUnit
import java.io.File

data class PendingPdfPassword(
    val file: File,
    val displayName: String,
    val wrongPassword: Boolean
)

data class PendingPdfRange(
    val file: File,
    val displayName: String,
    val totalPages: Int,
    val password: String?
)

data class PendingVoiceRecording(
    val filePath: String,
    val durationMs: Long
)

data class ProcessingStatus(
    val isActive: Boolean = false,
    val bookId: Long? = null,
    val title: String = "",
    val currentPage: Int = 0,
    val totalPages: Int = 0,
    val isTranslating: Boolean = false,
    val isExportingAudio: Boolean = false
)

data class ReaderUiState(
    val book: Audiobook? = null,
    val pages: List<BookPage> = emptyList(),
    val currentPageNumber: Int = 1,
    val units: List<SpeechUnit> = emptyList(),
    val currentUnitIndex: Int = 0,
    val currentWordOffsetInUnit: Int = 0,
    val isPlaying: Boolean = false,
    val isSynthesizingExport: Boolean = false,
    val isSearching: Boolean = false,
    val showCompletedDialog: Boolean = false,
    val bookmarks: List<Bookmark> = emptyList(),
    val skipRules: List<SkipRule> = emptyList(),
    val textNotes: String = "",
    val voiceNotes: List<VoiceNote> = emptyList(),
    val isRecordingVoiceNote: Boolean = false,
    val recordingStartedAtMs: Long = 0L,
    val pendingVoiceRecording: PendingVoiceRecording? = null,
    val playingVoiceNoteId: Long? = null,
    val searchMatches: List<SearchMatch> = emptyList(),
    val sleepTimerRemainingSeconds: Long? = null,
    val navigateToReaderEvent: Long? = null
)
