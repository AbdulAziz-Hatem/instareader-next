package com.instareader.next.tts

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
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
    val label: String,
    val isSystemDefault: Boolean = false
)

enum class TtsVoiceCategory {
    INSTALLED_OFFLINE,
    NETWORK,
    NOT_INSTALLED
}

data class TtsVoiceInfo(
    val name: String,
    val localeTag: String,
    val displayLabel: String,
    val voiceCodeHint: String,
    val qualityLabel: String,
    val isInstalled: Boolean,
    val requiresNetwork: Boolean,
    val isExactLocaleMatch: Boolean,
    val category: TtsVoiceCategory
)

enum class TtsLanguageStatus {
    AVAILABLE,
    MISSING_DATA,
    NOT_SUPPORTED,
    INIT_FAILED
}

/**
 * Manages Android `TextToSpeech` lifecycle, resilient engine discovery (with `PackageManager`
 * fallback when default engine init fails), categorized per-language voices, availability checks,
 * and separated playback vs audio-export synthesis channels.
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
    private var cachedDefaultEnginePkg: String? = null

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
                if (targetPkg == null && resolvedPkg != null) {
                    cachedDefaultEnginePkg = resolvedPkg
                }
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

    /**
     * Discovers installed TTS engines via active `TextToSpeech.engines`, falling back to
     * `PackageManager` queries when the system default engine fails initialization so the user can
     * still switch to a healthy engine.
     */
    suspend fun listInstalledEngines(): List<TtsEngineInfo> {
        val defaultPkgFromTts: String?
        val fromTts: List<TtsEngineInfo> = withContext(Dispatchers.Main) {
            val instance = ensureInitialized()
            defaultPkgFromTts = runCatching { instance?.defaultEngine }.getOrNull() ?: cachedDefaultEnginePkg
            if (instance != null) {
                runCatching { instance.engines }.getOrNull().orEmpty().map { engine ->
                    TtsEngineInfo(
                        packageName = engine.name,
                        label = friendlyEngineName(engine.name, engine.label),
                        isSystemDefault = engine.name == defaultPkgFromTts
                    )
                }
            } else {
                emptyList()
            }
        }
        if (fromTts.isNotEmpty()) {
            return fromTts.sortedWith(
                compareByDescending<TtsEngineInfo> { it.isSystemDefault }.thenBy { it.label }
            )
        }
        return queryEnginesViaPackageManager(defaultPkgFromTts)
    }

    @Suppress("DEPRECATION")
    private suspend fun queryEnginesViaPackageManager(defaultPkg: String?): List<TtsEngineInfo> =
        withContext(Dispatchers.IO) {
            val pm = appContext.packageManager
            val intent = Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE)
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentServices(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong()))
            } else {
                pm.queryIntentServices(intent, 0)
            }
            resolved.mapNotNull { info ->
                val pkg = info.serviceInfo?.packageName ?: return@mapNotNull null
                val appLabel = runCatching {
                    info.loadLabel(pm).toString()
                }.getOrDefault(pkg)
                TtsEngineInfo(
                    packageName = pkg,
                    label = friendlyEngineName(pkg, appLabel),
                    isSystemDefault = pkg == defaultPkg
                )
            }.distinctBy { it.packageName }
                .sortedBy { it.label }
        }

    suspend fun listVoicesForLanguage(
        enginePackage: String,
        languageCode: String
    ): List<TtsVoiceInfo> = withContext(Dispatchers.Main) {
        if (enginePackage == AUTO_TTS_PACKAGE) return@withContext emptyList()
        val instance = ensureInitialized(enginePackage) ?: return@withContext emptyList()
        val targetTag = languageCode.trim().replace('_', '-').lowercase()
        val normLang = targetTag.substringBefore('-')
        val voices: Set<Voice> = runCatching { instance.voices }.getOrNull().orEmpty()
        classifyAndSortVoices(voices, targetTag, normLang)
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
        val sampleText = sampleTextForLanguage(languageCode)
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

    companion object {
        const val AUTO_TTS_PACKAGE = "com.vnspeak.autotts"
        private const val TTS_INIT_TIMEOUT_MS = 10_000L
        private const val EXPORT_CHUNK_TIMEOUT_MS = 90_000L

        internal fun friendlyEngineName(pkg: String, defaultLabel: String): String = when (pkg) {
            AUTO_TTS_PACKAGE -> "Auto TTS"
            "com.google.android.tts" -> "Google TTS"
            "com.redzoc.ramees.tts.espeak", "com.reecedunn.espeak" -> "eSpeak NG TTS"
            "es.codefactory.vocalizertts", "es.codefactory.vocalizerex", "es.codefactory.eloquencetts" -> "Vocalizer / Eloquence TTS"
            "com.samsung.SMT" -> "Samsung TTS"
            "com.github.olga_yakovleva.rhvoice.android" -> "RHVoice"
            "com.acapelagroup.android.tts" -> "Acapela TTS"
            else -> defaultLabel.ifBlank { pkg }
        }

        internal fun sampleTextForLanguage(languageCode: String): String {
            val base = languageCode.trim().substringBefore('-').substringBefore('_').lowercase()
            return when (base) {
                "ar" -> "مرحباً، هذا اختبار لصوت القراءة في تطبيق إنستا ريدر نكست."
                "fa" -> "سلام، این یک آزمایش صدای خواندن در برنامه اینستا ریدر نکست است."
                "ur" -> "سلام، یہ انسٹا ریڈر نیکسٹ میں پڑھنے کی آواز کا نمونہ ہے۔"
                "fr" -> "Bonjour, ceci est un exemple de voix pour la lecture dans InstaReader Next."
                "es" -> "Hola, esta es una muestra de voz para leer en InstaReader Next."
                "de" -> "Hallo, dies ist eine Stimmprobe für das Vorlesen in InstaReader Next."
                "it" -> "Ciao, questo è un esempio di voce per la lettura in InstaReader Next."
                "pt" -> "Olá, esta é uma amostra de voz para leitura no InstaReader Next."
                "tr" -> "Merhaba, bu InstaReader Next uygulamasında bir okuma sesi örneğidir."
                "ru" -> "Здравствуйте, это образец голоса для чтения в приложении InstaReader Next."
                "hi" -> "नमस्ते, यह इंस्टा रीडर नेक्स्ट में पढ़ने की आवाज़ का एक नमूना है।"
                "id" -> "Halo, ini adalah contoh suara membaca di InstaReader Next."
                "ja" -> "こんにちは。これはInstaReader Nextの読み上げ音声のサンプルです。"
                "ko" -> "안녕하세요. 이것은 InstaReader Next의 읽기 음성 샘플입니다."
                "zh" -> "你好，这是 InstaReader Next 的朗读语音示例。"
                "nl" -> "Hallo, dit is een stemvoorbeeld voor voorlezen in InstaReader Next."
                "pl" -> "Cześć, to jest próbka głosu do czytania w aplikacji InstaReader Next."
                "uk" -> "Вітаю, це зразок голосу для читання в застосунку InstaReader Next."
                "ta" -> "வணக்கம், இது InstaReader Next செயலியின் வாசிப்புக் குரல் மாதிரி."
                "bn" -> "নমস্কার, এটি ইনস্টারিডার নেক্সটে পড়ার কণ্ঠের একটি নমুনা।"
                else -> "Hello, this is a sample voice preview in InstaReader Next."
            }
        }

        private fun classifyAndSortVoices(
            voices: Set<Voice>,
            targetTag: String,
            normLang: String
        ): List<TtsVoiceInfo> {
            return voices.filter { v ->
                v.locale.language.equals(normLang, ignoreCase = true)
            }.map { v ->
                val vTag = v.locale.toLanguageTag().lowercase()
                val exactMatch = targetTag.contains('-') && vTag == targetTag
                val isNotInstalled = v.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) == true
                val category = when {
                    isNotInstalled -> TtsVoiceCategory.NOT_INSTALLED
                    v.isNetworkConnectionRequired -> TtsVoiceCategory.NETWORK
                    else -> TtsVoiceCategory.INSTALLED_OFFLINE
                }
                val shortCode = simplifyVoiceCode(v.name)
                val country = v.locale.displayCountry.takeIf { it.isNotBlank() }
                val dialectLabel = if (country != null) {
                    "${v.locale.displayLanguage} ($country)"
                } else {
                    v.locale.displayLanguage
                }
                val quality = qualityLabelForScore(v.quality)
                TtsVoiceInfo(
                    name = v.name,
                    localeTag = v.locale.toLanguageTag(),
                    displayLabel = "$dialectLabel · $shortCode",
                    voiceCodeHint = shortCode,
                    qualityLabel = quality,
                    isInstalled = !isNotInstalled,
                    requiresNetwork = v.isNetworkConnectionRequired,
                    isExactLocaleMatch = exactMatch,
                    category = category
                )
            }.sortedWith(
                compareBy<TtsVoiceInfo> { it.category.ordinal }
                    .thenByDescending { it.isExactLocaleMatch }
                    .thenBy { it.displayLabel.lowercase() }
            )
        }

        internal fun simplifyVoiceCode(rawName: String): String {
            val clean = rawName
                .removeSuffix("-local")
                .removeSuffix("-network")
                .substringAfterLast('.')
                .trim()
            return clean.ifEmpty { rawName }
        }

        private fun qualityLabelForScore(quality: Int): String = when {
            quality >= Voice.QUALITY_VERY_HIGH -> "HQ+"
            quality >= Voice.QUALITY_HIGH -> "HQ"
            quality >= Voice.QUALITY_NORMAL -> "Std"
            else -> "Lite"
        }
    }
}
