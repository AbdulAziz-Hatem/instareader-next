package com.instareader.next.extraction

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Abstraction for OCR providers so cloud (Gemini Vision) and future offline engines share one contract.
 */
interface OcrEngine {
    val isConfigured: Boolean
    suspend fun extractText(
        imageBytes: ByteArray,
        mimeType: String = "image/jpeg",
        languageHint: String? = null
    ): Result<String>
}

class OcrNotConfiguredException : IllegalStateException(
    "OCR engine is not configured. Add a Gemini API key in Settings to extract text from images or scanned PDFs."
)

/**
 * Cloud OCR implementation backed by Gemini Vision API using the user's own API key.
 */
class GeminiVisionOcrEngine(
    private val apiKeyProvider: () -> String,
    private val modelProvider: () -> String = { "gemini-2.5-flash" },
    private val client: OkHttpClient = defaultClient
) : OcrEngine {

    override val isConfigured: Boolean
        get() = apiKeyProvider().isNotBlank()

    override suspend fun extractText(
        imageBytes: ByteArray,
        mimeType: String,
        languageHint: String?
    ): Result<String> = withContext(Dispatchers.IO) {
        val apiKey = apiKeyProvider().trim()
        if (apiKey.isEmpty()) {
            return@withContext Result.failure(OcrNotConfiguredException())
        }
        val model = modelProvider().trim().ifEmpty { "gemini-2.5-flash" }
        val base64 = Base64.encodeToString(imageBytes, Base64.NO_WRAP)
        val hintClause = if (!languageHint.isNullOrBlank()) {
            " Document language hint: $languageHint."
        } else {
            ""
        }
        val prompt =
            "Transcribe all readable printed or handwritten text from this image accurately in its original language and natural reading order, preserving paragraph breaks. Return only the transcribed text with no commentary or markdown fences.$hintClause"

        val payload = JSONObject().apply {
            put(
                "contents",
                JSONArray().put(
                    JSONObject().apply {
                        put(
                            "parts",
                            JSONArray()
                                .put(JSONObject().put("text", prompt))
                                .put(
                                    JSONObject().put(
                                        "inline_data",
                                        JSONObject()
                                            .put("mime_type", mimeType)
                                            .put("data", base64)
                                    )
                                )
                        )
                    }
                )
            )
            put(
                "generationConfig",
                JSONObject().put("temperature", 0.0)
            )
        }

        val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
        val request = Request.Builder()
            .url(url)
            .header("x-goog-api-key", apiKey)
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        runCatching {
            client.newCall(request).execute().use { response ->
                val bodyStr = response.body.string()
                if (!response.isSuccessful) {
                    val errMsg = runCatching {
                        JSONObject(bodyStr).optJSONObject("error")?.optString("message")
                    }.getOrNull().orEmpty().ifBlank { "HTTP ${response.code}" }
                    throw IllegalStateException("Gemini OCR failed: $errMsg")
                }
                val json = JSONObject(bodyStr)
                val candidates = json.optJSONArray("candidates")
                val parts = candidates
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                val sb = StringBuilder()
                if (parts != null) {
                    for (i in 0 until parts.length()) {
                        val txt = parts.optJSONObject(i)?.optString("text").orEmpty()
                        if (txt.isNotEmpty()) {
                            if (sb.isNotEmpty()) sb.append('\n')
                            sb.append(txt)
                        }
                    }
                }
                sb.toString().trim()
            }
        }
    }

    companion object {
        private val defaultClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .build()
        }
    }
}
