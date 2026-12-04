package com.instareader.next.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.instareader.next.ai.AiProviderConfig
import com.instareader.next.data.local.AudiobookRepository
import com.instareader.next.data.model.AppPreferences
import com.instareader.next.data.model.Audiobook
import com.instareader.next.data.model.PartiallyProcessedAudio
import com.instareader.next.data.model.SourceType
import com.instareader.next.export.AudiobookExporter
import com.instareader.next.export.ExportFormat
import com.instareader.next.export.ExportOutput
import com.instareader.next.extraction.EpubExtractor
import com.instareader.next.extraction.ImageProcessor
import com.instareader.next.extraction.MultiProviderVisionOcrEngine
import com.instareader.next.extraction.OcrNotConfiguredException
import com.instareader.next.extraction.OfficeExtractor
import com.instareader.next.extraction.PdfExtractor
import com.instareader.next.extraction.PdfInspectResult
import com.instareader.next.extraction.QueuedPhotoItem
import com.instareader.next.extraction.TextAndWebExtractor
import com.instareader.next.extraction.UriFileResolver
import com.instareader.next.extraction.ZipArchiveHandler
import com.instareader.next.tts.LanguageHelper
import com.instareader.next.tts.ReaderPlaybackController
import com.instareader.next.tts.SoundCuePlayer
import com.instareader.next.tts.TextSplitter
import com.instareader.next.tts.TtsEngineManager
import com.instareader.next.ui.PendingPdfPassword
import com.instareader.next.ui.PendingPdfRange
import com.instareader.next.ui.ProcessingStatus
import com.instareader.next.ui.strings.ArabicAppStrings
import com.instareader.next.ui.strings.EnglishAppStrings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

/**
 * Application-scoped coordinator for heavy long-running operations (PDF/EPUB/Office extraction,
 * vision OCR, translation, and WAV audio export) so tasks survive Activity/ViewModel recreation.
 */
class WorkCoordinator(
    private val appContext: Context,
    private val appScope: CoroutineScope,
    private val repository: AudiobookRepository,
    private val ttsManager: TtsEngineManager,
    private val soundCuePlayer: SoundCuePlayer,
    private val playback: ReaderPlaybackController,
    private val preferencesReady: CompletableDeferred<AppPreferences>,
    private val prefsProvider: () -> AppPreferences,
    activeProviderGetter: () -> AiProviderConfig?
) {
    private val ocrEngine = MultiProviderVisionOcrEngine(activeProvider = activeProviderGetter)
    private val pdfExtractor = PdfExtractor(appContext, ocrEngine)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _processing = MutableStateFlow(ProcessingStatus())
    val processing: StateFlow<ProcessingStatus> = _processing.asStateFlow()

    private val _pendingPassword = MutableStateFlow<PendingPdfPassword?>(null)
    val pendingPassword: StateFlow<PendingPdfPassword?> = _pendingPassword.asStateFlow()

    private val _pendingPdfRange = MutableStateFlow<PendingPdfRange?>(null)
    val pendingPdfRange: StateFlow<PendingPdfRange?> = _pendingPdfRange.asStateFlow()

    private val _showMissingOcrAlert = MutableStateFlow(false)
    val showMissingOcrAlert: StateFlow<Boolean> = _showMissingOcrAlert.asStateFlow()

    private val _ocrErrorNotice = MutableStateFlow<String?>(null)
    val ocrErrorNotice: StateFlow<String?> = _ocrErrorNotice.asStateFlow()

    private var activeImportJob: Job? = null
    private var translationJob: Job? = null
    private var exportJob: Job? = null

    private fun strings() = if (prefsProvider().appLanguage == "ar") ArabicAppStrings else EnglishAppStrings

    fun showToast(message: String) {
        mainHandler.post { Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show() }
    }

    fun dismissMissingOcrAlert() {
        _showMissingOcrAlert.value = false
    }

    fun dismissOcrErrorNotice() {
        _ocrErrorNotice.value = null
    }

    fun dismissPdfPassword() {
        _pendingPassword.value = null
    }

    fun dismissPdfRange() {
        _pendingPdfRange.value = null
    }

    fun cancelOngoingProcessing() {
        activeImportJob?.cancel()
        translationJob?.cancel()
        exportJob?.cancel()
        playback.setSynthesizingExport(false)
        _processing.value = ProcessingStatus()
    }

    fun importFromUri(
        uri: Uri,
        mimeHint: String? = null,
        onImageQueued: (File) -> Unit
    ) {
        activeImportJob?.cancel()
        activeImportJob = appScope.launch {
            preferencesReady.await()
            val resolved = UriFileResolver.copyUriToCache(appContext, uri, mimeHint)
                .getOrElse {
                    showToast(it.message ?: "Failed to read file")
                    return@launch
                }

            when (resolved.sourceType) {
                SourceType.PDF -> inspectAndPromptPdf(resolved.file, resolved.displayName, password = null)
                SourceType.IMAGE -> onImageQueued(resolved.file)
                SourceType.ZIP -> {
                    _processing.value = ProcessingStatus(isActive = true, title = resolved.displayName)
                    val res = ZipArchiveHandler.importAudiobookZip(repository, resolved.file, resolved.displayName)
                    _processing.value = ProcessingStatus()
                    res.onSuccess { imported ->
                        if (imported.metadataCorrupted) {
                            showToast(strings().metadataCorruptedWarning)
                        }
                        playback.openReader(imported.audiobook.id, autoPlay = prefsProvider().readAutomatically)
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
        appScope.launch {
            inspectAndPromptPdf(pending.file, pending.displayName, password)
        }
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

    fun startPdfExtraction(
        fromPage: Int,
        toPage: Int,
        includePageNumber: Boolean,
        customTitle: String? = null
    ) {
        val pending = _pendingPdfRange.value ?: return
        _pendingPdfRange.value = null
        activeImportJob?.cancel()

        activeImportJob = appScope.launch {
            val chosenName = customTitle?.trim()?.takeIf { it.isNotEmpty() }
                ?.let { repository.getUniqueSuggestedName(it) }
                ?: pending.displayName
            val book = repository.createAudiobookShell(
                name = chosenName,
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
                if (prefsProvider().processCompleteSound) {
                    soundCuePlayer.playProcessComplete()
                }
                if (!openedReader) {
                    playback.openReader(book.id, autoPlay = prefsProvider().readAutomatically)
                } else if (playback.readerState.value.book?.id == book.id) {
                    playback.refreshActiveReaderPages()
                }
            }.onFailure { err ->
                repository.refreshLibrary()
                if (err !is CancellationException) {
                    val msg = err.message ?: "PDF extraction stopped"
                    _ocrErrorNotice.value = strings().ocrErrorBannerPrefix(msg)
                    showToast(msg)
                }
            }
        }
    }

    fun resumePartialProcessing(audioId: Long, onCompleted: (() -> Unit)? = null) {
        val partial = repository.partialStates.value[audioId] ?: return
        val pdfFile = File(partial.filePath)
        if (!pdfFile.exists()) {
            showToast("Source PDF missing; please re-import file")
            return
        }
        val book = repository.audiobooks.value.firstOrNull { it.id == audioId } ?: return
        val parts = partial.range.split("-")
        val origFrom = parts.getOrNull(0)?.toIntOrNull() ?: 1
        val origTo = parts.getOrNull(1)?.toIntOrNull() ?: origFrom
        val nextOffset = book.pageCount
        val resumeFrom = origFrom + nextOffset
        if (resumeFrom > origTo) {
            appScope.launch {
                repository.updatePageCountAndPartial(audioId, book.pageCount, isPartial = false)
                if (playback.readerState.value.book?.id == audioId) playback.refreshActiveReaderPages()
                onCompleted?.invoke()
            }
            return
        }

        activeImportJob?.cancel()
        activeImportJob = appScope.launch {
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
                if (prefsProvider().processCompleteSound) soundCuePlayer.playProcessComplete()
                if (playback.readerState.value.book?.id == audioId) {
                    playback.refreshActiveReaderPages()
                }
                onCompleted?.invoke()
            }.onFailure { err ->
                repository.refreshLibrary()
                if (err !is CancellationException) {
                    val msg = err.message ?: "Could not resume PDF extraction"
                    _ocrErrorNotice.value = strings().ocrErrorBannerPrefix(msg)
                    showToast(msg)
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
            playback.openReader(bookId, autoPlay = prefsProvider().readAutomatically)
            return true
        }

        if (prefsProvider().processingSound) soundCuePlayer.playProcessingTick()
        if (prefsProvider().pageProcessingVoiceUpdate && !playback.readerState.value.isPlaying) {
            ttsManager.speakQueuedAnnouncement(
                if (prefsProvider().appLanguage == "ar") "صفحة $outputPage" else "Page $outputPage",
                prefsProvider().appLanguage
            )
        }
        if (playback.readerState.value.book?.id == bookId) {
            val bookSnapshot = repository.audiobooks.value.firstOrNull { it.id == bookId }
            playback.appendOrUpdateExtractedPage(bookSnapshot, outputPage, text)
        }
        return alreadyOpened
    }

    private suspend fun processNonPdfFile(file: File, displayName: String, type: SourceType) {
        _processing.value = ProcessingStatus(isActive = true, title = displayName)
        val result = runCatching {
            when (type) {
                SourceType.DOCX -> OfficeExtractor.extractDocx(file) to null
                SourceType.DOC -> OfficeExtractor.extractLegacyDoc(file) to null
                SourceType.PPTX -> OfficeExtractor.extractPptx(file) to null
                SourceType.PPT -> OfficeExtractor.extractLegacyPpt(file) to null
                SourceType.XLSX -> OfficeExtractor.extractXlsx(file) to null
                SourceType.XLS -> OfficeExtractor.extractLegacyXls(file) to null
                SourceType.EPUB -> {
                    val epub = EpubExtractor.extract(file, displayName)
                    epub.pages to epub.languageCode.takeIf { it.isNotBlank() }
                }
                SourceType.HTML -> {
                    val (_, htmlPages) = TextAndWebExtractor.extractHtmlFile(file)
                    htmlPages to null
                }
                else -> TextAndWebExtractor.extractTextFile(file) to null
            }
        }
        result.onSuccess { (pageList, langHint) ->
            finalizeAndOpenBook(displayName, type, pageList, preferredLanguage = langHint)
        }.onFailure { err ->
            if (err is CancellationException) throw err
            _processing.value = ProcessingStatus()
            showToast(err.message ?: "Failed to extract document")
        }
    }

    fun importWebUrl(rawUrl: String, customTitle: String = "") {
        activeImportJob?.cancel()
        activeImportJob = appScope.launch {
            preferencesReady.await()
            _processing.value = ProcessingStatus(isActive = true, title = rawUrl)
            val result = TextAndWebExtractor.extractFromUrl(rawUrl)
            result.onSuccess { (title, pages) ->
                val resolvedTitle = customTitle.trim().ifEmpty { title }
                finalizeAndOpenBook(resolvedTitle, SourceType.URL, pages)
            }.onFailure { err ->
                if (err is CancellationException) throw err
                _processing.value = ProcessingStatus()
                showToast(err.message ?: "Failed to fetch web page")
            }
        }
    }

    fun importPlainText(title: String, text: String) {
        if (text.isBlank()) return
        appScope.launch {
            preferencesReady.await()
            val pages = TextAndWebExtractor.paginateText(text)
            finalizeAndOpenBook(title.ifBlank { "Text Note" }, SourceType.PLAIN_TEXT, pages)
        }
    }

    fun processQueuedImages(images: List<QueuedPhotoItem>, bookTitle: String, onAccepted: () -> Unit) {
        appScope.launch {
            preferencesReady.await()
            if (images.isEmpty()) return@launch
            if (!ocrEngine.isConfigured) {
                _showMissingOcrAlert.value = true
                return@launch
            }
            onAccepted()
            activeImportJob?.cancel()
            activeImportJob = appScope.launch {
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
                            .getOrThrow()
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
                            playback.openReader(book.id, autoPlay = prefsProvider().readAutomatically)
                        } else if (playback.readerState.value.book?.id == book.id) {
                            val updatedBook = repository.audiobooks.value.firstOrNull { it.id == book.id }
                            playback.appendOrUpdateExtractedPage(updatedBook, pageNum, extracted)
                        }
                    }
                    repository.refreshLibrary()
                    if (prefsProvider().processCompleteSound) soundCuePlayer.playProcessComplete()
                    if (!opened) playback.openReader(book.id, autoPlay = false)
                } catch (t: Throwable) {
                    repository.refreshLibrary()
                    if (t is CancellationException) throw t
                    if (t is OcrNotConfiguredException) {
                        _showMissingOcrAlert.value = true
                    } else {
                        val msg = t.message ?: "Image OCR failed"
                        _ocrErrorNotice.value = strings().ocrErrorBannerPrefix(msg)
                        showToast(msg)
                    }
                } finally {
                    _processing.value = ProcessingStatus()
                }
            }
        }
    }

    fun translateActiveAudiobook(fromLang: String, toLang: String, fromPage: Int, toPage: Int) {
        val state = playback.readerState.value
        val sourceBook = state.book ?: return
        val selectedPages = state.pages.filter { it.pageNumber in fromPage..toPage }
        if (selectedPages.isEmpty()) return

        translationJob?.cancel()
        translationJob = appScope.launch {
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
                finalizeAndOpenBook("${sourceBook.name} ($toLang)", sourceBook.sourceType, translatedPages, preferredLanguage = toLang)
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
        includePageNumber: Boolean,
        onComplete: (Result<ExportOutput>) -> Unit
    ) {
        exportJob?.cancel()
        exportJob = appScope.launch {
            val pages = repository.loadPages(audiobook.id)
            val isAudio = format == ExportFormat.AUDIO
            playback.setSynthesizingExport(isAudio)
            val rangeTotal = pages.count { it.pageNumber in fromPage..toPage }.coerceAtLeast(1)
            _processing.value = ProcessingStatus(
                isActive = true,
                bookId = audiobook.id,
                title = audiobook.name,
                currentPage = 0,
                totalPages = rangeTotal,
                isExportingAudio = isAudio
            )
            val voicePref = if (isAudio) {
                repository.getVoicePreferenceResolved(audiobook.languageCode)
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
                includePageNumber = includePageNumber,
                ttsManager = if (isAudio) ttsManager else null,
                voicePreference = voicePref,
                speechRate = prefsProvider().speechRate,
                pitch = prefsProvider().pitch,
                onProgress = { cur, tot ->
                    _processing.update { it.copy(currentPage = cur, totalPages = tot) }
                }
            )
            playback.setSynthesizingExport(false)
            _processing.value = ProcessingStatus()
            onComplete(result)
        }
    }

    private suspend fun finalizeAndOpenBook(
        title: String,
        type: SourceType,
        pages: List<String>,
        preferredLanguage: String? = null
    ) {
        val safePages = pages.ifEmpty { listOf("") }
        val uniqueName = repository.getUniqueSuggestedName(title)
        val nonBlankSample = safePages.firstOrNull { it.isNotBlank() }.orEmpty()
        val detectedLang = preferredLanguage?.takeIf { it.isNotBlank() }
            ?: LanguageHelper.identifyLanguage(nonBlankSample)
        val book = repository.createAudiobookShell(uniqueName, type, languageCode = detectedLang)
        safePages.forEachIndexed { idx, content ->
            repository.savePageText(book.id, book.dirPath, idx + 1, content)
        }
        repository.updatePageCountAndPartial(book.id, safePages.size, isPartial = false)
        val totalWords = safePages.sumOf { TextSplitter.splitWords(it).size }
        val initialTimeLeft = playback.formatMinutesOrSeconds(
            ((totalWords / ((150.0 / 60.0) * prefsProvider().speechRate.coerceAtLeast(0.4f))).toLong())
        )
        repository.updateProgress(book.id, 1, 0, initialTimeLeft)
        _processing.value = ProcessingStatus()
        if (prefsProvider().processCompleteSound) soundCuePlayer.playProcessComplete()
        playback.openReader(book.id, autoPlay = prefsProvider().readAutomatically)
    }
}
