package com.instareader.next.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Help
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.instareader.next.data.model.Audiobook
import com.instareader.next.extraction.TextAndWebExtractor
import com.instareader.next.ui.InstaReaderViewModel
import com.instareader.next.ui.components.AccessibleButton
import com.instareader.next.ui.components.AccessibleSectionHeader
import com.instareader.next.ui.strings.LocalAppStrings
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: InstaReaderViewModel,
    onOpenReader: (Long) -> Unit,
    onOpenPreferences: () -> Unit,
    onOpenTtsSettings: () -> Unit,
    onOpenOcrSettings: () -> Unit,
    onOpenTutorial: () -> Unit,
    onOpenAbout: () -> Unit
) {
    val s = LocalAppStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val dispatchExport = rememberExportDispatcher(viewModel)

    val books by viewModel.audiobooks.collectAsState()
    val partialStates by viewModel.partialStates.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val processing by viewModel.processing.collectAsState()

    var showCreateDialog by rememberSaveable { mutableStateOf(false) }
    var showUrlDialog by rememberSaveable { mutableStateOf(false) }
    var showTextDialog by rememberSaveable { mutableStateOf(false) }
    var showLanguageDialog by rememberSaveable { mutableStateOf(false) }
    var showCancelConfirm by remember { mutableStateOf(false) }
    var deleteCandidate by remember { mutableStateOf<Audiobook?>(null) }
    var renameCandidate by remember { mutableStateOf<Audiobook?>(null) }
    var resumeCandidate by remember { mutableStateOf<Audiobook?>(null) }
    var exportBookTarget by remember { mutableStateOf<Pair<Audiobook, Boolean>?>(null) }

    val filePickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.importFromUri(uri)
        }
    }

    val filteredBooks = remember(books, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) books else books.filter { it.name.contains(q, ignoreCase = true) }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet {
                Text(
                    text = s.appName,
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier
                        .padding(horizontal = 20.dp, vertical = 16.dp)
                        .semantics { heading() }
                )
                HorizontalDivider()
                AccessibleSectionHeader(
                    title = s.helpSection,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
                NavigationDrawerItem(
                    label = { Text(s.howToUseApp) },
                    icon = { Icon(Icons.AutoMirrored.Filled.Help, contentDescription = null) },
                    selected = false,
                    onClick = {
                        scope.launch { drawerState.close() }
                        onOpenTutorial()
                    }
                )
                NavigationDrawerItem(
                    label = { Text(s.aboutAndContact) },
                    icon = { Icon(Icons.Default.Info, contentDescription = null) },
                    selected = false,
                    onClick = {
                        scope.launch { drawerState.close() }
                        onOpenAbout()
                    }
                )
                NavigationDrawerItem(
                    label = { Text(s.reportBugAction) },
                    icon = { Icon(Icons.Default.BugReport, contentDescription = null) },
                    selected = false,
                    onClick = {
                        scope.launch { drawerState.close() }
                        val uri = Uri.parse("https://github.com/AbdulAziz-Hatem/instareader-next/issues/new/choose")
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                    }
                )
                NavigationDrawerItem(
                    label = { Text(s.shareAppAction) },
                    icon = { Icon(Icons.Default.Share, contentDescription = null) },
                    selected = false,
                    onClick = {
                        scope.launch { drawerState.close() }
                        viewModel.shareAppDownloadLink()
                    }
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                AccessibleSectionHeader(
                    title = s.generalSection,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
                NavigationDrawerItem(
                    label = { Text(s.preferences) },
                    icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                    selected = false,
                    onClick = {
                        scope.launch { drawerState.close() }
                        onOpenPreferences()
                    }
                )
                NavigationDrawerItem(
                    label = { Text(s.ttsAndVoiceSettings) },
                    icon = { Icon(Icons.Default.RecordVoiceOver, contentDescription = null) },
                    selected = false,
                    onClick = {
                        scope.launch { drawerState.close() }
                        onOpenTtsSettings()
                    }
                )
                NavigationDrawerItem(
                    label = { Text(s.ocrSettings) },
                    icon = { Icon(Icons.Default.CameraAlt, contentDescription = null) },
                    selected = false,
                    onClick = {
                        scope.launch { drawerState.close() }
                        onOpenOcrSettings()
                    }
                )
                NavigationDrawerItem(
                    label = { Text(s.changeAppLanguage) },
                    icon = { Icon(Icons.Default.Language, contentDescription = null) },
                    selected = false,
                    onClick = {
                        scope.launch { drawerState.close() }
                        showLanguageDialog = true
                    }
                )
            }
        }
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = s.myAudiobooks,
                            modifier = Modifier.semantics { heading() }
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(Icons.Default.Menu, contentDescription = s.menu)
                        }
                    }
                )
            },
            floatingActionButton = {
                ExtendedFloatingActionButton(
                    onClick = { showCreateDialog = true },
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text(s.createNewAudiobook) }
                )
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 16.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { viewModel.setSearchQuery(it) },
                    label = { Text(s.searchAudiobooks) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { viewModel.setSearchQuery("") }) {
                                Icon(Icons.Default.Clear, contentDescription = s.clearSearch)
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                )

                if (processing.isActive) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = processing.title.ifBlank { s.creatingAudiobook },
                                style = MaterialTheme.typography.titleMedium
                            )
                            if (processing.totalPages > 0) {
                                Spacer(modifier = Modifier.height(6.dp))
                                val statusText = when {
                                    processing.isExportingAudio -> s.exportingAudioProgress(processing.currentPage, processing.totalPages)
                                    processing.isTranslating -> "${s.translatingWait} (${processing.currentPage}/${processing.totalPages})"
                                    else -> s.processingPageProgress(processing.currentPage, processing.totalPages)
                                }
                                Text(
                                    text = statusText,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                LinearProgressIndicator(
                                    progress = {
                                        (processing.currentPage.toFloat() / processing.totalPages.toFloat())
                                            .coerceIn(0f, 1f)
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            } else {
                                Spacer(modifier = Modifier.height(6.dp))
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                            if (processing.isExportingAudio) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = s.avoidTalkbackExportNote,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            TextButton(onClick = { showCancelConfirm = true }) {
                                Text(s.cancel)
                            }
                        }
                    }
                }

                if (filteredBooks.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = s.emptyLibrary,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(filteredBooks, key = { it.id }) { book ->
                            val hasPartial = book.isPartiallyProcessed && partialStates.containsKey(book.id)
                            AudiobookCardItem(
                                book = book,
                                hasPartial = hasPartial,
                                onOpen = {
                                    viewModel.openReader(book.id, autoPlay = false)
                                    onOpenReader(book.id)
                                },
                                onResumePartial = { resumeCandidate = book },
                                onRename = { renameCandidate = book },
                                onShare = { exportBookTarget = book to true },
                                onDownload = { exportBookTarget = book to false },
                                onDelete = { deleteCandidate = book }
                            )
                        }
                        item { Spacer(modifier = Modifier.height(84.dp)) }
                    }
                }
            }
        }
    }

    if (showCancelConfirm) {
        AlertDialog(
            onDismissRequest = { showCancelConfirm = false },
            title = { Text(s.cancel) },
            text = { Text(s.exitProcessingConfirm) },
            confirmButton = {
                TextButton(onClick = {
                    showCancelConfirm = false
                    viewModel.cancelOngoingProcessing()
                }) { Text(s.yes) }
            },
            dismissButton = {
                TextButton(onClick = { showCancelConfirm = false }) { Text(s.no) }
            }
        )
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text(s.createNewAudiobook) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    AccessibleButton(
                        text = s.uploadFiles,
                        onClick = {
                            showCreateDialog = false
                            filePickerLauncher.launch(
                                arrayOf(
                                    "application/pdf",
                                    "application/epub+zip",
                                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                    "application/msword",
                                    "application/vnd.ms-powerpoint",
                                    "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                                    "application/vnd.ms-excel",
                                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                    "text/*",
                                    "text/html",
                                    "application/xhtml+xml",
                                    "image/*",
                                    "application/zip"
                                )
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    AccessibleButton(
                        text = s.takePhoto,
                        onClick = {
                            showCreateDialog = false
                            viewModel.setShowPhotoQueueDialog(true)
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    AccessibleButton(
                        text = s.readWebUrl,
                        onClick = {
                            showCreateDialog = false
                            showUrlDialog = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    AccessibleButton(
                        text = s.readText,
                        onClick = {
                            showCreateDialog = false
                            showTextDialog = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text(s.close) }
            }
        )
    }

    if (showUrlDialog) {
        val clipUrl = TextAndWebExtractor.normalizeUrl(viewModel.readClipboardText()).orEmpty()
        UrlInputDialog(
            initialUrl = clipUrl,
            detectedFromClipboard = clipUrl.isNotEmpty(),
            onConfirm = { url, customTitle ->
                showUrlDialog = false
                viewModel.importWebUrl(url, customTitle)
            },
            onDismiss = { showUrlDialog = false }
        )
    }

    if (showTextDialog) {
        PlainTextInputDialog(
            clipboardProvider = { viewModel.readClipboardText() },
            onConfirm = { title, body ->
                showTextDialog = false
                viewModel.importPlainText(title, body)
            },
            onDismiss = { showTextDialog = false }
        )
    }

    deleteCandidate?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text(s.deleteAudiobook) },
            text = { Text(s.deleteAudiobookConfirm(target.name)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteAudiobook(target.id)
                    deleteCandidate = null
                }) { Text(s.yes) }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) { Text(s.no) }
            }
        )
    }

    renameCandidate?.let { target ->
        var newName by remember(target.id) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renameCandidate = null },
            title = { Text(s.renameAudiobook) },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text(s.bookTitleLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.renameAudiobook(target.id, newName)
                    renameCandidate = null
                }) { Text(s.save) }
            },
            dismissButton = {
                TextButton(onClick = { renameCandidate = null }) { Text(s.cancel) }
            }
        )
    }

    resumeCandidate?.let { target ->
        AlertDialog(
            onDismissRequest = { resumeCandidate = null },
            title = { Text(s.resumePendingPages) },
            text = { Text(s.resumePendingConfirm(target.name)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.resumePartialProcessing(target.id)
                    resumeCandidate = null
                }) { Text(s.yes) }
            },
            dismissButton = {
                TextButton(onClick = { resumeCandidate = null }) { Text(s.no) }
            }
        )
    }

    exportBookTarget?.let { (book, shareAfter) ->
        val hasPartial = book.isPartiallyProcessed && partialStates.containsKey(book.id)
        ShareOrDownloadFormatDialog(
            book = book,
            shareAfter = shareAfter,
            hasPartial = hasPartial,
            onResumePendingAndRetry = {
                exportBookTarget = null
                viewModel.resumePartialProcessing(book.id) {
                    val refreshed = viewModel.audiobooks.value.firstOrNull { it.id == book.id } ?: book
                    exportBookTarget = refreshed to shareAfter
                }
            },
            onSharePlainText = { from, to, includePageNum ->
                exportBookTarget = null
                viewModel.sharePlainTextRange(book, from, to, includePageNum)
            },
            onSelectFormat = { from, to, fmt, includePageNum ->
                exportBookTarget = null
                dispatchExport(book, from, to, fmt, shareAfter, includePageNum)
            },
            onDismiss = { exportBookTarget = null }
        )
    }

    if (showLanguageDialog) {
        AlertDialog(
            onDismissRequest = { showLanguageDialog = false },
            title = { Text(s.selectAppLanguage) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AccessibleButton(
                        text = s.arabic,
                        onClick = {
                            viewModel.updatePreferences { it.copy(appLanguage = "ar") }
                            showLanguageDialog = false
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    AccessibleButton(
                        text = s.english,
                        onClick = {
                            viewModel.updatePreferences { it.copy(appLanguage = "en") }
                            showLanguageDialog = false
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showLanguageDialog = false }) { Text(s.close) }
            }
        )
    }
}

@Composable
private fun AudiobookCardItem(
    book: Audiobook,
    hasPartial: Boolean,
    onOpen: () -> Unit,
    onResumePartial: () -> Unit,
    onRename: () -> Unit,
    onShare: () -> Unit,
    onDownload: () -> Unit,
    onDelete: () -> Unit
) {
    val s = LocalAppStrings.current
    var menuExpanded by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Keep open action scoped strictly to title/progress column so TalkBack never encounters nested clickables
            Column(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 56.dp)
                    .clickable(onClickLabel = s.openBookAction(book.name), onClick = onOpen)
                    .semantics(mergeDescendants = true) {}
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.Center
            ) {
                Text(text = book.name, style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(4.dp))
                val pageSubtitle = s.pageOfTotal(book.lastReadPage, book.pageCount.coerceAtLeast(1))
                val fullSubtitle = if (book.timeLeft.isNotBlank()) {
                    "$pageSubtitle · ${book.timeLeft}"
                } else {
                    pageSubtitle
                }
                Text(
                    text = fullSubtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (hasPartial) {
                IconButton(onClick = onResumePartial) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "${s.resumePendingPages}: ${book.name}",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = "${s.moreOptions}: ${book.name}")
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text(s.play) },
                        leadingIcon = { Icon(Icons.Default.PlayArrow, null) },
                        onClick = {
                            menuExpanded = false
                            onOpen()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(s.renameAudiobook) },
                        leadingIcon = { Icon(Icons.Default.Edit, null) },
                        onClick = {
                            menuExpanded = false
                            onRename()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(s.shareAudiobook) },
                        leadingIcon = { Icon(Icons.Default.Share, null) },
                        onClick = {
                            menuExpanded = false
                            onShare()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(s.downloadAudiobook) },
                        leadingIcon = { Icon(Icons.Default.Download, null) },
                        onClick = {
                            menuExpanded = false
                            onDownload()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(s.deleteAudiobook) },
                        leadingIcon = { Icon(Icons.Default.Delete, null) },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun UrlInputDialog(
    initialUrl: String,
    detectedFromClipboard: Boolean,
    onConfirm: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    val s = LocalAppStrings.current
    var url by rememberSaveable { mutableStateOf(initialUrl) }
    var customTitle by rememberSaveable { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s.readWebUrl) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (detectedFromClipboard) {
                    Text(
                        text = s.clipboardDetectedHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    )
                }
                OutlinedTextField(
                    value = customTitle,
                    onValueChange = { customTitle = it },
                    label = { Text(s.bookTitleLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it; err = null },
                    label = { Text(s.enterWebUrl) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                err?.let { msg ->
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
                if (url.isBlank()) {
                    err = s.invalidUrl
                } else {
                    onConfirm(url.trim(), customTitle.trim())
                }
            }) { Text(s.submit) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(s.cancel) }
        }
    )
}

@Composable
private fun PlainTextInputDialog(
    clipboardProvider: () -> String,
    onConfirm: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    val s = LocalAppStrings.current
    var title by rememberSaveable { mutableStateOf("") }
    var body by rememberSaveable { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    val hasClipboard = remember { clipboardProvider().isNotBlank() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s.readText) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (hasClipboard) {
                    Text(
                        text = s.clipboardDetectedHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(s.bookTitleLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it; err = null },
                    label = { Text(s.enterOrPasteText) },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = {
                        val clip = clipboardProvider()
                        if (clip.isNotBlank()) body = clip
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(s.paste)
                }
                err?.let { msg ->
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
                if (body.isBlank()) err = s.emptyInput else onConfirm(title, body)
            }) { Text(s.submit) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(s.cancel) }
        }
    )
}
