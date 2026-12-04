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
import com.instareader.next.ai.AiFetchResult
import com.instareader.next.ai.AiProviderConfig
import com.instareader.next.ai.AiProvidersState
import com.instareader.next.data.model.AppPreferences
import com.instareader.next.data.model.Audiobook
import com.instareader.next.data.model.AudiobookStats
import com.instareader.next.data.model.Bookmark
import com.instareader.next.data.model.PartiallyProcessedAudio
import com.instareader.next.data.model.ReadingNavMode
import com.instareader.next.data.model.SearchMatch
import com.instareader.next.data.model.VoiceNote
import com.instareader.next.data.model.VoicePreference
import com.instareader.next.export.ExportFormat
import com.instareader.next.export.ExportOutput
import com.instareader.next.extraction.QueuedPhotoItem
import com.instareader.next.extraction.TextAndWebExtractor
import com.instareader.next.extraction.UriFileResolver
import com.instareader.next.tts.TtsEngineInfo
import com.instareader.next.tts.TtsLanguageStatus
import com.instareader.next.tts.TtsVoiceInfo
import com.instareader.next.ui.strings.ArabicAppStrings
import com.instareader.next.ui.strings.EnglishAppStrings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

class InstaReaderViewModel(
    application: Application,
    private val savedStateHandle: SavedStateHandle
) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val container = (application as InstaReaderApp).container
    val repository = container.repository
    private val prefsRepo = container.preferencesRepository
    private val aiRepo = container.aiProviderRepository
    private val modelFetcher = container.aiModelFetcher
    private val ttsManager = container.ttsManager
    private val work = container.workCoordinator
    val playback = container.playbackController

    val preferences: StateFlow<AppPreferences> = container.preferences
    val aiProvidersState: StateFlow<AiProvidersState> = container.aiProvidersState
    val audiobooks: StateFlow<List<Audiobook>> = repository.audiobooks
    val partialStates: StateFlow<Map<Long, PartiallyProcessedAudio>> = repository.partialStates
    val readerState: StateFlow<ReaderUiState> = playback.readerState

    val processing: StateFlow<ProcessingStatus> = work.processing
    val pendingPassword: StateFlow<PendingPdfPassword?> = work.pendingPassword
    val pendingPdfRange: StateFlow<PendingPdfRange?> = work.pendingPdfRange
    val showMissingOcrAlert: StateFlow<Boolean> = work.showMissingOcrAlert
    val ocrErrorNotice: StateFlow<String?> = work.ocrErrorNotice

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _imageQueue = MutableStateFlow<List<QueuedPhotoItem>>(emptyList())
    val imageQueue: StateFlow<List<QueuedPhotoItem>> = _imageQueue.asStateFlow()

    val showPhotoQueueDialog: StateFlow<Boolean> = savedStateHandle.getStateFlow(KEY_SHOW_PHOTO_QUEUE, false)

    private val _installedEngines = MutableStateFlow<List<TtsEngineInfo>>(emptyList())
    val installedEngines: StateFlow<List<TtsEngineInfo>> = _installedEngines.asStateFlow()

    private val _availableVoices = MutableStateFlow<List<TtsVoiceInfo>>(emptyList())
    val availableVoices: StateFlow<List<TtsVoiceInfo>> = _availableVoices.asStateFlow()

    private val _ttsLanguageStatus = MutableStateFlow<TtsLanguageStatus?>(null)
    val ttsLanguageStatus: StateFlow<TtsLanguageStatus?> = _ttsLanguageStatus.asStateFlow()

    private val _voicePreferences = MutableStateFlow<List<VoicePreference>>(emptyList())
    val voicePreferences: StateFlow<List<VoicePreference>> = _voicePreferences.asStateFlow()

    private val _isFetchingModels = MutableStateFlow(false)
    val isFetchingModels: StateFlow<Boolean> = _isFetchingModels.asStateFlow()

    private val _modelFetchStatus = MutableStateFlow<Pair<String, Boolean>?>(null)
    val modelFetchStatus: StateFlow<Pair<String, Boolean>?> = _modelFetchStatus.asStateFlow()

    private var voiceLoadJob: Job? = null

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
        container.appScope.launch {
            prefsRepo.update(transform)
        }
    }

    fun showToast(message: String) {
        Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show()
    }

    fun consumeReaderNavigation() = playback.consumeReaderNavigation()
    fun dismissMissingOcrAlert() = work.dismissMissingOcrAlert()
    fun dismissOcrErrorNotice() = work.dismissOcrErrorNotice()
    fun dismissCompletedDialog() = playback.dismissCompletedDialog()
    fun restartBookFromBeginning() = playback.restartBookFromBeginning()

    // region AI Providers

    fun setActiveAiProvider(providerId: String) {
        container.appScope.launch {
            aiRepo.setActiveProvider(providerId)
            _modelFetchStatus.value = null
        }
    }

    fun selectAiModel(providerId: String, modelId: String) {
        container.appScope.launch {
            aiRepo.setProviderModel(providerId, modelId)
        }
    }

    fun saveAiProvider(config: AiProviderConfig, fetchAfterSave: Boolean = true) {
        container.appScope.launch {
            aiRepo.upsertProvider(config, setActive = true)
            showToast(currentStrings().providerSavedMsg)
            if (fetchAfterSave) {
                fetchModelsForProvider(config)
            }
        }
    }

    fun deleteAiProvider(providerId: String) {
        container.appScope.launch {
            aiRepo.deleteProvider(providerId)
            _modelFetchStatus.value = null
        }
    }

    fun clearModelFetchStatus() {
        _modelFetchStatus.value = null
    }

    fun fetchModelsForProvider(config: AiProviderConfig) {
        container.appScope.launch {
            _isFetchingModels.value = true
            _modelFetchStatus.value = null
            when (val res = modelFetcher.fetchModels(config)) {
                is AiFetchResult.Success -> {
                    aiRepo.upsertProvider(config, setActive = true)
                    aiRepo.updateCachedModels(config.id, res.models)
                    val s = currentStrings()
                    val msg = if (res.models.isEmpty()) s.modelsFetchEmpty else s.modelsFetchSuccess(res.models.size)
                    _modelFetchStatus.value = msg to false
                }
                is AiFetchResult.HttpError -> {
                    _modelFetchStatus.value = "HTTP ${res.code}: ${res.detail}" to true
                }
                is AiFetchResult.ValidationError -> {
                    _modelFetchStatus.value = res.detail to true
                }
                is AiFetchResult.NetworkError -> {
                    _modelFetchStatus.value = res.detail to true
                }
            }
            _isFetchingModels.value = false
        }
    }

    // endregion

    // region Ingestion Delegation

    fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val action = intent.action ?: return
        container.appScope.launch {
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
        work.importFromUri(uri, mimeHint) { imageFile ->
            addImageFiles(listOf(imageFile))
            setShowPhotoQueueDialog(true)
        }
    }

    fun submitPdfPassword(password: String) = work.submitPdfPassword(password)
    fun dismissPdfPassword() = work.dismissPdfPassword()
    fun dismissPdfRange() = work.dismissPdfRange()

    fun startPdfExtraction(
        fromPage: Int,
        toPage: Int,
        includePageNumber: Boolean,
        customTitle: String? = null
    ) = work.startPdfExtraction(fromPage, toPage, includePageNumber, customTitle)

    fun resumePartialProcessing(audioId: Long, onCompleted: (() -> Unit)? = null) =
        work.resumePartialProcessing(audioId, onCompleted)

    fun cancelOngoingProcessing() = work.cancelOngoingProcessing()

    fun importWebUrl(rawUrl: String, customTitle: String = "") = work.importWebUrl(rawUrl, customTitle)
    fun importPlainText(title: String, text: String) = work.importPlainText(title, text)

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
        val snapshot = _imageQueue.value
        work.processQueuedImages(snapshot, bookTitle) {
            _imageQueue.value = emptyList()
            setShowPhotoQueueDialog(false)
        }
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
    fun setSleepTimerMinutes(minutes: Int?) = playback.setSleepTimerMinutes(minutes)
    fun goToPage(pageNumber: Int, keepPlaying: Boolean = readerState.value.isPlaying) =
        playback.goToPage(pageNumber, keepPlaying)

    fun setReadingNavMode(mode: ReadingNavMode) {
        container.appScope.launch {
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
    fun stopRecordingForReview() = playback.stopRecordingForReview()
    fun discardPendingVoiceRecording() = playback.discardPendingVoiceRecording()
    fun commitPendingVoiceRecording(title: String) = playback.commitPendingVoiceRecording(title)
    fun togglePlayPendingVoicePreview() = playback.togglePlayPendingVoicePreview()
    fun renameVoiceNote(note: VoiceNote, newTitle: String) = playback.renameVoiceNote(note, newTitle)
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

    fun shareAppDownloadLink() {
        val s = currentStrings()
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, s.appName)
            putExtra(Intent.EXTRA_TEXT, s.shareAppMessage)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            appContext.startActivity(
                Intent.createChooser(intent, s.shareAppAction).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        }
    }

    fun sharePlainTextRange(book: Audiobook?, fromPage: Int, toPage: Int, includePageNumber: Boolean) {
        val targetBook = book ?: readerState.value.book ?: return
        container.appScope.launch {
            val pages = if (readerState.value.book?.id == targetBook.id && readerState.value.pages.isNotEmpty()) {
                readerState.value.pages
            } else {
                repository.loadPages(targetBook.id)
            }
            val selected = pages.filter { it.pageNumber in fromPage..toPage }
            if (selected.isEmpty()) return@launch
            val content = selected.joinToString("\n\n") { page ->
                if (includePageNumber) "--- ${page.pageNumber} ---\n${page.text}" else page.text
            }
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

    fun copyRangeToClipboard(fromPage: Int, toPage: Int, includePageNumber: Boolean): Boolean {
        val pages = readerState.value.pages.filter { it.pageNumber in fromPage..toPage }
        if (pages.isEmpty()) return false
        val combined = pages.joinToString("\n\n") { page ->
            if (includePageNumber) "--- ${page.pageNumber} ---\n${page.text}" else page.text
        }
        val cm = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("InstaReader Next", combined))
        return true
    }

    fun readClipboardText(): String {
        val cm = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        return cm.primaryClip?.getItemAt(0)?.coerceToText(appContext)?.toString().orEmpty()
    }

    fun translateActiveAudiobook(fromLang: String, toLang: String, fromPage: Int, toPage: Int) =
        work.translateActiveAudiobook(fromLang, toLang, fromPage, toPage)

    fun exportAudiobook(
        audiobook: Audiobook,
        fromPage: Int,
        toPage: Int,
        format: ExportFormat,
        shareAfter: Boolean,
        includePageNumber: Boolean,
        onComplete: (Result<ExportOutput>) -> Unit
    ) {
        work.exportAudiobook(audiobook, fromPage, toPage, format, shareAfter, includePageNumber) { result ->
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
        container.appScope.launch {
            playback.onBookDeleted(audioId)
            repository.deleteAudiobook(audioId)
        }
    }

    fun renameAudiobook(audioId: Long, newName: String) {
        container.appScope.launch {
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
        voiceLoadJob?.cancel()
        voiceLoadJob = viewModelScope.launch {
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
        container.appScope.launch {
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

    fun deleteVoicePreference(langCode: String) {
        container.appScope.launch {
            repository.deleteVoicePreference(langCode)
            _voicePreferences.value = repository.getAllVoicePreferences()
            showToast(currentStrings().voiceResetToast)
        }
    }

    // endregion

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
