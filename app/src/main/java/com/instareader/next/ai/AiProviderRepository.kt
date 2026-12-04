package com.instareader.next.ai

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray

private val Context.aiProvidersDataStore: DataStore<Preferences> by preferencesDataStore(name = "instareader_ai_providers")

data class AiProvidersState(
    val providers: List<AiProviderConfig> = emptyList(),
    val activeProviderId: String? = null
) {
    val activeProvider: AiProviderConfig?
        get() = providers.firstOrNull { it.id == activeProviderId } ?: providers.firstOrNull()
}

/**
 * Persists encrypted multi-provider AI configurations (`Gemini`, `OpenAI-compatible`, `Anthropic`)
 * inside `datastore/` (excluded from cloud backups) and migrates legacy single-key settings once.
 */
class AiProviderRepository(
    private val context: Context,
    private val cipher: SecretCipher = AndroidKeystoreCipher()
) {
    private object Keys {
        val PROVIDERS_JSON = stringPreferencesKey("providers_json")
        val ACTIVE_ID = stringPreferencesKey("active_provider_id")
        val LEGACY_MIGRATED = booleanPreferencesKey("legacy_gemini_migrated")
    }

    val stateFlow: Flow<AiProvidersState> = context.aiProvidersDataStore.data.map { prefs ->
        val raw = prefs[Keys.PROVIDERS_JSON].orEmpty()
        val list = decodeProviders(raw)
        val activeId = prefs[Keys.ACTIVE_ID]
        AiProvidersState(
            providers = list,
            activeProviderId = activeId?.takeIf { id -> list.any { it.id == id } } ?: list.firstOrNull()?.id
        )
    }

    suspend fun migrateLegacyGeminiIfNeeded(legacyApiKey: String, legacyModel: String) {
        val trimmedKey = legacyApiKey.trim()
        val current = context.aiProvidersDataStore.data.first()
        if (current[Keys.LEGACY_MIGRATED] == true) return

        context.aiProvidersDataStore.edit { prefs ->
            prefs[Keys.LEGACY_MIGRATED] = true
            val existing = decodeProviders(prefs[Keys.PROVIDERS_JSON].orEmpty())
            if (existing.isEmpty() && trimmedKey.isNotEmpty()) {
                val migrated = AiProviderConfig(
                    name = "Google Gemini API",
                    type = AiProviderType.GEMINI,
                    baseUrl = AiProviderType.GEMINI.defaultBaseUrl,
                    apiKey = trimmedKey,
                    selectedModel = legacyModel.trim().ifEmpty { AiProviderType.GEMINI.defaultSampleModel }
                )
                prefs[Keys.PROVIDERS_JSON] = encodeProviders(listOf(migrated))
                prefs[Keys.ACTIVE_ID] = migrated.id
            }
        }
    }

    suspend fun upsertProvider(config: AiProviderConfig, setActive: Boolean = true) {
        context.aiProvidersDataStore.edit { prefs ->
            val current = decodeProviders(prefs[Keys.PROVIDERS_JSON].orEmpty()).toMutableList()
            val idx = current.indexOfFirst { it.id == config.id }
            if (idx >= 0) {
                current[idx] = config
            } else {
                current.add(config)
            }
            prefs[Keys.PROVIDERS_JSON] = encodeProviders(current)
            if (setActive || prefs[Keys.ACTIVE_ID].isNullOrBlank()) {
                prefs[Keys.ACTIVE_ID] = config.id
            }
        }
    }

    suspend fun setActiveProvider(providerId: String) {
        context.aiProvidersDataStore.edit { prefs ->
            val current = decodeProviders(prefs[Keys.PROVIDERS_JSON].orEmpty())
            if (current.any { it.id == providerId }) {
                prefs[Keys.ACTIVE_ID] = providerId
            }
        }
    }

    suspend fun setProviderModel(providerId: String, modelId: String) {
        context.aiProvidersDataStore.edit { prefs ->
            val current = decodeProviders(prefs[Keys.PROVIDERS_JSON].orEmpty())
            val updated = current.map { p ->
                if (p.id == providerId) p.copy(selectedModel = modelId.trim()) else p
            }
            prefs[Keys.PROVIDERS_JSON] = encodeProviders(updated)
        }
    }

    suspend fun updateCachedModels(providerId: String, models: List<AiModelInfo>) {
        context.aiProvidersDataStore.edit { prefs ->
            val current = decodeProviders(prefs[Keys.PROVIDERS_JSON].orEmpty())
            val updated = current.map { p ->
                if (p.id == providerId) {
                    val chosen = p.selectedModel.takeIf { it.isNotBlank() && models.any { m -> m.id == it } }
                        ?: p.selectedModel.takeIf { it.isNotBlank() }
                        ?: models.firstOrNull { it.supportsVisionHint }?.id
                        ?: models.firstOrNull()?.id
                        ?: ""
                    p.copy(
                        selectedModel = chosen,
                        cachedModels = models,
                        lastFetchedAtMs = System.currentTimeMillis()
                    )
                } else {
                    p
                }
            }
            prefs[Keys.PROVIDERS_JSON] = encodeProviders(updated)
        }
    }

    suspend fun deleteProvider(providerId: String) {
        context.aiProvidersDataStore.edit { prefs ->
            val filtered = decodeProviders(prefs[Keys.PROVIDERS_JSON].orEmpty())
                .filterNot { it.id == providerId }
            prefs[Keys.PROVIDERS_JSON] = encodeProviders(filtered)
            if (prefs[Keys.ACTIVE_ID] == providerId) {
                prefs[Keys.ACTIVE_ID] = filtered.firstOrNull()?.id ?: ""
            }
        }
    }

    private fun decodeProviders(raw: String): List<AiProviderConfig> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i)?.let {
                        AiProviderConfig.fromJson(it) { enc -> cipher.decrypt(enc) }
                    }
                    if (item != null) add(item)
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeProviders(list: List<AiProviderConfig>): String =
        JSONArray().apply {
            list.forEach { cfg ->
                put(cfg.toJson(cipher.encrypt(cfg.apiKey)))
            }
        }.toString()
}
