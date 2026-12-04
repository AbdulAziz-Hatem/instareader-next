package com.instareader.next.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.instareader.next.data.model.AppPreferences
import com.instareader.next.data.model.ReadingNavMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "instareader_prefs")

/**
 * Persists user settings via Jetpack DataStore.
 */
class PreferencesRepository(private val context: Context) {

    private object Keys {
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val APP_LANGUAGE = stringPreferencesKey("app_language")
        val READ_WITH_TALKBACK = booleanPreferencesKey("read_with_talkback")
        val READ_ON_SCREEN_OFF = booleanPreferencesKey("read_on_screen_off")
        val READ_AUTOMATICALLY = booleanPreferencesKey("read_automatically")
        val PROCESSING_SOUND = booleanPreferencesKey("processing_sound")
        val PAGE_VOICE_UPDATE = booleanPreferencesKey("page_processing_voice_update")
        val PAGE_TURN_SOUND = booleanPreferencesKey("page_turn_sound")
        val PROCESS_COMPLETE_SOUND = booleanPreferencesKey("process_complete_sound")
        val SPEECH_RATE = floatPreferencesKey("speech_rate")
        val PITCH = floatPreferencesKey("pitch")
        val FONT_SIZE_SP = floatPreferencesKey("font_size_sp")
        val READING_NAV_MODE = stringPreferencesKey("reading_nav_mode")
        val GEMINI_API_KEY = stringPreferencesKey("gemini_api_key")
        val GEMINI_MODEL = stringPreferencesKey("gemini_model")
        val VOLUME_KEY_SEEK = booleanPreferencesKey("volume_key_seek")
    }

    val preferencesFlow: Flow<AppPreferences> = context.dataStore.data.map { it.toAppPreferences() }

    suspend fun update(transform: (AppPreferences) -> AppPreferences) {
        context.dataStore.edit { mutable ->
            val next = transform(mutable.toAppPreferences())
            mutable[Keys.DARK_THEME] = next.darkTheme
            mutable[Keys.APP_LANGUAGE] = next.appLanguage
            mutable[Keys.READ_WITH_TALKBACK] = next.readWithTalkback
            mutable[Keys.READ_ON_SCREEN_OFF] = next.readOnScreenTurnedOff
            mutable[Keys.READ_AUTOMATICALLY] = next.readAutomatically
            mutable[Keys.PROCESSING_SOUND] = next.processingSound
            mutable[Keys.PAGE_VOICE_UPDATE] = next.pageProcessingVoiceUpdate
            mutable[Keys.PAGE_TURN_SOUND] = next.pageTurnSound
            mutable[Keys.PROCESS_COMPLETE_SOUND] = next.processCompleteSound
            mutable[Keys.SPEECH_RATE] = next.speechRate.coerceIn(0.4f, 3.0f)
            mutable[Keys.PITCH] = next.pitch.coerceIn(0.5f, 2.0f)
            mutable[Keys.FONT_SIZE_SP] = next.fontSizeSp.coerceIn(14f, 38f)
            mutable[Keys.READING_NAV_MODE] = next.readingNavMode.key
            mutable[Keys.GEMINI_API_KEY] = next.geminiApiKey.trim()
            mutable[Keys.GEMINI_MODEL] = next.geminiModel.trim().ifEmpty { "gemini-2.5-flash" }
            mutable[Keys.VOLUME_KEY_SEEK] = next.volumeKeySeek
        }
    }

    private fun Preferences.toAppPreferences() = AppPreferences(
        darkTheme = this[Keys.DARK_THEME] ?: false,
        appLanguage = this[Keys.APP_LANGUAGE] ?: "ar",
        readWithTalkback = this[Keys.READ_WITH_TALKBACK] ?: false,
        readOnScreenTurnedOff = this[Keys.READ_ON_SCREEN_OFF] ?: true,
        readAutomatically = this[Keys.READ_AUTOMATICALLY] ?: true,
        processingSound = this[Keys.PROCESSING_SOUND] ?: true,
        pageProcessingVoiceUpdate = this[Keys.PAGE_VOICE_UPDATE] ?: true,
        pageTurnSound = this[Keys.PAGE_TURN_SOUND] ?: true,
        processCompleteSound = this[Keys.PROCESS_COMPLETE_SOUND] ?: true,
        speechRate = (this[Keys.SPEECH_RATE] ?: 1.0f).coerceIn(0.4f, 3.0f),
        pitch = (this[Keys.PITCH] ?: 1.0f).coerceIn(0.5f, 2.0f),
        fontSizeSp = (this[Keys.FONT_SIZE_SP] ?: 20f).coerceIn(14f, 38f),
        readingNavMode = ReadingNavMode.fromKey(this[Keys.READING_NAV_MODE]),
        geminiApiKey = this[Keys.GEMINI_API_KEY] ?: "",
        geminiModel = this[Keys.GEMINI_MODEL] ?: "gemini-2.5-flash",
        volumeKeySeek = this[Keys.VOLUME_KEY_SEEK] ?: false
    )
}
