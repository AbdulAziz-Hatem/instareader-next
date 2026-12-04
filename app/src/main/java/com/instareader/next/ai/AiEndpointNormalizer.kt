package com.instareader.next.ai

import com.instareader.next.extraction.TextAndWebExtractor
import java.net.InetAddress
import java.net.URI

data class NormalizedAiEndpoint(
    val canonicalBaseUrl: String,
    val modelsUrl: String,
    val isLocalOrLan: Boolean
) {
    fun inferenceUrl(type: AiProviderType, model: String): String {
        val cleanModel = model.trim().removePrefix("models/")
        return when (type) {
            AiProviderType.GEMINI -> "$canonicalBaseUrl/v1beta/models/$cleanModel:generateContent"
            AiProviderType.OPENAI_COMPATIBLE -> "$canonicalBaseUrl/chat/completions"
            AiProviderType.ANTHROPIC -> "$canonicalBaseUrl/v1/messages"
        }
    }
}

/**
 * Validates, normalizes, and secures custom or official AI provider base URLs so pasted full paths
 * (such as `/v1beta` or `/chat/completions`) never cause double-path 404s, remote endpoints require
 * HTTPS, and local LAN/localhost servers (e.g. Ollama) require explicit user opt-in.
 */
object AiEndpointNormalizer {

    fun normalize(
        rawBaseUrl: String,
        type: AiProviderType,
        allowLocalHttp: Boolean
    ): Result<NormalizedAiEndpoint> {
        val trimmed = rawBaseUrl.trim().ifEmpty { type.defaultBaseUrl }
        val withScheme = if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            val looksLocal = looksLikeLocalLiteral(trimmed.substringBefore('/').substringBefore(':'))
            val scheme = if (looksLocal && allowLocalHttp) "http://" else "https://"
            "$scheme$trimmed"
        }

        val parsed = runCatching { URI(withScheme) }.getOrNull()
            ?: return Result.failure(IllegalArgumentException("Invalid endpoint URL"))
        val scheme = parsed.scheme?.lowercase()
        val rawHost = parsed.host?.lowercase()?.trim('[', ']')
        if (scheme !in setOf("http", "https") || rawHost.isNullOrBlank()) {
            return Result.failure(IllegalArgumentException("Endpoint URL must use http or https with a valid host"))
        }

        val isLocal = isLocalOrPrivateHost(rawHost)
        if (isLocal && !allowLocalHttp) {
            return Result.failure(
                IllegalArgumentException("Local/LAN endpoint requires enabling 'Allow local HTTP' for this provider")
            )
        }
        if (!isLocal && scheme != "https") {
            return Result.failure(
                IllegalArgumentException("Remote AI endpoints must use HTTPS to protect your API key")
            )
        }

        val cleanedPath = normalizePath(parsed.path.orEmpty(), type)
        val authority = if (parsed.port > 0) {
            val hostFormatted = if (rawHost.contains(':')) "[$rawHost]" else rawHost
            "$hostFormatted:${parsed.port}"
        } else {
            if (rawHost.contains(':')) "[$rawHost]" else rawHost
        }

        val canonicalBase = "$scheme://$authority$cleanedPath".trimEnd('/')
        val modelsUrl = when (type) {
            AiProviderType.GEMINI -> "$canonicalBase/v1beta/models"
            AiProviderType.OPENAI_COMPATIBLE -> "$canonicalBase/models"
            AiProviderType.ANTHROPIC -> "$canonicalBase/v1/models"
        }

        return Result.success(
            NormalizedAiEndpoint(
                canonicalBaseUrl = canonicalBase,
                modelsUrl = modelsUrl,
                isLocalOrLan = isLocal
            )
        )
    }

    private fun normalizePath(rawPath: String, type: AiProviderType): String {
        var path = rawPath.trim().trimEnd('/')
        if (path.isEmpty() || path == "/") {
            return if (type == AiProviderType.OPENAI_COMPATIBLE) "/v1" else ""
        }

        val suffixesToStrip = when (type) {
            AiProviderType.GEMINI -> listOf(
                ":generateContent",
                "/models",
                "/v1beta",
                "/v1"
            )
            AiProviderType.OPENAI_COMPATIBLE -> listOf(
                "/chat/completions",
                "/responses",
                "/models"
            )
            AiProviderType.ANTHROPIC -> listOf(
                "/v1/messages",
                "/v1/models",
                "/messages",
                "/models",
                "/v1"
            )
        }

        if (type == AiProviderType.GEMINI) {
            // Strip `/v1beta/models/{model}:generateContent` if user pasted full call URL
            val genIdx = path.indexOf("/v1beta")
            if (genIdx >= 0) {
                path = path.substring(0, genIdx)
            }
        }

        var changed = true
        while (changed) {
            changed = false
            for (suffix in suffixesToStrip) {
                if (path.endsWith(suffix, ignoreCase = true)) {
                    path = path.dropLast(suffix.length).trimEnd('/')
                    changed = true
                }
            }
        }

        if (type == AiProviderType.OPENAI_COMPATIBLE && path.isEmpty()) {
            return "/v1"
        }
        return if (path.isEmpty()) "" else if (path.startsWith('/')) path else "/$path"
    }

    internal fun isLocalOrPrivateHost(host: String): Boolean {
        val clean = host.substringBefore('%').trim().lowercase()
        if (looksLikeLocalLiteral(clean)) return true
        // Only treat explicit IP literals offline-deterministically; hostname DNS resolves at connection time
        val ipBytes = runCatching {
            if (clean.all { it.isDigit() || it == '.' || it == ':' || it in 'a'..'f' }) {
                InetAddress.getByName(clean).address
            } else {
                null
            }
        }.getOrNull()
        return ipBytes != null && !TextAndWebExtractor.isPublicIpBytes(ipBytes)
    }

    private fun looksLikeLocalLiteral(host: String): Boolean =
        host == "localhost" ||
            host.endsWith(".localhost") ||
            host.endsWith(".local") ||
            host.endsWith(".internal") ||
            host == "127.0.0.1" ||
            host == "::1" ||
            host.startsWith("10.") ||
            host.startsWith("192.168.") ||
            RFC1918_172_REGEX.containsMatchIn(host)

    private val RFC1918_172_REGEX = Regex("^172\\.(1[6-9]|2\\d|3[01])\\.")
}
