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
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.instareader.next.InstaReaderApp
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
import com.instareader.next.extraction.ImageProcessor
import com.instareader.next.extraction.OcrNotConfiguredException
import com.instareader.next.extraction.OfficeExtractor
import com.instareader.next.extraction.PdfExtractor
import com.instareader.next.extraction.PdfInspectResult
import com.instareader.next.extraction.QueuedPhotoItem
import com.instareader.next.extraction.TextAndWebExtractor
import com.instareader.next.extraction.UriFileResolver
import com.instareader.next.extraction.ZipArchiveHandler
import com.instareader.next.tts.LanguageHelper
import com.instareader.next.tts.SpeechUnit
import com.instareader.next.tts.TextSplitter
import com.instareader.next.tts.TtsEngineInfo
import com.instareader.next.tts.TtsLanguageStatus
import com.instareader.next.tts.TtsVoiceInfo
import com.instareader.next.ui.strings.ArabicAppStrings
import com.instareader.next.ui.strings.EnglishAppStrings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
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

class InstaReaderViewModel(
    application: Application,
    private val savedStateHandle: SavedStateHandle
) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val container = (application as InstaReaderApp).container
    val repository = container.repository
    private val prefsRepo = container.preferencesRepository
    private val ttsManager = container.ttsManager
    private val soundCuePlayer = container.soundCuePlayer
    val playback = container.playbackController

    val preferences: StateFlow<AppPreferences> = container.preferences
    val audiobooks: StateFlow<List<Audiobook>> = repository.audiobooks
    val partialStates: StateFlow<Map<Long, PartiallyProcessedAudio>> = repository.partialStates
    val readerState: StateFlow<ReaderUiState> = playback.readerState

    private val ocrEngine = GeminiVisionOcrEngine(
        apiKeyProvider = { preferences.value.geminiApiKey },
        modelProvider = { preferences.value.geminiModel }
    )
    private val pdfExtractor = PdfExtractor(appContext, ocrEngine)

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _pendingPassword = MutableStateFlow<PendingPdfPassword?>(null)
    val pendingPassword: StateFlow<PendingPdfPassword?> = _pendingPassword.asStateFlow()

    private val _pendingPdfRange = MutableStateFlow<PendingPdfRange?>(null)
    val pendingPdfRange: StateFlow<PendingPdfRange?> = _pendingPdfRange.asStateFlow()

    private val _imageQueue = MutableStateFlow<List<QueuedPhotoItem>>(emptyList())
    val imageQueue: StateFlow<List<QueuedPhotoItem>> = _imageQueue.asStateFlow()

    val showPhotoQueueDialog: StateFlow<Boolean> = savedStateHandle.getStateFlow(KEY_SHOW_PHOTO_QUEUE, false)

    private val _processing = MutableStateFlow(ProcessingStatus())
    val processing: StateFlow<ProcessingStatus> = _processing.asStateFlow()

    private val _installedEngines = MutableStateFlow<List<TtsEngineInfo>>(emptyList())
    val installedEngines: StateFlow<List<TtsEngineInfo>> = _installedEngines.asStateFlow()

    private val _availableVoices = MutableStateFlow<List<TtsVoiceInfo>>(emptyList())
    val availableVoices: StateFlow<List<TtsVoiceInfo>> = _availableVoices.asStateFlow()

    private val _ttsLanguageStatus = MutableStateFlow<TtsLanguageStatus?>(null)
    val ttsLanguageStatus: StateFlow<TtsLanguageStatus?> = _ttsLanguageStatus.asStateFlow()

    private val _voicePreferences = MutableStateFlow<List<VoicePreference>>(emptyList())
    val voicePreferences: StateFlow<List<VoicePreference>> = _voicePreferences.asStateFlow()

    private val _showMissingOcrAlert = MutableStateFlow(false)
    val showMissingOcrAlert: StateFlow<Boolean> = _showMissingOcrAlert.asStateFlow()

    private var activeImportJob: Job? = null
    private var translationJob: Job? = null
    private var exportJob: Job? = null

    init {
        viewModelScope.launch {
            repository.refreshLibrary()
            _voicePreferences.value = repository.getAllVoicePreferences()
        }
        viewModelScope.launch(Dispatchers.IO) {
            UriFileResolver.cleanupStaleCacheFiles(appContext)
        }
    }

    private fun currentStrings() =
        if (preferences.value.appLanguage == "ar") ArabicAppStrings else EnglishAppStrings

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setShowPhotoQueueDialog(visible: Boolean) {
        savedStateHandle[KEY_SHOW_PHOTO_QUEUE] = visible
    }

    fun prepareCameraOutputUri(): Uri {
        val dir = File(appContext.cacheDir, "camera").apply { mkdirs() }
        val photoFile = File(dir, "cam_${System.currentTimeMillis()}.jpg")
        savedStateHandle[KEY_CAMERA_PHOTO_PATH] = photoFile.absolutePath
        return FileProvider.getUriForFile(appContext, "${appContext.packageName}.fileprovider", photoFile)
    }

    fun onCameraResult(success: Boolean) {
        val path = savedStateHandle.get<String>(KEY_CAMERA_PHOTO_PATH)
        savedStateHandle[KEY_CAMERA_PHOTO_PATH] = null
        val file = path?.let { File(it) }
        if (success && file != null && file.exists()) {
            addImageFiles(listOf(file))
            setShowPhotoQueueDialog(true)
        } else {
            runCatching { file?.delete() }
        }
    }

    fun updatePreferences(transform: (AppPreferences) -> AppPreferences) {
        viewModelScope.launch {
            prefsRepo.update(transform)
        }
    }

    fun showToast(message: String) {
        Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show()
    }

    fun consumeReaderNavigation() = playback.consumeReaderNavigation()
    fun dismissMissingOcrAlert() {
        _showMissingOcrAlert.value = false
    }

    fun dismissCompletedDialog() = playback.dismissCompletedDialog()
    fun restartBookFromBeginning() = playback.restartBookFromBeginning()

    // region Ingestion & Extraction

    fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val action = intent.action ?: return
        viewModelScope.launch {
            // Wait for initial DataStore emission so OCR key and auto-read preferences are loaded
            container.preferencesReady.await()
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
                        setShowPhotoQueueDialog(true)
                    }
                }
            }
        }
    }

    fun importFromUri(uri: Uri, mimeHint: String? = null) {
        activeImportJob?.cancel()
        activeImportJob = viewModelScope.launch {
            container.preferencesReady.await()
            val resolved = UriFileResolver.copyUriToCache(appContext, uri, mimeHint)
                .getOrElse {
                    showToast(it.message ?: "Failed to read file")
                    return@launch
                }

            when (resolved.sourceType) {
                SourceType.PDF -> inspectAndPromptPdf(resolved.file, resolved.displayName, password = null)
                SourceType.IMAGE -> {
                    addImageFiles(listOf(resolved.file))
                    setShowPhotoQueueDialog(true)
                }
                SourceType.ZIP -> {
                    _processing.value = ProcessingStatus(isActive = true, title = resolved.displayName)
                    val res = ZipArchiveHandler.importAudiobookZip(repository, resolved.file, resolved.displayName)
                    _processing.value = ProcessingStatus()
                    res.onSuccess { imported ->
                        if (imported.metadataCorrupted) {
                            showToast(currentStrings().metadataCorruptedWarning)
                        }
                        openReader(imported.audiobook.id, autoPlay = preferences.value.readAutomatically)
                    }.onFailure { err ->
                        if (err !is CancellationException) {
                            showToast(err.message ?: "Invalid ZIP archive")
                        }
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
        activeImportJob?.cancel()

        activeImportJob = viewModelScope.launch {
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
            var languageResolved = false
            val res = pdfExtractor.extractPages(
                pdfFile = savedPdf,
                password = pending.password,
                fromPage = fromPage,
                toPage = toPage,
                includePageNumber = includePageNumber,
                onMissingOcrConfig = { _showMissingOcrAlert.value = true }
            ) { outputPage, total, text ->
                if (!languageResolved && text.count { it.isLetter() } >= 12) {
                    val detected = LanguageHelper.identifyLanguage(text)
                    repository.updateLanguage(book.id, detected, userSelected = false)
                    languageResolved = true
                }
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
                repository.refreshLibrary()
                if (preferences.value.processCompleteSound) {
                    soundCuePlayer.playProcessComplete()
                }
                if (!openedReader) {
                    openReader(book.id, autoPlay = preferences.value.readAutomatically)
                } else if (readerState.value.book?.id == book.id) {
                    playback.refreshActiveReaderPages()
                }
            }.onFailure { err ->
                repository.refreshLibrary()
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
        val shouldRefreshLibrary = outputPage == 1 || outputPage == totalPages || outputPage % 15 == 0
        repository.updatePageCountAndPartial(
            audioId = bookId,
            pageCount = outputPage,
            isPartial = outputPage < totalPages,
            refreshLibraryNow = shouldRefreshLibrary
        )
        _processing.update { it.copy(currentPage = outputPage, totalPages = totalPages) }

        if (!alreadyOpened && outputPage == 1) {
            openReader(bookId, autoPlay = preferences.value.readAutomatically)
            return true
        }

        if (preferences.value.processingSound) soundCuePlayer.playProcessingTick()
        if (preferences.value.pageProcessingVoiceUpdate && !readerState.value.isPlaying) {
            ttsManager.speakQueuedAnnouncement(
                if (preferences.value.appLanguage == "ar") "صفحة $outputPage" else "Page $outputPage",
                preferences.value.appLanguage
            )
        }
        if (readerState.value.book?.id == bookId) {
            val bookSnapshot = repository.audiobooks.value.firstOrNull { it.id == bookId }
            playback.appendOrUpdateExtractedPage(bookSnapshot, outputPage, text)
        }
        return alreadyOpened
    }

    fun resumePartialProcessing(audioId: Long, onCompleted: (() -> Unit)? = null) {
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
                if (readerState.value.book?.id == audioId) playback.refreshActiveReaderPages()
                onCompleted?.invoke()
            }
            return
        }

        activeImportJob?.cancel()
        activeImportJob = viewModelScope.launch {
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
                repository.refreshLibrary()
                if (preferences.value.processCompleteSound) soundCuePlayer.playProcessComplete()
                if (readerState.value.book?.id == audioId) {
                    playback.refreshActiveReaderPages()
                }
                onCompleted?.invoke()
            }.onFailure { err ->
                repository.refreshLibrary()
                if (err !is CancellationException) {
                    showToast(err.message ?: "Could not resume PDF extraction")
                }
            }
        }
    }

    fun cancelOngoingProcessing() {
        activeImportJob?.cancel()
        translationJob?.cancel()
        exportJob?.cancel()
        playback.setSynthesizingExport(false)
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
                SourceType.HTML -> {
                    val (_, htmlPages) = TextAndWebExtractor.extractHtmlFile(file)
                    htmlPages
                }
                else -> TextAndWebExtractor.extractTextFile(file)
            }
        }
        result.onSuccess { pageList ->
            finalizeAndOpenBook(displayName, type, pageList)
        }.onFailure { err ->
            if (err is CancellationException) throw err
            _processing.value = ProcessingStatus()
            showToast(err.message ?: "Failed to extract document")
        }
    }

    fun importWebUrl(rawUrl: String) {
        activeImportJob?.cancel()
        activeImportJob = viewModelScope.launch {
            container.preferencesReady.await()
            _processing.value = ProcessingStatus(isActive = true, title = rawUrl)
            val result = TextAndWebExtractor.extractFromUrl(rawUrl)
            result.onSuccess { (title, pages) ->
                finalizeAndOpenBook(title, SourceType.URL, pages)
            }.onFailure { err ->
                if (err is CancellationException) throw err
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
        _imageQueue.update { current -> current + files.map { QueuedPhotoItem(file = it) } }
    }

    fun updateQueuedImage(index: Int, transform: (QueuedPhotoItem) -> QueuedPhotoItem) {
        _imageQueue.update { list ->
            list.mapIndexed { idx, item -> if (idx == index) transform(item) else item }
        }
    }

    fun removeQueuedImage(index: Int) {
        _imageQueue.update { list -> list.filterIndexed { i, _ -> i != index } }
    }

    fun clearImageQueue() {
        _imageQueue.value = emptyList()
    }

    fun processQueuedImages(bookTitle: String) {
        viewModelScope.launch {
            container.preferencesReady.await()
            val images = _imageQueue.value
            if (images.isEmpty()) return@launch
            if (!ocrEngine.isConfigured) {
                _showMissingOcrAlert.value = true
                return@launch
            }
            _imageQueue.value = emptyList()
            setShowPhotoQueueDialog(false)
            activeImportJob?.cancel()
            activeImportJob = viewModelScope.launch {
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
                var languageResolved = false
                try {
                    images.forEachIndexed { idx, photoItem ->
                        val pageNum = idx + 1
                        val jpegBytes = ImageProcessor.prepareJpegBytesForOcr(photoItem)
                        val extracted = ocrEngine.extractText(jpegBytes, "image/jpeg")
                            .getOrElse { err ->
                                if (err is OcrNotConfiguredException) throw err
                                ""
                            }
                        repository.savePageText(book.id, book.dirPath, pageNum, extracted)
                        repository.updatePageCountAndPartial(
                            book.id,
                            pageNum,
                            isPartial = false,
                            refreshLibraryNow = pageNum == 1 || pageNum == images.size
                        )
                        _processing.update { it.copy(currentPage = pageNum) }
                        if (!languageResolved && extracted.count { it.isLetter() } >= 12) {
                            val detected = LanguageHelper.identifyLanguage(extracted)
                            repository.updateLanguage(book.id, detected, userSelected = false)
                            languageResolved = true
                        }
                        if (pageNum == 1) {
                            opened = true
                            openReader(book.id, autoPlay = preferences.value.readAutomatically)
                        } else if (readerState.value.book?.id == book.id) {
                            val updatedBook = repository.audiobooks.value.firstOrNull { it.id == book.id }
                            playback.appendOrUpdateExtractedPage(updatedBook, pageNum, extracted)
                        }
                    }
                    repository.refreshLibrary()
                    if (preferences.value.processCompleteSound) soundCuePlayer.playProcessComplete()
                    if (!opened) openReader(book.id, autoPlay = false)
                } catch (t: Throwable) {
                    if (t is CancellationException) throw t
                    showToast(t.message ?: "Image OCR failed")
                } finally {
                    _processing.value = ProcessingStatus()
                }
            }
        }
    }

    private suspend fun finalizeAndOpenBook(title: String, type: SourceType, pages: List<String>) {
        val safePages = pages.ifEmpty { listOf("") }
        val uniqueName = repository.getUniqueSuggestedName(title)
        val nonBlankSample = safePages.firstOrNull { it.isNotBlank() }.orEmpty()
        val detectedLang = LanguageHelper.identifyLanguage(nonBlankSample)
        val book = repository.createAudiobookShell(uniqueName, type, languageCode = detectedLang)
        safePages.forEachIndexed { idx, content ->
            repository.savePageText(book.id, book.dirPath, idx + 1, content)
        }
        repository.updatePageCountAndPartial(book.id, safePages.size, isPartial = false)
        val totalWords = safePages.sumOf { TextSplitter.splitWords(it).size }
        val initialTimeLeft = playback.formatMinutesOrSeconds(
            ((totalWords / ((150.0 / 60.0) * preferences.value.speechRate.coerceAtLeast(0.4f))).toLong())
        )
        repository.updateProgress(book.id, 1, 0, initialTimeLeft)
        _processing.value = ProcessingStatus()
        if (preferences.value.processCompleteSound) soundCuePlayer.playProcessComplete()
        openReader(book.id, autoPlay = preferences.value.readAutomatically)
    }

    // endregion

    // region Reader Delegation

    fun openReader(audioId: Long, autoPlay: Boolean = false) = playback.openReader(audioId, autoPlay)
    fun togglePlayPause() = playback.togglePlayPause()
    fun pausePlayback() = playback.pausePlayback()
    fun replayCurrentUnit() = playback.replayCurrentUnit()
    fun nextUnit() = playback.nextUnit()
    fun previousUnit() = playback.previousUnit()
    fun jumpToUnit(unitIndex: Int) = playback.jumpToUnit(unitIndex)
    fun stepForwardChunk() = playback.stepForwardChunk()
    fun stepBackwardChunk() = playback.stepBackwardChunk()
    fun goToPage(pageNumber: Int, keepPlaying: Boolean = readerState.value.isPlaying) =
        playback.goToPage(pageNumber, keepPlaying)

    fun setReadingNavMode(mode: ReadingNavMode) {
        viewModelScope.launch {
            prefsRepo.update { it.copy(readingNavMode = mode) }
            playback.setReadingNavMode(mode)
        }
    }

    fun setBookLanguage(langCode: String) = playback.setBookLanguage(langCode)
    fun addCurrentBookmark() = playback.addCurrentBookmark()
    fun jumpToBookmark(bookmark: Bookmark) = playback.jumpToBookmark(bookmark)
    fun deleteBookmark(bookmarkId: Long) = playback.deleteBookmark(bookmarkId)
    fun addSkipRule(pattern: String, isRegex: Boolean = false) = playback.addSkipRule(pattern, isRegex)
    fun deleteSkipRule(skipId: Long) = playback.deleteSkipRule(skipId)
    fun saveTextNotes(notes: String) = playback.saveTextNotes(notes)
    fun startVoiceNoteRecording(): Boolean = playback.startVoiceNoteRecording()
    fun stopAndSaveVoiceNote(title: String): Result<Unit> = playback.stopAndSaveVoiceNote(title)
    fun cancelActiveVoiceNoteInteraction() = playback.cancelActiveVoiceNoteInteraction()
    fun togglePlayVoiceNote(note: VoiceNote) = playback.togglePlayVoiceNote(note)
    fun deleteVoiceNote(note: VoiceNote) = playback.deleteVoiceNote(note)
    fun searchInBook(query: String, fromPage: Int, toPage: Int) = playback.searchInBook(query, fromPage, toPage)
    fun jumpToSearchMatch(match: SearchMatch) = playback.jumpToSearchMatch(match)
    fun saveEditedCurrentPage(newText: String) = playback.saveEditedCurrentPage(newText)
    fun computeStats(): AudiobookStats = playback.computeStats()

    fun shareVoiceNote(note: VoiceNote) {
        shareFileUri(File(note.filePath), "audio/mp4")
    }

    fun sharePlainTextRange(book: Audiobook?, fromPage: Int, toPage: Int) {
        val targetBook = book ?: readerState.value.book ?: return
        viewModelScope.launch {
            val pages = if (readerState.value.book?.id == targetBook.id && readerState.value.pages.isNotEmpty()) {
                readerState.value.pages
            } else {
                repository.loadPages(targetBook.id)
            }
            val selected = pages.filter { it.pageNumber in fromPage..toPage }
            if (selected.isEmpty()) return@launch
            val content = selected.joinToString("\n\n") { it.text }
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, targetBook.name)
                putExtra(Intent.EXTRA_TEXT, content)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching {
                appContext.startActivity(
                    Intent.createChooser(intent, targetBook.name).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
            }.onFailure {
                showToast("Unable to share text")
            }
        }
    }

    fun copyRangeToClipboard(fromPage: Int, toPage: Int): Boolean {
        val pages = readerState.value.pages.filter { it.pageNumber in fromPage..toPage }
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

    fun translateActiveAudiobook(fromLang: String, toLang: String, fromPage: Int, toPage: Int) {
        val state = readerState.value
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
                if (err !is CancellationException) {
                    showToast(err.message ?: "Translation failed")
                }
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
            playback.setSynthesizingExport(isAudio)
            if (isAudio) {
                val rangeTotal = pages.count { it.pageNumber in fromPage..toPage }.coerceAtLeast(1)
                _processing.value = ProcessingStatus(
                    isActive = true,
                    bookId = audiobook.id,
                    title = audiobook.name,
                    currentPage = 0,
                    totalPages = rangeTotal,
                    isExportingAudio = true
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
            playback.setSynthesizingExport(false)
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

    fun deleteAudiobook(audioId: Long) {
        viewModelScope.launch {
            playback.onBookDeleted(audioId)
            repository.deleteAudiobook(audioId)
        }
    }

    fun renameAudiobook(audioId: Long, newName: String) {
        viewModelScope.launch {
            repository.renameAudiobook(audioId, newName).onSuccess { updated ->
                playback.onBookRenamed(updated)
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
            _ttsLanguageStatus.value = ttsManager.checkLanguageAvailability(enginePackage, langCode)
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
        activeImportJob?.cancel()
        translationJob?.cancel()
        exportJob?.cancel()
        playback.cancelActiveVoiceNoteInteraction()
        super.onCleared()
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

    companion object {
        private const val KEY_CAMERA_PHOTO_PATH = "camera_photo_path"
        private const val KEY_SHOW_PHOTO_QUEUE = "show_photo_queue"
    }
}
