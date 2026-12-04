package com.instareader.next.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.speech.tts.TextToSpeech
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.instareader.next.tts.LanguageHelper
import com.instareader.next.tts.TtsEngineInfo
import com.instareader.next.tts.TtsEngineManager
import com.instareader.next.tts.TtsLanguageStatus
import com.instareader.next.tts.TtsVoiceCategory
import com.instareader.next.tts.TtsVoiceInfo
import com.instareader.next.ui.InstaReaderViewModel
import com.instareader.next.ui.components.AccessibleButton
import com.instareader.next.ui.components.AccessibleDropdownSelector
import com.instareader.next.ui.components.AccessibleSectionHeader
import com.instareader.next.ui.components.AccessibleSwitchRow
import com.instareader.next.ui.components.DropdownChoice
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
    val books by viewModel.audiobooks.collectAsState()
    val engines by viewModel.installedEngines.collectAsState()
    val voices by viewModel.availableVoices.collectAsState()
    val savedPrefs by viewModel.voicePreferences.collectAsState()
    val langStatus by viewModel.ttsLanguageStatus.collectAsState()
    val isArabicUi = prefs.appLanguage == "ar"

    var selectedLang by remember(initialLanguageCode) {
        mutableStateOf(initialLanguageCode?.takeIf { it.isNotBlank() } ?: prefs.appLanguage)
    }
    var selectedEngine by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        viewModel.loadTtsEngines()
    }

    LaunchedEffect(engines, selectedLang) {
        val saved = savedPrefs.firstOrNull { it.langCode.equals(selectedLang, ignoreCase = true) }
        val resolvedEngine = saved?.ttsPackageName?.takeIf { pkg -> engines.any { it.packageName == pkg } }
            ?: engines.firstOrNull { it.isSystemDefault }?.packageName
            ?: engines.firstOrNull()?.packageName
            ?: ""
        if (resolvedEngine.isNotEmpty()) {
            selectedEngine = resolvedEngine
            viewModel.loadVoices(resolvedEngine, selectedLang)
        }
    }

    val quickLanguageCodes = remember(savedPrefs, books, prefs.appLanguage, selectedLang) {
        linkedSetOf<String>().apply {
            add(selectedLang)
            add(prefs.appLanguage)
            savedPrefs.forEach { add(it.langCode) }
            books.forEach { if (it.languageCode.isNotBlank()) add(it.languageCode) }
        }.toList()
    }

    val allLangChoices = remember(savedPrefs, isArabicUi) {
        LanguageHelper.supportedLanguages.map { lang ->
            val saved = savedPrefs.firstOrNull { it.langCode.equals(lang.code, ignoreCase = true) }
            val primary = if (isArabicUi) lang.arabicName else lang.englishName
            val secondary = if (isArabicUi) lang.englishName else lang.arabicName
            val engineLabel = saved?.let { pref ->
                engines.firstOrNull { it.packageName == pref.ttsPackageName }?.label ?: pref.ttsPackageName
            }
            DropdownChoice(
                value = lang.code,
                label = primary,
                subtitle = "$secondary (${lang.code})",
                badge = engineLabel
            )
        }
    }

    val engineChoices = remember(engines, s.systemDefaultBadge) {
        engines.map { engine ->
            DropdownChoice(
                value = engine.packageName,
                label = engine.label,
                subtitle = engine.packageName,
                badge = if (engine.isSystemDefault) s.systemDefaultBadge else null
            )
        }
    }

    val currentSavedForLang = savedPrefs.firstOrNull { it.langCode.equals(selectedLang, ignoreCase = true) }
    val selectedLangDisplay = LanguageHelper.displayName(selectedLang, isArabicUi)
    val selectedEngineObj: TtsEngineInfo? = engines.firstOrNull { it.packageName == selectedEngine }

    val offlineVoices = remember(voices) { voices.filter { it.category == TtsVoiceCategory.INSTALLED_OFFLINE } }
    val networkVoices = remember(voices) { voices.filter { it.category == TtsVoiceCategory.NETWORK } }
    val missingVoices = remember(voices) { voices.filter { it.category == TtsVoiceCategory.NOT_INSTALLED } }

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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (quickLanguageCodes.isNotEmpty()) {
                AccessibleSectionHeader(s.configuredLanguagesHeader)
                quickLanguageCodes.forEach { code ->
                    val pref = savedPrefs.firstOrNull { it.langCode.equals(code, ignoreCase = true) }
                    val langTitle = LanguageHelper.displayName(code, isArabicUi)
                    val engineText = pref?.let { p ->
                        val engName = engines.firstOrNull { it.packageName == p.ttsPackageName }?.label
                            ?: p.ttsPackageName
                        val voiceLabel = p.voiceName.takeIf { it.isNotBlank() }?.let {
                            " · ${TtsEngineManager.simplifyVoiceCode(it)}"
                        }.orEmpty()
                        "$engName$voiceLabel"
                    } ?: s.defaultFallbackHint
                    val isCurrent = code.equals(selectedLang, ignoreCase = true)
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (isCurrent) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            }
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(langTitle, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = engineText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (pref != null) {
                                IconButton(onClick = { viewModel.deleteVoicePreference(pref.langCode) }) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "${s.resetLanguageVoice}: $langTitle"
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = { selectedLang = code },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text(if (isCurrent) s.selectedState else s.selectAction)
                            }
                        }
                    }
                }
            }

            HorizontalDivider()
            AccessibleSectionHeader(s.selectLanguage)
            AccessibleDropdownSelector(
                label = s.selectLanguage,
                selectedLabel = "$selectedLangDisplay ($selectedLang)",
                options = allLangChoices,
                selectedValue = selectedLang,
                onSelect = { code -> selectedLang = code },
                showSearch = true,
                searchPlaceholder = s.searchLang
            )

            AccessibleSectionHeader(s.selectTtsEngine)
            if (engines.isNotEmpty()) {
                AccessibleDropdownSelector(
                    label = s.selectTtsEngine,
                    selectedLabel = selectedEngineObj?.label ?: s.selectAction,
                    options = engineChoices,
                    selectedValue = selectedEngine,
                    onSelect = { pkg ->
                        selectedEngine = pkg
                        viewModel.loadVoices(pkg, selectedLang)
                    },
                    showSearch = engines.size > 6
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        if (selectedEngine.isNotEmpty()) {
                            viewModel.saveVoicePreference(selectedLang, selectedEngine, "", selectedLang)
                            viewModel.showToast(s.voiceSaved)
                        }
                    },
                    enabled = selectedEngine.isNotEmpty(),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Text(s.selectAction)
                }
                OutlinedButton(
                    onClick = {
                        val ttsIntent = Intent("com.android.settings.TTS_SETTINGS")
                        runCatching { context.startActivity(ttsIntent) }
                            .onFailure {
                                runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS)) }
                            }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Text(s.openSystemTtsSettings)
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { liveRegion = LiveRegionMode.Polite }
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
                        AccessibleButton(
                            text = s.installVoiceDataAction,
                            onClick = {
                                val installIntent = Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).apply {
                                    if (selectedEngine.isNotEmpty()) setPackage(selectedEngine)
                                }
                                runCatching { context.startActivity(installIntent) }
                                    .onFailure {
                                        runCatching { context.startActivity(Intent("com.android.settings.TTS_SETTINGS")) }
                                    }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            AccessibleSectionHeader(s.selectVoice)
            if (voices.isEmpty()) {
                Text(s.noVoicesForLanguage, style = MaterialTheme.typography.bodyMedium)
                if (selectedEngine.isNotEmpty()) {
                    AccessibleButton(
                        text = s.listenSample,
                        onClick = {
                            viewModel.previewVoice(selectedEngine, selectedLang, null, selectedLang)
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            } else {
                val activeVoiceName = currentSavedForLang?.takeIf {
                    it.ttsPackageName == selectedEngine
                }?.voiceName

                VoiceCategorySection(
                    header = s.installedVoicesHeader,
                    voices = offlineVoices,
                    activeVoiceName = activeVoiceName,
                    selectedEngine = selectedEngine,
                    selectedLang = selectedLang,
                    viewModel = viewModel
                )
                VoiceCategorySection(
                    header = s.networkVoicesHeader,
                    voices = networkVoices,
                    activeVoiceName = activeVoiceName,
                    selectedEngine = selectedEngine,
                    selectedLang = selectedLang,
                    viewModel = viewModel
                )
                VoiceCategorySection(
                    header = s.downloadableVoicesHeader,
                    voices = missingVoices,
                    activeVoiceName = activeVoiceName,
                    selectedEngine = selectedEngine,
                    selectedLang = selectedLang,
                    viewModel = viewModel
                )
            }
        }
    }
}

@Composable
private fun VoiceCategorySection(
    header: String,
    voices: List<TtsVoiceInfo>,
    activeVoiceName: String?,
    selectedEngine: String,
    selectedLang: String,
    viewModel: InstaReaderViewModel
) {
    if (voices.isEmpty()) return
    val s = LocalAppStrings.current
    AccessibleSectionHeader(header)
    voices.forEach { v ->
        VoiceChoiceCard(
            voice = v,
            isCurrent = v.name == activeVoiceName,
            onPreview = {
                viewModel.previewVoice(selectedEngine, selectedLang, v.name, v.localeTag)
            },
            onSelect = {
                viewModel.saveVoicePreference(selectedLang, selectedEngine, v.name, v.localeTag)
                viewModel.showToast(s.voiceSaved)
            }
        )
    }
}

@Composable
private fun VoiceChoiceCard(
    voice: TtsVoiceInfo,
    isCurrent: Boolean,
    onPreview: () -> Unit,
    onSelect: () -> Unit
) {
    val s = LocalAppStrings.current
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (isCurrent) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            }
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            val title = if (isCurrent) {
                "${voice.displayLabel} · ${voice.qualityLabel} (${s.selectedState})"
            } else {
                "${voice.displayLabel} · ${voice.qualityLabel}"
            }
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onPreview,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(s.listenSample)
                }
                AccessibleButton(
                    text = if (isCurrent) s.selectedState else s.selectAction,
                    onClick = onSelect
                )
            }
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
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            s.tutorialSections.forEach { section ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AccessibleSectionHeader(section.title)
                        Text(text = section.body, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(
    onShareApp: () -> Unit,
    onBack: () -> Unit
) {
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
                text = s.shareAppAction,
                onClick = onShareApp,
                modifier = Modifier.fillMaxWidth()
            )
            AccessibleButton(
                text = s.reportBugAction,
                onClick = {
                    val uri = Uri.parse("https://github.com/AbdulAziz-Hatem/instareader-next/issues/new/choose")
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                },
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedButton(
                onClick = {
                    val uri = Uri.parse("https://github.com/AbdulAziz-Hatem/instareader-next")
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Text(s.openGithubRepo)
            }
        }
    }
}
