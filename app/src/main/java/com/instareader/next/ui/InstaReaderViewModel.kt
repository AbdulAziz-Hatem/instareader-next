package com.instareader.next.ui

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.instareader.next.data.local.AudiobookRepository
import com.instareader.next.data.local.PreferencesRepository
import com.instareader.next.data.model.AppPreferences
import com.instareader.next.data.model.Audiobook
import com.instareader.next.data.model.AudiobookStats
import com.instareader.next.data.model.BookPage
import com.instareader.next.data.model.Bookmark
import com.instareader.next.data.model.PartiallyProcessedAudio
import com.instareader.next.data.model.ReadingNavMode
import com.instareader.next.data.model.SearchMatch
import com.instareader.next.data.model.SkipRule
import com.instareader.next.data.model.SourceType
import com.instareader.next.data.model.VoiceNote
import com.instareader.next.data.model.VoicePreference
import com.instareader.next.export.AudiobookExporter
import com.instareader.next.export.ExportFormat
import com.instareader.next.export.ExportOutput
import com.instareader.next.extraction.GeminiVisionOcrEngine
import com.instareader.next.extraction.OcrNotConfiguredException
import com.instareader.next.extraction.OfficeExtractor
import com.instareader.next.extraction.PdfExtractor
import com.instareader.next.extraction.PdfInspectResult
import com.instareader.next.extraction.TextAndWebExtractor
import com.instareader.next.extraction.UriFileResolver
import com.instareader.next.extraction.ZipArchiveHandler
import com.instareader.next.tts.LanguageHelper
import com.instareader.next.tts.PlaybackAction
import com.instareader.next.tts.PlaybackBridge
import com.instareader.next.tts.ReaderPlaybackService
import com.instareader.next.tts.SoundCuePlayer
import com.instareader.next.tts.SpeechUnit
import com.instareader.next.tts.TextSkipper
import com.instareader.next.tts.TextSplitter
import com.instareader.next.tts.TtsEngineInfo
import com.instareader.next.tts.TtsEngineManager
import com.instareader.next.tts.TtsVoiceInfo
import com.instareader.next.tts.VoiceNoteManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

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

data class ProcessingStatus(
    val isActive: Boolean = false,
    val bookId: Long? = null,
    val title: String = "",
    val currentPage: Int = 0,
    val totalPages: Int = 0,
    val isTranslating: Boolean = false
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
    val showCompletedDialog: Boolean = false,
    val bookmarks: List<Bookmark> = emptyList(),
    val skipRules: List<SkipRule> = emptyList(),
    val textNotes: String = "",
    val voiceNotes: List<VoiceNote> = emptyList(),
    val isRecordingVoiceNote: Boolean = false,
    val playingVoiceNoteId: Long? = null,
    val searchMatches: List<SearchMatch> = emptyList(),
    val navigateToReaderEvent: Long? = null
)

class InstaReaderViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    val repository = AudiobookRepository(appContext)
    private val prefsRepo = PreferencesRepository(appContext)
    private val ttsManager = TtsEngineManager(appContext)
    private val soundCuePlayer = SoundCuePlayer()
    private val voiceNoteManager = VoiceNoteManager(appContext)

    val preferences: StateFlow<AppPreferences> = prefsRepo.preferencesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = AppPreferences()
    )

    private val ocrEngine = GeminiVisionOcrEngine(
        apiKeyProvider = { preferences.value.geminiApiKey },
        modelProvider = { preferences.value.geminiModel }
    )
    private val pdfExtractor = PdfExtractor(appContext, ocrEngine)

    val audiobooks: StateFlow<List<Audiobook>> = repository.audiobooks
    val partialStates: StateFlow<Map<Long, PartiallyProcessedAudio>> = repository.partialStates

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _pendingPassword = MutableStateFlow<PendingPdfPassword?>(null)
    val pendingPassword: StateFlow<PendingPdfPassword?> = _pendingPassword.asStateFlow()

    private val _pendingPdfRange = MutableStateFlow<PendingPdfRange?>(null)
    val pendingPdfRange: StateFlow<PendingPdfRange?> = _pendingPdfRange.asStateFlow()

    private val _imageQueue = MutableStateFlow<List<File>>(emptyList())
    val imageQueue: StateFlow<List<File>> = _imageQueue.asStateFlow()

    private val _processing = MutableStateFlow(ProcessingStatus())
    val processing: StateFlow<ProcessingStatus> = _processing.asStateFlow()

    private val _readerState = MutableStateFlow(ReaderUiState())
    val readerState: StateFlow<ReaderUiState> = _readerState.asStateFlow()

    private val _installedEngines = MutableStateFlow<List<TtsEngineInfo>>(emptyList())
    val installedEngines: StateFlow<List<TtsEngineInfo>> = _installedEngines.asStateFlow()

    private val _availableVoices = MutableStateFlow<List<TtsVoiceInfo>>(emptyList())
    val availableVoices: StateFlow<List<TtsVoiceInfo>> = _availableVoices.asStateFlow()

    private val _voicePreferences = MutableStateFlow<List<VoicePreference>>(emptyList())
    val voicePreferences: StateFlow<List<VoicePreference>> = _voicePreferences.asStateFlow()

    private val _showMissingOcrAlert = MutableStateFlow(false)
    val showMissingOcrAlert: StateFlow<Boolean> = _showMissingOcrAlert.asStateFlow()

    private var extractionJob: Job? = null
    private var translationJob: Job? = null
    private var exportJob: Job? = null
    private var activeUtteranceId: String? = null
    private var playbackPausedManually = false
    private var utteranceBaseWordOffset = 0
    private var lastPersistedProgressMs = 0L

    init {
        viewModelScope.launch {
            repository.refreshLibrary()
            _voicePreferences.value = repository.getAllVoicePreferences()
        }

        ttsManager.listener = object : TtsEngineManager.PlaybackListener {
            override fun onUtteranceStart(utteranceId: String) {}

            override fun onWordRange(utteranceId: String, startChar: Int, endChar: Int) {
                if (utteranceId != activeUtteranceId) return
                val state = _readerState.value
                val unit = state.units.getOrNull(state.currentUnitIndex) ?: return
                val prefixLen = startChar.coerceIn(0, unit.spokenText.length)
                val wordsBefore = TextSplitter.splitWords(unit.spokenText.take(prefixLen)).size
                val inUnitOffset = utteranceBaseWordOffset + wordsBefore
                _readerState.update { it.copy(currentWordOffsetInUnit = inUnitOffset) }

                val now = System.currentTimeMillis()
                if (now - lastPersistedProgressMs >= PROGRESS_PERSIST_INTERVAL_MS) {
                    lastPersistedProgressMs = now
                    val book = state.book ?: return
                    val absWord = unit.startWordIndex + inUnitOffset
                    viewModelScope.launch {
                        repository.updateProgress(
                            book.id,
                            state.currentPageNumber,
                            absWord,
                            estimateRemainingLabel(state)
                        )
                    }
                }
            }

            override fun onUtteranceDone(utteranceId: String) {
                if (utteranceId != activeUtteranceId) return
                viewModelScope.launch {
                    if (!playbackPausedManually) {
                        advanceAfterUtterance()
                    }
                }
            }

            override fun onUtteranceError(utteranceId: String) {
                if (utteranceId != activeUtteranceId) return
                viewModelScope.launch {
                    _readerState.update { it.copy(isPlaying = false) }
                    updateNotificationState()
                }
            }
        }

        PlaybackBridge.handler = { action ->
            viewModelScope.launch {
                when (action) {
                    PlaybackAction.TOGGLE_PLAY_PAUSE -> togglePlayPause()
                    PlaybackAction.NEXT -> nextUnit()
                    PlaybackAction.PREVIOUS -> previousUnit()
                    PlaybackAction.STOP -> stopPlayback()
                }
            }
        }
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun updatePreferences(transform: (AppPreferences) -> AppPreferences) {
        viewModelScope.launch {
            prefsRepo.update(transform)
        }
    }

    fun showToast(message: String) {
        Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show()
    }

    fun consumeReaderNavigation() {
        _readerState.update { it.copy(navigateToReaderEvent = null) }
    }

    fun dismissMissingOcrAlert() {
        _showMissingOcrAlert.value = false
    }

    fun dismissCompletedDialog() {
        _readerState.update { it.copy(showCompletedDialog = false) }
    }

    fun restartBookFromBeginning() {
        _readerState.update { it.copy(showCompletedDialog = false) }
        goToPage(1, keepPlaying = !preferences.value.readWithTalkback, jumpToLastUnit = false)
    }

    // region Ingestion & Extraction

    fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val action = intent.action ?: return
        viewModelScope.launch {
            when (action) {
                Intent.ACTION_VIEW -> {
                    val data = intent.data ?: return@launch
                    val scheme = data.scheme?.lowercase()
                    if (scheme == "http" || scheme == "https") {
                        importWebUrl(data.toString())
                    } else {
                        importFromUri(data, intent.type)
                    }
                }
                Intent.ACTION_SEND -> {
                    val mime = intent.type.orEmpty()
                    val streamUri = getParcelableUri(intent, Intent.EXTRA_STREAM)
                    if (streamUri != null) {
                        importFromUri(streamUri, mime)
                    } else if (mime.startsWith("text/")) {
                        val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
                        if (sharedText.isNotBlank()) {
                            val asUrl = TextAndWebExtractor.normalizeUrl(sharedText)
                            if (asUrl != null) {
                                importWebUrl(asUrl)
                            } else {
                                importPlainText(
                                    title = intent.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty().ifBlank { "Shared Text" },
                                    text = sharedText
                                )
                            }
                        }
                    }
                }
                Intent.ACTION_SEND_MULTIPLE -> {
                    val uris = getParcelableUriList(intent, Intent.EXTRA_STREAM)
                    if (uris.isNotEmpty()) {
                        addImagesFromUris(uris)
                    }
                }
            }
        }
    }

    fun importFromUri(uri: Uri, mimeHint: String? = null) {
        viewModelScope.launch {
            val resolved = UriFileResolver.copyUriToCache(appContext, uri, mimeHint)
                .getOrElse {
                    showToast(it.message ?: "Failed to read file")
                    return@launch
                }

            when (resolved.sourceType) {
                SourceType.PDF -> inspectAndPromptPdf(resolved.file, resolved.displayName, password = null)
                SourceType.IMAGE -> addImageFiles(listOf(resolved.file))
                SourceType.ZIP -> {
                    _processing.value = ProcessingStatus(isActive = true, title = resolved.displayName)
                    val res = ZipArchiveHandler.importAudiobookZip(repository, resolved.file, resolved.displayName)
                    _processing.value = ProcessingStatus()
                    res.onSuccess { book ->
                        openReader(book.id, autoPlay = preferences.value.readAutomatically)
                    }.onFailure {
                        showToast(it.message ?: "Invalid ZIP archive")
                    }
                }
                else -> processNonPdfFile(resolved.file, resolved.displayName, resolved.sourceType)
            }
        }
    }

    fun submitPdfPassword(password: String) {
        val pending = _pendingPassword.value ?: return
        _pendingPassword.value = null
        viewModelScope.launch {
            inspectAndPromptPdf(pending.file, pending.displayName, password)
        }
    }

    fun dismissPdfPassword() {
        _pendingPassword.value = null
    }

    private suspend fun inspectAndPromptPdf(file: File, displayName: String, password: String?) {
        when (val result = pdfExtractor.inspectPdf(file, password)) {
            is PdfInspectResult.Ready -> {
                val maxAllowed = result.pageCount.coerceAtMost(2500)
                _pendingPdfRange.value = PendingPdfRange(
                    file = file,
                    displayName = repository.getUniqueSuggestedName(displayName),
                    totalPages = maxAllowed,
                    password = password
                )
            }
            is PdfInspectResult.PasswordRequired -> {
                _pendingPassword.value = PendingPdfPassword(file, displayName, result.wrongPassword)
            }
            is PdfInspectResult.Failure -> {
                showToast(result.error.message ?: "Could not open PDF")
            }
        }
    }

    fun dismissPdfRange() {
        _pendingPdfRange.value = null
    }

    fun startPdfExtraction(fromPage: Int, toPage: Int, includePageNumber: Boolean) {
        val pending = _pendingPdfRange.value ?: return
        _pendingPdfRange.value = null
        extractionJob?.cancel()

        extractionJob = viewModelScope.launch {
            val book = repository.createAudiobookShell(
                name = pending.displayName,
                sourceType = SourceType.PDF,
                isPartiallyProcessed = true
            )
            val savedPdf = File(book.dirPath, "source.pdf")
            pending.file.copyTo(savedPdf, overwrite = true)

            val rangeSpec = "$fromPage-$toPage"
            repository.savePartialState(
                PartiallyProcessedAudio(
                    audioId = book.id,
                    filePath = savedPdf.absolutePath,
                    audiobookName = book.name,
                    range = rangeSpec,
                    password = pending.password,
                    includePageNumber = includePageNumber
                )
            )

            val totalSelected = (toPage - fromPage + 1).coerceAtLeast(1)
            _processing.value = ProcessingStatus(
                isActive = true,
                bookId = book.id,
                title = book.name,
                currentPage = 0,
                totalPages = totalSelected
            )

            var openedReader = false
            val res = pdfExtractor.extractPages(
                pdfFile = savedPdf,
                password = pending.password,
                fromPage = fromPage,
                toPage = toPage,
                includePageNumber = includePageNumber,
                onMissingOcrConfig = { _showMissingOcrAlert.value = true }
            ) { outputPage, total, text ->
                openedReader = handleExtractedPdfPage(
                    bookId = book.id,
                    dirPath = book.dirPath,
                    outputPage = outputPage,
                    totalPages = total,
                    text = text,
                    alreadyOpened = openedReader
                )
            }

            _processing.value = ProcessingStatus()
            res.onSuccess {
                if (preferences.value.processCompleteSound) {
                    soundCuePlayer.playProcessComplete()
                }
                if (!openedReader) {
                    openReader(book.id, autoPlay = preferences.value.readAutomatically)
                } else if (_readerState.value.book?.id == book.id) {
                    refreshActiveReaderPages()
                }
            }.onFailure { err ->
                if (err !is CancellationException) {
                    showToast(err.message ?: "PDF extraction stopped")
                }
            }
        }
    }

    private suspend fun handleExtractedPdfPage(
        bookId: Long,
        dirPath: String,
        outputPage: Int,
        totalPages: Int,
        text: String,
        alreadyOpened: Boolean
    ): Boolean {
        repository.savePageText(bookId, dirPath, outputPage, text)
        repository.updatePageCountAndPartial(
            audioId = bookId,
            pageCount = outputPage,
            isPartial = outputPage < totalPages
        )
        _processing.update { it.copy(currentPage = outputPage, totalPages = totalPages) }

        if (!alreadyOpened && outputPage == 1) {
            val detected = LanguageHelper.identifyLanguage(text)
            repository.updateLanguage(bookId, detected, userSelected = false)
            openReader(bookId, autoPlay = preferences.value.readAutomatically)
            return true
        }

        if (preferences.value.processingSound) soundCuePlayer.playProcessingTick()
        if (preferences.value.pageProcessingVoiceUpdate && !_readerState.value.isPlaying) {
            ttsManager.speakQueuedAnnouncement(
                if (preferences.value.appLanguage == "ar") "صفحة $outputPage" else "Page $outputPage",
                preferences.value.appLanguage
            )
        }
        if (_readerState.value.book?.id == bookId) {
            refreshActiveReaderPages()
        }
        return alreadyOpened
    }

    fun resumePartialProcessing(audioId: Long) {
        val partial = partialStates.value[audioId] ?: return
        val pdfFile = File(partial.filePath)
        if (!pdfFile.exists()) {
            showToast("Source PDF missing; please re-import file")
            return
        }
        val book = audiobooks.value.firstOrNull { it.id == audioId } ?: return
        val parts = partial.range.split("-")
        val origFrom = parts.getOrNull(0)?.toIntOrNull() ?: 1
        val origTo = parts.getOrNull(1)?.toIntOrNull() ?: origFrom
        val nextOffset = book.pageCount
        val resumeFrom = origFrom + nextOffset
        if (resumeFrom > origTo) {
            viewModelScope.launch {
                repository.updatePageCountAndPartial(audioId, book.pageCount, isPartial = false)
            }
            return
        }

        extractionJob?.cancel()
        extractionJob = viewModelScope.launch {
            val totalSelected = origTo - origFrom + 1
            _processing.value = ProcessingStatus(
                isActive = true,
                bookId = audioId,
                title = book.name,
                currentPage = nextOffset,
                totalPages = totalSelected
            )

            val res = pdfExtractor.extractPages(
                pdfFile = pdfFile,
                password = partial.password,
                fromPage = resumeFrom,
                toPage = origTo,
                includePageNumber = partial.includePageNumber,
                languageHint = book.languageCode,
                onMissingOcrConfig = { _showMissingOcrAlert.value = true }
            ) { relPage, _, text ->
                val actualPage = nextOffset + relPage
                handleExtractedPdfPage(
                    bookId = audioId,
                    dirPath = book.dirPath,
                    outputPage = actualPage,
                    totalPages = totalSelected,
                    text = text,
                    alreadyOpened = true
                )
            }
            _processing.value = ProcessingStatus()
            res.onSuccess {
                if (preferences.value.processCompleteSound) soundCuePlayer.playProcessComplete()
                if (_readerState.value.book?.id == audioId) {
                    refreshActiveReaderPages()
                }
            }.onFailure { err ->
                if (err !is CancellationException) {
                    showToast(err.message ?: "Could not resume PDF extraction")
                }
            }
        }
    }

    fun cancelOngoingProcessing() {
        extractionJob?.cancel()
        translationJob?.cancel()
        exportJob?.cancel()
        _readerState.update { it.copy(isSynthesizingExport = false) }
        _processing.value = ProcessingStatus()
    }

    private suspend fun processNonPdfFile(file: File, displayName: String, type: SourceType) {
        _processing.value = ProcessingStatus(isActive = true, title = displayName)
        val result = runCatching {
            when (type) {
                SourceType.DOCX -> OfficeExtractor.extractDocx(file)
                SourceType.DOC -> OfficeExtractor.extractLegacyDoc(file)
                SourceType.PPTX -> OfficeExtractor.extractPptx(file)
                SourceType.PPT -> OfficeExtractor.extractLegacyPpt(file)
                SourceType.XLSX -> OfficeExtractor.extractXlsx(file)
                SourceType.XLS -> OfficeExtractor.extractLegacyXls(file)
                else -> TextAndWebExtractor.extractTextFile(file)
            }
        }
        result.onSuccess { pageList ->
            finalizeAndOpenBook(displayName, type, pageList)
        }.onFailure { err ->
            _processing.value = ProcessingStatus()
            showToast(err.message ?: "Failed to extract document")
        }
    }

    fun importWebUrl(rawUrl: String) {
        viewModelScope.launch {
            _processing.value = ProcessingStatus(isActive = true, title = rawUrl)
            val result = TextAndWebExtractor.extractFromUrl(rawUrl)
            result.onSuccess { (title, pages) ->
                finalizeAndOpenBook(title, SourceType.URL, pages)
            }.onFailure { err ->
                _processing.value = ProcessingStatus()
                showToast(err.message ?: "Failed to fetch web page")
            }
        }
    }

    fun importPlainText(title: String, text: String) {
        if (text.isBlank()) return
        viewModelScope.launch {
            val pages = TextAndWebExtractor.paginateText(text)
            finalizeAndOpenBook(title.ifBlank { "Text Note" }, SourceType.PLAIN_TEXT, pages)
        }
    }

    fun addImagesFromUris(uris: List<Uri>) {
        viewModelScope.launch {
            val files = mutableListOf<File>()
            for (uri in uris) {
                UriFileResolver.copyUriToCache(appContext, uri, "image/jpeg").onSuccess {
                    files.add(it.file)
                }
            }
            addImageFiles(files)
        }
    }

    fun addImageFiles(files: List<File>) {
        if (files.isEmpty()) return
        _imageQueue.update { it + files }
    }

    fun removeQueuedImage(index: Int) {
        _imageQueue.update { list -> list.filterIndexed { i, _ -> i != index } }
    }

    fun clearImageQueue() {
        _imageQueue.value = emptyList()
    }

    fun processQueuedImages(bookTitle: String) {
        val images = _imageQueue.value
        if (images.isEmpty()) return
        if (!ocrEngine.isConfigured) {
            _showMissingOcrAlert.value = true
            return
        }
        _imageQueue.value = emptyList()
        extractionJob?.cancel()
        extractionJob = viewModelScope.launch {
            val uniqueName = repository.getUniqueSuggestedName(bookTitle.ifBlank { "Scanned Photos" })
            val book = repository.createAudiobookShell(uniqueName, SourceType.IMAGE)
            _processing.value = ProcessingStatus(
                isActive = true,
                bookId = book.id,
                title = book.name,
                currentPage = 0,
                totalPages = images.size
            )
            var opened = false
            try {
                images.forEachIndexed { idx, imgFile ->
                    val pageNum = idx + 1
                    val mime = if (imgFile.extension.equals("png", true)) "image/png" else "image/jpeg"
                    val extracted = ocrEngine.extractText(imgFile.readBytes(), mime)
                        .getOrElse { err ->
                            if (err is OcrNotConfiguredException) throw err
                            ""
                        }
                    repository.savePageText(book.id, book.dirPath, pageNum, extracted)
                    repository.updatePageCountAndPartial(book.id, pageNum, isPartial = false)
                    _processing.update { it.copy(currentPage = pageNum) }
                    if (pageNum == 1) {
                        val detected = LanguageHelper.identifyLanguage(extracted)
                        repository.updateLanguage(book.id, detected, userSelected = false)
                        opened = true
                        openReader(book.id, autoPlay = preferences.value.readAutomatically)
                    } else if (_readerState.value.book?.id == book.id) {
                        refreshActiveReaderPages()
                    }
                }
                if (preferences.value.processCompleteSound) soundCuePlayer.playProcessComplete()
                if (!opened) openReader(book.id, autoPlay = false)
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                showToast(t.message ?: "Image OCR failed")
            } finally {
                _processing.value = ProcessingStatus()
            }
        }
    }

    private suspend fun finalizeAndOpenBook(title: String, type: SourceType, pages: List<String>) {
        val safePages = pages.ifEmpty { listOf("") }
        val uniqueName = repository.getUniqueSuggestedName(title)
        val detectedLang = LanguageHelper.identifyLanguage(safePages.firstOrNull().orEmpty())
        val book = repository.createAudiobookShell(uniqueName, type, languageCode = detectedLang)
        safePages.forEachIndexed { idx, content ->
            repository.savePageText(book.id, book.dirPath, idx + 1, content)
        }
        repository.updatePageCountAndPartial(book.id, safePages.size, isPartial = false)
        val totalWords = safePages.sumOf { TextSplitter.splitWords(it).size }
        val initialTimeLeft = formatMinutesOrSeconds(
            ((totalWords / ((150.0 / 60.0) * preferences.value.speechRate.coerceAtLeast(0.4f))).toLong())
        )
        repository.updateProgress(book.id, 1, 0, initialTimeLeft)
        _processing.value = ProcessingStatus()
        if (preferences.value.processCompleteSound) soundCuePlayer.playProcessComplete()
        openReader(book.id, autoPlay = preferences.value.readAutomatically)
    }

    // endregion

    // region Reader & TTS Playback

    fun openReader(audioId: Long, autoPlay: Boolean = false) {
        viewModelScope.launch {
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
            if (autoPlay && !preferences.value.readWithTalkback && units.isNotEmpty()) {
                playCurrentUnit()
            }
        }
    }

    private suspend fun refreshActiveReaderPages() {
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

    private fun buildUnitsForPage(
        pages: List<BookPage>,
        pageNumber: Int,
        skipRules: List<SkipRule>,
        langCode: String
    ): List<SpeechUnit> {
        val raw = pages.firstOrNull { it.pageNumber == pageNumber }?.text.orEmpty()
        val cleaned = TextSkipper.applySkipRules(raw, skipRules)
        val isArabic = langCode.startsWith("ar", ignoreCase = true)
        return TextSplitter.buildUnits(cleaned, preferences.value.readingNavMode, isArabic)
    }

    fun togglePlayPause() {
        if (preferences.value.readWithTalkback) {
            showToast("TalkBack read mode is active")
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
            showToast("No readable text on this page")
            return
        }
        playTextSegment(unitIdx = unitIdx, spokenSegment = unit.spokenText, inUnitWordOffset = 0)
    }

    private fun playTextSegment(unitIdx: Int, spokenSegment: String, inUnitWordOffset: Int) {
        val state = _readerState.value
        val book = state.book ?: return
        val unit = state.units.getOrNull(unitIdx) ?: return
        playbackPausedManually = false
        utteranceBaseWordOffset = inUnitWordOffset

        viewModelScope.launch {
            val pref = repository.getVoicePreference(book.languageCode)
            val uid = ttsManager.speak(
                text = spokenSegment,
                languageCode = book.languageCode,
                enginePackage = pref?.ttsPackageName,
                voiceName = pref?.voiceName,
                localeTag = pref?.localeTag,
                rate = preferences.value.speechRate,
                pitch = preferences.value.pitch
            )
            if (uid != null) {
                activeUtteranceId = uid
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
                showToast("TTS engine unavailable")
            }
        }
    }

    fun pausePlayback() {
        playbackPausedManually = true
        activeUtteranceId = null
        ttsManager.stop()
        flushCurrentProgress()
        _readerState.update { it.copy(isPlaying = false) }
        updateNotificationState()
    }

    fun stopPlayback() {
        playbackPausedManually = true
        activeUtteranceId = null
        ttsManager.stop()
        flushCurrentProgress()
        _readerState.update { it.copy(isPlaying = false) }
        ReaderPlaybackService.stopService(appContext)
    }

    private fun flushCurrentProgress() {
        val state = _readerState.value
        val book = state.book ?: return
        val unit = state.units.getOrNull(state.currentUnitIndex) ?: return
        val absWord = unit.startWordIndex + state.currentWordOffsetInUnit
        lastPersistedProgressMs = System.currentTimeMillis()
        viewModelScope.launch {
            repository.updateProgress(
                book.id,
                state.currentPageNumber,
                absWord,
                estimateRemainingLabel(state)
            )
        }
    }

    fun replayCurrentUnit() {
        if (_readerState.value.isPlaying) {
            ttsManager.stop()
        }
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
        if (wasPlaying && !preferences.value.readWithTalkback) {
            playCurrentUnit()
        }
    }

    fun stepForwardChunk() {
        val state = _readerState.value
        val mode = preferences.value.readingNavMode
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
        val mode = preferences.value.readingNavMode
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
        if (clamped != state.currentPageNumber && preferences.value.pageTurnSound) {
            soundCuePlayer.playPageTurn()
        }
        val units = buildUnitsForPage(state.pages, clamped, state.skipRules, book.languageCode)
        val targetUnit = if (jumpToLastUnit && units.isNotEmpty()) units.lastIndex else 0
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
        viewModelScope.launch {
            repository.updateProgress(book.id, clamped, 0, estimateRemainingLabel(_readerState.value))
        }
        if (keepPlaying && !preferences.value.readWithTalkback && units.isNotEmpty()) {
            playCurrentUnit()
        } else {
            updateNotificationState()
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
            flushCurrentProgress()
            _readerState.update { it.copy(isPlaying = false, showCompletedDialog = true) }
            updateNotificationState()
        }
    }

    fun setReadingNavMode(mode: ReadingNavMode) {
        val state = _readerState.value
        val book = state.book
        val wasPlaying = state.isPlaying
        if (wasPlaying) ttsManager.stop()
        viewModelScope.launch {
            prefsRepo.update { it.copy(readingNavMode = mode) }
            if (book != null) {
                val units = buildUnitsForPage(state.pages, state.currentPageNumber, state.skipRules, book.languageCode)
                _readerState.update {
                    it.copy(units = units, currentUnitIndex = 0, isPlaying = false)
                }
                if (wasPlaying && !preferences.value.readWithTalkback && units.isNotEmpty()) {
                    playCurrentUnit()
                }
            }
        }
    }

    fun setBookLanguage(langCode: String) {
        val state = _readerState.value
        val book = state.book ?: return
        val wasPlaying = state.isPlaying
        if (wasPlaying) pausePlayback()
        viewModelScope.launch {
            repository.updateLanguage(book.id, langCode, userSelected = true)
            val refreshed = repository.getAudiobook(book.id) ?: return@launch
            val units = buildUnitsForPage(state.pages, state.currentPageNumber, state.skipRules, langCode)
            _readerState.update { it.copy(book = refreshed, units = units) }
            if (wasPlaying) playCurrentUnit()
        }
    }

    private fun updateNotificationState() {
        val state = _readerState.value
        val book = state.book ?: return
        if (!preferences.value.readOnScreenTurnedOff && !state.isPlaying) {
            ReaderPlaybackService.stopService(appContext)
            return
        }
        val pageLabel = if (preferences.value.appLanguage == "ar") {
            "الصفحة ${state.currentPageNumber} من ${state.pages.size}"
        } else {
            "Page ${state.currentPageNumber} of ${state.pages.size}"
        }
        ReaderPlaybackService.updateNotification(
            context = appContext,
            title = book.name,
            subtitle = pageLabel,
            isPlaying = state.isPlaying,
            keepAwake = preferences.value.readOnScreenTurnedOff
        )
    }

    // endregion

    // region Reader Tools

    fun addCurrentBookmark() {
        val state = _readerState.value
        val book = state.book ?: return
        val unit = state.units.getOrNull(state.currentUnitIndex)
        val wordIdx = unit?.startWordIndex ?: 0
        val snippet = unit?.text?.take(80)?.trim().orEmpty().ifBlank { "Page ${state.currentPageNumber}" }
        viewModelScope.launch {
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
                currentUnitIndex = unitIdx
            )
        }
        if (!preferences.value.readWithTalkback) playCurrentUnit()
    }

    fun deleteBookmark(bookmarkId: Long) {
        val bookId = _readerState.value.book?.id ?: return
        viewModelScope.launch {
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
        viewModelScope.launch {
            val saved = repository.addSkipRule(SkipRule(audioId = book.id, pattern = trimmed, isRegex = isRegex))
            val updatedRules = listOf(saved) + state.skipRules
            val units = buildUnitsForPage(state.pages, state.currentPageNumber, updatedRules, book.languageCode)
            _readerState.update {
                it.copy(skipRules = updatedRules, units = units, currentUnitIndex = 0)
            }
        }
    }

    fun deleteSkipRule(skipId: Long) {
        val state = _readerState.value
        val book = state.book ?: return
        viewModelScope.launch {
            repository.deleteSkipRule(book.id, skipId)
            val updatedRules = state.skipRules.filterNot { it.id == skipId }
            val units = buildUnitsForPage(state.pages, state.currentPageNumber, updatedRules, book.languageCode)
            _readerState.update {
                it.copy(skipRules = updatedRules, units = units, currentUnitIndex = 0)
            }
        }
    }

    fun saveTextNotes(notes: String) {
        val bookId = _readerState.value.book?.id ?: return
        viewModelScope.launch {
            repository.saveTextNotes(bookId, notes)
            _readerState.update { it.copy(textNotes = notes) }
        }
    }

    fun startVoiceNoteRecording(): Boolean {
        val book = _readerState.value.book ?: return false
        val file = File(repository.getBookVoiceNotesDir(book.dirPath), "vn_${System.currentTimeMillis()}.m4a")
        val ok = voiceNoteManager.startRecording(file).isSuccess
        if (ok) {
            _readerState.update { it.copy(isRecordingVoiceNote = true) }
        }
        return ok
    }

    fun stopAndSaveVoiceNote(title: String): Result<Unit> {
        val state = _readerState.value
        val book = state.book ?: return Result.failure(IllegalStateException("No book"))
        val (file, duration) = voiceNoteManager.stopRecording()
        _readerState.update { it.copy(isRecordingVoiceNote = false) }
        if (file == null || !file.exists()) {
            return Result.failure(IllegalStateException("No recording captured"))
        }
        val rawTitle = title.trim()
        val safeTitle = rawTitle.ifEmpty { "Note ${state.voiceNotes.size + 1}" }
        viewModelScope.launch {
            if (rawTitle.isNotEmpty() && repository.voiceNoteTitleExists(book.id, rawTitle)) {
                file.delete()
                showToast(
                    if (preferences.value.appLanguage == "ar") {
                        "يوجد ملاحظة صوتية بهذا الاسم بالفعل"
                    } else {
                        "A voice note with that name already exists"
                    }
                )
                return@launch
            }
            val finalTitle = if (repository.voiceNoteTitleExists(book.id, safeTitle)) {
                "$safeTitle (${System.currentTimeMillis() % 1000})"
            } else {
                safeTitle
            }
            val saved = repository.addVoiceNote(
                VoiceNote(
                    audioId = book.id,
                    title = finalTitle,
                    filePath = file.absolutePath,
                    durationMs = duration
                )
            )
            _readerState.update { it.copy(voiceNotes = listOf(saved) + it.voiceNotes) }
        }
        return Result.success(Unit)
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
        }
    }

    fun deleteVoiceNote(note: VoiceNote) {
        viewModelScope.launch {
            if (_readerState.value.playingVoiceNoteId == note.id) {
                voiceNoteManager.stopPlayback()
                _readerState.update { it.copy(playingVoiceNoteId = null) }
            }
            repository.deleteVoiceNote(note)
            _readerState.update { s -> s.copy(voiceNotes = s.voiceNotes.filterNot { it.id == note.id }) }
        }
    }

    fun shareVoiceNote(note: VoiceNote) {
        shareFileUri(File(note.filePath), "audio/mp4")
    }

    fun searchInBook(query: String, fromPage: Int, toPage: Int) {
        val trimmed = query.trim()
        val pages = _readerState.value.pages
        if (trimmed.isEmpty()) {
            _readerState.update { it.copy(searchMatches = emptyList()) }
            return
        }
        val matches = mutableListOf<SearchMatch>()
        for (page in pages) {
            if (page.pageNumber !in fromPage..toPage) continue
            val sentences = TextSplitter.splitSentences(page.text)
            var wordCursor = 0
            sentences.forEachIndexed { sIdx, sentence ->
                if (sentence.contains(trimmed, ignoreCase = true)) {
                    matches.add(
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
        _readerState.update { it.copy(searchMatches = matches) }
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
        viewModelScope.launch {
            repository.savePageText(book.id, book.dirPath, state.currentPageNumber, newText)
            val updatedPages = state.pages.map {
                if (it.pageNumber == state.currentPageNumber) it.copy(text = newText) else it
            }
            val units = buildUnitsForPage(updatedPages, state.currentPageNumber, state.skipRules, book.languageCode)
            _readerState.update { it.copy(pages = updatedPages, units = units, currentUnitIndex = 0) }
        }
    }

    fun copyRangeToClipboard(fromPage: Int, toPage: Int): Boolean {
        val pages = _readerState.value.pages.filter { it.pageNumber in fromPage..toPage }
        if (pages.isEmpty()) return false
        val combined = pages.joinToString("\n\n") { it.text }
        val cm = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("InstaReader Next", combined))
        return true
    }

    fun readClipboardText(): String {
        val cm = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        return cm.primaryClip?.getItemAt(0)?.coerceToText(appContext)?.toString().orEmpty()
    }

    fun computeStats(): AudiobookStats {
        val state = _readerState.value
        val rate = preferences.value.speechRate.coerceAtLeast(0.4f)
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
        val currentUnitWord = state.units.getOrNull(state.currentUnitIndex)?.startWordIndex ?: 0
        val wordsRead = (wordsBeforeCurrentPage + currentUnitWord).coerceAtMost(totalWords)
        val totalSecs = (totalWords / wordsPerSec).toLong()
        val remSecs = ((totalWords - wordsRead).coerceAtLeast(0) / wordsPerSec).toLong()

        val paras = TextSplitter.splitParagraphs(currentPageText)
        val curPara = if (preferences.value.readingNavMode == ReadingNavMode.PARAGRAPH) {
            (state.currentUnitIndex + 1).coerceIn(0, paras.size)
        } else {
            1.coerceAtMost(paras.size)
        }

        return AudiobookStats(
            totalWords = totalWords,
            wordsRead = wordsRead,
            totalReadingSeconds = totalSecs,
            remainingSeconds = remSecs,
            currentPageWords = currentPageWords,
            currentPageWordIndex = currentUnitWord.coerceAtMost(currentPageWords),
            currentPageParagraphs = paras.size,
            currentPageParagraphIndex = curPara
        )
    }

    fun translateActiveAudiobook(fromLang: String, toLang: String, fromPage: Int, toPage: Int) {
        val state = _readerState.value
        val sourceBook = state.book ?: return
        val selectedPages = state.pages.filter { it.pageNumber in fromPage..toPage }
        if (selectedPages.isEmpty()) return

        translationJob?.cancel()
        translationJob = viewModelScope.launch {
            _processing.value = ProcessingStatus(
                isActive = true,
                title = "${sourceBook.name} ($toLang)",
                currentPage = 0,
                totalPages = selectedPages.size,
                isTranslating = true
            )
            val translatedPages = mutableListOf<String>()
            val result = LanguageHelper.translatePages(
                fromLangCode = fromLang,
                toLangCode = toLang,
                pages = selectedPages.map { it.text }
            ) { idx, total, translated ->
                translatedPages.add(translated)
                _processing.update { it.copy(currentPage = idx + 1, totalPages = total) }
            }
            result.onSuccess {
                finalizeAndOpenBook("${sourceBook.name} ($toLang)", sourceBook.sourceType, translatedPages)
            }.onFailure { err ->
                _processing.value = ProcessingStatus()
                showToast(err.message ?: "Translation failed")
            }
        }
    }

    fun exportAudiobook(
        audiobook: Audiobook,
        fromPage: Int,
        toPage: Int,
        format: ExportFormat,
        shareAfter: Boolean,
        onComplete: (Result<ExportOutput>) -> Unit
    ) {
        exportJob?.cancel()
        exportJob = viewModelScope.launch {
            val pages = repository.loadPages(audiobook.id)
            val isAudio = format == ExportFormat.AUDIO
            _readerState.update { it.copy(isSynthesizingExport = isAudio) }
            if (isAudio) {
                val rangeTotal = pages.count { it.pageNumber in fromPage..toPage }.coerceAtLeast(1)
                _processing.value = ProcessingStatus(
                    isActive = true,
                    bookId = audiobook.id,
                    title = audiobook.name,
                    currentPage = 0,
                    totalPages = rangeTotal
                )
            }
            val voicePref = if (isAudio) {
                repository.getVoicePreference(audiobook.languageCode)
            } else {
                null
            }
            val result = AudiobookExporter.export(
                context = appContext,
                repository = repository,
                audiobook = audiobook,
                pages = pages,
                fromPage = fromPage,
                toPage = toPage,
                format = format,
                saveToDownloads = !shareAfter,
                ttsManager = if (isAudio) ttsManager else null,
                voicePreference = voicePref,
                speechRate = preferences.value.speechRate,
                pitch = preferences.value.pitch,
                onProgress = { cur, tot ->
                    _processing.update { it.copy(currentPage = cur, totalPages = tot) }
                }
            )
            _readerState.update { it.copy(isSynthesizingExport = false) }
            if (isAudio) _processing.value = ProcessingStatus()
            result.onSuccess { output ->
                if (shareAfter && output.shareFile != null) {
                    val mime = when (format) {
                        ExportFormat.ZIP -> "application/zip"
                        ExportFormat.AUDIO -> "audio/wav"
                        ExportFormat.TEXT -> "text/plain"
                        ExportFormat.DOCX -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                        ExportFormat.EPUB -> "application/epub+zip"
                        ExportFormat.PDF -> "application/pdf"
                    }
                    shareFileUri(output.shareFile, mime)
                }
            }
            onComplete(result)
        }
    }

    private fun estimateRemainingLabel(state: ReaderUiState): String {
        if (state.pages.isEmpty()) return ""
        val rate = preferences.value.speechRate.coerceAtLeast(0.4f)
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

    private fun formatMinutesOrSeconds(totalSeconds: Long): String {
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

    fun deleteAudiobook(audioId: Long) {
        viewModelScope.launch {
            if (_readerState.value.book?.id == audioId) {
                stopPlayback()
                _readerState.update { ReaderUiState() }
            }
            repository.deleteAudiobook(audioId)
        }
    }

    fun renameAudiobook(audioId: Long, newName: String) {
        viewModelScope.launch {
            repository.renameAudiobook(audioId, newName).onSuccess { updated ->
                if (_readerState.value.book?.id == audioId) {
                    _readerState.update { it.copy(book = updated) }
                }
            }.onFailure { err ->
                showToast(err.message ?: "Could not rename audiobook")
            }
        }
    }

    private fun shareFileUri(file: File, mimeType: String) {
        runCatching {
            val uri = FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                file
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooser = Intent.createChooser(intent, file.name).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(chooser)
        }.onFailure {
            showToast("Unable to share file")
        }
    }

    // endregion

    // region TTS & Voice Settings

    fun loadTtsEngines() {
        viewModelScope.launch {
            _installedEngines.value = ttsManager.listInstalledEngines()
            _voicePreferences.value = repository.getAllVoicePreferences()
        }
    }

    fun loadVoices(enginePackage: String, langCode: String) {
        viewModelScope.launch {
            _availableVoices.value = ttsManager.listVoicesForLanguage(enginePackage, langCode)
        }
    }

    fun previewVoice(enginePackage: String, langCode: String, voiceName: String?, localeTag: String?) {
        viewModelScope.launch {
            ttsManager.speakSample(
                enginePackage = enginePackage,
                languageCode = langCode,
                voiceName = voiceName,
                localeTag = localeTag,
                rate = preferences.value.speechRate,
                pitch = preferences.value.pitch
            )
        }
    }

    fun saveVoicePreference(langCode: String, enginePackage: String, voiceName: String, localeTag: String) {
        viewModelScope.launch {
            repository.saveVoicePreference(
                VoicePreference(
                    langCode = langCode,
                    ttsPackageName = enginePackage,
                    voiceName = voiceName,
                    localeTag = localeTag
                )
            )
            _voicePreferences.value = repository.getAllVoicePreferences()
        }
    }

    // endregion

    override fun onCleared() {
        extractionJob?.cancel()
        translationJob?.cancel()
        exportJob?.cancel()
        voiceNoteManager.release()
        soundCuePlayer.release()
        ttsManager.shutdown()
        PlaybackBridge.handler = null
        super.onCleared()
    }

    companion object {
        private const val PROGRESS_PERSIST_INTERVAL_MS = 4_000L
    }

    @Suppress("DEPRECATION")
    private fun getParcelableUri(intent: Intent, key: String): Uri? =
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(key, Uri::class.java)
        } else {
            intent.getParcelableExtra(key)
        }

    @Suppress("DEPRECATION")
    private fun getParcelableUriList(intent: Intent, key: String): List<Uri> =
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableArrayListExtra(key, Uri::class.java).orEmpty()
        } else {
            intent.getParcelableArrayListExtra<Uri>(key).orEmpty()
        }
}
