package com.instareader.next.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.instareader.next.data.model.Audiobook
import com.instareader.next.export.ExportFormat
import com.instareader.next.tts.LanguageHelper
import com.instareader.next.ui.InstaReaderViewModel
import com.instareader.next.ui.components.AccessibleButton
import com.instareader.next.ui.components.AccessibleSectionHeader
import com.instareader.next.ui.strings.LocalAppStrings
import java.util.Locale

@Composable
fun rememberExportDispatcher(
    viewModel: InstaReaderViewModel
): (Audiobook, Int, Int, ExportFormat, Boolean) -> Unit {
    val context = LocalContext.current
    val s = LocalAppStrings.current
    var pendingLegacyDownload by remember {
        mutableStateOf<Triple<Audiobook, Pair<Int, Int>, ExportFormat>?>(null)
    }

    fun executeExport(book: Audiobook, from: Int, to: Int, fmt: ExportFormat, shareAfter: Boolean) {
        viewModel.exportAudiobook(book, from, to, fmt, shareAfter) { res ->
            res.onSuccess { output ->
                if (!shareAfter) viewModel.showToast(s.exportSuccess(output.displayLocation))
            }.onFailure { err ->
                viewModel.showToast(s.exportFailed(err.message ?: "error"))
            }
        }
    }

    val storagePermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val pending = pendingLegacyDownload
        pendingLegacyDownload = null
        if (granted && pending != null) {
            val (book, range, fmt) = pending
            executeExport(book, range.first, range.second, fmt, shareAfter = false)
        } else if (!granted) {
            viewModel.showToast(s.exportFailed("Storage permission denied"))
        }
    }

    return remember(viewModel, s) {
        { book, from, to, fmt, shareAfter ->
            if (!shareAfter && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) {
                    pendingLegacyDownload = Triple(book, from to to, fmt)
                    storagePermLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                } else {
                    executeExport(book, from, to, fmt, shareAfter = false)
                }
            } else {
                executeExport(book, from, to, fmt, shareAfter)
            }
        }
    }
}

@Composable
fun ReaderToolsHost(
    activeTool: ActiveToolDialog,
    viewModel: InstaReaderViewModel,
    onDismiss: () -> Unit
) {
    val s = LocalAppStrings.current
    val state by viewModel.readerState.collectAsState()
    val prefs by viewModel.preferences.collectAsState()
    val book = state.book ?: return
    val totalPages = state.pages.size.coerceAtLeast(1)
    val dispatchExport = rememberExportDispatcher(viewModel)

    when (activeTool) {
        ActiveToolDialog.NONE -> Unit
        ActiveToolDialog.BOOKMARKS -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text(s.bookmarks) },
                text = {
                    Column(
                        modifier = Modifier
                            .heightIn(max = 380.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AccessibleButton(
                            text = s.addBookmark,
                            onClick = {
                                viewModel.addCurrentBookmark()
                                viewModel.showToast(s.bookmarkSaved)
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        AccessibleSectionHeader(s.viewBookmarks)
                        if (state.bookmarks.isEmpty()) {
                            Text(s.bookmarksEmpty)
                        } else {
                            state.bookmarks.forEach { bm ->
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            viewModel.jumpToBookmark(bm)
                                            onDismiss()
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "${s.pageOfTotal(bm.pageNumber, totalPages)}",
                                                style = MaterialTheme.typography.labelLarge
                                            )
                                            Text(bm.snippet, maxLines = 2)
                                        }
                                        IconButton(onClick = { viewModel.deleteBookmark(bm.id) }) {
                                            Icon(Icons.Default.Delete, contentDescription = s.delete)
                                        }
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = onDismiss) { Text(s.close) } }
            )
        }

        ActiveToolDialog.SKIP_TEXT -> {
            var newPattern by remember { mutableStateOf("") }
            val currentPageText = state.pages.firstOrNull { it.pageNumber == state.currentPageNumber }?.text.orEmpty()
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text(s.skipText) },
                text = {
                    Column(
                        modifier = Modifier
                            .heightIn(max = 400.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AccessibleSectionHeader(s.addSkipText)
                        OutlinedTextField(
                            value = newPattern,
                            onValueChange = { newPattern = it },
                            label = { Text(s.skipTextHint) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    if (currentPageText.isNotBlank()) {
                                        newPattern = currentPageText.lineSequence().firstOrNull().orEmpty()
                                    }
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) { Text(s.copyFromCurrentPage) }
                            AccessibleButton(
                                text = s.save,
                                onClick = {
                                    if (newPattern.isNotBlank()) {
                                        viewModel.addSkipRule(newPattern)
                                        newPattern = ""
                                    }
                                }
                            )
                        }
                        if (state.skipRules.isEmpty()) {
                            Text(s.skipTextEmpty)
                        } else {
                            state.skipRules.forEach { rule ->
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(rule.pattern, modifier = Modifier.weight(1f))
                                        IconButton(onClick = { viewModel.deleteSkipRule(rule.id) }) {
                                            Icon(Icons.Default.Delete, contentDescription = s.delete)
                                        }
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = onDismiss) { Text(s.close) } }
            )
        }

        ActiveToolDialog.NOTES -> {
            val context = LocalContext.current
            var tabIndex by remember { mutableIntStateOf(0) }
            var noteDraft by remember(book.id) { mutableStateOf(state.textNotes) }
            var voiceTitle by remember { mutableStateOf("") }

            val micPermLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { granted ->
                if (granted) {
                    viewModel.startVoiceNoteRecording()
                } else {
                    viewModel.showToast("Microphone permission denied")
                }
            }

            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text(s.notes) },
                text = {
                    Column(
                        modifier = Modifier
                            .heightIn(max = 420.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TabRow(selectedTabIndex = tabIndex) {
                            Tab(selected = tabIndex == 0, onClick = { tabIndex = 0 }, text = { Text(s.textNotes) })
                            Tab(selected = tabIndex == 1, onClick = { tabIndex = 1 }, text = { Text(s.voiceNotes) })
                        }
                        if (tabIndex == 0) {
                            OutlinedTextField(
                                value = noteDraft,
                                onValueChange = {
                                    noteDraft = it
                                    viewModel.saveTextNotes(it)
                                },
                                label = { Text(s.textNotesHint) },
                                minLines = 5,
                                maxLines = 10,
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            if (state.isRecordingVoiceNote) {
                                OutlinedTextField(
                                    value = voiceTitle,
                                    onValueChange = { voiceTitle = it },
                                    label = { Text(s.enterVoiceNoteName) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                AccessibleButton(
                                    text = s.stopRecording,
                                    onClick = {
                                        val duplicate = voiceTitle.isNotBlank() && state.voiceNotes.any {
                                            it.title.equals(voiceTitle.trim(), ignoreCase = true)
                                        }
                                        if (duplicate) {
                                            viewModel.showToast(s.voiceNoteExists)
                                        } else {
                                            viewModel.stopAndSaveVoiceNote(voiceTitle)
                                            voiceTitle = ""
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            } else {
                                AccessibleButton(
                                    text = s.recordVoice,
                                    onClick = {
                                        val granted = ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.RECORD_AUDIO
                                        ) == PackageManager.PERMISSION_GRANTED
                                        if (granted) {
                                            viewModel.startVoiceNoteRecording()
                                        } else {
                                            micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            if (state.voiceNotes.isEmpty()) {
                                Text(s.voiceNotesEmpty)
                            } else {
                                state.voiceNotes.forEach { vn ->
                                    val playing = state.playingVoiceNoteId == vn.id
                                    Card(modifier = Modifier.fillMaxWidth()) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            IconButton(onClick = { viewModel.togglePlayVoiceNote(vn) }) {
                                                Icon(
                                                    if (playing) Icons.Default.Stop else Icons.Default.PlayArrow,
                                                    contentDescription = vn.title
                                                )
                                            }
                                            Text(vn.title, modifier = Modifier.weight(1f))
                                            IconButton(onClick = { viewModel.shareVoiceNote(vn) }) {
                                                Icon(Icons.Default.Share, contentDescription = s.share)
                                            }
                                            IconButton(onClick = { viewModel.deleteVoiceNote(vn) }) {
                                                Icon(Icons.Default.Delete, contentDescription = s.delete)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = onDismiss) { Text(s.done) } }
            )
        }

        ActiveToolDialog.SEARCH -> {
            var query by remember { mutableStateOf("") }
            var fromText by remember { mutableStateOf("1") }
            var toText by remember { mutableStateOf(totalPages.toString()) }
            var searched by remember { mutableStateOf(false) }

            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text(s.searchText) },
                text = {
                    Column(
                        modifier = Modifier
                            .heightIn(max = 420.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            label = { Text(s.enterSearchText) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = fromText,
                                onValueChange = { fromText = it.filter(Char::isDigit) },
                                label = { Text(s.fromPage) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = toText,
                                onValueChange = { toText = it.filter(Char::isDigit) },
                                label = { Text(s.toPage) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        AccessibleButton(
                            text = s.search,
                            onClick = {
                                val f = (fromText.toIntOrNull() ?: 1).coerceIn(1, totalPages)
                                val t = (toText.toIntOrNull() ?: totalPages).coerceIn(f, totalPages)
                                viewModel.searchInBook(query, f, t)
                                searched = true
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (searched && state.searchMatches.isEmpty()) {
                            Text(s.noSearchMatches)
                        } else {
                            state.searchMatches.forEach { m ->
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            viewModel.jumpToSearchMatch(m)
                                            onDismiss()
                                        }
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text(s.pageOfTotal(m.pageNumber, totalPages), style = MaterialTheme.typography.labelLarge)
                                        Text(m.snippet, maxLines = 3)
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = onDismiss) { Text(s.close) } }
            )
        }

        ActiveToolDialog.EDIT_PAGE -> {
            val currentText = state.pages.firstOrNull { it.pageNumber == state.currentPageNumber }?.text.orEmpty()
            var edited by remember(state.currentPageNumber) { mutableStateOf(currentText) }
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text(s.editCurrentPage) },
                text = {
                    OutlinedTextField(
                        value = edited,
                        onValueChange = { edited = it },
                        minLines = 6,
                        maxLines = 12,
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        viewModel.saveEditedCurrentPage(edited)
                        onDismiss()
                    }) { Text(s.save) }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) { Text(s.cancel) }
                }
            )
        }

        ActiveToolDialog.COPY_TEXT -> {
            var fromText by remember { mutableStateOf(state.currentPageNumber.toString()) }
            var toText by remember { mutableStateOf(state.currentPageNumber.toString()) }
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text(s.copyAudiobookText) },
                text = {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = fromText,
                            onValueChange = { fromText = it.filter(Char::isDigit) },
                            label = { Text(s.fromPage) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = toText,
                            onValueChange = { toText = it.filter(Char::isDigit) },
                            label = { Text(s.toPage) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        val f = (fromText.toIntOrNull() ?: 1).coerceIn(1, totalPages)
                        val t = (toText.toIntOrNull() ?: totalPages).coerceIn(f, totalPages)
                        if (viewModel.copyRangeToClipboard(f, t)) {
                            viewModel.showToast(s.textCopied)
                        }
                        onDismiss()
                    }) { Text(s.ok) }
                },
                dismissButton = { TextButton(onClick = onDismiss) { Text(s.cancel) } }
            )
        }

        ActiveToolDialog.STATS -> {
            val stats = remember(state.currentPageNumber, state.currentUnitIndex, state.pages) {
                viewModel.computeStats()
            }
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text(s.trackReading) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (book.isPartiallyProcessed) {
                            Text(
                                text = s.audiobookStatsIncomplete,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        Text("${s.totalReadingTime}: ${formatDuration(stats.totalReadingSeconds)}")
                        Text("${s.timeRemaining}: ${formatDuration(stats.remainingSeconds)}")
                        Text("${s.totalWords}: ${stats.totalWords} (${stats.wordsRead})")
                        Text("${s.currentWord}: ${stats.currentPageWordIndex} / ${stats.currentPageWords}")
                        Text("${s.totalParagraphs}: ${stats.currentPageParagraphs}")
                        Text("${s.currentParagraph}: ${stats.currentPageParagraphIndex} / ${stats.currentPageParagraphs}")
                    }
                },
                confirmButton = { TextButton(onClick = onDismiss) { Text(s.close) } }
            )
        }

        ActiveToolDialog.TRANSLATE -> {
            var fromLang by remember { mutableStateOf(book.languageCode.ifBlank { "en" }) }
            var toLang by remember { mutableStateOf(if (fromLang == "ar") "en" else "ar") }
            var fromText by remember { mutableStateOf("1") }
            var toText by remember { mutableStateOf(totalPages.toString()) }
            val isArabicUi = prefs.appLanguage == "ar"
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text(s.translate) },
                text = {
                    Column(
                        modifier = Modifier
                            .heightIn(max = 420.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "${s.translateFrom}: ${LanguageHelper.displayName(fromLang, isArabicUi)}",
                            style = MaterialTheme.typography.labelLarge
                        )
                        LazyRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(LanguageHelper.supportedLanguages, key = { "from_${it.code}" }) { lang ->
                                val label = if (isArabicUi) lang.arabicName else lang.englishName
                                val isSelected = fromLang == lang.code
                                OutlinedButton(
                                    onClick = { fromLang = lang.code },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text(if (isSelected) "$label (${s.selectedState})" else label)
                                }
                            }
                        }
                        Text(
                            text = "${s.translateTo}: ${LanguageHelper.displayName(toLang, isArabicUi)}",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 150.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            LanguageHelper.supportedLanguages.forEach { lang ->
                                val label = if (isArabicUi) lang.arabicName else lang.englishName
                                val isSelected = toLang == lang.code
                                OutlinedButton(
                                    onClick = { toLang = lang.code },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                ) {
                                    Text(if (isSelected) "$label (${s.selectedState})" else label)
                                }
                            }
                        }
                        Text(
                            text = s.translatingWait,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = fromText,
                                onValueChange = { fromText = it.filter(Char::isDigit) },
                                label = { Text(s.fromPage) },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = toText,
                                onValueChange = { toText = it.filter(Char::isDigit) },
                                label = { Text(s.toPage) },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        val f = (fromText.toIntOrNull() ?: 1).coerceIn(1, totalPages)
                        val t = (toText.toIntOrNull() ?: totalPages).coerceIn(f, totalPages)
                        viewModel.translateActiveAudiobook(fromLang, toLang, f, t)
                        onDismiss()
                    }) { Text(s.submit) }
                },
                dismissButton = { TextButton(onClick = onDismiss) { Text(s.cancel) } }
            )
        }

        ActiveToolDialog.SHARE, ActiveToolDialog.DOWNLOAD -> {
            val shareAfter = activeTool == ActiveToolDialog.SHARE
            ShareOrDownloadFormatDialog(
                book = book,
                shareAfter = shareAfter,
                onSelectFormat = { from, to, fmt ->
                    onDismiss()
                    dispatchExport(book, from, to, fmt, shareAfter)
                },
                onDismiss = onDismiss
            )
        }
    }
}

@Composable
fun ShareOrDownloadFormatDialog(
    book: Audiobook,
    shareAfter: Boolean,
    onSelectFormat: (fromPage: Int, toPage: Int, format: ExportFormat) -> Unit,
    onDismiss: () -> Unit
) {
    val s = LocalAppStrings.current
    val total = book.pageCount.coerceAtLeast(1)
    var fromText by remember { mutableStateOf("1") }
    var toText by remember { mutableStateOf(total.toString()) }

    fun validatedRange(): Pair<Int, Int> {
        val f = (fromText.toIntOrNull() ?: 1).coerceIn(1, total)
        val t = (toText.toIntOrNull() ?: total).coerceIn(f, total)
        return f to t
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (shareAfter) s.shareAudiobook else s.downloadAudiobook) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (book.isPartiallyProcessed) {
                    Text(
                        text = s.partialExportWarning,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Text(
                    text = s.avoidTalkbackExportNote,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = fromText,
                        onValueChange = { fromText = it.filter(Char::isDigit) },
                        label = { Text(s.fromPage) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = toText,
                        onValueChange = { toText = it.filter(Char::isDigit) },
                        label = { Text(s.toPage) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                val formats = listOf(
                    ExportFormat.ZIP to s.formatZip,
                    ExportFormat.AUDIO to s.formatAudio,
                    ExportFormat.TEXT to s.formatText,
                    ExportFormat.DOCX to s.formatDocx,
                    ExportFormat.EPUB to s.formatEpub,
                    ExportFormat.PDF to s.formatPdf
                )
                formats.forEach { (fmt, label) ->
                    AccessibleButton(
                        text = label,
                        onClick = {
                            val (f, t) = validatedRange()
                            onSelectFormat(f, t, fmt)
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(s.cancel) }
        }
    )
}

private fun formatDuration(totalSeconds: Long): String {
    val hrs = totalSeconds / 3600
    val mins = (totalSeconds % 3600) / 60
    val secs = totalSeconds % 60
    return if (hrs > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
    } else {
        String.format(Locale.US, "%d:%02d", mins, secs)
    }
}
