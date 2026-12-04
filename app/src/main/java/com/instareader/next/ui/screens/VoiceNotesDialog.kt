package com.instareader.next.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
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
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.instareader.next.data.model.VoiceNote
import com.instareader.next.tts.ReaderPlaybackController
import com.instareader.next.ui.InstaReaderViewModel
import com.instareader.next.ui.components.AccessibleButton
import com.instareader.next.ui.components.AccessibleSectionHeader
import com.instareader.next.ui.strings.LocalAppStrings
import kotlinx.coroutines.delay

@Composable
fun NotesToolDialog(
    viewModel: InstaReaderViewModel,
    onDismiss: () -> Unit
) {
    val s = LocalAppStrings.current
    val context = LocalContext.current
    val state by viewModel.readerState.collectAsState()
    val book = state.book ?: return

    var tabIndex by remember { mutableIntStateOf(0) }
    var noteDraft by remember(book.id) { mutableStateOf(state.textNotes) }
    var voiceTitle by remember { mutableStateOf("") }
    var confirmDeleteVoice by remember { mutableStateOf<VoiceNote?>(null) }
    var renameTarget by remember { mutableStateOf<VoiceNote?>(null) }
    var elapsedSec by remember { mutableLongStateOf(0L) }

    LaunchedEffect(noteDraft) {
        if (noteDraft != state.textNotes) {
            delay(400L)
            viewModel.saveTextNotes(noteDraft)
        }
    }

    LaunchedEffect(state.isRecordingVoiceNote, state.recordingStartedAtMs) {
        if (state.isRecordingVoiceNote && state.recordingStartedAtMs > 0L) {
            while (state.isRecordingVoiceNote) {
                elapsedSec = ((System.currentTimeMillis() - state.recordingStartedAtMs) / 1000L).coerceAtLeast(0L)
                delay(1_000L)
            }
        } else {
            elapsedSec = 0L
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            viewModel.cancelActiveVoiceNoteInteraction()
        }
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.startVoiceNoteRecording()
        } else {
            viewModel.showToast("Microphone permission denied")
        }
    }

    fun closeNotes() {
        if (noteDraft != state.textNotes) {
            viewModel.saveTextNotes(noteDraft)
        }
        viewModel.cancelActiveVoiceNoteInteraction()
        onDismiss()
    }

    AlertDialog(
        onDismissRequest = { closeNotes() },
        title = { Text(s.notes) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PrimaryTabRow(selectedTabIndex = tabIndex) {
                    Tab(selected = tabIndex == 0, onClick = { tabIndex = 0 }, text = { Text(s.textNotes) })
                    Tab(selected = tabIndex == 1, onClick = { tabIndex = 1 }, text = { Text(s.voiceNotes) })
                }
                if (tabIndex == 0) {
                    OutlinedTextField(
                        value = noteDraft,
                        onValueChange = { noteDraft = it },
                        label = { Text(s.textNotesHint) },
                        minLines = 5,
                        maxLines = 10,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    val pending = state.pendingVoiceRecording
                    if (state.isRecordingVoiceNote) {
                        Text(
                            text = s.recordingTimerLabel(formatToolDuration(elapsedSec)),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                        )
                        AccessibleButton(
                            text = s.stopRecording,
                            onClick = { viewModel.stopRecordingForReview() },
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else if (pending != null) {
                        AccessibleSectionHeader(s.reviewVoiceRecordingTitle)
                        val durLabel = formatToolDuration((pending.durationMs / 1000L).coerceAtLeast(1L))
                        Text(durLabel, style = MaterialTheme.typography.bodyMedium)
                        OutlinedTextField(
                            value = voiceTitle,
                            onValueChange = { voiceTitle = it },
                            label = { Text(s.enterVoiceNoteName) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        val isPreviewing = state.playingVoiceNoteId == ReaderPlaybackController.PENDING_PREVIEW_ID
                        OutlinedButton(
                            onClick = { viewModel.togglePlayPendingVoicePreview() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Text(if (isPreviewing) s.stopPreview else s.previewRecording)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    voiceTitle = ""
                                    viewModel.discardPendingVoiceRecording()
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) { Text(s.discard) }
                            AccessibleButton(
                                text = s.save,
                                onClick = {
                                    if (viewModel.commitPendingVoiceRecording(voiceTitle).isSuccess) {
                                        voiceTitle = ""
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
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

                    if (state.voiceNotes.isEmpty() && !state.isRecordingVoiceNote && pending == null) {
                        Text(s.voiceNotesEmpty)
                    } else {
                        state.voiceNotes.forEach { vn ->
                            val playing = state.playingVoiceNoteId == vn.id
                            val durLabel = formatToolDuration((vn.durationMs / 1000L).coerceAtLeast(1L))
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
                                            contentDescription = if (playing) {
                                                s.stopVoiceNoteAction(vn.title)
                                            } else {
                                                s.playVoiceNoteAction(vn.title)
                                            }
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(vn.title, style = MaterialTheme.typography.bodyLarge)
                                        Text(
                                            text = durLabel,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(onClick = { renameTarget = vn }) {
                                        Icon(
                                            Icons.Default.Edit,
                                            contentDescription = "${s.renameVoiceNote}: ${vn.title}"
                                        )
                                    }
                                    IconButton(onClick = { viewModel.shareVoiceNote(vn) }) {
                                        Icon(
                                            Icons.Default.Share,
                                            contentDescription = "${s.share}: ${vn.title}"
                                        )
                                    }
                                    IconButton(onClick = { confirmDeleteVoice = vn }) {
                                        Icon(
                                            Icons.Default.Delete,
                                            contentDescription = "${s.delete}: ${vn.title}"
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { closeNotes() }) { Text(s.done) } }
    )

    confirmDeleteVoice?.let { vn ->
        AlertDialog(
            onDismissRequest = { confirmDeleteVoice = null },
            title = { Text(s.delete) },
            text = { Text("${s.confirmDeleteVoiceNote} (${vn.title})") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteVoiceNote(vn)
                    confirmDeleteVoice = null
                }) { Text(s.yes) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteVoice = null }) { Text(s.no) }
            }
        )
    }

    renameTarget?.let { target ->
        var draftTitle by remember(target.id, target.title) { mutableStateOf(target.title) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text(s.renameVoiceNote) },
            text = {
                OutlinedTextField(
                    value = draftTitle,
                    onValueChange = { draftTitle = it },
                    label = { Text(s.enterVoiceNoteName) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (draftTitle.isNotBlank()) {
                        viewModel.renameVoiceNote(target, draftTitle)
                        renameTarget = null
                    }
                }) { Text(s.save) }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text(s.cancel) }
            }
        )
    }
}
