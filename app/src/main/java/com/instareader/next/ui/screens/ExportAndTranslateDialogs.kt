package com.instareader.next.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.instareader.next.data.model.Audiobook
import com.instareader.next.export.ExportFormat
import com.instareader.next.tts.LanguageHelper
import com.instareader.next.ui.InstaReaderViewModel
import com.instareader.next.ui.components.AccessibleButton
import com.instareader.next.ui.components.AccessibleCheckboxRow
import com.instareader.next.ui.components.AccessibleDropdownSelector
import com.instareader.next.ui.components.DropdownChoice
import com.instareader.next.ui.strings.LocalAppStrings

@Composable
fun rememberExportDispatcher(
    viewModel: InstaReaderViewModel
): (Audiobook, Int, Int, ExportFormat, Boolean, Boolean) -> Unit {
    val context = LocalContext.current
    val s = LocalAppStrings.current
    var pendingLegacyDownload by remember {
        mutableStateOf<Triple<Audiobook, Pair<Int, Int>, Pair<ExportFormat, Boolean>>?>(null)
    }

    fun executeExport(
        book: Audiobook,
        from: Int,
        to: Int,
        fmt: ExportFormat,
        shareAfter: Boolean,
        includePageNumber: Boolean
    ) {
        viewModel.exportAudiobook(book, from, to, fmt, shareAfter, includePageNumber) { res ->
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
            val (book, range, fmtPair) = pending
            executeExport(book, range.first, range.second, fmtPair.first, false, fmtPair.second)
        } else if (!granted) {
            viewModel.showToast(s.exportFailed("Storage permission denied"))
        }
    }

    return remember(viewModel, s) {
        { book, from, to, fmt, shareAfter, includePageNumber ->
            if (!shareAfter && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) {
                    pendingLegacyDownload = Triple(book, from to to, fmt to includePageNumber)
                    storagePermLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                } else {
                    executeExport(book, from, to, fmt, false, includePageNumber)
                }
            } else {
                executeExport(book, from, to, fmt, shareAfter, includePageNumber)
            }
        }
    }
}

@Composable
fun TranslateToolDialog(
    viewModel: InstaReaderViewModel,
    onDismiss: () -> Unit
) {
    val s = LocalAppStrings.current
    val state by viewModel.readerState.collectAsState()
    val prefs by viewModel.preferences.collectAsState()
    val book = state.book ?: return
    val totalPages = state.pages.size.coerceAtLeast(1)
    val isArabicUi = prefs.appLanguage == "ar"

    val translatable = remember { LanguageHelper.translatableLanguages }
    var fromLang by remember {
        mutableStateOf(
            LanguageHelper.findTranslateLanguageTag(book.languageCode)?.takeIf {
                translatable.any { l -> l.code == it }
            } ?: "en"
        )
    }
    var toLang by remember { mutableStateOf(if (fromLang == "ar") "en" else "ar") }
    var fromText by remember { mutableStateOf("1") }
    var toText by remember { mutableStateOf(totalPages.toString()) }
    var rangeError by remember { mutableStateOf<String?>(null) }

    val choices = remember(translatable, isArabicUi) {
        translatable.map { lang ->
            DropdownChoice(
                value = lang.code,
                label = if (isArabicUi) lang.arabicName else lang.englishName,
                subtitle = "${if (isArabicUi) lang.englishName else lang.arabicName} (${lang.code})"
            )
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s.translate) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AccessibleDropdownSelector(
                    label = s.translateFrom,
                    selectedLabel = LanguageHelper.displayName(fromLang, isArabicUi),
                    options = choices,
                    selectedValue = fromLang,
                    onSelect = { fromLang = it },
                    showSearch = true
                )
                AccessibleDropdownSelector(
                    label = s.translateTo,
                    selectedLabel = LanguageHelper.displayName(toLang, isArabicUi),
                    options = choices,
                    selectedValue = toLang,
                    onSelect = { toLang = it },
                    showSearch = true
                )
                Text(
                    text = s.translateInternetHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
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
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val f = fromText.toIntOrNull()
                val t = toText.toIntOrNull()
                if (f == null || t == null || f < 1 || t > totalPages || f > t) {
                    rangeError = s.invalidPageRange
                } else {
                    viewModel.translateActiveAudiobook(fromLang, toLang, f, t)
                    onDismiss()
                }
            }) { Text(s.submit) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(s.cancel) } }
    )
}

@Composable
fun ShareOrDownloadFormatDialog(
    book: Audiobook,
    shareAfter: Boolean,
    hasPartial: Boolean = false,
    onResumePendingAndRetry: (() -> Unit)? = null,
    onSharePlainText: ((Int, Int, Boolean) -> Unit)? = null,
    onSelectFormat: (fromPage: Int, toPage: Int, format: ExportFormat, includePageNumber: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val s = LocalAppStrings.current
    val total = book.pageCount.coerceAtLeast(1)
    var fromText by remember(book.id, total) { mutableStateOf("1") }
    var toText by remember(book.id, total) { mutableStateOf(total.toString()) }
    var includePageNumber by remember(book.id) { mutableStateOf(true) }
    var rangeError by remember { mutableStateOf<String?>(null) }
    var pendingShareTextRange by remember { mutableStateOf<Triple<Int, Int, Boolean>?>(null) }

    fun validatedRange(): Pair<Int, Int>? {
        val f = fromText.toIntOrNull()
        val t = toText.toIntOrNull()
        if (f == null || t == null || f < 1 || t > total || f > t) {
            rangeError = s.invalidPageRange
            return null
        }
        return f to t
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (shareAfter) s.shareAudiobook else s.downloadAudiobook) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (book.isPartiallyProcessed) {
                    Text(
                        text = s.partialExportWarning,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                    if (hasPartial && onResumePendingAndRetry != null) {
                        OutlinedButton(
                            onClick = onResumePendingAndRetry,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Text(s.completePendingFirst)
                        }
                    }
                }
                Text(
                    text = s.avoidTalkbackExportNote,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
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
                            val (f, t) = validatedRange() ?: return@AccessibleButton
                            if (shareAfter && fmt == ExportFormat.TEXT && onSharePlainText != null) {
                                pendingShareTextRange = Triple(f, t, includePageNumber)
                            } else {
                                onSelectFormat(f, t, fmt, includePageNumber)
                            }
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

    pendingShareTextRange?.let { (f, t, incNum) ->
        AlertDialog(
            onDismissRequest = { pendingShareTextRange = null },
            title = { Text(s.shareTextTypeTitle) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AccessibleButton(
                        text = s.sharePlainText,
                        onClick = {
                            pendingShareTextRange = null
                            onSharePlainText?.invoke(f, t, incNum)
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    AccessibleButton(
                        text = s.shareTextFile,
                        onClick = {
                            pendingShareTextRange = null
                            onSelectFormat(f, t, ExportFormat.TEXT, incNum)
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { pendingShareTextRange = null }) { Text(s.cancel) }
            }
        )
    }
}
