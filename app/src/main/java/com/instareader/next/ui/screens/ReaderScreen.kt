package com.instareader.next.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.instareader.next.data.model.ReadingNavMode
import com.instareader.next.tts.LanguageHelper
import com.instareader.next.ui.InstaReaderViewModel
import com.instareader.next.ui.components.AccessibleButton
import com.instareader.next.ui.components.AccessibleSectionHeader
import com.instareader.next.ui.strings.LocalAppStrings
import kotlin.math.roundToInt

enum class ActiveToolDialog {
    NONE,
    BOOKMARKS,
    SKIP_TEXT,
    NOTES,
    SEARCH,
    EDIT_PAGE,
    COPY_TEXT,
    STATS,
    TRANSLATE,
    SHARE,
    DOWNLOAD
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    viewModel: InstaReaderViewModel,
    onBack: () -> Unit,
    onOpenTtsSettings: () -> Unit,
    onOpenPreferences: () -> Unit
) {
    val s = LocalAppStrings.current
    val state by viewModel.readerState.collectAsState()
    val prefs by viewModel.preferences.collectAsState()
    val processing by viewModel.processing.collectAsState()

    var showToolsSheet by remember { mutableStateOf(false) }
    var showReaderSettingsSheet by remember { mutableStateOf(false) }
    var showGoToPageDialog by remember { mutableStateOf(false) }
    var showBookLangDialog by remember { mutableStateOf(false) }
    var activeTool by remember { mutableStateOf(ActiveToolDialog.NONE) }

    val book = state.book
    val currentPageObj = state.pages.firstOrNull { it.pageNumber == state.currentPageNumber }
    val pageText = currentPageObj?.text.orEmpty()
    val totalPages = state.pages.size.coerceAtLeast(1)

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = book?.name ?: s.appName,
                        maxLines = 1,
                        modifier = Modifier.semantics { heading() }
                    )
                },
                navigationIcon = {
                    IconButton(onClick = {
                        viewModel.pausePlayback()
                        onBack()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = s.back)
                    }
                },
                actions = {
                    IconButton(onClick = { showToolsSheet = true }) {
                        Icon(Icons.Default.Build, contentDescription = s.tools)
                    }
                    IconButton(onClick = { showReaderSettingsSheet = true }) {
                        Icon(Icons.Default.Settings, contentDescription = s.settings)
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp)
        ) {
            if (processing.isActive && (processing.bookId == book?.id || processing.isTranslating)) {
                Text(
                    text = if (processing.isTranslating) {
                        "${s.translatingWait} (${processing.currentPage}/${processing.totalPages})"
                    } else {
                        s.processingPageProgress(processing.currentPage, processing.totalPages)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                LinearProgressIndicator(
                    progress = {
                        if (processing.totalPages > 0) processing.currentPage.toFloat() / processing.totalPages else 0f
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = { showGoToPageDialog = true },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(s.pageOfTotal(state.currentPageNumber, totalPages))
                }
                Text(
                    text = LanguageHelper.displayName(book?.languageCode ?: "en", prefs.appLanguage == "ar"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.secondary
                )
            }

            // Accessible page text region (TalkBack explores page text natively without contentDescription override)
            Card(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                if (prefs.readWithTalkback) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AccessibleSectionHeader(s.talkbackPageTextLabel)
                        Text(
                            text = pageText.ifBlank { s.pageBlankMessage },
                            fontSize = prefs.fontSizeSp.sp,
                            lineHeight = (prefs.fontSizeSp * 1.45f).sp,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                } else if (state.units.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp)
                    ) {
                        Text(
                            text = s.pageBlankMessage,
                            fontSize = prefs.fontSizeSp.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    val listState = rememberLazyListState()
                    LaunchedEffect(state.currentUnitIndex, state.currentPageNumber) {
                        if (state.currentUnitIndex in state.units.indices) {
                            listState.animateScrollToItem(state.currentUnitIndex)
                        }
                    }
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        itemsIndexed(state.units, key = { idx, u -> "${state.currentPageNumber}_${idx}_${u.startWordIndex}" }) { idx, unit ->
                            val isActive = idx == state.currentUnitIndex
                            Text(
                                text = unit.text,
                                fontSize = prefs.fontSizeSp.sp,
                                lineHeight = (prefs.fontSizeSp * 1.45f).sp,
                                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                                color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { viewModel.jumpToUnit(idx) }
                                    .padding(vertical = 3.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Seek slider: scrubs units within a page, or scrubs pages in Page-by-page mode
            if (!prefs.readWithTalkback && (state.units.size > 1 || totalPages > 1)) {
                if (state.units.size > 1) {
                    Slider(
                        value = state.currentUnitIndex.toFloat(),
                        onValueChange = { target ->
                            val clamped = target.roundToInt().coerceIn(0, state.units.lastIndex)
                            if (clamped != state.currentUnitIndex) {
                                viewModel.jumpToUnit(clamped)
                            }
                        },
                        valueRange = 0f..state.units.lastIndex.toFloat(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { contentDescription = s.pageOfTotal(state.currentPageNumber, totalPages) }
                    )
                } else if (totalPages > 1) {
                    Slider(
                        value = state.currentPageNumber.toFloat(),
                        onValueChange = { target ->
                            val clamped = target.roundToInt().coerceIn(1, totalPages)
                            if (clamped != state.currentPageNumber) {
                                viewModel.goToPage(clamped)
                            }
                        },
                        valueRange = 1f..totalPages.toFloat(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { contentDescription = s.pageOfTotal(state.currentPageNumber, totalPages) }
                    )
                }
            }

            // Primary playback controls (WCAG 48dp+ touch targets)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { viewModel.previousUnit() },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Default.SkipPrevious, contentDescription = s.previous)
                }
                IconButton(
                    onClick = { viewModel.stepBackwardChunk() },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Default.FastRewind, contentDescription = s.rewind10s)
                }
                FilledIconButton(
                    onClick = { viewModel.togglePlayPause() },
                    modifier = Modifier.size(56.dp)
                ) {
                    Icon(
                        imageVector = if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (state.isPlaying) s.pause else s.play
                    )
                }
                IconButton(
                    onClick = { viewModel.replayCurrentUnit() },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Default.Replay, contentDescription = s.replay)
                }
                IconButton(
                    onClick = { viewModel.stepForwardChunk() },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Default.FastForward, contentDescription = s.forward10s)
                }
                IconButton(
                    onClick = { viewModel.nextUnit() },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Default.SkipNext, contentDescription = s.next)
                }
            }
        }
    }

    if (showToolsSheet) {
        ModalBottomSheet(onDismissRequest = { showToolsSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AccessibleSectionHeader(s.tools)
                AccessibleButton(s.bookmarks, { showToolsSheet = false; activeTool = ActiveToolDialog.BOOKMARKS }, Modifier.fillMaxWidth())
                AccessibleButton(s.notes, { showToolsSheet = false; activeTool = ActiveToolDialog.NOTES }, Modifier.fillMaxWidth())
                AccessibleButton(s.skipText, { showToolsSheet = false; activeTool = ActiveToolDialog.SKIP_TEXT }, Modifier.fillMaxWidth())
                AccessibleButton(s.searchText, { showToolsSheet = false; activeTool = ActiveToolDialog.SEARCH }, Modifier.fillMaxWidth())
                AccessibleButton(s.trackReading, { showToolsSheet = false; activeTool = ActiveToolDialog.STATS }, Modifier.fillMaxWidth())
                AccessibleButton(s.translate, { showToolsSheet = false; activeTool = ActiveToolDialog.TRANSLATE }, Modifier.fillMaxWidth())
                AccessibleButton(s.editCurrentPage, { showToolsSheet = false; activeTool = ActiveToolDialog.EDIT_PAGE }, Modifier.fillMaxWidth())
                AccessibleButton(s.copyAudiobookText, { showToolsSheet = false; activeTool = ActiveToolDialog.COPY_TEXT }, Modifier.fillMaxWidth())
                AccessibleButton(s.shareAudiobook, { showToolsSheet = false; activeTool = ActiveToolDialog.SHARE }, Modifier.fillMaxWidth())
                AccessibleButton(s.downloadAudiobook, { showToolsSheet = false; activeTool = ActiveToolDialog.DOWNLOAD }, Modifier.fillMaxWidth())
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (showReaderSettingsSheet) {
        ModalBottomSheet(onDismissRequest = { showReaderSettingsSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AccessibleSectionHeader(s.navModeTitle)
                if (prefs.readWithTalkback) {
                    Text(s.talkbackNavDisabledMsg, color = MaterialTheme.colorScheme.error)
                } else {
                    val modes = listOf(
                        ReadingNavMode.PAGE to s.pageNavMode,
                        ReadingNavMode.PARAGRAPH to s.paraNavMode,
                        ReadingNavMode.WORD to s.wordNavMode,
                        ReadingNavMode.WORD_WITH_SPELLING to s.wordSpellingNavMode
                    )
                    modes.forEach { (mode, label) ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            RadioButton(
                                selected = prefs.readingNavMode == mode,
                                onClick = { viewModel.setReadingNavMode(mode) }
                            )
                            TextButton(onClick = { viewModel.setReadingNavMode(mode) }) {
                                Text(label)
                            }
                        }
                    }
                }

                HorizontalDivider()
                Text("${s.audioSpeed}: ${(prefs.speechRate * 100).roundToInt()}%")
                Slider(
                    value = prefs.speechRate,
                    onValueChange = { rate -> viewModel.updatePreferences { it.copy(speechRate = rate) } },
                    valueRange = 0.5f..2.5f
                )

                Text("${s.audioPitch}: ${(prefs.pitch * 100).roundToInt()}%")
                Slider(
                    value = prefs.pitch,
                    onValueChange = { pitch -> viewModel.updatePreferences { it.copy(pitch = pitch) } },
                    valueRange = 0.5f..1.8f
                )

                Text("${s.fontSize}: ${prefs.fontSizeSp.roundToInt()} sp")
                Slider(
                    value = prefs.fontSizeSp,
                    onValueChange = { sz -> viewModel.updatePreferences { it.copy(fontSizeSp = sz) } },
                    valueRange = 14f..36f
                )

                HorizontalDivider()
                AccessibleButton(
                    text = s.setAudiobookLanguage,
                    onClick = {
                        showReaderSettingsSheet = false
                        showBookLangDialog = true
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                AccessibleButton(
                    text = s.ttsAndVoiceSettings,
                    onClick = {
                        showReaderSettingsSheet = false
                        onOpenTtsSettings()
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                AccessibleButton(
                    text = s.preferences,
                    onClick = {
                        showReaderSettingsSheet = false
                        onOpenPreferences()
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (showGoToPageDialog) {
        var pageInput by remember { mutableStateOf(state.currentPageNumber.toString()) }
        AlertDialog(
            onDismissRequest = { showGoToPageDialog = false },
            title = { Text(s.goToPage) },
            text = {
                OutlinedTextField(
                    value = pageInput,
                    onValueChange = { pageInput = it.filter(Char::isDigit) },
                    label = { Text("${s.enterPageNumber} (1 - $totalPages)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val target = pageInput.toIntOrNull()
                    if (target != null && target in 1..totalPages) {
                        viewModel.goToPage(target)
                        showGoToPageDialog = false
                    } else {
                        viewModel.showToast(s.invalidPageRange)
                    }
                }) { Text(s.ok) }
            },
            dismissButton = {
                TextButton(onClick = { showGoToPageDialog = false }) { Text(s.cancel) }
            }
        )
    }

    if (showBookLangDialog) {
        AlertDialog(
            onDismissRequest = { showBookLangDialog = false },
            title = { Text(s.setAudiobookLanguage) },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    LanguageHelper.supportedLanguages.forEach { lang ->
                        OutlinedButton(
                            onClick = {
                                viewModel.setBookLanguage(lang.code)
                                showBookLangDialog = false
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Text(if (prefs.appLanguage == "ar") lang.arabicName else lang.englishName)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showBookLangDialog = false }) { Text(s.close) }
            }
        )
    }

    if (book != null && activeTool != ActiveToolDialog.NONE) {
        ReaderToolsHost(
            activeTool = activeTool,
            viewModel = viewModel,
            onDismiss = { activeTool = ActiveToolDialog.NONE }
        )
    }

    if (state.showCompletedDialog) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissCompletedDialog() },
            title = { Text(book?.name ?: s.appName) },
            text = { Text(s.audiobookCompleted) },
            confirmButton = {
                TextButton(onClick = { viewModel.restartBookFromBeginning() }) {
                    Text(s.restart)
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissCompletedDialog() }) {
                    Text(s.close)
                }
            }
        )
    }
}
