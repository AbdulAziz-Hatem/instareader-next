package com.instareader.next.tts

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.instareader.next.data.local.AudiobookRepository
import com.instareader.next.data.model.AppPreferences
import com.instareader.next.data.model.Audiobook
import com.instareader.next.data.model.AudiobookStats
import com.instareader.next.data.model.BookPage
import com.instareader.next.data.model.Bookmark
import com.instareader.next.data.model.ReadingNavMode
import com.instareader.next.data.model.SearchMatch
import com.instareader.next.data.model.SkipRule
import com.instareader.next.data.model.VoiceNote
import com.instareader.next.ui.PendingVoiceRecording
import com.instareader.next.ui.ReaderUiState
import com.instareader.next.ui.strings.ArabicAppStrings
import com.instareader.next.ui.strings.EnglishAppStrings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * Application-scoped playback and active-reader coordinator so background notification controls,
 * Bluetooth media keys, Sleep Timer, and AudioFocus transitions work reliably even across Activity
 * recreation.
 */
class ReaderPlaybackController(
    private val appContext: Context,
    private val appScope: CoroutineScope,
    private val repository: AudiobookRepository,
    private val ttsManager: TtsEngineManager,
    private val soundCuePlayer: SoundCuePlayer,
    private val voiceNoteManager: VoiceNoteManager,
    private val prefsProvider: () -> AppPreferences
) {
    private val _readerState = MutableStateFlow(ReaderUiState())
    val readerState: StateFlow<ReaderUiState> = _readerState.asStateFlow()

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var activeUtteranceId: String? = null
    private var playbackPausedManually = false
    private var pausedByTransientFocusLoss = false
    private var utteranceBaseWordOffset = 0
    private var lastPersistedProgressMs = 0L
    private var playbackLaunchJob: Job? = null
    private var searchJob: Job? = null
    private var sleepTimerJob: Job? = null

    private val audioFocusHelper = AudioFocusHelper(
        context = appContext,
        onLost = { temporary, _ ->
            appScope.launch {
                if (_readerState.value.isPlaying) {
                    pausedByTransientFocusLoss = temporary
                    pausePlaybackInternal(keepTransientFocusFlag = temporary)
                }
            }
        },
        onGained = {
            appScope.launch {
                if (pausedByTransientFocusLoss && !_readerState.value.isPlaying && !prefsProvider().readWithTalkback) {
                    pausedByTransientFocusLoss = false
                    playCurrentUnit()
                }
            }
        }
    )

    init {
        ttsManager.listener = object : TtsEngineManager.PlaybackListener {
            override fun onUtteranceStart(utteranceId: String) = Unit

            override fun onWordRange(utteranceId: String, startChar: Int, endChar: Int) {
                if (utteranceId != activeUtteranceId) return
                val state = _readerState.value
                val unit = state.units.getOrNull(state.currentUnitIndex) ?: return
                val currentText = if (utteranceBaseWordOffset > 0) {
                    TextSplitter.sliceFromWordOffset(unit.spokenText, utteranceBaseWordOffset)
                } else {
                    unit.spokenText
                }
                val prefixLen = startChar.coerceIn(0, currentText.length)
                val wordsBefore = TextSplitter.splitWords(currentText.take(prefixLen)).size
                val inUnitOffset = utteranceBaseWordOffset + wordsBefore
                _readerState.update { it.copy(currentWordOffsetInUnit = inUnitOffset) }

                val now = System.currentTimeMillis()
                if (now - lastPersistedProgressMs >= PROGRESS_PERSIST_INTERVAL_MS) {
                    lastPersistedProgressMs = now
                    val updatedState = _readerState.value
                    val book = updatedState.book ?: return
                    val absWord = unit.startWordIndex + inUnitOffset
                    appScope.launch {
                        repository.updateProgress(
                            book.id,
                            updatedState.currentPageNumber,
                            absWord,
                            estimateRemainingLabel(updatedState)
                        )
                    }
                }
            }

            override fun onUtteranceDone(utteranceId: String) {
                if (utteranceId != activeUtteranceId) return
                appScope.launch {
                    if (!playbackPausedManually) {
                        advanceAfterUtterance()
                    }
                }
            }

            override fun onUtteranceError(utteranceId: String) {
                if (utteranceId != activeUtteranceId) return
                appScope.launch {
                    audioFocusHelper.abandonFocus()
                    _readerState.update { it.copy(isPlaying = false) }
                    updateNotificationState()
                }
            }
        }
    }

    fun dispatch(action: PlaybackAction) {
        appScope.launch {
            when (action) {
                PlaybackAction.TOGGLE_PLAY_PAUSE -> togglePlayPause()
                PlaybackAction.NEXT -> nextUnit()
                PlaybackAction.PREVIOUS -> previousUnit()
                PlaybackAction.STOP -> stopPlayback()
            }
        }
    }

    fun openReader(audioId: Long, autoPlay: Boolean = false) {
        appScope.launch {
            stopPlayback()
            val book = repository.getAudiobook(audioId) ?: return@launch
            val pages = repository.loadPages(audioId)
            val bookmarks = repository.getBookmarks(audioId)
            val skips = repository.getSkipRules(audioId)
            val textNotes = repository.getTextNotes(audioId)
            val voiceNotes = repository.getVoiceNotes(audioId)
            val startPage = book.lastReadPage.coerceIn(1, pages.size.coerceAtLeast(1))
            val units = buildUnitsForPage(pages, startPage, skips, book.languageCode)
            val startUnit = units.indexOfFirst { it.endWordIndex >= book.wordSoFar }.coerceAtLeast(0)

            _readerState.value = ReaderUiState(
                book = book,
                pages = pages,
                currentPageNumber = startPage,
                units = units,
                currentUnitIndex = startUnit,
                bookmarks = bookmarks,
                skipRules = skips,
                textNotes = textNotes,
                voiceNotes = voiceNotes,
                navigateToReaderEvent = System.currentTimeMillis()
            )
            if (autoPlay && !prefsProvider().readWithTalkback && units.isNotEmpty()) {
                playCurrentUnit()
            }
        }
    }

    fun appendOrUpdateExtractedPage(updatedBook: Audiobook?, pageNumber: Int, text: String) {
        _readerState.update { state ->
            val currentBook = state.book ?: return@update state
            val newPages = state.pages
                .filterNot { it.pageNumber == pageNumber }
                .plus(BookPage(pageNumber = pageNumber, text = text))
                .sortedBy { it.pageNumber }
            val nextBook = updatedBook ?: currentBook.copy(pageCount = newPages.size)
            val nextUnits = if (pageNumber == state.currentPageNumber) {
                buildUnitsForPage(newPages, state.currentPageNumber, state.skipRules, nextBook.languageCode)
            } else {
                state.units
            }
            state.copy(book = nextBook, pages = newPages, units = nextUnits)
        }
    }

    suspend fun refreshActiveReaderPages() {
        val current = _readerState.value
        val bookId = current.book?.id ?: return
        val updatedBook = repository.getAudiobook(bookId) ?: return
        val updatedPages = repository.loadPages(bookId)
        _readerState.update {
            it.copy(
                book = updatedBook,
                pages = updatedPages,
                units = buildUnitsForPage(
                    updatedPages,
                    it.currentPageNumber,
                    it.skipRules,
                    updatedBook.languageCode
                )
            )
        }
    }

    fun consumeReaderNavigation() {
        _readerState.update { it.copy(navigateToReaderEvent = null) }
    }

    fun dismissCompletedDialog() {
        _readerState.update { it.copy(showCompletedDialog = false) }
    }

    fun restartBookFromBeginning() {
        _readerState.update { it.copy(showCompletedDialog = false) }
        goToPage(1, keepPlaying = !prefsProvider().readWithTalkback, jumpToLastUnit = false)
    }

    fun setSynthesizingExport(active: Boolean) {
        _readerState.update { it.copy(isSynthesizingExport = active) }
    }

    fun onBookDeleted(audioId: Long) {
        if (_readerState.value.book?.id == audioId) {
            stopPlayback()
            _readerState.value = ReaderUiState()
        }
    }

    fun onBookRenamed(updated: Audiobook) {
        if (_readerState.value.book?.id == updated.id) {
            _readerState.update { it.copy(book = updated) }
        }
    }

    fun setSleepTimerMinutes(minutes: Int?) {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        if (minutes == null || minutes <= 0) {
            _readerState.update { it.copy(sleepTimerRemainingSeconds = null) }
            return
        }
        val totalSeconds = minutes * 60L
        _readerState.update { it.copy(sleepTimerRemainingSeconds = totalSeconds) }
        sleepTimerJob = appScope.launch {
            var remaining = totalSeconds
            while (remaining > 0L) {
                delay(1_000L)
                remaining--
                _readerState.update { it.copy(sleepTimerRemainingSeconds = remaining) }
            }
            _readerState.update { it.copy(sleepTimerRemainingSeconds = null) }
            if (_readerState.value.isPlaying) {
                pausePlayback()
                showToast(strings().sleepTimerExpired)
            }
        }
    }

    fun togglePlayPause() {
        if (prefsProvider().readWithTalkback) {
            showToast(strings().talkbackNavDisabledMsg)
            return
        }
        if (_readerState.value.isPlaying) {
            pausePlayback()
        } else {
            playCurrentUnit()
        }
    }

    fun playCurrentUnit() {
        val state = _readerState.value
        val unitIdx = state.currentUnitIndex.coerceIn(0, (state.units.size - 1).coerceAtLeast(0))
        val unit = state.units.getOrNull(unitIdx)
        if (unit == null) {
            showToast(strings().pageBlankMessage)
            return
        }
        val offset = state.currentWordOffsetInUnit.coerceAtLeast(0)
        val segment = if (offset > 0 && prefsProvider().readingNavMode != ReadingNavMode.WORD_WITH_SPELLING) {
            TextSplitter.sliceFromWordOffset(unit.spokenText, offset)
        } else {
            unit.spokenText
        }
        playTextSegment(unitIdx = unitIdx, spokenSegment = segment, inUnitWordOffset = offset)
    }

    private fun playTextSegment(unitIdx: Int, spokenSegment: String, inUnitWordOffset: Int) {
        val state = _readerState.value
        val book = state.book ?: return
        val unit = state.units.getOrNull(unitIdx) ?: return
        playbackPausedManually = false
        pausedByTransientFocusLoss = false
        utteranceBaseWordOffset = inUnitWordOffset

        playbackLaunchJob?.cancel()
        playbackLaunchJob = appScope.launch {
            audioFocusHelper.requestFocus()
            val pref = repository.getVoicePreferenceResolved(book.languageCode)
            val prefs = prefsProvider()
            val uid = ttsManager.speak(
                text = spokenSegment,
                languageCode = book.languageCode,
                enginePackage = pref?.ttsPackageName,
                voiceName = pref?.voiceName,
                localeTag = pref?.localeTag,
                rate = prefs.speechRate,
                pitch = prefs.pitch,
                onBeforeDispatch = { generatedId -> activeUtteranceId = generatedId }
            )
            if (uid != null) {
                _readerState.update {
                    it.copy(
                        isPlaying = true,
                        currentUnitIndex = unitIdx,
                        currentWordOffsetInUnit = inUnitWordOffset,
                        showCompletedDialog = false
                    )
                }
                lastPersistedProgressMs = System.currentTimeMillis()
                repository.updateProgress(
                    book.id,
                    state.currentPageNumber,
                    unit.startWordIndex + inUnitWordOffset,
                    estimateRemainingLabel(_readerState.value)
                )
                updateNotificationState()
            } else {
                activeUtteranceId = null
                audioFocusHelper.abandonFocus()
                showToast(strings().ttsUnavailableMsg)
            }
        }
    }

    fun pausePlayback() = pausePlaybackInternal(keepTransientFocusFlag = false)

    private fun pausePlaybackInternal(keepTransientFocusFlag: Boolean) {
        playbackLaunchJob?.cancel()
        playbackPausedManually = true
        if (!keepTransientFocusFlag) {
            pausedByTransientFocusLoss = false
            audioFocusHelper.abandonFocus()
        }
        activeUtteranceId = null
        ttsManager.stop()
        flushCurrentProgress()
        _readerState.update { it.copy(isPlaying = false) }
        updateNotificationState()
    }

    fun stopPlayback() {
        playbackLaunchJob?.cancel()
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        playbackPausedManually = true
        pausedByTransientFocusLoss = false
        activeUtteranceId = null
        audioFocusHelper.abandonFocus()
        ttsManager.stop()
        flushCurrentProgress()
        _readerState.update { it.copy(isPlaying = false, sleepTimerRemainingSeconds = null) }
        ReaderPlaybackService.stopService(appContext)
    }

    fun replayCurrentUnit() {
        if (_readerState.value.isPlaying) {
            ttsManager.stop()
        }
        _readerState.update { it.copy(currentWordOffsetInUnit = 0) }
        playCurrentUnit()
    }

    fun nextUnit() {
        val state = _readerState.value
        if (state.units.isNotEmpty() && state.currentUnitIndex < state.units.lastIndex) {
            _readerState.update { it.copy(currentUnitIndex = it.currentUnitIndex + 1, currentWordOffsetInUnit = 0) }
            if (state.isPlaying) playCurrentUnit()
        } else if (state.currentPageNumber < state.pages.size) {
            goToPage(state.currentPageNumber + 1, keepPlaying = state.isPlaying)
        }
    }

    fun previousUnit() {
        val state = _readerState.value
        if (state.currentUnitIndex > 0) {
            _readerState.update { it.copy(currentUnitIndex = it.currentUnitIndex - 1, currentWordOffsetInUnit = 0) }
            if (state.isPlaying) playCurrentUnit()
        } else if (state.currentPageNumber > 1) {
            goToPage(state.currentPageNumber - 1, keepPlaying = state.isPlaying, jumpToLastUnit = true)
        }
    }

    fun jumpToUnit(unitIndex: Int) {
        val state = _readerState.value
        if (state.units.isEmpty()) return
        val clamped = unitIndex.coerceIn(0, state.units.lastIndex)
        val wasPlaying = state.isPlaying
        if (wasPlaying) ttsManager.stop()
        _readerState.update {
            it.copy(currentUnitIndex = clamped, currentWordOffsetInUnit = 0, isPlaying = false)
        }
        if (wasPlaying && !prefsProvider().readWithTalkback) {
            playCurrentUnit()
        }
    }

    fun stepForwardChunk() {
        val state = _readerState.value
        val mode = prefsProvider().readingNavMode
        if (mode == ReadingNavMode.PAGE || mode == ReadingNavMode.PARAGRAPH) {
            val unit = state.units.getOrNull(state.currentUnitIndex)
            val bookLocale = Locale.forLanguageTag(state.book?.languageCode ?: "en")
            val nextSentence = unit?.let {
                TextSplitter.stepSentenceOffset(it.text, state.currentWordOffsetInUnit, delta = 1, locale = bookLocale)
            }
            if (nextSentence != null) {
                val (newOffset, remainingText) = nextSentence
                _readerState.update { it.copy(currentWordOffsetInUnit = newOffset) }
                if (state.isPlaying) {
                    playTextSegment(state.currentUnitIndex, remainingText, newOffset)
                }
                return
            }
        }
        val step = when (mode) {
            ReadingNavMode.WORD, ReadingNavMode.WORD_WITH_SPELLING -> 15
            else -> 1
        }
        val target = (state.currentUnitIndex + step).coerceAtMost(state.units.lastIndex.coerceAtLeast(0))
        if (state.currentUnitIndex < state.units.lastIndex) {
            _readerState.update { it.copy(currentUnitIndex = target, currentWordOffsetInUnit = 0) }
            if (state.isPlaying) playCurrentUnit()
        } else if (state.currentPageNumber < state.pages.size) {
            goToPage(state.currentPageNumber + 1, keepPlaying = state.isPlaying)
        }
    }

    fun stepBackwardChunk() {
        val state = _readerState.value
        val mode = prefsProvider().readingNavMode
        if (mode == ReadingNavMode.PAGE || mode == ReadingNavMode.PARAGRAPH) {
            val unit = state.units.getOrNull(state.currentUnitIndex)
            val bookLocale = Locale.forLanguageTag(state.book?.languageCode ?: "en")
            val prevSentence = unit?.let {
                TextSplitter.stepSentenceOffset(it.text, state.currentWordOffsetInUnit, delta = -1, locale = bookLocale)
            }
            if (prevSentence != null) {
                val (newOffset, remainingText) = prevSentence
                _readerState.update { it.copy(currentWordOffsetInUnit = newOffset) }
                if (state.isPlaying) {
                    playTextSegment(state.currentUnitIndex, remainingText, newOffset)
                }
                return
            }
        }
        val step = when (mode) {
            ReadingNavMode.WORD, ReadingNavMode.WORD_WITH_SPELLING -> 15
            else -> 1
        }
        if (state.currentUnitIndex > 0) {
            val target = (state.currentUnitIndex - step).coerceAtLeast(0)
            _readerState.update { it.copy(currentUnitIndex = target, currentWordOffsetInUnit = 0) }
            if (state.isPlaying) playCurrentUnit()
        } else if (state.currentPageNumber > 1) {
            goToPage(state.currentPageNumber - 1, keepPlaying = state.isPlaying, jumpToLastUnit = true)
        }
    }

    fun goToPage(pageNumber: Int, keepPlaying: Boolean = _readerState.value.isPlaying, jumpToLastUnit: Boolean = false) {
        val state = _readerState.value
        val book = state.book ?: return
        if (state.pages.isEmpty()) return
        val clamped = pageNumber.coerceIn(1, state.pages.size)
        if (clamped != state.currentPageNumber && prefsProvider().pageTurnSound) {
            soundCuePlayer.playPageTurn()
        }
        val units = buildUnitsForPage(state.pages, clamped, state.skipRules, book.languageCode)
        val targetUnit = if (jumpToLastUnit && units.isNotEmpty()) units.lastIndex else 0
        playbackLaunchJob?.cancel()
        ttsManager.stop()
        _readerState.update {
            it.copy(
                currentPageNumber = clamped,
                units = units,
                currentUnitIndex = targetUnit,
                currentWordOffsetInUnit = 0,
                isPlaying = false,
                showCompletedDialog = false
            )
        }
        appScope.launch {
            repository.updateProgress(book.id, clamped, 0, estimateRemainingLabel(_readerState.value))
        }
        if (keepPlaying && !prefsProvider().readWithTalkback && units.isNotEmpty()) {
            playCurrentUnit()
        } else {
            updateNotificationState()
        }
    }

    fun setReadingNavMode(mode: ReadingNavMode) {
        val state = _readerState.value
        val book = state.book ?: return
        val wasPlaying = state.isPlaying
        if (wasPlaying) ttsManager.stop()
        val units = buildUnitsForPage(state.pages, state.currentPageNumber, state.skipRules, book.languageCode, mode)
        _readerState.update {
            it.copy(units = units, currentUnitIndex = 0, currentWordOffsetInUnit = 0, isPlaying = false)
        }
        if (wasPlaying && !prefsProvider().readWithTalkback && units.isNotEmpty()) {
            playCurrentUnit()
        }
    }

    fun setBookLanguage(langCode: String) {
        val state = _readerState.value
        val book = state.book ?: return
        val wasPlaying = state.isPlaying
        if (wasPlaying) pausePlayback()
        appScope.launch {
            val resolvedCode = if (langCode == AUTO_DETECT_LANG) {
                val sample = state.pages.firstOrNull { it.text.isNotBlank() }?.text.orEmpty()
                LanguageHelper.identifyLanguage(sample)
            } else {
                langCode
            }
            repository.updateLanguage(book.id, resolvedCode, userSelected = langCode != AUTO_DETECT_LANG)
            val refreshed = repository.getAudiobook(book.id) ?: return@launch
            val units = buildUnitsForPage(state.pages, state.currentPageNumber, state.skipRules, resolvedCode)
            _readerState.update { it.copy(book = refreshed, units = units) }
            if (wasPlaying) playCurrentUnit()
        }
    }

    fun addCurrentBookmark() {
        val state = _readerState.value
        val book = state.book ?: return
        val unit = state.units.getOrNull(state.currentUnitIndex)
        val wordIdx = (unit?.startWordIndex ?: 0) + state.currentWordOffsetInUnit
        val snippet = unit?.text?.take(80)?.trim().orEmpty().ifBlank { "Page ${state.currentPageNumber}" }
        appScope.launch {
            val saved = repository.addBookmark(
                Bookmark(
                    audioId = book.id,
                    pageNumber = state.currentPageNumber,
                    wordIndex = wordIdx,
                    snippet = snippet
                )
            )
            _readerState.update { it.copy(bookmarks = it.bookmarks + saved) }
        }
    }

    fun jumpToBookmark(bookmark: Bookmark) {
        val state = _readerState.value
        val book = state.book ?: return
        val units = buildUnitsForPage(state.pages, bookmark.pageNumber, state.skipRules, book.languageCode)
        val unitIdx = units.indexOfFirst { it.endWordIndex >= bookmark.wordIndex }.coerceAtLeast(0)
        _readerState.update {
            it.copy(
                currentPageNumber = bookmark.pageNumber.coerceIn(1, state.pages.size.coerceAtLeast(1)),
                units = units,
                currentUnitIndex = unitIdx,
                currentWordOffsetInUnit = 0
            )
        }
        if (!prefsProvider().readWithTalkback) playCurrentUnit()
    }

    fun deleteBookmark(bookmarkId: Long) {
        val bookId = _readerState.value.book?.id ?: return
        appScope.launch {
            repository.deleteBookmark(bookId, bookmarkId)
            _readerState.update { state ->
                state.copy(bookmarks = state.bookmarks.filterNot { it.id == bookmarkId })
            }
        }
    }

    fun addSkipRule(pattern: String, isRegex: Boolean = false) {
        val state = _readerState.value
        val book = state.book ?: return
        val trimmed = pattern.trim()
        if (trimmed.isEmpty()) return
        appScope.launch {
            val saved = repository.addSkipRule(SkipRule(audioId = book.id, pattern = trimmed, isRegex = isRegex))
            val updatedRules = listOf(saved) + state.skipRules
            val units = buildUnitsForPage(state.pages, state.currentPageNumber, updatedRules, book.languageCode)
            _readerState.update {
                it.copy(skipRules = updatedRules, units = units, currentUnitIndex = 0, currentWordOffsetInUnit = 0)
            }
        }
    }

    fun deleteSkipRule(skipId: Long) {
        val state = _readerState.value
        val book = state.book ?: return
        appScope.launch {
            repository.deleteSkipRule(book.id, skipId)
            val updatedRules = state.skipRules.filterNot { it.id == skipId }
            val units = buildUnitsForPage(state.pages, state.currentPageNumber, updatedRules, book.languageCode)
            _readerState.update {
                it.copy(skipRules = updatedRules, units = units, currentUnitIndex = 0, currentWordOffsetInUnit = 0)
            }
        }
    }

    fun saveTextNotes(notes: String) {
        val bookId = _readerState.value.book?.id ?: return
        _readerState.update { it.copy(textNotes = notes) }
        appScope.launch {
            repository.saveTextNotes(bookId, notes)
        }
    }

    fun startVoiceNoteRecording(): Boolean {
        val book = _readerState.value.book ?: return false
        discardPendingVoiceRecording()
        pausePlayback()
        val file = File(repository.getBookVoiceNotesDir(book.dirPath), "vn_${System.currentTimeMillis()}.m4a")
        val ok = voiceNoteManager.startRecording(file).isSuccess
        if (ok) {
            _readerState.update {
                it.copy(
                    isRecordingVoiceNote = true,
                    recordingStartedAtMs = System.currentTimeMillis()
                )
            }
        }
        return ok
    }

    /**
     * Stops active recording and stages [PendingVoiceRecording] so the user can review duration,
     * preview audio, or enter a custom title before finalizing or discarding.
     */
    fun stopRecordingForReview(): PendingVoiceRecording? {
        val (file, duration) = voiceNoteManager.stopRecording()
        _readerState.update {
            it.copy(isRecordingVoiceNote = false, recordingStartedAtMs = 0L)
        }
        if (file == null || !file.exists() || duration < 400L) {
            runCatching { file?.delete() }
            showToast(strings().recordingFailedShort)
            return null
        }
        val staged = PendingVoiceRecording(file.absolutePath, duration)
        _readerState.update { it.copy(pendingVoiceRecording = staged) }
        return staged
    }

    fun discardPendingVoiceRecording() {
        val pending = _readerState.value.pendingVoiceRecording ?: return
        voiceNoteManager.stopPlayback()
        runCatching { File(pending.filePath).delete() }
        _readerState.update {
            it.copy(
                pendingVoiceRecording = null,
                playingVoiceNoteId = if (it.playingVoiceNoteId == PENDING_PREVIEW_ID) null else it.playingVoiceNoteId
            )
        }
    }

    fun commitPendingVoiceRecording(title: String): Result<Unit> {
        val state = _readerState.value
        val book = state.book ?: return Result.failure(IllegalStateException("No book"))
        val pending = state.pendingVoiceRecording
            ?: return Result.failure(IllegalStateException("No pending recording"))
        val rawTitle = title.trim()
        if (rawTitle.isNotEmpty() && state.voiceNotes.any { it.title.equals(rawTitle, ignoreCase = true) }) {
            showToast(strings().voiceNoteExists)
            return Result.failure(IllegalStateException(strings().voiceNoteExists))
        }
        voiceNoteManager.stopPlayback()
        val safeTitle = rawTitle.ifEmpty { "Note ${state.voiceNotes.size + 1}" }
        _readerState.update {
            it.copy(
                pendingVoiceRecording = null,
                playingVoiceNoteId = if (it.playingVoiceNoteId == PENDING_PREVIEW_ID) null else it.playingVoiceNoteId
            )
        }
        appScope.launch {
            val finalTitle = if (repository.voiceNoteTitleExists(book.id, safeTitle)) {
                "$safeTitle (${System.currentTimeMillis() % 1000})"
            } else {
                safeTitle
            }
            val saved = repository.addVoiceNote(
                VoiceNote(
                    audioId = book.id,
                    title = finalTitle,
                    filePath = pending.filePath,
                    durationMs = pending.durationMs
                )
            )
            _readerState.update { it.copy(voiceNotes = listOf(saved) + it.voiceNotes) }
        }
        return Result.success(Unit)
    }

    fun togglePlayPendingVoicePreview() {
        val pending = _readerState.value.pendingVoiceRecording ?: return
        if (_readerState.value.playingVoiceNoteId == PENDING_PREVIEW_ID) {
            voiceNoteManager.stopPlayback()
            _readerState.update { it.copy(playingVoiceNoteId = null) }
            return
        }
        pausePlayback()
        voiceNoteManager.playVoiceNote(pending.filePath) {
            _readerState.update { it.copy(playingVoiceNoteId = null) }
        }.onSuccess {
            _readerState.update { it.copy(playingVoiceNoteId = PENDING_PREVIEW_ID) }
        }
    }

    fun renameVoiceNote(note: VoiceNote, newTitle: String) {
        appScope.launch {
            repository.renameVoiceNote(note.audioId, note.id, newTitle)
                .onSuccess { clean ->
                    _readerState.update { s ->
                        s.copy(
                            voiceNotes = s.voiceNotes.map {
                                if (it.id == note.id) it.copy(title = clean) else it
                            }
                        )
                    }
                }
                .onFailure {
                    showToast(strings().voiceNoteExists)
                }
        }
    }

    fun cancelActiveVoiceNoteInteraction() {
        if (_readerState.value.isRecordingVoiceNote) {
            voiceNoteManager.cancelRecording()
            _readerState.update { it.copy(isRecordingVoiceNote = false, recordingStartedAtMs = 0L) }
        }
        discardPendingVoiceRecording()
        if (_readerState.value.playingVoiceNoteId != null) {
            voiceNoteManager.stopPlayback()
            _readerState.update { it.copy(playingVoiceNoteId = null) }
        }
    }

    fun togglePlayVoiceNote(note: VoiceNote) {
        val currentId = _readerState.value.playingVoiceNoteId
        if (currentId == note.id) {
            voiceNoteManager.stopPlayback()
            _readerState.update { it.copy(playingVoiceNoteId = null) }
            return
        }
        pausePlayback()
        voiceNoteManager.playVoiceNote(note.filePath) {
            _readerState.update { it.copy(playingVoiceNoteId = null) }
        }.onSuccess {
            _readerState.update { it.copy(playingVoiceNoteId = note.id) }
        }.onFailure {
            _readerState.update { it.copy(playingVoiceNoteId = null) }
        }
    }

    fun deleteVoiceNote(note: VoiceNote) {
        appScope.launch {
            if (_readerState.value.playingVoiceNoteId == note.id) {
                voiceNoteManager.stopPlayback()
                _readerState.update { it.copy(playingVoiceNoteId = null) }
            }
            repository.deleteVoiceNote(note)
            _readerState.update { s -> s.copy(voiceNotes = s.voiceNotes.filterNot { it.id == note.id }) }
        }
    }

    fun searchInBook(query: String, fromPage: Int, toPage: Int) {
        searchJob?.cancel()
        val trimmed = query.trim()
        val state = _readerState.value
        val pages = state.pages
        if (trimmed.isEmpty()) {
            _readerState.update { it.copy(searchMatches = emptyList(), isSearching = false) }
            return
        }
        val locale = Locale.forLanguageTag(state.book?.languageCode ?: "en")
        _readerState.update { it.copy(isSearching = true) }
        searchJob = appScope.launch {
            val matches = withContext(Dispatchers.Default) {
                buildList {
                    for (page in pages) {
                        if (page.pageNumber !in fromPage..toPage) continue
                        val sentences = TextSplitter.splitSentences(page.text, locale)
                        var wordCursor = 0
                        sentences.forEachIndexed { sIdx, sentence ->
                            if (sentence.contains(trimmed, ignoreCase = true)) {
                                add(
                                    SearchMatch(
                                        pageNumber = page.pageNumber,
                                        sentenceIndex = sIdx,
                                        wordIndex = wordCursor,
                                        snippet = sentence.take(140)
                                    )
                                )
                            }
                            wordCursor += TextSplitter.splitWords(sentence).size
                        }
                    }
                }
            }
            _readerState.update { it.copy(searchMatches = matches, isSearching = false) }
        }
    }

    fun jumpToSearchMatch(match: SearchMatch) {
        jumpToBookmark(
            Bookmark(
                audioId = _readerState.value.book?.id ?: 0L,
                pageNumber = match.pageNumber,
                wordIndex = match.wordIndex,
                snippet = match.snippet
            )
        )
    }

    fun saveEditedCurrentPage(newText: String) {
        val state = _readerState.value
        val book = state.book ?: return
        appScope.launch {
            repository.savePageText(book.id, book.dirPath, state.currentPageNumber, newText)
            val updatedPages = state.pages.map {
                if (it.pageNumber == state.currentPageNumber) it.copy(text = newText) else it
            }
            val units = buildUnitsForPage(updatedPages, state.currentPageNumber, state.skipRules, book.languageCode)
            _readerState.update {
                it.copy(pages = updatedPages, units = units, currentUnitIndex = 0, currentWordOffsetInUnit = 0)
            }
        }
    }

    fun computeStats(): AudiobookStats {
        val state = _readerState.value
        val rate = prefsProvider().speechRate.coerceAtLeast(0.4f)
        val wordsPerSec = (150.0 / 60.0) * rate

        var totalWords = 0
        var wordsBeforeCurrentPage = 0
        for (page in state.pages) {
            val count = TextSplitter.splitWords(page.text).size
            totalWords += count
            if (page.pageNumber < state.currentPageNumber) {
                wordsBeforeCurrentPage += count
            }
        }
        val currentPageText = state.pages.firstOrNull { it.pageNumber == state.currentPageNumber }?.text.orEmpty()
        val currentPageWords = TextSplitter.splitWords(currentPageText).size
        val currentUnitWord = ((state.units.getOrNull(state.currentUnitIndex)?.startWordIndex ?: 0) +
            state.currentWordOffsetInUnit).coerceAtMost(currentPageWords)
        val wordsRead = (wordsBeforeCurrentPage + currentUnitWord).coerceAtMost(totalWords)
        val totalSecs = (totalWords / wordsPerSec).toLong()
        val remSecs = ((totalWords - wordsRead).coerceAtLeast(0) / wordsPerSec).toLong()

        val paras = TextSplitter.splitParagraphs(currentPageText)
        val curPara = if (paras.isEmpty()) {
            0
        } else {
            var cumWords = 0
            var foundIdx = paras.size
            for (i in paras.indices) {
                cumWords += TextSplitter.splitWords(paras[i]).size
                if (currentUnitWord < cumWords) {
                    foundIdx = i + 1
                    break
                }
            }
            foundIdx.coerceIn(1, paras.size)
        }

        return AudiobookStats(
            totalWords = totalWords,
            wordsRead = wordsRead,
            totalReadingSeconds = totalSecs,
            remainingSeconds = remSecs,
            currentPageWords = currentPageWords,
            currentPageWordIndex = currentUnitWord,
            currentPageParagraphs = paras.size,
            currentPageParagraphIndex = curPara
        )
    }

    fun estimateRemainingLabel(state: ReaderUiState): String {
        if (state.pages.isEmpty()) return ""
        val rate = prefsProvider().speechRate.coerceAtLeast(0.4f)
        val wordsPerSec = (150.0 / 60.0) * rate
        var remainingWords = 0
        for (page in state.pages) {
            if (page.pageNumber > state.currentPageNumber) {
                remainingWords += TextSplitter.splitWords(page.text).size
            } else if (page.pageNumber == state.currentPageNumber) {
                val pageWords = TextSplitter.splitWords(page.text).size
                val currentWord = (state.units.getOrNull(state.currentUnitIndex)?.startWordIndex ?: 0) +
                    state.currentWordOffsetInUnit
                remainingWords += (pageWords - currentWord).coerceAtLeast(0)
            }
        }
        return formatMinutesOrSeconds((remainingWords / wordsPerSec).toLong())
    }

    fun formatMinutesOrSeconds(totalSeconds: Long): String {
        val mins = totalSeconds / 60
        val secs = totalSeconds % 60
        return if (mins >= 60) {
            val hrs = mins / 60
            val remMin = mins % 60
            "${hrs}h ${remMin}m"
        } else if (mins > 0) {
            "${mins}m"
        } else {
            "${secs}s"
        }
    }

    private fun advanceAfterUtterance() {
        val state = _readerState.value
        if (state.currentUnitIndex < state.units.lastIndex) {
            _readerState.update {
                it.copy(currentUnitIndex = it.currentUnitIndex + 1, currentWordOffsetInUnit = 0)
            }
            playCurrentUnit()
        } else if (state.currentPageNumber < state.pages.size) {
            goToPage(state.currentPageNumber + 1, keepPlaying = true)
        } else {
            audioFocusHelper.abandonFocus()
            flushCurrentProgress()
            _readerState.update { it.copy(isPlaying = false, showCompletedDialog = true) }
            updateNotificationState()
        }
    }

    private fun flushCurrentProgress() {
        val state = _readerState.value
        val book = state.book ?: return
        val unit = state.units.getOrNull(state.currentUnitIndex) ?: return
        val absWord = unit.startWordIndex + state.currentWordOffsetInUnit
        lastPersistedProgressMs = System.currentTimeMillis()
        appScope.launch {
            repository.updateProgress(
                book.id,
                state.currentPageNumber,
                absWord,
                estimateRemainingLabel(state)
            )
        }
    }

    private fun updateNotificationState() {
        val state = _readerState.value
        val book = state.book ?: return
        val prefs = prefsProvider()
        if (!prefs.readOnScreenTurnedOff && !state.isPlaying) {
            ReaderPlaybackService.stopService(appContext)
            return
        }
        val s = strings()
        ReaderPlaybackService.updateNotification(
            context = appContext,
            title = book.name,
            subtitle = s.pageOfTotal(state.currentPageNumber, state.pages.size.coerceAtLeast(1)),
            isPlaying = state.isPlaying,
            keepAwake = prefs.readOnScreenTurnedOff,
            speechRate = prefs.speechRate,
            playLabel = s.play,
            pauseLabel = s.pause,
            prevLabel = s.previous,
            nextLabel = s.next,
            stopLabel = s.cancel
        )
    }

    private fun buildUnitsForPage(
        pages: List<BookPage>,
        pageNumber: Int,
        skipRules: List<SkipRule>,
        langCode: String,
        modeOverride: ReadingNavMode? = null
    ): List<SpeechUnit> {
        val raw = pages.firstOrNull { it.pageNumber == pageNumber }?.text.orEmpty()
        val cleaned = TextSkipper.applySkipRules(raw, skipRules)
        val isArabic = langCode.startsWith("ar", ignoreCase = true)
        val locale = Locale.forLanguageTag(langCode.ifBlank { "en" })
        return TextSplitter.buildUnits(cleaned, modeOverride ?: prefsProvider().readingNavMode, isArabic, locale)
    }

    private fun strings() = if (prefsProvider().appLanguage == "ar") ArabicAppStrings else EnglishAppStrings

    private fun showToast(message: String) {
        mainHandler.post { Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show() }
    }

    companion object {
        const val AUTO_DETECT_LANG = "__auto__"
        const val PENDING_PREVIEW_ID = -99L
        private const val PROGRESS_PERSIST_INTERVAL_MS = 4_000L
    }
}
