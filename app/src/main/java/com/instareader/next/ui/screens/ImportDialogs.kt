package com.instareader.next.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.instareader.next.extraction.QueuedPhotoItem
import com.instareader.next.ui.InstaReaderViewModel
import com.instareader.next.ui.components.AccessibleButton
import com.instareader.next.ui.components.AccessibleCheckboxRow
import com.instareader.next.ui.strings.LocalAppStrings

/**
 * Root-hosted import dialogs (PDF password, PDF page range, photo queue + crop/rotate, missing OCR notice)
 * so external `ACTION_VIEW` / `ACTION_SEND` intents work reliably regardless of the currently open screen.
 */
@Composable
fun RootImportDialogsHost(
    viewModel: InstaReaderViewModel,
    onOpenOcrSettings: () -> Unit
) {
    val s = LocalAppStrings.current
    val context = LocalContext.current

    val pendingPassword by viewModel.pendingPassword.collectAsState()
    val pendingRange by viewModel.pendingPdfRange.collectAsState()
    val imageQueue by viewModel.imageQueue.collectAsState()
    val showPhotoQueue by viewModel.showPhotoQueueDialog.collectAsState()
    val showMissingOcrAlert by viewModel.showMissingOcrAlert.collectAsState()

    val galleryPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetMultipleContents()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            viewModel.addImagesFromUris(uris)
            viewModel.setShowPhotoQueueDialog(true)
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        viewModel.onCameraResult(success)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            cameraLauncher.launch(viewModel.prepareCameraOutputUri())
        } else {
            viewModel.showToast("Camera permission denied")
        }
    }

    fun launchCameraCapture() {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) {
            cameraLauncher.launch(viewModel.prepareCameraOutputUri())
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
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
            initialTitle = range.displayName,
            totalPages = range.totalPages,
            onConfirm = { from, to, includePageNum, title ->
                viewModel.startPdfExtraction(from, to, includePageNum, title)
            },
            onDismiss = { viewModel.dismissPdfRange() }
        )
    }

    if (showPhotoQueue) {
        PhotoQueueDialog(
            images = imageQueue,
            onCaptureCamera = { launchCameraCapture() },
            onPickGallery = { galleryPickerLauncher.launch("image/*") },
            onUpdateAt = { idx, item -> viewModel.updateQueuedImage(idx) { item } },
            onRemoveAt = { idx -> viewModel.removeQueuedImage(idx) },
            onClear = { viewModel.clearImageQueue() },
            onProcess = { title -> viewModel.processQueuedImages(title) },
            onDismiss = { viewModel.setShowPhotoQueueDialog(false) }
        )
    }

    if (showMissingOcrAlert) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissMissingOcrAlert() },
            title = { Text(s.ocrSettings) },
            text = { Text(s.ocrKeyMissingNotice) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.dismissMissingOcrAlert()
                    onOpenOcrSettings()
                }) { Text(s.configureOcrNow) }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissMissingOcrAlert() }) {
                    Text(s.close)
                }
            }
        )
    }

    val ocrError by viewModel.ocrErrorNotice.collectAsState()
    ocrError?.let { msg ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissOcrErrorNotice() },
            title = { Text(s.ocrSettings) },
            text = {
                Text(
                    text = msg,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.dismissOcrErrorNotice()
                    onOpenOcrSettings()
                }) { Text(s.configureOcrNow) }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissOcrErrorNotice() }) { Text(s.close) }
            }
        )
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
                    Text(
                        text = s.wrongPassword,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    )
                }
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(s.passwordFieldLabel) },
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
    initialTitle: String,
    totalPages: Int,
    onConfirm: (Int, Int, Boolean, String) -> Unit,
    onDismiss: () -> Unit
) {
    val s = LocalAppStrings.current
    var bookTitle by rememberSaveable(initialTitle) { mutableStateOf(initialTitle) }
    var fromText by rememberSaveable { mutableStateOf("1") }
    var toText by rememberSaveable { mutableStateOf(totalPages.toString()) }
    var includePageNum by rememberSaveable { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s.choosePages) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(s.totalPagesLabel(totalPages))
                OutlinedTextField(
                    value = bookTitle,
                    onValueChange = { bookTitle = it },
                    label = { Text(s.bookTitleLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = fromText,
                    onValueChange = { fromText = it.filter(Char::isDigit); errorMsg = null },
                    label = { Text(s.fromPage) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = toText,
                    onValueChange = { toText = it.filter(Char::isDigit); errorMsg = null },
                    label = { Text(s.toPage) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                AccessibleCheckboxRow(
                    title = s.includePageNumber,
                    checked = includePageNum,
                    onCheckedChange = { includePageNum = it }
                )
                errorMsg?.let { msg ->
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
                    errorMsg = s.invalidPageRange
                } else {
                    onConfirm(f, t, includePageNum, bookTitle)
                }
            }) { Text(s.ok) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(s.cancel) }
        }
    )
}

@Composable
private fun PhotoQueueDialog(
    images: List<QueuedPhotoItem>,
    onCaptureCamera: () -> Unit,
    onPickGallery: () -> Unit,
    onUpdateAt: (Int, QueuedPhotoItem) -> Unit,
    onRemoveAt: (Int) -> Unit,
    onClear: () -> Unit,
    onProcess: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val s = LocalAppStrings.current
    var bookTitle by rememberSaveable { mutableStateOf("") }
    var editingIndex by remember { mutableIntStateOf(-1) }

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
                images.forEachIndexed { idx, item ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${idx + 1}. ${item.file.name}",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                if (item.isModified) {
                                    Text(
                                        text = "${item.rotationDegrees}°",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            IconButton(onClick = { editingIndex = idx }) {
                                Icon(Icons.Default.Crop, contentDescription = "${s.cropPhoto} ${idx + 1}")
                            }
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

    val editingItem = images.getOrNull(editingIndex)
    if (editingItem != null) {
        PhotoCropDialog(
            initialItem = editingItem,
            onApply = { updated ->
                onUpdateAt(editingIndex, updated)
                editingIndex = -1
            },
            onDismiss = { editingIndex = -1 }
        )
    }
}
