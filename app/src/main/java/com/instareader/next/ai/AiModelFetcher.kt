package com.instareader.next.ai

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Queries live `/models` endpoints for Gemini, OpenAI-compatible, and Anthropic APIs so users pick
 * models from populated dropdowns rather than typing fragile model identifiers by hand.
 */
class AiModelFetcher(
    private val client: OkHttpClient = defaultClient
) {

    suspend fun fetchModels(config: AiProviderConfig): AiFetchResult = withContext(Dispatchers.IO) {
        val endpoint = AiEndpointNormalizer.normalize(
            rawBaseUrl = config.baseUrl,
            type = config.type,
            allowLocalHttp = config.allowLocalHttp
        ).getOrElse { err ->
            return@withContext AiFetchResult.ValidationError(err.message ?: "Invalid endpoint URL")
        }

        val apiKey = config.apiKey.trim()
        if (apiKey.isEmpty() && !endpoint.isLocalOrLan) {
            return@withContext AiFetchResult.ValidationError("API key is required")
        }

        try {
            val models = when (config.type) {
                AiProviderType.GEMINI -> fetchGeminiModels(endpoint.modelsUrl, apiKey)
                AiProviderType.OPENAI_COMPATIBLE -> fetchOpenAiModels(endpoint.modelsUrl, apiKey)
                AiProviderType.ANTHROPIC -> fetchAnthropicModels(endpoint.modelsUrl, apiKey)
            }
            models
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            AiFetchResult.NetworkError(t.message ?: "Network error while fetching models")
        }
    }

    private fun fetchGeminiModels(modelsUrl: String, apiKey: String): AiFetchResult {
        val collected = LinkedHashMap<String, AiModelInfo>()
        var nextToken: String? = null
        for (page in 0 until MAX_GEMINI_MODEL_PAGES) {
            val urlBuilder = StringBuilder(modelsUrl).append("?pageSize=200")
            if (!nextToken.isNullOrBlank()) {
                urlBuilder.append("&pageToken=").append(URLEncoder.encode(nextToken, "UTF-8"))
            }
            val requestBuilder = Request.Builder().url(urlBuilder.toString()).get()
            if (apiKey.isNotEmpty()) {
                requestBuilder.header("x-goog-api-key", apiKey)
            }
            client.newCall(requestBuilder.build()).execute().use { response ->
                val body = response.body.string()
                if (!response.isSuccessful) {
                    return AiFetchResult.HttpError(response.code, parseErrorMessage(body, response.code))
                }
                val parsed = parseGeminiModelsResponse(body)
                parsed.first.forEach { collected.putIfAbsent(it.id, it) }
                nextToken = parsed.second
            }
            if (nextToken.isNullOrBlank()) break
        }
        return AiFetchResult.Success(sortModels(collected.values.toList()))
    }

    private fun fetchOpenAiModels(modelsUrl: String, apiKey: String): AiFetchResult {
        val reqBuilder = Request.Builder().url(modelsUrl).get()
        if (apiKey.isNotEmpty()) {
            reqBuilder.header("Authorization", "Bearer $apiKey")
        }
        client.newCall(reqBuilder.build()).execute().use { response ->
            val body = response.body.string()
            if (!response.isSuccessful) {
                return AiFetchResult.HttpError(response.code, parseErrorMessage(body, response.code))
            }
            return AiFetchResult.Success(sortModels(parseOpenAiModelsResponse(body)))
        }
    }

    private fun fetchAnthropicModels(modelsUrl: String, apiKey: String): AiFetchResult {
        val reqBuilder = Request.Builder()
            .url("$modelsUrl?limit=100")
            .header("anthropic-version", ANTHROPIC_API_VERSION)
            .get()
        if (apiKey.isNotEmpty()) {
            reqBuilder.header("x-api-key", apiKey)
        }
        client.newCall(reqBuilder.build()).execute().use { response ->
            val body = response.body.string()
            if (!response.isSuccessful) {
                return AiFetchResult.HttpError(response.code, parseErrorMessage(body, response.code))
            }
            return AiFetchResult.Success(sortModels(parseAnthropicModelsResponse(body)))
        }
    }

    companion object {
        private const val MAX_GEMINI_MODEL_PAGES = 5
        const val ANTHROPIC_API_VERSION = "2023-06-01"

        private val defaultClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .build()
        }

        internal fun parseGeminiModelsResponse(jsonBody: String): Pair<List<AiModelInfo>, String?> {
            val root = JSONObject(jsonBody)
            val arr = root.optJSONArray("models") ?: return emptyList<AiModelInfo>() to null
            val out = mutableListOf<AiModelInfo>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val methods = obj.optJSONArray("supportedGenerationMethods")
                val supportsGenerateContent = if (methods == null || methods.length() == 0) {
                    true
                } else {
                    (0 until methods.length()).any { idx ->
                        methods.optString(idx) == "generateContent"
                    }
                }
                if (!supportsGenerateContent) continue
                val rawName = obj.optString("name").trim()
                val id = rawName.removePrefix("models/")
                if (id.isEmpty()) continue
                // Skip audio-only/aqa/embedding models that cannot transcribe images
                if (isKnownNonVisionId(id)) continue
                val display = obj.optString("displayName", id).ifBlank { id }
                out.add(
                    AiModelInfo(
                        id = id,
                        displayName = display,
                        supportsVisionHint = looksVisionCapable(id, AiProviderType.GEMINI)
                    )
                )
            }
            val next = root.optString("nextPageToken", "").takeIf { it.isNotBlank() }
            return out to next
        }

        internal fun parseOpenAiModelsResponse(jsonBody: String): List<AiModelInfo> {
            val root = JSONObject(jsonBody)
            val data = root.optJSONArray("data") ?: root.optJSONArray("models") ?: return emptyList()
            val out = mutableListOf<AiModelInfo>()
            for (i in 0 until data.length()) {
                val obj = data.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim().ifEmpty { obj.optString("name").trim() }
                if (id.isEmpty() || isKnownNonVisionId(id)) continue
                val display = obj.optString("name", id).ifBlank { id }
                out.add(
                    AiModelInfo(
                        id = id,
                        displayName = display,
                        supportsVisionHint = looksVisionCapable(id, AiProviderType.OPENAI_COMPATIBLE)
                    )
                )
            }
            return out
        }

        internal fun parseAnthropicModelsResponse(jsonBody: String): List<AiModelInfo> {
            val root = JSONObject(jsonBody)
            val data = root.optJSONArray("data") ?: return emptyList()
            val out = mutableListOf<AiModelInfo>()
            for (i in 0 until data.length()) {
                val obj = data.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                if (id.isEmpty()) continue
                val display = obj.optString("display_name", id).ifBlank { id }
                out.add(
                    AiModelInfo(
                        id = id,
                        displayName = display,
                        supportsVisionHint = looksVisionCapable(id, AiProviderType.ANTHROPIC)
                    )
                )
            }
            return out
        }

        private fun sortModels(models: List<AiModelInfo>): List<AiModelInfo> =
            models.distinctBy { it.id }
                .sortedWith(compareByDescending<AiModelInfo> { it.supportsVisionHint }.thenBy { it.id.lowercase() })

        private fun isKnownNonVisionId(id: String): Boolean {
            val low = id.lowercase()
            return low.contains("embedding") ||
                low.contains("whisper") ||
                low.contains("tts") ||
                low.contains("dall-e") ||
                low.contains("imagen") ||
                low.contains("veo") ||
                low.contains("moderation") ||
                low == "aqa"
        }

        internal fun looksVisionCapable(id: String, type: AiProviderType): Boolean {
            val low = id.lowercase()
            return when (type) {
                AiProviderType.GEMINI -> low.startsWith("gemini-1.5") ||
                    low.startsWith("gemini-2") ||
                    low.startsWith("gemini-3") ||
                    low.contains("vision") ||
                    low.contains("flash") ||
                    low.contains("pro")
                AiProviderType.ANTHROPIC -> low.contains("claude-3") ||
                    low.contains("claude-sonnet-4") ||
                    low.contains("claude-opus-4") ||
                    low.contains("claude-haiku-4")
                AiProviderType.OPENAI_COMPATIBLE -> low.contains("vision") ||
                    low.contains("gpt-4o") ||
                    low.contains("gpt-4.1") ||
                    low.contains("gpt-4.5") ||
                    low.contains("gpt-5") ||
                    low.contains("gemini") ||
                    low.contains("claude") ||
                    low.contains("-vl") ||
                    low.contains("llava") ||
                    low.contains("pixtral") ||
                    low.contains("qwen2.5-vl") ||
                    low.contains("qwen3-vl") ||
                    low.contains("o1") ||
                    low.contains("o3") ||
                    low.contains("o4")
            }
        }

        internal fun parseErrorMessage(body: String, code: Int): String =
            runCatching {
                val root = JSONObject(body)
                root.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
                    ?: root.optString("message").takeIf { it.isNotBlank() }
            }.getOrNull() ?: "HTTP $code"
    }
}
