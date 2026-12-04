package com.instareader.next.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.instareader.next.tts.LanguageHelper
import com.instareader.next.tts.TtsEngineManager
import com.instareader.next.tts.TtsLanguageStatus
import com.instareader.next.ui.InstaReaderViewModel
import com.instareader.next.ui.components.AccessibleButton
import com.instareader.next.ui.components.AccessibleSectionHeader
import com.instareader.next.ui.components.AccessibleSwitchRow
import com.instareader.next.ui.strings.LocalAppStrings

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PreferencesScreen(
    viewModel: InstaReaderViewModel,
    onBack: () -> Unit
) {
    val s = LocalAppStrings.current
    val prefs by viewModel.preferences.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(s.preferences, modifier = Modifier.semantics { heading() }) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = s.back)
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
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AccessibleSwitchRow(
                title = s.darkTheme,
                checked = prefs.darkTheme,
                onCheckedChange = { v -> viewModel.updatePreferences { it.copy(darkTheme = v) } }
            )
            AccessibleSwitchRow(
                title = s.readWithTalkback,
                subtitle = s.readWithTalkbackDesc,
                checked = prefs.readWithTalkback,
                onCheckedChange = { v -> viewModel.updatePreferences { it.copy(readWithTalkback = v) } }
            )
            AccessibleSwitchRow(
                title = s.readOnScreenOff,
                checked = prefs.readOnScreenTurnedOff,
                onCheckedChange = { v -> viewModel.updatePreferences { it.copy(readOnScreenTurnedOff = v) } }
            )
            AccessibleSwitchRow(
                title = s.readAutomatically,
                checked = prefs.readAutomatically,
                onCheckedChange = { v -> viewModel.updatePreferences { it.copy(readAutomatically = v) } }
            )
            AccessibleSwitchRow(
                title = s.volumeKeySeek,
                subtitle = s.volumeKeySeekDesc,
                checked = prefs.volumeKeySeek,
                onCheckedChange = { v -> viewModel.updatePreferences { it.copy(volumeKeySeek = v) } }
            )
            HorizontalDivider()
            AccessibleSwitchRow(
                title = s.processingSound,
                checked = prefs.processingSound,
                onCheckedChange = { v -> viewModel.updatePreferences { it.copy(processingSound = v) } }
            )
            AccessibleSwitchRow(
                title = s.pageVoiceUpdate,
                checked = prefs.pageProcessingVoiceUpdate,
                onCheckedChange = { v -> viewModel.updatePreferences { it.copy(pageProcessingVoiceUpdate = v) } }
            )
            AccessibleSwitchRow(
                title = s.pageTurnSound,
                checked = prefs.pageTurnSound,
                onCheckedChange = { v -> viewModel.updatePreferences { it.copy(pageTurnSound = v) } }
            )
            AccessibleSwitchRow(
                title = s.processCompleteSound,
                checked = prefs.processCompleteSound,
                onCheckedChange = { v -> viewModel.updatePreferences { it.copy(processCompleteSound = v) } }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TtsVoiceSettingsScreen(
    viewModel: InstaReaderViewModel,
    initialLanguageCode: String? = null,
    onBack: () -> Unit
) {
    val s = LocalAppStrings.current
    val context = LocalContext.current
    val prefs by viewModel.preferences.collectAsState()
    val engines by viewModel.installedEngines.collectAsState()
    val voices by viewModel.availableVoices.collectAsState()
    val savedPrefs by viewModel.voicePreferences.collectAsState()
    val langStatus by viewModel.ttsLanguageStatus.collectAsState()

    var selectedLang by remember(initialLanguageCode) {
        mutableStateOf(initialLanguageCode?.takeIf { it.isNotBlank() } ?: prefs.appLanguage)
    }
    var langQuery by remember { mutableStateOf("") }
    var selectedEngine by remember { mutableStateOf("") }

    val filteredLangs = remember(langQuery) {
        val q = langQuery.trim()
        if (q.isEmpty()) {
            LanguageHelper.supportedLanguages
        } else {
            LanguageHelper.supportedLanguages.filter {
                it.englishName.contains(q, ignoreCase = true) ||
                    it.arabicName.contains(q, ignoreCase = true) ||
                    it.code.contains(q, ignoreCase = true)
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.loadTtsEngines()
    }

    LaunchedEffect(engines, selectedLang) {
        val saved = savedPrefs.firstOrNull { it.langCode == selectedLang }
        val engineToLoad = saved?.ttsPackageName ?: engines.firstOrNull()?.packageName.orEmpty()
        if (engineToLoad.isNotEmpty()) {
            selectedEngine = engineToLoad
            viewModel.loadVoices(engineToLoad, selectedLang)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(s.ttsAndVoiceSettings, modifier = Modifier.semantics { heading() }) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = s.back)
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
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AccessibleSectionHeader(
                "${s.selectLanguage}: ${LanguageHelper.displayName(selectedLang, prefs.appLanguage == "ar")}"
            )
            OutlinedTextField(
                value = langQuery,
                onValueChange = { langQuery = it },
                label = { Text(s.searchLang) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filteredLangs, key = { it.code }) { lang ->
                    val active = selectedLang == lang.code
                    val label = if (prefs.appLanguage == "ar") lang.arabicName else lang.englishName
                    if (active) {
                        AccessibleButton(
                            text = label,
                            onClick = { selectedLang = lang.code },
                            modifier = Modifier.semantics { stateDescription = s.selectedState }
                        )
                    } else {
                        OutlinedButton(
                            onClick = { selectedLang = lang.code },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(label)
                        }
                    }
                }
            }

            AccessibleSectionHeader(s.selectTtsEngine)
            engines.forEach { engine ->
                val isSelected = selectedEngine == engine.packageName
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(engine.label, style = MaterialTheme.typography.titleMedium)
                            Text(engine.packageName, style = MaterialTheme.typography.bodyMedium)
                        }
                        AccessibleButton(
                            text = if (isSelected) s.selectedState else s.selectAction,
                            onClick = {
                                selectedEngine = engine.packageName
                                viewModel.loadVoices(engine.packageName, selectedLang)
                                viewModel.saveVoicePreference(selectedLang, engine.packageName, "", selectedLang)
                            }
                        )
                    }
                }
            }

            if (selectedEngine == TtsEngineManager.AUTO_TTS_PACKAGE) {
                Text(
                    text = s.autoTtsHint,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.secondary
                )
            }

            if (langStatus != null && langStatus != TtsLanguageStatus.AVAILABLE) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = s.ttsLangMissingMsg,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        OutlinedButton(
                            onClick = {
                                val ttsIntent = Intent("com.android.settings.TTS_SETTINGS")
                                runCatching { context.startActivity(ttsIntent) }
                                    .onFailure {
                                        runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS)) }
                                    }
                            },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(s.openSystemTtsSettings)
                        }
                    }
                }
            }

            AccessibleSectionHeader(s.selectVoice)
            if (voices.isEmpty()) {
                Text(s.noVoicesForLanguage)
                if (selectedEngine.isNotEmpty()) {
                    AccessibleButton(
                        text = s.listenSample,
                        onClick = {
                            viewModel.previewVoice(selectedEngine, selectedLang, null, selectedLang)
                        }
                    )
                }
            } else {
                val activeVoiceName = savedPrefs.firstOrNull { it.langCode == selectedLang }?.voiceName
                voices.forEach { v ->
                    val isCurrentVoice = v.name == activeVoiceName
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = if (isCurrentVoice) "${v.displayLabel} (${s.selectedState})" else v.displayLabel,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        viewModel.previewVoice(selectedEngine, selectedLang, v.name, v.localeTag)
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text(s.listenSample)
                                }
                                AccessibleButton(
                                    text = if (isCurrentVoice) s.selectedState else s.selectVoice,
                                    onClick = {
                                        viewModel.saveVoicePreference(
                                            selectedLang,
                                            selectedEngine,
                                            v.name,
                                            v.localeTag
                                        )
                                        viewModel.showToast(s.voiceSaved)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OcrSettingsScreen(
    viewModel: InstaReaderViewModel,
    onBack: () -> Unit
) {
    val s = LocalAppStrings.current
    val prefs by viewModel.preferences.collectAsState()
    var apiKey by remember(prefs.geminiApiKey) { mutableStateOf(prefs.geminiApiKey) }
    var modelName by remember(prefs.geminiModel) { mutableStateOf(prefs.geminiModel) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(s.ocrSettings, modifier = Modifier.semantics { heading() }) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = s.back)
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AccessibleSectionHeader(s.geminiApiKeyTitle)
            Text(s.geminiApiKeyDesc, style = MaterialTheme.typography.bodyMedium)
            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it },
                label = { Text(s.geminiApiKeyHint) },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = modelName,
                onValueChange = { modelName = it },
                label = { Text("Gemini Model") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            AccessibleButton(
                text = s.save,
                onClick = {
                    viewModel.updatePreferences {
                        it.copy(
                            geminiApiKey = apiKey.trim(),
                            geminiModel = modelName.trim().ifEmpty { "gemini-2.5-flash" }
                        )
                    }
                    viewModel.showToast(s.geminiKeySaved)
                    onBack()
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TutorialScreen(onBack: () -> Unit) {
    val s = LocalAppStrings.current
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(s.howToUseApp, modifier = Modifier.semantics { heading() }) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = s.back)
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
                .padding(16.dp)
        ) {
            Text(
                text = s.tutorialContent,
                style = MaterialTheme.typography.bodyLarge
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(onBack: () -> Unit) {
    val s = LocalAppStrings.current
    val context = LocalContext.current
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(s.aboutAndContact, modifier = Modifier.semantics { heading() }) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = s.back)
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
            AccessibleSectionHeader(s.appName)
            Text(text = s.aboutContent, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = s.privacyAssurance,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.secondary
            )
            AccessibleButton(
                text = s.openGithubRepo,
                onClick = {
                    val uri = Uri.parse("https://github.com/AbdulAziz-Hatem/instareader-next")
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
