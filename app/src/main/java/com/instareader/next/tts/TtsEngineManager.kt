package com.instareader.next.tts

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

data class TtsEngineInfo(
    val packageName: String,
    val label: String
)

data class TtsVoiceInfo(
    val name: String,
    val localeTag: String,
    val displayLabel: String,
    val requiresNetwork: Boolean
)

enum class TtsLanguageStatus {
    AVAILABLE,
    MISSING_DATA,
    NOT_SUPPORTED,
    INIT_FAILED
}

/**
 * Manages Android `TextToSpeech` lifecycle, engine discovery (Google TTS, eSpeak, Auto TTS,
 * Vocalizer, etc.), per-language voice selection, availability diagnostics, and utterance callbacks.
 *
 * Uses a dedicated `exportTts` instance for `synthesizeToFile` so interactive playback `stop()` calls
 * cannot cancel or wedge ongoing audio file synthesis.
 */
class TtsEngineManager(context: Context) {

    private val appContext = context.applicationContext
    private val initMutex = Mutex()
    private val exportMutex = Mutex()

    @Volatile
    private var tts: TextToSpeech? = null
    @Volatile
    private var activeEnginePackage: String? = null

    @Volatile
    private var exportTts: TextToSpeech? = null
    @Volatile
    private var exportEnginePackage: String? = null
    private val pendingExports = ConcurrentHashMap<String, (Boolean) -> Unit>()

    private val speechAudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    interface PlaybackListener {
        fun onUtteranceStart(utteranceId: String)
        fun onWordRange(utteranceId: String, startChar: Int, endChar: Int)
        fun onUtteranceDone(utteranceId: String)
        fun onUtteranceError(utteranceId: String)
    }

    var listener: PlaybackListener? = null

    suspend fun ensureInitialized(enginePackage: String? = null): TextToSpeech? =
        initMutex.withLock {
            withContext(Dispatchers.Main) {
                val targetPkg = enginePackage?.takeIf { it.isNotBlank() }
                if (tts != null && (targetPkg == null || targetPkg == activeEnginePackage)) {
                    return@withContext tts
                }
                shutdownPlaybackTts()
                val (created, resolvedPkg) = withTimeoutOrNull(TTS_INIT_TIMEOUT_MS) {
                    createAndInitTts(targetPkg, isExportChannel = false)
                } ?: (null to null)
                tts = created
                activeEnginePackage = resolvedPkg
                created
            }
        }

    private suspend fun ensureExportInitialized(enginePackage: String? = null): TextToSpeech? =
        withContext(Dispatchers.Main) {
            val targetPkg = enginePackage?.takeIf { it.isNotBlank() }
            if (exportTts != null && (targetPkg == null || targetPkg == exportEnginePackage)) {
                return@withContext exportTts
            }
            shutdownExportTts()
            val (created, resolvedPkg) = withTimeoutOrNull(TTS_INIT_TIMEOUT_MS) {
                createAndInitTts(targetPkg, isExportChannel = true)
            } ?: (null to null)
            exportTts = created
            exportEnginePackage = resolvedPkg
            created
        }

    private suspend fun createAndInitTts(
        targetPkg: String?,
        isExportChannel: Boolean
    ): Pair<TextToSpeech?, String?> = suspendCancellableCoroutine { cont ->
        var instance: TextToSpeech? = null
        val initListener = TextToSpeech.OnInitListener { status ->
            val current = instance
            if (status == TextToSpeech.SUCCESS && current != null) {
                runCatching { current.setAudioAttributes(speechAudioAttributes) }
                if (isExportChannel) attachExportListener(current) else attachListener(current)
                val resolvedPkg = targetPkg ?: runCatching { current.defaultEngine }.getOrNull()
                if (cont.isActive) cont.resume(current to resolvedPkg)
            } else {
                runCatching { current?.shutdown() }
                if (cont.isActive) cont.resume(null to null)
            }
        }
        instance = if (targetPkg != null) {
            TextToSpeech(appContext, initListener, targetPkg)
        } else {
            TextToSpeech(appContext, initListener)
        }
        cont.invokeOnCancellation {
            runCatching { instance?.shutdown() }
        }
    }

    suspend fun listInstalledEngines(): List<TtsEngineInfo> = withContext(Dispatchers.Main) {
        val instance = ensureInitialized() ?: return@withContext emptyList()
        instance.engines.map { engine ->
            TtsEngineInfo(
                packageName = engine.name,
                label = friendlyEngineName(engine.name, engine.label)
            )
        }.sortedBy { it.label }
    }

    suspend fun listVoicesForLanguage(
        enginePackage: String,
        languageCode: String
    ): List<TtsVoiceInfo> = withContext(Dispatchers.Main) {
        val instance = ensureInitialized(enginePackage) ?: return@withContext emptyList()
        val normLang = languageCode.substringBefore('-').substringBefore('_').lowercase()
        val voices: Set<Voice> = runCatching { instance.voices }.getOrNull().orEmpty()
        voices.filter { v ->
            v.locale.language.equals(normLang, ignoreCase = true)
        }.sortedWith(compareBy<Voice> { it.isNetworkConnectionRequired }.thenBy { it.name })
            .mapIndexed { index, v ->
                val netSuffix = if (v.isNetworkConnectionRequired) " (Net)" else ""
                val country = v.locale.displayCountry.takeIf { it.isNotBlank() }?.let { " - $it" }.orEmpty()
                TtsVoiceInfo(
                    name = v.name,
                    localeTag = v.locale.toLanguageTag(),
                    displayLabel = "${v.locale.displayLanguage}$country #${index + 1}$netSuffix",
                    requiresNetwork = v.isNetworkConnectionRequired
                )
            }
    }

    suspend fun checkLanguageAvailability(
        enginePackage: String?,
        languageCode: String
    ): TtsLanguageStatus {
        if (enginePackage == AUTO_TTS_PACKAGE) return TtsLanguageStatus.AVAILABLE
        val instance = ensureInitialized(enginePackage) ?: return TtsLanguageStatus.INIT_FAILED
        return withContext(Dispatchers.Main) {
            val code = runCatching {
                instance.isLanguageAvailable(Locale.forLanguageTag(languageCode))
            }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
            when (code) {
                TextToSpeech.LANG_AVAILABLE,
                TextToSpeech.LANG_COUNTRY_AVAILABLE,
                TextToSpeech.LANG_COUNTRY_VAR_AVAILABLE -> TtsLanguageStatus.AVAILABLE
                TextToSpeech.LANG_MISSING_DATA -> TtsLanguageStatus.MISSING_DATA
                else -> TtsLanguageStatus.NOT_SUPPORTED
            }
        }
    }

    suspend fun speakSample(
        enginePackage: String,
        languageCode: String,
        voiceName: String?,
        localeTag: String?,
        rate: Float,
        pitch: Float
    ): Boolean {
        val sampleText = if (languageCode.startsWith("ar", ignoreCase = true)) {
            "مرحباً، هذا اختبار لصوت القراءة في تطبيق إنستا ريدر نكست."
        } else {
            "Hello, this is a sample voice preview in InstaReader Next."
        }
        return speak(
            text = sampleText,
            languageCode = languageCode,
            enginePackage = enginePackage,
            voiceName = voiceName,
            localeTag = localeTag,
            rate = rate,
            pitch = pitch
        ) != null
    }

    suspend fun speak(
        text: String,
        languageCode: String,
        enginePackage: String? = null,
        voiceName: String? = null,
        localeTag: String? = null,
        rate: Float = 1.0f,
        pitch: Float = 1.0f,
        onBeforeDispatch: (utteranceId: String) -> Unit = {}
    ): String? {
        val instance = ensureInitialized(enginePackage) ?: return null
        return withContext(Dispatchers.Main) {
            applyVoiceSettings(instance, languageCode, voiceName, localeTag, rate, pitch)
            val utteranceId = "utt_${UUID.randomUUID()}"
            // Register utterance ID before Binder IPC call so instant onDone/onRangeStart is never dropped
            onBeforeDispatch(utteranceId)
            val res = instance.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
            if (res == TextToSpeech.SUCCESS) utteranceId else null
        }
    }

    suspend fun speakQueuedAnnouncement(text: String, languageCode: String) {
        val instance = ensureInitialized() ?: return
        withContext(Dispatchers.Main) {
            runCatching { instance.language = Locale.forLanguageTag(languageCode) }
            instance.speak(text, TextToSpeech.QUEUE_ADD, null, "announce_${UUID.randomUUID()}")
        }
    }

    suspend fun synthesizeToFile(
        text: String,
        destFile: File,
        languageCode: String,
        enginePackage: String? = null,
        voiceName: String? = null,
        localeTag: String? = null,
        rate: Float = 1.0f,
        pitch: Float = 1.0f
    ): Boolean = exportMutex.withLock {
        val instance = ensureExportInitialized(enginePackage) ?: return false
        val uid = "export_${UUID.randomUUID()}"
        val completed = withTimeoutOrNull(EXPORT_CHUNK_TIMEOUT_MS) {
            withContext(Dispatchers.Main) {
                applyVoiceSettings(instance, languageCode, voiceName, localeTag, rate, pitch)
                suspendCancellableCoroutine { cont ->
                    pendingExports[uid] = { ok ->
                        if (cont.isActive) cont.resume(ok)
                    }
                    cont.invokeOnCancellation {
                        pendingExports.remove(uid)
                        runCatching { instance.stop() }
                    }
                    val res = instance.synthesizeToFile(text, null, destFile, uid)
                    if (res != TextToSpeech.SUCCESS) {
                        pendingExports.remove(uid)
                        if (cont.isActive) cont.resume(false)
                    }
                }
            }
        }
        if (completed == null) {
            pendingExports.remove(uid)
            withContext(Dispatchers.Main) { runCatching { instance.stop() } }
            return false
        }
        completed
    }

    private fun applyVoiceSettings(
        instance: TextToSpeech,
        languageCode: String,
        voiceName: String?,
        localeTag: String?,
        rate: Float,
        pitch: Float
    ) {
        val targetLocale = localeTag?.takeIf { it.isNotBlank() }
            ?.let { Locale.forLanguageTag(it) }
            ?: Locale.forLanguageTag(languageCode)
        runCatching {
            instance.language = targetLocale
            if (!voiceName.isNullOrBlank()) {
                val matched = instance.voices?.firstOrNull { it.name == voiceName }
                if (matched != null) {
                    instance.voice = matched
                }
            }
            instance.setSpeechRate(rate.coerceIn(0.4f, 3.0f))
            instance.setPitch(pitch.coerceIn(0.5f, 2.0f))
        }
    }

    fun stop() {
        runCatching { tts?.stop() }
    }

    private fun shutdownPlaybackTts() {
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
        activeEnginePackage = null
    }

    private fun shutdownExportTts() {
        pendingExports.clear()
        runCatching {
            exportTts?.stop()
            exportTts?.shutdown()
        }
        exportTts = null
        exportEnginePackage = null
    }

    fun shutdown() {
        shutdownPlaybackTts()
        shutdownExportTts()
    }

    private fun attachListener(instance: TextToSpeech?) {
        instance?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                if (utteranceId != null) listener?.onUtteranceStart(utteranceId)
            }

            override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && utteranceId != null) {
                    listener?.onWordRange(utteranceId, start, end)
                }
            }

            override fun onDone(utteranceId: String?) {
                if (utteranceId != null) listener?.onUtteranceDone(utteranceId)
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                if (utteranceId != null) listener?.onUtteranceError(utteranceId)
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                if (utteranceId != null) listener?.onUtteranceError(utteranceId)
            }
        })
    }

    private fun attachExportListener(instance: TextToSpeech?) {
        instance?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit

            override fun onDone(utteranceId: String?) {
                if (utteranceId != null) pendingExports.remove(utteranceId)?.invoke(true)
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                if (utteranceId != null) pendingExports.remove(utteranceId)?.invoke(false)
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                if (utteranceId != null) pendingExports.remove(utteranceId)?.invoke(false)
            }
        })
    }

    private fun friendlyEngineName(pkg: String, defaultLabel: String): String = when (pkg) {
        AUTO_TTS_PACKAGE -> "Auto TTS"
        "com.google.android.tts" -> "Google TTS"
        "com.redzoc.ramees.tts.espeak" -> "eSpeak TTS"
        "es.codefactory.vocalizertts" -> "Vocalizer TTS"
        else -> defaultLabel.ifBlank { pkg }
    }

    companion object {
        const val AUTO_TTS_PACKAGE = "com.vnspeak.autotts"
        private const val TTS_INIT_TIMEOUT_MS = 10_000L
        private const val EXPORT_CHUNK_TIMEOUT_MS = 90_000L
    }
}
