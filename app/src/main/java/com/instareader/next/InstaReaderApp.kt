package com.instareader.next

import android.app.Application
import com.instareader.next.ai.AiModelFetcher
import com.instareader.next.ai.AiProviderRepository
import com.instareader.next.ai.AiProvidersState
import com.instareader.next.data.WorkCoordinator
import com.instareader.next.data.local.AudiobookRepository
import com.instareader.next.data.local.PreferencesRepository
import com.instareader.next.data.model.AppPreferences
import com.instareader.next.tts.ReaderPlaybackController
import com.instareader.next.tts.SoundCuePlayer
import com.instareader.next.tts.TtsEngineManager
import com.instareader.next.tts.VoiceNoteManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Application-scoped dependency container ensuring foreground TTS playback, notification actions,
 * encrypted AI provider configs, DataStore preferences, and heavy OCR/export tasks survive Activity
 * destruction on real Android devices.
 */
class AppContainer(application: Application) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val repository = AudiobookRepository(application)
    val preferencesRepository = PreferencesRepository(application)
    val aiProviderRepository = AiProviderRepository(application)
    val aiModelFetcher = AiModelFetcher()
    val ttsManager = TtsEngineManager(application)
    val soundCuePlayer = SoundCuePlayer()
    val voiceNoteManager = VoiceNoteManager(application)

    val preferencesReady = CompletableDeferred<AppPreferences>()
    val preferences: StateFlow<AppPreferences> = preferencesRepository.preferencesFlow.stateIn(
        scope = appScope,
        started = SharingStarted.Eagerly,
        initialValue = AppPreferences()
    )

    val aiProvidersState: StateFlow<AiProvidersState> = aiProviderRepository.stateFlow.stateIn(
        scope = appScope,
        started = SharingStarted.Eagerly,
        initialValue = AiProvidersState()
    )

    val playbackController = ReaderPlaybackController(
        appContext = application.applicationContext,
        appScope = appScope,
        repository = repository,
        ttsManager = ttsManager,
        soundCuePlayer = soundCuePlayer,
        voiceNoteManager = voiceNoteManager,
        prefsProvider = { preferences.value }
    )

    val workCoordinator = WorkCoordinator(
        appContext = application.applicationContext,
        appScope = appScope,
        repository = repository,
        ttsManager = ttsManager,
        soundCuePlayer = soundCuePlayer,
        playback = playbackController,
        preferencesReady = preferencesReady,
        prefsProvider = { preferences.value },
        activeProviderGetter = { aiProvidersState.value.activeProvider }
    )

    init {
        appScope.launch {
            val first = preferencesRepository.preferencesFlow.first()
            aiProviderRepository.migrateLegacyGeminiIfNeeded(
                legacyApiKey = first.geminiApiKey,
                legacyModel = first.geminiModel
            )
            // Ensure initial AI providers state is also loaded before preferencesReady completes OCR paths
            aiProviderRepository.stateFlow.first()
            preferencesReady.complete(first)
        }
    }
}

class InstaReaderApp : Application() {
    val container: AppContainer by lazy { AppContainer(this) }
}
