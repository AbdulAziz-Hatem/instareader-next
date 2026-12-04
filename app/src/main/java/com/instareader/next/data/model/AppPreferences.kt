package com.instareader.next.data.model

/**
 * User preferences persisted via DataStore.
 */
data class AppPreferences(
    val darkTheme: Boolean = false,
    val appLanguage: String = "ar",
    val readWithTalkback: Boolean = false,
    val readOnScreenTurnedOff: Boolean = true,
    val readAutomatically: Boolean = true,
    val processingSound: Boolean = true,
    val pageProcessingVoiceUpdate: Boolean = true,
    val pageTurnSound: Boolean = true,
    val processCompleteSound: Boolean = true,
    val speechRate: Float = 1.0f,
    val pitch: Float = 1.0f,
    val fontSizeSp: Float = 20f,
    val readingNavMode: ReadingNavMode = ReadingNavMode.PARAGRAPH,
    val geminiApiKey: String = "",
    val geminiModel: String = "gemini-2.5-flash",
    val volumeKeySeek: Boolean = false
)
