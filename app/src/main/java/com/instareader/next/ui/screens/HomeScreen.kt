package com.instareader.next.ui.screens

import android.Manifest
import android.content.pm.PackageManager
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Help
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.instareader.next.data.model.Audiobook
import com.instareader.next.export.ExportFormat
import com.instareader.next.ui.InstaReaderViewModel
import com.instareader.next.ui.components.AccessibleButton
import com.instareader.next.ui.components.AccessibleSectionHeader
import com.instareader.next.ui.strings.LocalAppStrings
import kotlinx.coroutines.launch
import java.io.File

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
    val pendingPassword by viewModel.pendingPassword.collectAsState()
    val pendingRange by viewModel.pendingPdfRange.collectAsState()
    val imageQueue by viewModel.imageQueue.collectAsState()
    val processing by viewModel.processing.collectAsState()
    val prefs by viewModel.preferences.collectAsState()

    var showCreateDialog by remember { mutableStateOf(false) }
    var showUrlDialog by remember { mutableStateOf(false) }
    var showTextDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var deleteCandidate by remember { mutableStateOf<Audiobook?>(null) }
    var renameCandidate by remember { mutableStateOf<Audiobook?>(null) }
    var resumeCandidate by remember { mutableStateOf<Audiobook?>(null) }
    var exportBookTarget by remember { mutableStateOf<Pair<Audiobook, Boolean>?>(null) }
    var showPhotoQueueDialog by remember { mutableStateOf(false) }
    var cameraTempFile by remember { mutableStateOf<File?>(null) }

    val filePickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.importFromUri(uri)
        }
    }

    val galleryPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetMultipleContents()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            viewModel.addImagesFromUris(uris)
            showPhotoQueueDialog = true
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val file = cameraTempFile
        if (success && file != null && file.exists()) {
            viewModel.addImageFiles(listOf(file))
            showPhotoQueueDialog = true
        }
    }

    fun startCameraCapture() {
        val dir = File(context.cacheDir, "camera").apply { mkdirs() }
        val photoFile = File(dir, "cam_${System.currentTimeMillis()}.jpg")
        cameraTempFile = photoFile
        val photoUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", photoFile)
        cameraLauncher.launch(photoUri)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startCameraCapture()
        } else {
            viewModel.showToast("Camera permission denied")
        }
    }

    fun launchCameraCapture() {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) {
            startCameraCapture()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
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
                    icon = { Icon(Icons.Default.Help, contentDescription = null) },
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
                                Text(
                                    text = s.processingPageProgress(processing.currentPage, processing.totalPages),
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
                            Spacer(modifier = Modifier.height(8.dp))
                            TextButton(onClick = { viewModel.cancelOngoingProcessing() }) {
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
                                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                    "application/msword",
                                    "application/vnd.ms-powerpoint",
                                    "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                                    "application/vnd.ms-excel",
                                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                    "text/*",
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
                            showPhotoQueueDialog = true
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

    if (showPhotoQueueDialog) {
        PhotoQueueDialog(
            images = imageQueue,
            onCaptureCamera = { launchCameraCapture() },
            onPickGallery = { galleryPickerLauncher.launch("image/*") },
            onRemoveAt = { idx -> viewModel.removeQueuedImage(idx) },
            onClear = { viewModel.clearImageQueue() },
            onProcess = { title ->
                showPhotoQueueDialog = false
                viewModel.processQueuedImages(title)
            },
            onDismiss = { showPhotoQueueDialog = false }
        )
    }

    if (showUrlDialog) {
        UrlInputDialog(
            initialUrl = viewModel.readClipboardText().takeIf { it.startsWith("http") }.orEmpty(),
            onConfirm = { url ->
                showUrlDialog = false
                viewModel.importWebUrl(url)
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

    pendingPassword?.let { pwd ->
        PdfPasswordDialog(
            wrongPassword = pwd.wrongPassword,
            onSubmit = { viewModel.submitPdfPassword(it) },
            onDismiss = { viewModel.dismissPdfPassword() }
        )
    }

    pendingRange?.let { range ->
        PdfRangeDialog(
            totalPages = range.totalPages,
            onConfirm = { from, to, includePageNum ->
                viewModel.startPdfExtraction(from, to, includePageNum)
            },
            onDismiss = { viewModel.dismissPdfRange() }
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
        ShareOrDownloadFormatDialog(
            book = book,
            shareAfter = shareAfter,
            onSelectFormat = { from, to, fmt ->
                exportBookTarget = null
                dispatchExport(book, from, to, fmt, shareAfter)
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
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = book.name, onClick = onOpen),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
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
                        contentDescription = s.resumePendingPages,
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
private fun PdfPasswordDialog(
    wrongPassword: Boolean,
    onSubmit: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val s = LocalAppStrings.current
    var password by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s.enterPdfPassword) },
        text = {
            Column {
                if (wrongPassword) {
                    Text(s.wrongPassword, color = MaterialTheme.colorScheme.error)
                    Spacer(modifier = Modifier.height(8.dp))
                }
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSubmit(password) }) { Text(s.submit) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(s.cancel) }
        }
    )
}

@Composable
private fun PdfRangeDialog(
    totalPages: Int,
    onConfirm: (Int, Int, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val s = LocalAppStrings.current
    var fromText by remember { mutableStateOf("1") }
    var toText by remember { mutableStateOf(totalPages.toString()) }
    var includePageNum by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s.choosePages) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(s.totalPagesLabel(totalPages))
                OutlinedTextField(
                    value = fromText,
                    onValueChange = { fromText = it.filter(Char::isDigit) },
                    label = { Text(s.fromPage) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = toText,
                    onValueChange = { toText = it.filter(Char::isDigit) },
                    label = { Text(s.toPage) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { includePageNum = !includePageNum }
                ) {
                    Checkbox(checked = includePageNum, onCheckedChange = { includePageNum = it })
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(s.includePageNumber)
                }
                errorMsg?.let { msg ->
                    Text(msg, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val f = fromText.toIntOrNull()
                val t = toText.toIntOrNull()
                if (f == null || t == null || f < 1 || t > totalPages || f > t) {
                    errorMsg = s.invalidPageRange
                } else {
                    onConfirm(f, t, includePageNum)
                }
            }) { Text(s.ok) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(s.cancel) }
        }
    )
}

@Composable
private fun UrlInputDialog(
    initialUrl: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val s = LocalAppStrings.current
    var url by remember { mutableStateOf(initialUrl) }
    var err by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s.readWebUrl) },
        text = {
            Column {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it; err = null },
                    label = { Text(s.enterWebUrl) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                err?.let { msg ->
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(msg, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (url.isBlank()) {
                    err = s.invalidUrl
                } else {
                    onConfirm(url.trim())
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
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s.readText) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(s.renameAudiobook) },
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
                    Text(msg, color = MaterialTheme.colorScheme.error)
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

@Composable
private fun PhotoQueueDialog(
    images: List<File>,
    onCaptureCamera: () -> Unit,
    onPickGallery: () -> Unit,
    onRemoveAt: (Int) -> Unit,
    onClear: () -> Unit,
    onProcess: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val s = LocalAppStrings.current
    var bookTitle by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s.addPhotosTitle) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = s.takePhotoTip,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.secondary
                )
                Text(s.photoCountLabel(images.size))
                OutlinedTextField(
                    value = bookTitle,
                    onValueChange = { bookTitle = it },
                    label = { Text(s.renameAudiobook) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                AccessibleButton(
                    text = s.captureFromCamera,
                    onClick = onCaptureCamera,
                    modifier = Modifier.fillMaxWidth()
                )
                AccessibleButton(
                    text = s.pickFromGallery,
                    onClick = onPickGallery,
                    modifier = Modifier.fillMaxWidth()
                )
                images.forEachIndexed { idx, file ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${idx + 1}. ${file.name}",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { onRemoveAt(idx) }) {
                                Icon(Icons.Default.Delete, contentDescription = "${s.deleteImage} ${idx + 1}")
                            }
                        }
                    }
                }
                if (images.isNotEmpty()) {
                    TextButton(onClick = onClear) { Text(s.clearSearch) }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = images.isNotEmpty(),
                onClick = { onProcess(bookTitle) }
            ) { Text(s.processPhotos) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(s.cancel) }
        }
    )
}
