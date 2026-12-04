package com.instareader.next

import android.app.Application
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
 * and DataStore preferences survive Activity destruction on real Android devices.
 */
class AppContainer(application: Application) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val repository = AudiobookRepository(application)
    val preferencesRepository = PreferencesRepository(application)
    val ttsManager = TtsEngineManager(application)
    val soundCuePlayer = SoundCuePlayer()
    val voiceNoteManager = VoiceNoteManager(application)

    val preferencesReady = CompletableDeferred<AppPreferences>()
    val preferences: StateFlow<AppPreferences> = preferencesRepository.preferencesFlow.stateIn(
        scope = appScope,
        started = SharingStarted.Eagerly,
        initialValue = AppPreferences()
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

    init {
        appScope.launch {
            val first = preferencesRepository.preferencesFlow.first()
            preferencesReady.complete(first)
        }
    }
}

class InstaReaderApp : Application() {
    val container: AppContainer by lazy { AppContainer(this) }
}
