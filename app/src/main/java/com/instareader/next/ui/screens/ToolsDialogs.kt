package com.instareader.next.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.instareader.next.data.model.Bookmark
import com.instareader.next.data.model.SkipRule
import com.instareader.next.ui.InstaReaderViewModel
import com.instareader.next.ui.components.AccessibleButton
import com.instareader.next.ui.components.AccessibleCheckboxRow
import com.instareader.next.ui.components.AccessibleSectionHeader
import com.instareader.next.ui.strings.LocalAppStrings
import java.util.Locale

@Composable
fun ReaderToolsHost(
    activeTool: ActiveToolDialog,
    viewModel: InstaReaderViewModel,
    onDismiss: () -> Unit
) {
    val state by viewModel.readerState.collectAsState()
    val partialStates by viewModel.partialStates.collectAsState()
    val book = state.book ?: return
    val dispatchExport = rememberExportDispatcher(viewModel)

    when (activeTool) {
        ActiveToolDialog.NONE -> Unit
        ActiveToolDialog.BOOKMARKS -> BookmarksToolDialog(viewModel, onDismiss)
        ActiveToolDialog.SKIP_TEXT -> SkipTextToolDialog(viewModel, onDismiss)
        ActiveToolDialog.NOTES -> NotesToolDialog(viewModel, onDismiss)
        ActiveToolDialog.SEARCH -> SearchToolDialog(viewModel, onDismiss)
        ActiveToolDialog.EDIT_PAGE -> EditPageToolDialog(viewModel, onDismiss)
        ActiveToolDialog.COPY_TEXT -> CopyTextToolDialog(viewModel, onDismiss)
        ActiveToolDialog.STATS -> StatsToolDialog(viewModel, onDismiss)
        ActiveToolDialog.TRANSLATE -> TranslateToolDialog(viewModel, onDismiss)
        ActiveToolDialog.SHARE, ActiveToolDialog.DOWNLOAD -> {
            val shareAfter = activeTool == ActiveToolDialog.SHARE
            val hasPartial = book.isPartiallyProcessed && partialStates.containsKey(book.id)
            ShareOrDownloadFormatDialog(
                book = book,
                shareAfter = shareAfter,
                hasPartial = hasPartial,
                onResumePendingAndRetry = {
                    onDismiss()
                    viewModel.resumePartialProcessing(book.id)
                },
                onSharePlainText = { from, to, includePageNum ->
                    onDismiss()
                    viewModel.sharePlainTextRange(book, from, to, includePageNum)
                },
                onSelectFormat = { from, to, fmt, includePageNum ->
                    onDismiss()
                    dispatchExport(book, from, to, fmt, shareAfter, includePageNum)
                },
                onDismiss = onDismiss
            )
        }
    }
}

@Composable
private fun BookmarksToolDialog(
    viewModel: InstaReaderViewModel,
    onDismiss: () -> Unit
) {
    val s = LocalAppStrings.current
    val state by viewModel.readerState.collectAsState()
    val totalPages = state.pages.size.coerceAtLeast(1)
    var confirmDelete by remember { mutableStateOf<Bookmark?>(null) }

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
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable {
                                            viewModel.jumpToBookmark(bm)
                                            onDismiss()
                                        }
                                        .semantics(mergeDescendants = true) {}
                                        .padding(4.dp)
                                ) {
                                    Text(
                                        text = s.pageOfTotal(bm.pageNumber, totalPages),
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                    Text(bm.snippet, maxLines = 2)
                                }
                                IconButton(onClick = { confirmDelete = bm }) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "${s.delete}: ${bm.snippet}"
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(s.close) } }
    )

    confirmDelete?.let { bm ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text(s.delete) },
            text = { Text(s.confirmDeleteBookmark) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteBookmark(bm.id)
                    confirmDelete = null
                }) { Text(s.yes) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) { Text(s.no) }
            }
        )
    }
}

@Composable
private fun SkipTextToolDialog(
    viewModel: InstaReaderViewModel,
    onDismiss: () -> Unit
) {
    val s = LocalAppStrings.current
    val state by viewModel.readerState.collectAsState()
    var newPattern by remember { mutableStateOf("") }
    var isRegex by remember { mutableStateOf(false) }
    var patternError by remember { mutableStateOf<String?>(null) }
    var showLinePicker by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<SkipRule?>(null) }

    val currentPageText = state.pages.firstOrNull { it.pageNumber == state.currentPageNumber }?.text.orEmpty()
    val pageLines = remember(currentPageText) {
        currentPageText.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .toList()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s.skipText) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AccessibleSectionHeader(s.addSkipText)
                OutlinedTextField(
                    value = newPattern,
                    onValueChange = { newPattern = it; patternError = null },
                    label = { Text(s.skipTextHint) },
                    modifier = Modifier.fillMaxWidth()
                )
                AccessibleCheckboxRow(
                    title = s.regexRuleLabel,
                    subtitle = s.regexRuleDesc,
                    checked = isRegex,
                    onCheckedChange = { isRegex = it }
                )
                patternError?.let { err ->
                    Text(
                        text = err,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { showLinePicker = true },
                        enabled = pageLines.isNotEmpty(),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) { Text(s.copyFromCurrentPage) }
                    AccessibleButton(
                        text = s.save,
                        onClick = {
                            if (newPattern.isBlank()) {
                                patternError = s.skipPatternEmptyError
                                viewModel.showToast(s.skipPatternEmptyError)
                            } else {
                                viewModel.addSkipRule(newPattern, isRegex = isRegex)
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
                                val displayPattern = if (rule.isRegex) "${rule.pattern} (Regex)" else rule.pattern
                                Text(displayPattern, modifier = Modifier.weight(1f))
                                IconButton(onClick = { confirmDelete = rule }) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "${s.delete}: ${rule.pattern}"
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(s.close) } }
    )

    if (showLinePicker) {
        AlertDialog(
            onDismissRequest = { showLinePicker = false },
            title = { Text(s.copyFromCurrentPage) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(s.tapLineToInsert, style = MaterialTheme.typography.bodyMedium)
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 300.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(pageLines) { line ->
                            OutlinedButton(
                                onClick = {
                                    newPattern = line
                                    patternError = null
                                    showLinePicker = false
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                            ) {
                                Text(line, maxLines = 2)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showLinePicker = false }) { Text(s.close) } }
        )
    }

    confirmDelete?.let { rule ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text(s.delete) },
            text = { Text("${s.confirmDeleteSkip} (${rule.pattern})") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteSkipRule(rule.id)
                    confirmDelete = null
                }) { Text(s.yes) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) { Text(s.no) }
            }
        )
    }
}

@Composable
private fun SearchToolDialog(
    viewModel: InstaReaderViewModel,
    onDismiss: () -> Unit
) {
    val s = LocalAppStrings.current
    val state by viewModel.readerState.collectAsState()
    val totalPages = state.pages.size.coerceAtLeast(1)

    var query by remember { mutableStateOf("") }
    var fromText by remember { mutableStateOf("1") }
    var toText by remember { mutableStateOf(totalPages.toString()) }
    var searched by remember { mutableStateOf(false) }
    var rangeError by remember { mutableStateOf<String?>(null) }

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
                    onValueChange = { query = it; rangeError = null },
                    label = { Text(s.enterSearchText) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = fromText,
                        onValueChange = { fromText = it.filter(Char::isDigit); rangeError = null },
                        label = { Text(s.fromPage) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = toText,
                        onValueChange = { toText = it.filter(Char::isDigit); rangeError = null },
                        label = { Text(s.toPage) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                rangeError?.let { msg ->
                    Text(
                        text = msg,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    )
                }
                AccessibleButton(
                    text = s.search,
                    onClick = {
                        val f = fromText.toIntOrNull()
                        val t = toText.toIntOrNull()
                        if (query.isBlank()) {
                            rangeError = s.emptyInput
                        } else if (f == null || t == null || f < 1 || t > totalPages || f > t) {
                            rangeError = s.invalidPageRange
                        } else {
                            viewModel.searchInBook(query, f, t)
                            searched = true
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                if (state.isSearching) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                } else if (searched && state.searchMatches.isEmpty()) {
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
                                .semantics(mergeDescendants = true) {}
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

@Composable
private fun EditPageToolDialog(
    viewModel: InstaReaderViewModel,
    onDismiss: () -> Unit
) {
    val s = LocalAppStrings.current
    val state by viewModel.readerState.collectAsState()
    val currentText = state.pages.firstOrNull { it.pageNumber == state.currentPageNumber }?.text.orEmpty()
    var edited by remember(state.currentPageNumber) { mutableStateOf(currentText) }
    var confirmDiscard by remember { mutableStateOf(false) }

    fun attemptCancelEdit() {
        if (edited != currentText) {
            confirmDiscard = true
        } else {
            onDismiss()
        }
    }

    AlertDialog(
        onDismissRequest = { attemptCancelEdit() },
        title = { Text(s.editCurrentPage) },
        text = {
            OutlinedTextField(
                value = edited,
                onValueChange = { edited = it },
                label = { Text(s.pageEditorFieldLabel) },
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
            TextButton(onClick = { attemptCancelEdit() }) { Text(s.cancel) }
        }
    )

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(s.editCurrentPage) },
            text = { Text(s.unsavedChangesMsg) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.saveEditedCurrentPage(edited)
                    confirmDiscard = false
                    onDismiss()
                }) { Text(s.save) }
            },
            dismissButton = {
                TextButton(onClick = {
                    confirmDiscard = false
                    onDismiss()
                }) { Text(s.discard) }
            }
        )
    }
}

@Composable
private fun CopyTextToolDialog(
    viewModel: InstaReaderViewModel,
    onDismiss: () -> Unit
) {
    val s = LocalAppStrings.current
    val state by viewModel.readerState.collectAsState()
    val totalPages = state.pages.size.coerceAtLeast(1)
    var fromText by remember { mutableStateOf(state.currentPageNumber.toString()) }
    var toText by remember { mutableStateOf(state.currentPageNumber.toString()) }
    var includePageNumber by remember { mutableStateOf(false) }
    var rangeError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s.copyAudiobookText) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = fromText,
                        onValueChange = { fromText = it.filter(Char::isDigit); rangeError = null },
                        label = { Text(s.fromPage) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = toText,
                        onValueChange = { toText = it.filter(Char::isDigit); rangeError = null },
                        label = { Text(s.toPage) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                AccessibleCheckboxRow(
                    title = s.includePageNumber,
                    checked = includePageNumber,
                    onCheckedChange = { includePageNumber = it }
                )
                rangeError?.let { msg ->
                    Text(
                        text = msg,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val f = fromText.toIntOrNull()
                val t = toText.toIntOrNull()
                if (f == null || t == null || f < 1 || t > totalPages || f > t) {
                    rangeError = s.invalidPageRange
                } else {
                    if (viewModel.copyRangeToClipboard(f, t, includePageNumber)) {
                        viewModel.showToast(s.textCopied)
                    }
                    onDismiss()
                }
            }) { Text(s.ok) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(s.cancel) } }
    )
}

@Composable
private fun StatsToolDialog(
    viewModel: InstaReaderViewModel,
    onDismiss: () -> Unit
) {
    val s = LocalAppStrings.current
    val state by viewModel.readerState.collectAsState()
    val book = state.book ?: return
    val totalPages = state.pages.size.coerceAtLeast(1)
    val stats = remember(state.currentPageNumber, state.currentUnitIndex, state.currentWordOffsetInUnit, state.pages) {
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
                AccessibleSectionHeader(s.bookStatsHeader)
                Text(s.pageOfTotal(state.currentPageNumber, totalPages))
                Text("${s.totalReadingTime}: ${formatToolDuration(stats.totalReadingSeconds)}")
                Text("${s.timeRemaining}: ${formatToolDuration(stats.remainingSeconds)}")
                Text("${s.totalWords}: ${stats.wordsRead} / ${stats.totalWords}")
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                AccessibleSectionHeader(s.pageStatsHeader)
                Text("${s.currentWord}: ${stats.currentPageWordIndex} / ${stats.currentPageWords}")
                Text("${s.totalParagraphs}: ${stats.currentPageParagraphs}")
                Text("${s.currentParagraph}: ${stats.currentPageParagraphIndex} / ${stats.currentPageParagraphs}")
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(s.close) } }
    )
}

internal fun formatToolDuration(totalSeconds: Long): String {
    val hrs = totalSeconds / 3600
    val mins = (totalSeconds % 3600) / 60
    val secs = totalSeconds % 60
    return if (hrs > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
    } else {
        String.format(Locale.US, "%d:%02d", mins, secs)
    }
}
