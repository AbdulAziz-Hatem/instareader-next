package com.instareader.next.ai

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Supported AI provider protocols for multimodal Vision OCR and dynamic `/models` discovery.
 */
enum class AiProviderType(
    val id: String,
    val defaultBaseUrl: String,
    val defaultSampleModel: String
) {
    GEMINI(
        id = "gemini",
        defaultBaseUrl = "https://generativelanguage.googleapis.com",
        defaultSampleModel = "gemini-2.5-flash"
    ),
    OPENAI_COMPATIBLE(
        id = "openai_compatible",
        defaultBaseUrl = "https://api.openai.com/v1",
        defaultSampleModel = "gpt-4o-mini"
    ),
    ANTHROPIC(
        id = "anthropic",
        defaultBaseUrl = "https://api.anthropic.com",
        defaultSampleModel = "claude-sonnet-4-20250514"
    );

    companion object {
        fun fromId(id: String?): AiProviderType =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: GEMINI
    }
}

/**
 * Well-known starter templates to pre-fill URLs for common providers and local runners.
 */
enum class AiProviderPreset(
    val type: AiProviderType,
    val labelEn: String,
    val labelAr: String,
    val defaultBaseUrl: String,
    val allowsLocalHttpByDefault: Boolean = false,
    val requiresApiKey: Boolean = true
) {
    GOOGLE_GEMINI(
        type = AiProviderType.GEMINI,
        labelEn = "Google Gemini API",
        labelAr = "Google Gemini API (الرسمي)",
        defaultBaseUrl = "https://generativelanguage.googleapis.com"
    ),
    OPENAI(
        type = AiProviderType.OPENAI_COMPATIBLE,
        labelEn = "OpenAI API",
        labelAr = "OpenAI API (الرسمي)",
        defaultBaseUrl = "https://api.openai.com/v1"
    ),
    ANTHROPIC(
        type = AiProviderType.ANTHROPIC,
        labelEn = "Anthropic Claude API",
        labelAr = "Anthropic Claude API (الرسمي)",
        defaultBaseUrl = "https://api.anthropic.com"
    ),
    OPENROUTER(
        type = AiProviderType.OPENAI_COMPATIBLE,
        labelEn = "OpenRouter (OpenAI-Compatible)",
        labelAr = "OpenRouter (متوافق مع OpenAI)",
        defaultBaseUrl = "https://openrouter.ai/api/v1"
    ),
    GROQ(
        type = AiProviderType.OPENAI_COMPATIBLE,
        labelEn = "Groq (OpenAI-Compatible)",
        labelAr = "Groq (متوافق مع OpenAI)",
        defaultBaseUrl = "https://api.groq.com/openai/v1"
    ),
    OLLAMA_LOCAL(
        type = AiProviderType.OPENAI_COMPATIBLE,
        labelEn = "Ollama / LM Studio (Local Network)",
        labelAr = "Ollama / LM Studio (شبكة محلية)",
        defaultBaseUrl = "http://127.0.0.1:11434/v1",
        allowsLocalHttpByDefault = true,
        requiresApiKey = false
    ),
    CUSTOM(
        type = AiProviderType.OPENAI_COMPATIBLE,
        labelEn = "Custom Endpoint",
        labelAr = "نقطة نهاية مخصصة (Custom Endpoint)",
        defaultBaseUrl = "https://"
    )
}

/**
 * Metadata for an AI model dynamically retrieved from a provider's models endpoint.
 */
data class AiModelInfo(
    val id: String,
    val displayName: String = id,
    val supportsVisionHint: Boolean = true
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("displayName", displayName)
        put("supportsVisionHint", supportsVisionHint)
    }

    companion object {
        fun fromJson(obj: JSONObject): AiModelInfo? {
            val id = obj.optString("id").trim()
            if (id.isEmpty()) return null
            return AiModelInfo(
                id = id,
                displayName = obj.optString("displayName", id).ifBlank { id },
                supportsVisionHint = obj.optBoolean("supportsVisionHint", true)
            )
        }
    }
}

/**
 * Saved user profile for an AI provider / custom endpoint.
 */
data class AiProviderConfig(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val type: AiProviderType,
    val baseUrl: String,
    val apiKey: String = "",
    val selectedModel: String = "",
    val allowLocalHttp: Boolean = false,
    val cachedModels: List<AiModelInfo> = emptyList(),
    val lastFetchedAtMs: Long = 0L
) {
    val isReadyForOcr: Boolean
        get() = baseUrl.isNotBlank() &&
            selectedModel.isNotBlank() &&
            (apiKey.isNotBlank() || allowLocalHttp)

    fun toJson(encryptedApiKey: String): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("type", type.id)
        put("baseUrl", baseUrl)
        put("encApiKey", encryptedApiKey)
        put("selectedModel", selectedModel)
        put("allowLocalHttp", allowLocalHttp)
        put("lastFetchedAtMs", lastFetchedAtMs)
        put(
            "cachedModels",
            JSONArray().apply {
                cachedModels.forEach { put(it.toJson()) }
            }
        )
    }

    companion object {
        fun fromJson(obj: JSONObject, decrypt: (String) -> String): AiProviderConfig? {
            val id = obj.optString("id").trim()
            val name = obj.optString("name").trim()
            if (id.isEmpty() || name.isEmpty()) return null
            val type = AiProviderType.fromId(obj.optString("type"))
            val baseUrl = obj.optString("baseUrl", type.defaultBaseUrl).trim()
            val encKey = obj.optString("encApiKey", "")
            val plainKey = obj.optString("apiKey", "")
            val resolvedKey = when {
                encKey.isNotEmpty() -> decrypt(encKey)
                plainKey.isNotEmpty() -> plainKey
                else -> ""
            }
            val modelsArr = obj.optJSONArray("cachedModels")
            val models = buildList {
                if (modelsArr != null) {
                    for (i in 0 until modelsArr.length()) {
                        val m = modelsArr.optJSONObject(i)?.let { AiModelInfo.fromJson(it) }
                        if (m != null) add(m)
                    }
                }
            }
            return AiProviderConfig(
                id = id,
                name = name,
                type = type,
                baseUrl = baseUrl.ifEmpty { type.defaultBaseUrl },
                apiKey = resolvedKey,
                selectedModel = obj.optString("selectedModel", "").trim(),
                allowLocalHttp = obj.optBoolean("allowLocalHttp", false),
                cachedModels = models,
                lastFetchedAtMs = obj.optLong("lastFetchedAtMs", 0L)
            )
        }
    }
}

sealed interface AiFetchResult {
    data class Success(val models: List<AiModelInfo>) : AiFetchResult
    data class HttpError(val code: Int, val detail: String) : AiFetchResult
    data class ValidationError(val detail: String) : AiFetchResult
    data class NetworkError(val detail: String) : AiFetchResult
}
