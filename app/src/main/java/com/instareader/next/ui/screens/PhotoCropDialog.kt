package com.instareader.next.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.instareader.next.extraction.ImageProcessor
import com.instareader.next.extraction.QueuedPhotoItem
import com.instareader.next.ui.strings.LocalAppStrings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Accessible Crop & Rotate dialog designed so both TalkBack users (via buttons + labeled sliders
 * and margin trim preset) and sighted users (with live visual preview) can adjust photos cleanly.
 */
@Composable
fun PhotoCropDialog(
    initialItem: QueuedPhotoItem,
    onApply: (QueuedPhotoItem) -> Unit,
    onDismiss: () -> Unit
) {
    val s = LocalAppStrings.current
    var draft by remember(initialItem.file.absolutePath) { mutableStateOf(initialItem) }
    var previewBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var isRendering by remember { mutableStateOf(true) }

    LaunchedEffect(draft) {
        isRendering = true
        val bmp = withContext(Dispatchers.Default) {
            ImageProcessor.renderPreviewBitmap(draft)?.asImageBitmap()
        }
        previewBitmap = bmp
        isRendering = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s.cropPhoto) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = previewBitmap
                    if (isRendering && bmp == null) {
                        CircularProgressIndicator()
                    } else if (bmp != null) {
                        Image(
                            bitmap = bmp,
                            contentDescription = draft.file.name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(170.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            draft = draft.copy(rotationDegrees = (draft.rotationDegrees + 270) % 360)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Text(s.rotateLeft, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            draft = draft.copy(rotationDegrees = (draft.rotationDegrees + 90) % 360)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Text(s.rotateRight, maxLines = 1)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            draft = draft.copy(
                                leftFraction = 0.06f,
                                rightFraction = 0.94f,
                                topFraction = 0.06f,
                                bottomFraction = 0.94f
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Text(s.cropTrimMargins, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            draft = QueuedPhotoItem(file = draft.file)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Text(s.resetTransform, maxLines = 1)
                    }
                }

                CropEdgeSlider(
                    label = "${s.cropLeft}: ${(draft.leftFraction * 100).roundToInt()}%",
                    value = draft.leftFraction,
                    range = 0f..(draft.rightFraction - 0.1f).coerceAtLeast(0.05f),
                    onValueChange = { v -> draft = draft.copy(leftFraction = v) }
                )
                CropEdgeSlider(
                    label = "${s.cropRight}: ${(draft.rightFraction * 100).roundToInt()}%",
                    value = draft.rightFraction,
                    range = (draft.leftFraction + 0.1f).coerceAtMost(0.95f)..1f,
                    onValueChange = { v -> draft = draft.copy(rightFraction = v) }
                )
                CropEdgeSlider(
                    label = "${s.cropTop}: ${(draft.topFraction * 100).roundToInt()}%",
                    value = draft.topFraction,
                    range = 0f..(draft.bottomFraction - 0.1f).coerceAtLeast(0.05f),
                    onValueChange = { v -> draft = draft.copy(topFraction = v) }
                )
                CropEdgeSlider(
                    label = "${s.cropBottom}: ${(draft.bottomFraction * 100).roundToInt()}%",
                    value = draft.bottomFraction,
                    range = (draft.topFraction + 0.1f).coerceAtMost(0.95f)..1f,
                    onValueChange = { v -> draft = draft.copy(bottomFraction = v) }
                )
                Spacer(modifier = Modifier.height(4.dp))
            }
        },
        confirmButton = {
            TextButton(onClick = { onApply(draft) }) { Text(s.applyChanges) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(s.cancel) }
        }
    )
}

@Composable
private fun CropEdgeSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    val clamped = value.coerceIn(range.start, range.endInclusive)
    val percent = "${(clamped * 100).roundToInt()}%"
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium)
        Slider(
            value = clamped,
            onValueChange = onValueChange,
            valueRange = range,
            modifier = Modifier
                .fillMaxWidth()
                .semantics {
                    contentDescription = label
                    stateDescription = percent
                }
        )
    }
}
