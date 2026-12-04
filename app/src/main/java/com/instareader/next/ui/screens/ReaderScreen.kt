package com.instareader.next.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Edit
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.instareader.next.data.model.ReadingNavMode
import com.instareader.next.tts.LanguageHelper
import com.instareader.next.tts.ReaderPlaybackController
import com.instareader.next.tts.TextSplitter
import com.instareader.next.ui.InstaReaderViewModel
import com.instareader.next.ui.components.AccessibleButton
import com.instareader.next.ui.components.AccessibleSectionHeader
import com.instareader.next.ui.components.DropdownChoice
import com.instareader.next.ui.components.SearchableChoiceDialog
import com.instareader.next.ui.strings.LocalAppStrings
import kotlinx.coroutines.delay
import java.util.Locale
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReaderScreen(
    viewModel: InstaReaderViewModel,
    onBack: () -> Unit,
    onOpenTtsSettings: (bookLangCode: String) -> Unit,
    onOpenPreferences: () -> Unit
) {
    val s = LocalAppStrings.current
    val state by viewModel.readerState.collectAsState()
    val prefs by viewModel.preferences.collectAsState()
    val processing by viewModel.processing.collectAsState()
    val partialStates by viewModel.partialStates.collectAsState()

    var showToolsSheet by remember { mutableStateOf(false) }
    var showReaderSettingsSheet by remember { mutableStateOf(false) }
    var showGoToPageDialog by remember { mutableStateOf(false) }
    var showBookLangDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showCancelProcessingConfirm by remember { mutableStateOf(false) }
    var activeTool by remember { mutableStateOf(ActiveToolDialog.NONE) }
    var pendingPartialTool by remember { mutableStateOf<ActiveToolDialog?>(null) }

    val book = state.book
    val currentPageObj = state.pages.firstOrNull { it.pageNumber == state.currentPageNumber }
    val pageText = currentPageObj?.text.orEmpty()
    val totalPages = state.pages.size.coerceAtLeast(1)
    val bookLayoutDir = if (LanguageHelper.isRtlLanguage(book?.languageCode ?: prefs.appLanguage)) {
        LayoutDirection.Rtl
    } else {
        LayoutDirection.Ltr
    }

    BackHandler {
        if (!prefs.readOnScreenTurnedOff && state.isPlaying) {
            viewModel.pausePlayback()
        }
        onBack()
    }

    fun openToolGuarded(tool: ActiveToolDialog) {
        showToolsSheet = false
        val needsFullBook = tool in setOf(
            ActiveToolDialog.SEARCH,
            ActiveToolDialog.TRANSLATE,
            ActiveToolDialog.SHARE,
            ActiveToolDialog.DOWNLOAD
        )
        if (needsFullBook && book != null && book.isPartiallyProcessed && partialStates.containsKey(book.id)) {
            pendingPartialTool = tool
        } else {
            activeTool = tool
        }
    }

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
                        if (!prefs.readOnScreenTurnedOff && state.isPlaying) {
                            viewModel.pausePlayback()
                        }
                        onBack()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = s.back)
                    }
                },
                actions = {
                    IconButton(onClick = {
                        viewModel.addCurrentBookmark()
                        viewModel.showToast(s.bookmarkSaved)
                    }) {
                        Icon(Icons.Default.BookmarkAdd, contentDescription = s.quickBookmarkAction)
                    }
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
            if (processing.isActive && (processing.bookId == book?.id || processing.isTranslating || processing.isExportingAudio)) {
                val statusLabel = when {
                    processing.isExportingAudio -> s.exportingAudioProgress(processing.currentPage, processing.totalPages)
                    processing.isTranslating -> "${s.translatingWait} (${processing.currentPage}/${processing.totalPages})"
                    else -> s.processingPageProgress(processing.currentPage, processing.totalPages)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { showCancelProcessingConfirm = true }) {
                        Text(s.cancel)
                    }
                }
                LinearProgressIndicator(
                    progress = {
                        if (processing.totalPages > 0) processing.currentPage.toFloat() / processing.totalPages else 0f
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp)
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = { showGoToPageDialog = true },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(s.pageOfTotal(state.currentPageNumber, totalPages))
                }
                OutlinedButton(
                    onClick = { showBookLangDialog = true },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Text(
                        text = LanguageHelper.displayName(book?.languageCode ?: "en", prefs.appLanguage == "ar"),
                        maxLines = 1
                    )
                }
                if (book != null) {
                    IconButton(
                        onClick = { showRenameDialog = true },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = s.renameAudiobook)
                    }
                }
            }

            state.sleepTimerRemainingSeconds?.let { remSec ->
                val mins = (remSec / 60L).toInt()
                val secs = (remSec % 60L).toInt()
                val formatted = String.format(Locale.US, "%d:%02d", mins, secs)
                Text(
                    text = "${s.sleepTimerTitle}: ${s.sleepTimerRemaining(formatted)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }

            Card(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides bookLayoutDir) {
                    if (prefs.readWithTalkback) {
                        val tbParagraphs = remember(pageText) {
                            TextSplitter.splitParagraphs(pageText)
                        }
                        SelectionContainer {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                AccessibleSectionHeader(s.talkbackPageTextLabel)
                                if (tbParagraphs.isEmpty()) {
                                    Text(
                                        text = s.pageBlankMessage,
                                        fontSize = prefs.fontSizeSp.sp,
                                        lineHeight = (prefs.fontSizeSp * 1.45f).sp
                                    )
                                } else {
                                    tbParagraphs.forEach { para ->
                                        Text(
                                            text = para,
                                            fontSize = prefs.fontSizeSp.sp,
                                            lineHeight = (prefs.fontSizeSp * 1.45f).sp,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                            }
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
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            itemsIndexed(
                                state.units,
                                key = { idx, u -> "${state.currentPageNumber}_${idx}_${u.startWordIndex}" }
                            ) { idx, unit ->
                                val isActive = idx == state.currentUnitIndex
                                // Highlight with border + surface container in addition to bold/color (WCAG 1.4.1)
                                Surface(
                                    color = if (isActive) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    },
                                    border = if (isActive) {
                                        BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                                    } else {
                                        null
                                    },
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { viewModel.jumpToUnit(idx) }
                                        .semantics(mergeDescendants = true) {
                                            selected = isActive
                                            if (isActive) stateDescription = s.activeUnitBadge
                                        }
                                ) {
                                    Text(
                                        text = unit.text,
                                        fontSize = prefs.fontSizeSp.sp,
                                        lineHeight = (prefs.fontSizeSp * 1.45f).sp,
                                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isActive) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            if (state.units.size > 1) {
                var unitDraft by remember(state.currentPageNumber, state.units.size) {
                    mutableStateOf<Float?>(null)
                }
                // Commit both on finger release and after short debounce so TalkBack ACTION_SET_PROGRESS takes effect
                LaunchedEffect(unitDraft) {
                    val draft = unitDraft ?: return@LaunchedEffect
                    delay(240L)
                    val targetIdx = draft.roundToInt().coerceIn(0, state.units.lastIndex)
                    unitDraft = null
                    if (targetIdx != state.currentUnitIndex) {
                        viewModel.jumpToUnit(targetIdx)
                    }
                }
                val displayedUnit = (unitDraft?.roundToInt() ?: state.currentUnitIndex) + 1
                val unitStateDesc = "$displayedUnit / ${state.units.size}"
                Slider(
                    value = (unitDraft ?: state.currentUnitIndex.toFloat()).coerceIn(0f, state.units.lastIndex.toFloat()),
                    onValueChange = { unitDraft = it },
                    onValueChangeFinished = {
                        val finalIdx = (unitDraft ?: state.currentUnitIndex.toFloat())
                            .roundToInt()
                            .coerceIn(0, state.units.lastIndex)
                        unitDraft = null
                        if (finalIdx != state.currentUnitIndex) {
                            viewModel.jumpToUnit(finalIdx)
                        }
                    },
                    valueRange = 0f..state.units.lastIndex.toFloat(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics {
                            contentDescription = s.pageOfTotal(state.currentPageNumber, totalPages)
                            stateDescription = unitStateDesc
                        }
                )
            } else if (totalPages > 1) {
                var pageDraft by remember(totalPages) { mutableStateOf<Float?>(null) }
                LaunchedEffect(pageDraft) {
                    val draft = pageDraft ?: return@LaunchedEffect
                    delay(240L)
                    val targetPage = draft.roundToInt().coerceIn(1, totalPages)
                    pageDraft = null
                    if (targetPage != state.currentPageNumber) {
                        viewModel.goToPage(targetPage)
                    }
                }
                val displayedPage = (pageDraft?.roundToInt() ?: state.currentPageNumber).coerceIn(1, totalPages)
                Slider(
                    value = (pageDraft ?: state.currentPageNumber.toFloat()).coerceIn(1f, totalPages.toFloat()),
                    onValueChange = { pageDraft = it },
                    onValueChangeFinished = {
                        val finalPage = (pageDraft ?: state.currentPageNumber.toFloat())
                            .roundToInt()
                            .coerceIn(1, totalPages)
                        pageDraft = null
                        if (finalPage != state.currentPageNumber) {
                            viewModel.goToPage(finalPage)
                        }
                    },
                    valueRange = 1f..totalPages.toFloat(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics {
                            contentDescription = s.goToPage
                            stateDescription = s.pageOfTotal(displayedPage, totalPages)
                        }
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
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

    if (showCancelProcessingConfirm) {
        AlertDialog(
            onDismissRequest = { showCancelProcessingConfirm = false },
            title = { Text(s.cancel) },
            text = { Text(s.exitProcessingConfirm) },
            confirmButton = {
                TextButton(onClick = {
                    showCancelProcessingConfirm = false
                    viewModel.cancelOngoingProcessing()
                }) { Text(s.yes) }
            },
            dismissButton = {
                TextButton(onClick = { showCancelProcessingConfirm = false }) { Text(s.no) }
            }
        )
    }

    if (showRenameDialog && book != null) {
        var nameInput by remember(book.id, book.name) { mutableStateOf(book.name) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text(s.renameAudiobook) },
            text = {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    label = { Text(s.bookTitleLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.renameAudiobook(book.id, nameInput)
                    showRenameDialog = false
                }) { Text(s.save) }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text(s.cancel) }
            }
        )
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
                AccessibleButton(s.bookmarks, { openToolGuarded(ActiveToolDialog.BOOKMARKS) }, Modifier.fillMaxWidth())
                AccessibleButton(s.notes, { openToolGuarded(ActiveToolDialog.NOTES) }, Modifier.fillMaxWidth())
                AccessibleButton(s.skipText, { openToolGuarded(ActiveToolDialog.SKIP_TEXT) }, Modifier.fillMaxWidth())
                AccessibleButton(s.searchText, { openToolGuarded(ActiveToolDialog.SEARCH) }, Modifier.fillMaxWidth())
                AccessibleButton(s.trackReading, { openToolGuarded(ActiveToolDialog.STATS) }, Modifier.fillMaxWidth())
                AccessibleButton(s.translate, { openToolGuarded(ActiveToolDialog.TRANSLATE) }, Modifier.fillMaxWidth())
                AccessibleButton(s.editCurrentPage, { openToolGuarded(ActiveToolDialog.EDIT_PAGE) }, Modifier.fillMaxWidth())
                AccessibleButton(s.copyAudiobookText, { openToolGuarded(ActiveToolDialog.COPY_TEXT) }, Modifier.fillMaxWidth())
                AccessibleButton(s.shareAudiobook, { openToolGuarded(ActiveToolDialog.SHARE) }, Modifier.fillMaxWidth())
                AccessibleButton(s.downloadAudiobook, { openToolGuarded(ActiveToolDialog.DOWNLOAD) }, Modifier.fillMaxWidth())
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    pendingPartialTool?.let { targetTool ->
        val activeBook = book
        AlertDialog(
            onDismissRequest = { pendingPartialTool = null },
            title = { Text(s.resumePendingPages) },
            text = { Text(s.partialExportWarning) },
            confirmButton = {
                TextButton(onClick = {
                    pendingPartialTool = null
                    if (activeBook != null) {
                        viewModel.resumePartialProcessing(activeBook.id) {
                            activeTool = targetTool
                        }
                    }
                }) { Text(s.completePendingFirst) }
            },
            dismissButton = {
                TextButton(onClick = {
                    pendingPartialTool = null
                    activeTool = targetTool
                }) { Text(s.continueCurrentPages) }
            }
        )
    }

    if (showReaderSettingsSheet) {
        var speedDraft by remember(prefs.speechRate) { mutableStateOf(prefs.speechRate) }
        var pitchDraft by remember(prefs.pitch) { mutableStateOf(prefs.pitch) }
        var fontDraft by remember(prefs.fontSizeSp) { mutableStateOf(prefs.fontSizeSp) }

        LaunchedEffect(speedDraft) {
            if (speedDraft != prefs.speechRate) {
                delay(180L)
                viewModel.updatePreferences { it.copy(speechRate = speedDraft) }
            }
        }
        LaunchedEffect(pitchDraft) {
            if (pitchDraft != prefs.pitch) {
                delay(180L)
                viewModel.updatePreferences { it.copy(pitch = pitchDraft) }
            }
        }
        LaunchedEffect(fontDraft) {
            if (fontDraft != prefs.fontSizeSp) {
                delay(180L)
                viewModel.updatePreferences { it.copy(fontSizeSp = fontDraft) }
            }
        }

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
                        val selected = prefs.readingNavMode == mode
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .selectable(
                                    selected = selected,
                                    role = Role.RadioButton,
                                    onClick = { viewModel.setReadingNavMode(mode) }
                                )
                                .semantics(mergeDescendants = true) {
                                    stateDescription = if (selected) s.selectedState else s.selectAction
                                }
                                .padding(horizontal = 4.dp)
                        ) {
                            RadioButton(selected = selected, onClick = null)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(text = label, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }

                HorizontalDivider()
                val speedLabel = "${(speedDraft * 100).roundToInt()}%"
                Text("${s.audioSpeed}: $speedLabel")
                Slider(
                    value = speedDraft,
                    onValueChange = { speedDraft = it },
                    onValueChangeFinished = { viewModel.updatePreferences { it.copy(speechRate = speedDraft) } },
                    valueRange = 0.5f..2.5f,
                    modifier = Modifier.semantics {
                        contentDescription = s.audioSpeed
                        stateDescription = speedLabel
                    }
                )

                val pitchLabel = "${(pitchDraft * 100).roundToInt()}%"
                Text("${s.audioPitch}: $pitchLabel")
                Slider(
                    value = pitchDraft,
                    onValueChange = { pitchDraft = it },
                    onValueChangeFinished = { viewModel.updatePreferences { it.copy(pitch = pitchDraft) } },
                    valueRange = 0.5f..1.8f,
                    modifier = Modifier.semantics {
                        contentDescription = s.audioPitch
                        stateDescription = pitchLabel
                    }
                )

                val fontLabel = "${fontDraft.roundToInt()} sp"
                Text("${s.fontSize}: $fontLabel")
                Slider(
                    value = fontDraft,
                    onValueChange = { fontDraft = it },
                    onValueChangeFinished = { viewModel.updatePreferences { it.copy(fontSizeSp = fontDraft) } },
                    valueRange = 14f..36f,
                    modifier = Modifier.semantics {
                        contentDescription = s.fontSize
                        stateDescription = fontLabel
                    }
                )

                HorizontalDivider()
                AccessibleSectionHeader(s.sleepTimerTitle)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val timerActive = state.sleepTimerRemainingSeconds != null
                    OutlinedButton(
                        onClick = { viewModel.setSleepTimerMinutes(null) },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(if (!timerActive) "${s.sleepTimerOff} (${s.selectedState})" else s.sleepTimerOff)
                    }
                    listOf(15, 30, 45, 60).forEach { mins ->
                        OutlinedButton(
                            onClick = { viewModel.setSleepTimerMinutes(mins) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(s.sleepTimerMinutes(mins))
                        }
                    }
                }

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
                        onOpenTtsSettings(book?.languageCode ?: prefs.appLanguage)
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
        val isArabicUi = prefs.appLanguage == "ar"
        val choices = remember(isArabicUi) {
            listOf(
                DropdownChoice(
                    value = ReaderPlaybackController.AUTO_DETECT_LANG,
                    label = s.detectAutomatically
                )
            ) + LanguageHelper.supportedLanguages.map { lang ->
                DropdownChoice(
                    value = lang.code,
                    label = if (isArabicUi) lang.arabicName else lang.englishName,
                    subtitle = "${if (isArabicUi) lang.englishName else lang.arabicName} (${lang.code})"
                )
            }
        }
        SearchableChoiceDialog(
            title = s.setAudiobookLanguage,
            options = choices,
            selectedValue = book?.languageCode,
            onSelect = { code ->
                viewModel.setBookLanguage(code)
                showBookLangDialog = false
            },
            onDismiss = { showBookLangDialog = false },
            showSearch = true,
            searchPlaceholder = s.searchLang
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
