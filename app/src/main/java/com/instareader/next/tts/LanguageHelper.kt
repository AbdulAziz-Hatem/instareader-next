package com.instareader.next.tts

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.languageid.LanguageIdentificationOptions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume

data class SupportedLanguage(
    val code: String,
    val englishName: String,
    val arabicName: String
)

/**
 * Provides on-device language identification and translation powered by Google ML Kit, with a
 * fast script heuristic fallback when ML Kit returns `und`.
 */
object LanguageHelper {

    val supportedLanguages: List<SupportedLanguage> = listOf(
        SupportedLanguage("ar", "Arabic", "العربية"),
        SupportedLanguage("en", "English", "الإنجليزية"),
        SupportedLanguage("sq", "Albanian", "الألبانية"),
        SupportedLanguage("hy", "Armenian", "الأرمينية"),
        SupportedLanguage("bn", "Bengali", "البنغالية"),
        SupportedLanguage("bs", "Bosnian", "البوسنية"),
        SupportedLanguage("my", "Burmese", "البورمية"),
        SupportedLanguage("ca", "Catalan", "الكاتالونية"),
        SupportedLanguage("zh", "Chinese", "الصينية"),
        SupportedLanguage("zh-HK", "Chinese (Hong Kong)", "هونغ كونغ الصينية"),
        SupportedLanguage("zh-TW", "Chinese (Taiwan)", "تايوان الصينية"),
        SupportedLanguage("hr", "Croatian", "الكرواتية"),
        SupportedLanguage("cs", "Czech", "التشيكية"),
        SupportedLanguage("da", "Danish", "الدانماركية"),
        SupportedLanguage("nl", "Dutch", "الهولندية"),
        SupportedLanguage("eo", "Esperanto", "الإسبرانتو"),
        SupportedLanguage("et", "Estonian", "الإستونية"),
        SupportedLanguage("fil", "Filipino", "الفلبينية"),
        SupportedLanguage("fi", "Finnish", "الفنلندية"),
        SupportedLanguage("fr", "French", "الفرنسية"),
        SupportedLanguage("de", "German", "الألمانية"),
        SupportedLanguage("el", "Greek", "اليونانية"),
        SupportedLanguage("gu", "Gujarati", "الغوجاراتية"),
        SupportedLanguage("he", "Hebrew", "العبرية"),
        SupportedLanguage("hi", "Hindi", "الهندية"),
        SupportedLanguage("hu", "Hungarian", "المجرية"),
        SupportedLanguage("is", "Icelandic", "الآيسلندية"),
        SupportedLanguage("id", "Indonesian", "الإندونيسية"),
        SupportedLanguage("it", "Italian", "الإيطالية"),
        SupportedLanguage("ja", "Japanese", "اليابانية"),
        SupportedLanguage("jv", "Javanese", "الجاوية"),
        SupportedLanguage("kn", "Kannada", "الكانادية"),
        SupportedLanguage("km", "Khmer", "الخميرية"),
        SupportedLanguage("ko", "Korean", "الكورية"),
        SupportedLanguage("la", "Latin", "اللاتينية"),
        SupportedLanguage("lv", "Latvian", "اللاتفية"),
        SupportedLanguage("mk", "Macedonian", "المقدونية"),
        SupportedLanguage("ml", "Malayalam", "المالايالامية"),
        SupportedLanguage("mr", "Marathi", "المهاراتية"),
        SupportedLanguage("ne", "Nepali", "النيبالية"),
        SupportedLanguage("nb", "Norwegian", "النرويجية"),
        SupportedLanguage("or", "Oriya", "الأورية"),
        SupportedLanguage("fa", "Persian", "الفارسية"),
        SupportedLanguage("pl", "Polish", "البولندية"),
        SupportedLanguage("pt", "Portuguese", "البرتغالية"),
        SupportedLanguage("pa", "Punjabi", "البنجابية"),
        SupportedLanguage("ro", "Romanian", "الرومانية"),
        SupportedLanguage("ru", "Russian", "الروسية"),
        SupportedLanguage("sr", "Serbian", "الصربية"),
        SupportedLanguage("si", "Sinhala", "السنهالية"),
        SupportedLanguage("sk", "Slovak", "السلوفاكية"),
        SupportedLanguage("es", "Spanish", "الإسبانية"),
        SupportedLanguage("su", "Sundanese", "السوندانية"),
        SupportedLanguage("sw", "Swahili", "السواحيلية"),
        SupportedLanguage("sv", "Swedish", "السويدية"),
        SupportedLanguage("ta", "Tamil", "التاميلية"),
        SupportedLanguage("te", "Telugu", "التيلجو"),
        SupportedLanguage("th", "Thai", "التايلاندية"),
        SupportedLanguage("tr", "Turkish", "التركية"),
        SupportedLanguage("uk", "Ukrainian", "الأوكرانية"),
        SupportedLanguage("ur", "Urdu", "الأردية"),
        SupportedLanguage("vi", "Vietnamese", "الفيتنامية"),
        SupportedLanguage("cy", "Welsh", "الويلزية")
    )

    val translatableLanguages: List<SupportedLanguage> by lazy {
        supportedLanguages.filter { findTranslateLanguageTag(it.code) != null }
    }

    fun findTranslateLanguageTag(code: String): String? {
        val exact = TranslateLanguage.fromLanguageTag(code)
        if (exact != null) return exact
        val base = code.substringBefore('-').substringBefore('_')
        return TranslateLanguage.fromLanguageTag(base)
    }

    fun isRtlLanguage(langCode: String): Boolean {
        val base = langCode.trim().substringBefore('-').substringBefore('_').lowercase()
        return base == "ar" || base == "fa" || base == "ur" || base == "he" || base == "iw"
    }

    fun displayName(code: String, isArabicUi: Boolean): String {
        val normalizedUnderscore = code.replace('_', '-')
        val exact = supportedLanguages.firstOrNull { it.code.equals(normalizedUnderscore, ignoreCase = true) }
        val base = normalizedUnderscore.substringBefore('-').lowercase()
        val match = exact ?: supportedLanguages.firstOrNull { it.code.equals(base, ignoreCase = true) }
        return if (match != null) {
            if (isArabicUi) match.arabicName else match.englishName
        } else {
            code.uppercase()
        }
    }

    suspend fun identifyLanguage(sampleText: String): String = withContext(Dispatchers.Default) {
        val sample = sampleText.trim().take(1200)
        if (sample.isEmpty()) return@withContext "en"

        val mlResult = runCatching {
            suspendCancellableCoroutine<String> { cont ->
                val client = LanguageIdentification.getClient(
                    LanguageIdentificationOptions.Builder()
                        .setConfidenceThreshold(0.45f)
                        .build()
                )
                client.identifyLanguage(sample)
                    .addOnSuccessListener { tag ->
                        client.close()
                        if (cont.isActive) cont.resume(tag)
                    }
                    .addOnFailureListener {
                        client.close()
                        if (cont.isActive) cont.resume("und")
                    }
            }
        }.getOrDefault("und")

        if (mlResult != "und" && mlResult.isNotBlank()) {
            return@withContext mlResult.substringBefore('-')
        }
        heuristicScriptFallback(sample)
    }

    private fun heuristicScriptFallback(text: String): String {
        val arabicCount = text.count { it in '\u0600'..'\u06FF' }
        val latinCount = text.count { it in 'A'..'Z' || it in 'a'..'z' }
        return if (arabicCount > latinCount) "ar" else "en"
    }

    suspend fun translatePages(
        fromLangCode: String,
        toLangCode: String,
        pages: List<String>,
        onPageProgress: suspend (index: Int, total: Int, translatedText: String) -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val src = findTranslateLanguageTag(fromLangCode)
            ?: return@withContext Result.failure(IllegalArgumentException("Unsupported source language: $fromLangCode"))
        val dst = findTranslateLanguageTag(toLangCode)
            ?: return@withContext Result.failure(IllegalArgumentException("Unsupported target language: $toLangCode"))

        val options = TranslatorOptions.Builder()
            .setSourceLanguage(src)
            .setTargetLanguage(dst)
            .build()
        val translator = Translation.getClient(options)

        try {
            val downloadOk = suspendCancellableCoroutine<Result<Unit>> { cont ->
                val conditions = DownloadConditions.Builder().build()
                translator.downloadModelIfNeeded(conditions)
                    .addOnSuccessListener { if (cont.isActive) cont.resume(Result.success(Unit)) }
                    .addOnFailureListener { e -> if (cont.isActive) cont.resume(Result.failure(e)) }
            }
            if (downloadOk.isFailure) {
                return@withContext downloadOk
            }

            pages.forEachIndexed { idx, pageText ->
                coroutineContext.ensureActive()
                val translated = if (pageText.isBlank()) {
                    ""
                } else {
                    val paragraphs = pageText.split('\n')
                    val out = StringBuilder()
                    for (para in paragraphs) {
                        coroutineContext.ensureActive()
                        if (para.isBlank()) {
                            out.append('\n')
                            continue
                        }
                        val res = suspendCancellableCoroutine<String> { cont ->
                            translator.translate(para)
                                .addOnSuccessListener { t -> if (cont.isActive) cont.resume(t) }
                                .addOnFailureListener { if (cont.isActive) cont.resume(para) }
                        }
                        out.append(res).append('\n')
                    }
                    out.toString().trimEnd()
                }
                onPageProgress(idx, pages.size, translated)
            }
            Result.success(Unit)
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            Result.failure(t)
        } finally {
            translator.close()
        }
    }
}
