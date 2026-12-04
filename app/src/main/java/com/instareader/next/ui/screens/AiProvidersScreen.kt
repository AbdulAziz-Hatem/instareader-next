package com.instareader.next.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.instareader.next.ai.AiProviderConfig
import com.instareader.next.ai.AiProviderPreset
import com.instareader.next.ai.AiProviderType
import com.instareader.next.ui.InstaReaderViewModel
import com.instareader.next.ui.components.AccessibleButton
import com.instareader.next.ui.components.AccessibleDropdownSelector
import com.instareader.next.ui.components.AccessibleSectionHeader
import com.instareader.next.ui.components.AccessibleSwitchRow
import com.instareader.next.ui.components.DropdownChoice
import com.instareader.next.ui.strings.LocalAppStrings

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiProvidersScreen(
    viewModel: InstaReaderViewModel,
    onBack: () -> Unit
) {
    val s = LocalAppStrings.current
    val prefs by viewModel.preferences.collectAsState()
    val aiState by viewModel.aiProvidersState.collectAsState()
    val isFetching by viewModel.isFetchingModels.collectAsState()
    val fetchStatus by viewModel.modelFetchStatus.collectAsState()
    val isArabic = prefs.appLanguage == "ar"

    var editingProvider by remember { mutableStateOf<AiProviderConfig?>(null) }
    var isCreatingNew by remember { mutableStateOf(false) }
    var deleteCandidate by remember { mutableStateOf<AiProviderConfig?>(null) }
    var manualModelDraft by remember(aiState.activeProvider?.id, aiState.activeProvider?.selectedModel) {
        mutableStateOf(aiState.activeProvider?.selectedModel.orEmpty())
    }

    val active = aiState.activeProvider

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(s.ocrSettings, modifier = Modifier.semantics { heading() }) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = s.back)
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            viewModel.clearModelFetchStatus()
                            isCreatingNew = true
                            editingProvider = AiProviderConfig(
                                name = if (isArabic) "مزود Gemini" else "Google Gemini API",
                                type = AiProviderType.GEMINI,
                                baseUrl = AiProviderType.GEMINI.defaultBaseUrl,
                                selectedModel = AiProviderType.GEMINI.defaultSampleModel
                            )
                        }
                    ) {
                        Icon(Icons.Default.Add, contentDescription = s.addAiProvider)
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (isFetching) {
                Text(
                    text = s.fetchingModelsProgress,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            fetchStatus?.let { (message, isError) ->
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (isError) {
                            MaterialTheme.colorScheme.errorContainer
                        } else {
                            MaterialTheme.colorScheme.secondaryContainer
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { liveRegion = LiveRegionMode.Polite }
                ) {
                    Text(
                        text = message,
                        color = if (isError) {
                            MaterialTheme.colorScheme.onErrorContainer
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            if (aiState.providers.isEmpty()) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(s.noProvidersConfigured, style = MaterialTheme.typography.bodyLarge)
                        AccessibleButton(
                            text = s.addAiProvider,
                            onClick = {
                                isCreatingNew = true
                                editingProvider = AiProviderConfig(
                                    name = "Google Gemini API",
                                    type = AiProviderType.GEMINI,
                                    baseUrl = AiProviderType.GEMINI.defaultBaseUrl,
                                    selectedModel = AiProviderType.GEMINI.defaultSampleModel
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            } else {
                AccessibleSectionHeader(s.aiProviderLabel)
                val providerChoices = aiState.providers.map { cfg ->
                    DropdownChoice(
                        value = cfg.id,
                        label = cfg.name,
                        subtitle = "${cfg.type.id} · ${cfg.baseUrl}",
                        badge = cfg.selectedModel.takeIf { it.isNotBlank() }
                    )
                }
                AccessibleDropdownSelector(
                    label = s.aiProviderLabel,
                    selectedLabel = active?.name ?: "-",
                    options = providerChoices,
                    selectedValue = active?.id,
                    onSelect = { id -> viewModel.setActiveAiProvider(id) },
                    showSearch = providerChoices.size > 5
                )

                if (active != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                isCreatingNew = false
                                editingProvider = active
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(s.editAiProvider)
                        }
                        OutlinedButton(
                            onClick = { deleteCandidate = active },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = "${s.delete}: ${active.name}")
                        }
                    }

                    HorizontalDivider()
                    AccessibleSectionHeader(s.modelsCountLabel(active.cachedModels.size))

                    AccessibleButton(
                        text = s.fetchModelsAction,
                        enabled = !isFetching,
                        onClick = { viewModel.fetchModelsForProvider(active) },
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (active.cachedModels.isNotEmpty()) {
                        val modelChoices = active.cachedModels.map { m ->
                            DropdownChoice(
                                value = m.id,
                                label = m.displayName,
                                subtitle = if (m.displayName != m.id) m.id else null,
                                badge = if (m.supportsVisionHint) s.visionSupportedBadge else null
                            )
                        }
                        val activeModelObj = active.cachedModels.firstOrNull { it.id == active.selectedModel }
                        AccessibleDropdownSelector(
                            label = s.aiModelLabel,
                            selectedLabel = activeModelObj?.let { "${it.displayName} (${it.id})" }
                                ?: active.selectedModel.ifBlank { s.selectAction },
                            options = modelChoices,
                            selectedValue = active.selectedModel,
                            onSelect = { modelId ->
                                manualModelDraft = modelId
                                viewModel.selectAiModel(active.id, modelId)
                            },
                            showSearch = true
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = manualModelDraft,
                            onValueChange = { manualModelDraft = it },
                            label = { Text(s.manualModelFallback) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        AccessibleButton(
                            text = s.save,
                            onClick = {
                                val trimmed = manualModelDraft.trim()
                                if (trimmed.isNotEmpty()) {
                                    viewModel.selectAiModel(active.id, trimmed)
                                    viewModel.showToast(s.providerSavedMsg)
                                }
                            }
                        )
                    }
                }

                HorizontalDivider()
                AccessibleButton(
                    text = s.addAiProvider,
                    onClick = {
                        viewModel.clearModelFetchStatus()
                        isCreatingNew = true
                        editingProvider = AiProviderConfig(
                            name = "OpenAI API",
                            type = AiProviderType.OPENAI_COMPATIBLE,
                            baseUrl = AiProviderType.OPENAI_COMPATIBLE.defaultBaseUrl,
                            selectedModel = ""
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    editingProvider?.let { initial ->
        AiProviderEditorDialog(
            initial = initial,
            isNew = isCreatingNew,
            isArabic = isArabic,
            onSave = { updated, autoFetch ->
                editingProvider = null
                viewModel.saveAiProvider(updated, fetchAfterSave = autoFetch)
            },
            onDismiss = { editingProvider = null }
        )
    }

    deleteCandidate?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text(s.delete) },
            text = { Text("${s.deleteAiProviderConfirm} (${target.name})") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteAiProvider(target.id)
                    deleteCandidate = null
                }) { Text(s.yes) }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) { Text(s.no) }
            }
        )
    }
}

@Composable
private fun AiProviderEditorDialog(
    initial: AiProviderConfig,
    isNew: Boolean,
    isArabic: Boolean,
    onSave: (AiProviderConfig, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val s = LocalAppStrings.current
    var name by remember(initial.id) { mutableStateOf(initial.name) }
    var type by remember(initial.id) { mutableStateOf(initial.type) }
    var baseUrl by remember(initial.id) { mutableStateOf(initial.baseUrl) }
    var apiKey by remember(initial.id) { mutableStateOf(initial.apiKey) }
    var allowLocalHttp by remember(initial.id) { mutableStateOf(initial.allowLocalHttp) }
    var manualModel by remember(initial.id) { mutableStateOf(initial.selectedModel) }
    var selectedPreset by remember(initial.id) { mutableStateOf<AiProviderPreset?>(null) }

    val presetChoices = AiProviderPreset.entries.map { p ->
        DropdownChoice(
            value = p,
            label = if (isArabic) p.labelAr else p.labelEn,
            subtitle = p.defaultBaseUrl
        )
    }
    val typeChoices = listOf(
        DropdownChoice(AiProviderType.GEMINI, "Google Gemini API", AiProviderType.GEMINI.defaultBaseUrl),
        DropdownChoice(AiProviderType.OPENAI_COMPATIBLE, "OpenAI / Compatible API", AiProviderType.OPENAI_COMPATIBLE.defaultBaseUrl),
        DropdownChoice(AiProviderType.ANTHROPIC, "Anthropic Claude API", AiProviderType.ANTHROPIC.defaultBaseUrl)
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) s.addAiProvider else s.editAiProvider) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (isNew) {
                    AccessibleDropdownSelector(
                        label = s.providerPresetLabel,
                        selectedLabel = selectedPreset?.let { if (isArabic) it.labelAr else it.labelEn } ?: s.selectAction,
                        options = presetChoices,
                        selectedValue = selectedPreset,
                        onSelect = { preset ->
                            selectedPreset = preset
                            type = preset.type
                            baseUrl = preset.defaultBaseUrl
                            allowLocalHttp = preset.allowsLocalHttpByDefault
                            name = if (isArabic) preset.labelAr else preset.labelEn
                            manualModel = preset.type.defaultSampleModel
                        },
                        showSearch = false
                    )
                }

                AccessibleDropdownSelector(
                    label = s.providerTypeLabel,
                    selectedLabel = typeChoices.firstOrNull { it.value == type }?.label ?: type.id,
                    options = typeChoices,
                    selectedValue = type,
                    onSelect = { nextType ->
                        val prevDefault = type.defaultBaseUrl
                        type = nextType
                        if (baseUrl.isBlank() || baseUrl == prevDefault) {
                            baseUrl = nextType.defaultBaseUrl
                        }
                    },
                    showSearch = false
                )

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(s.providerNameLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text(s.baseUrlLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text(s.apiKeyLabel) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                AccessibleSwitchRow(
                    title = s.allowLocalHttpLabel,
                    subtitle = s.allowLocalHttpDesc,
                    checked = allowLocalHttp,
                    onCheckedChange = { allowLocalHttp = it }
                )

                OutlinedTextField(
                    value = manualModel,
                    onValueChange = { manualModel = it },
                    label = { Text(s.manualModelFallback) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                AccessibleButton(
                    text = s.fetchModelsAction,
                    onClick = {
                        val cfg = initial.copy(
                            name = name.trim().ifEmpty { type.id },
                            type = type,
                            baseUrl = baseUrl.trim().ifEmpty { type.defaultBaseUrl },
                            apiKey = apiKey.trim(),
                            allowLocalHttp = allowLocalHttp,
                            selectedModel = manualModel.trim()
                        )
                        onSave(cfg, true)
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val cfg = initial.copy(
                    name = name.trim().ifEmpty { type.id },
                    type = type,
                    baseUrl = baseUrl.trim().ifEmpty { type.defaultBaseUrl },
                    apiKey = apiKey.trim(),
                    allowLocalHttp = allowLocalHttp,
                    selectedModel = manualModel.trim()
                )
                onSave(cfg, false)
            }) {
                Text(s.save)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(s.cancel) }
        }
    )
}
