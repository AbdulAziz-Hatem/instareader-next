package com.instareader.next.ai

import com.instareader.next.extraction.MultiProviderVisionOcrEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiProvidersTest {

    @Test
    fun endpointNormalizer_stripsDuplicateSuffixesAndEnforcesHttpsPolicy() {
        val gem = AiEndpointNormalizer.normalize(
            rawBaseUrl = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent",
            type = AiProviderType.GEMINI,
            allowLocalHttp = false
        ).getOrThrow()
        assertEquals("https://generativelanguage.googleapis.com", gem.canonicalBaseUrl)
        assertEquals("https://generativelanguage.googleapis.com/v1beta/models", gem.modelsUrl)
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent",
            gem.inferenceUrl(AiProviderType.GEMINI, "models/gemini-2.5-flash")
        )

        val openAi = AiEndpointNormalizer.normalize(
            rawBaseUrl = "https://api.openai.com/v1/chat/completions",
            type = AiProviderType.OPENAI_COMPATIBLE,
            allowLocalHttp = false
        ).getOrThrow()
        assertEquals("https://api.openai.com/v1", openAi.canonicalBaseUrl)
        assertEquals("https://api.openai.com/v1/models", openAi.modelsUrl)

        val openRouter = AiEndpointNormalizer.normalize(
            rawBaseUrl = "https://openrouter.ai/api/v1",
            type = AiProviderType.OPENAI_COMPATIBLE,
            allowLocalHttp = false
        ).getOrThrow()
        assertEquals("https://openrouter.ai/api/v1/models", openRouter.modelsUrl)
        assertEquals("https://openrouter.ai/api/v1/chat/completions", openRouter.inferenceUrl(AiProviderType.OPENAI_COMPATIBLE, "gpt-4o"))

        val remoteHttp = AiEndpointNormalizer.normalize(
            rawBaseUrl = "http://api.openai.com/v1",
            type = AiProviderType.OPENAI_COMPATIBLE,
            allowLocalHttp = true
        )
        assertTrue(remoteHttp.isFailure)

        val blockedLocal = AiEndpointNormalizer.normalize(
            rawBaseUrl = "http://192.168.1.40:11434/v1",
            type = AiProviderType.OPENAI_COMPATIBLE,
            allowLocalHttp = false
        )
        assertTrue(blockedLocal.isFailure)

        val allowedLocal = AiEndpointNormalizer.normalize(
            rawBaseUrl = "http://127.0.0.1:11434",
            type = AiProviderType.OPENAI_COMPATIBLE,
            allowLocalHttp = true
        ).getOrThrow()
        assertTrue(allowedLocal.isLocalOrLan)
        assertEquals("http://127.0.0.1:11434/v1/models", allowedLocal.modelsUrl)
    }

    @Test
    fun modelFetcher_parsesGeminiPaginationAndFiltersNonVisionTypes() {
        val json = """
            {
              "models": [
                {
                  "name": "models/gemini-2.5-flash",
                  "displayName": "Gemini 2.5 Flash",
                  "supportedGenerationMethods": ["generateContent"]
                },
                {
                  "name": "models/text-embedding-004",
                  "displayName": "Embedding 004",
                  "supportedGenerationMethods": ["embedContent"]
                }
              ],
              "nextPageToken": "page_2_tok"
            }
        """.trimIndent()
        val (models, nextToken) = AiModelFetcher.parseGeminiModelsResponse(json)
        assertEquals(1, models.size)
        assertEquals("gemini-2.5-flash", models[0].id)
        assertEquals("Gemini 2.5 Flash", models[0].displayName)
        assertEquals("page_2_tok", nextToken)
    }

    @Test
    fun modelFetcher_parsesOpenAiAndAnthropicLists() {
        val openAiJson = """
            {
              "data": [
                {"id": "gpt-4o-mini"},
                {"id": "whisper-1"},
                {"id": "gpt-4.1"}
              ]
            }
        """.trimIndent()
        val openAiModels = AiModelFetcher.parseOpenAiModelsResponse(openAiJson)
        assertEquals(listOf("gpt-4o-mini", "gpt-4.1"), openAiModels.map { it.id })

        val anthropicJson = """
            {
              "data": [
                {"id": "claude-sonnet-4-20250514", "display_name": "Claude Sonnet 4"}
              ]
            }
        """.trimIndent()
        val anthropicModels = AiModelFetcher.parseAnthropicModelsResponse(anthropicJson)
        assertEquals(1, anthropicModels.size)
        assertEquals("Claude Sonnet 4", anthropicModels[0].displayName)
    }

    @Test
    fun multiProviderOcr_parsesResponsesForAllThreeProtocols() {
        val gemResp = """{"candidates":[{"content":{"parts":[{"text":"Line 1"},{"text":"Line 2"}]}}]}"""
        assertEquals("Line 1\nLine 2", MultiProviderVisionOcrEngine.parseGeminiResponseText(gemResp))

        val oaiResp = """{"choices":[{"message":{"content":"OpenAI OCR text"}}]}"""
        assertEquals("OpenAI OCR text", MultiProviderVisionOcrEngine.parseOpenAiResponseText(oaiResp))

        val antResp = """{"content":[{"type":"text","text":"Claude OCR text"}]}"""
        assertEquals("Claude OCR text", MultiProviderVisionOcrEngine.parseAnthropicResponseText(antResp))

        val payload = MultiProviderVisionOcrEngine.buildAnthropicPayload("claude-sonnet-4-20250514", "Transcribe", "image/jpeg", "AAA=")
        assertEquals(4096, payload.getInt("max_tokens"))
        assertFalse(payload.getJSONArray("messages").isNull(0))
    }
}
