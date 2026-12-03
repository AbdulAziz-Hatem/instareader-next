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
        SupportedLanguage("fr", "French", "الفرنسية"),
        SupportedLanguage("de", "German", "الألمانية"),
        SupportedLanguage("es", "Spanish", "الإسبانية"),
        SupportedLanguage("it", "Italian", "الإيطالية"),
        SupportedLanguage("pt", "Portuguese", "البرتغالية"),
        SupportedLanguage("ru", "Russian", "الروسية"),
        SupportedLanguage("tr", "Turkish", "التركية"),
        SupportedLanguage("fa", "Persian", "الفارسية"),
        SupportedLanguage("ur", "Urdu", "الأردية"),
        SupportedLanguage("hi", "Hindi", "الهندية"),
        SupportedLanguage("id", "Indonesian", "الإندونيسية"),
        SupportedLanguage("ja", "Japanese", "اليابانية"),
        SupportedLanguage("ko", "Korean", "الكورية"),
        SupportedLanguage("zh", "Chinese", "الصينية"),
        SupportedLanguage("nl", "Dutch", "الهولندية"),
        SupportedLanguage("pl", "Polish", "البولندية"),
        SupportedLanguage("sv", "Swedish", "السويدية"),
        SupportedLanguage("ta", "Tamil", "التاميلية"),
        SupportedLanguage("uk", "Ukrainian", "الأوكرانية")
    )

    fun displayName(code: String, isArabicUi: Boolean): String {
        val norm = code.substringBefore('-').substringBefore('_').lowercase()
        val match = supportedLanguages.firstOrNull { it.code == norm }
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
        val src = TranslateLanguage.fromLanguageTag(fromLangCode)
            ?: return@withContext Result.failure(IllegalArgumentException("Unsupported source language: $fromLangCode"))
        val dst = TranslateLanguage.fromLanguageTag(toLangCode)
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
