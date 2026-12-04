package com.instareader.next.extraction

import android.util.Base64
import com.instareader.next.ai.AiEndpointNormalizer
import com.instareader.next.ai.AiModelFetcher
import com.instareader.next.ai.AiProviderConfig
import com.instareader.next.ai.AiProviderType
import kotlinx.coroutines.CancellationException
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
 * Abstraction for OCR providers so cloud multi-provider Vision APIs and future offline engines
 * share one contract.
 */
interface OcrEngine {
    val isConfigured: Boolean
    suspend fun extractText(
        imageBytes: ByteArray,
        mimeType: String = "image/jpeg",
        languageHint: String? = null
    ): Result<String>
}

class OcrNotConfiguredException(
    message: String = "OCR provider is not configured. Add an AI provider and fetch/select a vision model in AI & OCR Settings."
) : IllegalStateException(message)

/**
 * Vision OCR adapter supporting user-configured Google Gemini, OpenAI-compatible (OpenAI,
 * OpenRouter, Groq, Ollama, custom proxies), and Anthropic Claude endpoints.
 */
class MultiProviderVisionOcrEngine(
    private val activeProvider: () -> AiProviderConfig?,
    private val client: OkHttpClient = defaultClient
) : OcrEngine {

    override val isConfigured: Boolean
        get() = activeProvider()?.isReadyForOcr == true

    override suspend fun extractText(
        imageBytes: ByteArray,
        mimeType: String,
        languageHint: String?
    ): Result<String> = withContext(Dispatchers.IO) {
        val provider = activeProvider()
        if (provider == null || !provider.isReadyForOcr) {
            return@withContext Result.failure(OcrNotConfiguredException())
        }

        val endpoint = AiEndpointNormalizer.normalize(
            rawBaseUrl = provider.baseUrl,
            type = provider.type,
            allowLocalHttp = provider.allowLocalHttp
        ).getOrElse { err ->
            return@withContext Result.failure(IllegalStateException(err.message ?: "Invalid AI endpoint"))
        }

        val model = provider.selectedModel.trim().ifEmpty { provider.type.defaultSampleModel }
        val base64 = Base64.encodeToString(imageBytes, Base64.NO_WRAP)
        val prompt = buildOcrPrompt(languageHint)

        val request = when (provider.type) {
            AiProviderType.GEMINI -> buildGeminiRequest(
                url = endpoint.inferenceUrl(AiProviderType.GEMINI, model),
                apiKey = provider.apiKey.trim(),
                payload = buildGeminiPayload(prompt, mimeType, base64)
            )
            AiProviderType.OPENAI_COMPATIBLE -> buildOpenAiRequest(
                url = endpoint.inferenceUrl(AiProviderType.OPENAI_COMPATIBLE, model),
                apiKey = provider.apiKey.trim(),
                payload = buildOpenAiPayload(model, prompt, mimeType, base64)
            )
            AiProviderType.ANTHROPIC -> buildAnthropicRequest(
                url = endpoint.inferenceUrl(AiProviderType.ANTHROPIC, model),
                apiKey = provider.apiKey.trim(),
                payload = buildAnthropicPayload(model, prompt, mimeType, base64)
            )
        }

        try {
            client.newCall(request).execute().use { response ->
                val bodyStr = response.body.string()
                if (!response.isSuccessful) {
                    val detail = AiModelFetcher.parseErrorMessage(bodyStr, response.code)
                    return@withContext Result.failure(
                        IllegalStateException("${provider.name} OCR failed (${response.code}): $detail")
                    )
                }
                val text = when (provider.type) {
                    AiProviderType.GEMINI -> parseGeminiResponseText(bodyStr)
                    AiProviderType.OPENAI_COMPATIBLE -> parseOpenAiResponseText(bodyStr)
                    AiProviderType.ANTHROPIC -> parseAnthropicResponseText(bodyStr)
                }
                Result.success(text)
            }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            Result.failure(IllegalStateException("${provider.name} OCR network error: ${t.message ?: "failed"}", t))
        }
    }

    private fun buildGeminiRequest(url: String, apiKey: String, payload: JSONObject): Request {
        val builder = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
        if (apiKey.isNotEmpty()) builder.header("x-goog-api-key", apiKey)
        return builder.build()
    }

    private fun buildOpenAiRequest(url: String, apiKey: String, payload: JSONObject): Request {
        val builder = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
        if (apiKey.isNotEmpty()) builder.header("Authorization", "Bearer $apiKey")
        return builder.build()
    }

    private fun buildAnthropicRequest(url: String, apiKey: String, payload: JSONObject): Request {
        val builder = Request.Builder()
            .url(url)
            .header("anthropic-version", AiModelFetcher.ANTHROPIC_API_VERSION)
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
        if (apiKey.isNotEmpty()) builder.header("x-api-key", apiKey)
        return builder.build()
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        private val defaultClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(90, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .build()
        }

        internal fun buildOcrPrompt(languageHint: String?): String {
            val hintClause = if (!languageHint.isNullOrBlank()) {
                " Document language hint: $languageHint."
            } else {
                ""
            }
            return "Transcribe all readable printed or handwritten text from this image accurately in its original language and natural reading order, preserving paragraph breaks. Return only the transcribed text with no commentary or markdown fences.$hintClause"
        }

        internal fun buildGeminiPayload(prompt: String, mimeType: String, base64Data: String): JSONObject =
            JSONObject().apply {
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
                                                .put("data", base64Data)
                                        )
                                    )
                            )
                        }
                    )
                )
                put("generationConfig", JSONObject().put("temperature", 0.0))
            }

        internal fun buildOpenAiPayload(
            model: String,
            prompt: String,
            mimeType: String,
            base64Data: String
        ): JSONObject = JSONObject().apply {
            put("model", model)
            put("temperature", 0.0)
            put(
                "messages",
                JSONArray().put(
                    JSONObject().apply {
                        put("role", "user")
                        put(
                            "content",
                            JSONArray()
                                .put(JSONObject().put("type", "text").put("text", prompt))
                                .put(
                                    JSONObject().apply {
                                        put("type", "image_url")
                                        put(
                                            "image_url",
                                            JSONObject().put("url", "data:$mimeType;base64,$base64Data")
                                        )
                                    }
                                )
                        )
                    }
                )
            )
        }

        internal fun buildAnthropicPayload(
            model: String,
            prompt: String,
            mimeType: String,
            base64Data: String
        ): JSONObject = JSONObject().apply {
            put("model", model)
            put("max_tokens", 4096)
            put("temperature", 0.0)
            put(
                "messages",
                JSONArray().put(
                    JSONObject().apply {
                        put("role", "user")
                        put(
                            "content",
                            JSONArray()
                                .put(
                                    JSONObject().apply {
                                        put("type", "image")
                                        put(
                                            "source",
                                            JSONObject()
                                                .put("type", "base64")
                                                .put("media_type", mimeType)
                                                .put("data", base64Data)
                                        )
                                    }
                                )
                                .put(JSONObject().put("type", "text").put("text", prompt))
                        )
                    }
                )
            )
        }

        internal fun parseGeminiResponseText(bodyStr: String): String {
            val json = JSONObject(bodyStr)
            val parts = json.optJSONArray("candidates")
                ?.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts")
                ?: return ""
            val sb = StringBuilder()
            for (i in 0 until parts.length()) {
                val txt = parts.optJSONObject(i)?.optString("text").orEmpty()
                if (txt.isNotEmpty()) {
                    if (sb.isNotEmpty()) sb.append('\n')
                    sb.append(txt)
                }
            }
            return sb.toString().trim()
        }

        internal fun parseOpenAiResponseText(bodyStr: String): String {
            val json = JSONObject(bodyStr)
            val message = json.optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?: return ""
            val rawContent = message.opt("content") ?: return ""
            return when (rawContent) {
                is String -> rawContent.trim()
                is JSONArray -> buildString {
                    for (i in 0 until rawContent.length()) {
                        val txt = rawContent.optJSONObject(i)?.optString("text").orEmpty()
                        if (txt.isNotEmpty()) {
                            if (isNotEmpty()) append('\n')
                            append(txt)
                        }
                    }
                }.trim()
                else -> ""
            }
        }

        internal fun parseAnthropicResponseText(bodyStr: String): String {
            val json = JSONObject(bodyStr)
            val blocks = json.optJSONArray("content") ?: return ""
            val sb = StringBuilder()
            for (i in 0 until blocks.length()) {
                val block = blocks.optJSONObject(i) ?: continue
                if (block.optString("type") == "text") {
                    val txt = block.optString("text").orEmpty()
                    if (txt.isNotEmpty()) {
                        if (sb.isNotEmpty()) sb.append('\n')
                        sb.append(txt)
                    }
                }
            }
            return sb.toString().trim()
        }
    }
}
