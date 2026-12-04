package com.instareader.next.tts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TtsEngineManagerTest {

    @Test
    fun friendlyEngineName_recognizesCommonBlindAccessibilityEngines() {
        assertEquals("Google TTS", TtsEngineManager.friendlyEngineName("com.google.android.tts", "Speech"))
        assertEquals("eSpeak NG TTS", TtsEngineManager.friendlyEngineName("com.reecedunn.espeak", "eSpeak"))
        assertEquals("Auto TTS", TtsEngineManager.friendlyEngineName(TtsEngineManager.AUTO_TTS_PACKAGE, "Auto"))
        assertEquals("Vocalizer / Eloquence TTS", TtsEngineManager.friendlyEngineName("es.codefactory.vocalizertts", "Vocalizer"))
        assertEquals("RHVoice", TtsEngineManager.friendlyEngineName("com.github.olga_yakovleva.rhvoice.android", "RHVoice"))
    }

    @Test
    fun sampleTextForLanguage_returnsLocalizedSamplesAndSimplifiesVoiceCodes() {
        assertTrue(TtsEngineManager.sampleTextForLanguage("ar-EG").contains("مرحباً"))
        assertTrue(TtsEngineManager.sampleTextForLanguage("fr-FR").contains("Bonjour"))
        assertTrue(TtsEngineManager.sampleTextForLanguage("tr").contains("Merhaba"))
        assertFalse(TtsEngineManager.sampleTextForLanguage("ja").contains("Hello"))

        assertEquals("ar-xa-x-arc", TtsEngineManager.simplifyVoiceCode("ar-xa-x-arc-local"))
        assertEquals("tpf", TtsEngineManager.simplifyVoiceCode("com.google.en-us.tpf-network"))
        assertTrue(LanguageHelper.isRtlLanguage("ar-SA"))
        assertTrue(LanguageHelper.isRtlLanguage("fa"))
        assertFalse(LanguageHelper.isRtlLanguage("en-US"))
    }
}
