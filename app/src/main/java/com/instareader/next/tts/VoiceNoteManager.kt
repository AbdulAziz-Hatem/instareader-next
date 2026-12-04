package com.instareader.next.tts

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import java.io.File

/**
 * Handles recording and playing per-audiobook voice notes in AAC `.m4a` format, always releasing
 * native `MediaRecorder` / `MediaPlayer` handles in `finally` even when `stop()` fails.
 */
class VoiceNoteManager(private val context: Context) {

    private var recorder: MediaRecorder? = null
    private var player: MediaPlayer? = null
    private var currentOutputFile: File? = null
    private var recordStartMs: Long = 0L

    fun startRecording(targetFile: File): Result<Unit> = runCatching {
        stopRecording()
        stopPlayback()
        targetFile.parentFile?.mkdirs()

        val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        try {
            rec.setAudioSource(MediaRecorder.AudioSource.MIC)
            rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            rec.setAudioEncodingBitRate(96000)
            rec.setAudioSamplingRate(44100)
            rec.setOutputFile(targetFile.absolutePath)
            rec.prepare()
            rec.start()
            recorder = rec
            currentOutputFile = targetFile
            recordStartMs = System.currentTimeMillis()
        } catch (t: Throwable) {
            runCatching { rec.release() }
            runCatching { targetFile.delete() }
            throw t
        }
    }

    fun stopRecording(): Pair<File?, Long> {
        val file = currentOutputFile
        val duration = if (recordStartMs > 0L) (System.currentTimeMillis() - recordStartMs).coerceAtLeast(0L) else 0L
        val rec = recorder
        recorder = null
        currentOutputFile = null
        recordStartMs = 0L

        var stopSucceeded = true
        if (rec != null) {
            try {
                rec.stop()
            } catch (_: Throwable) {
                stopSucceeded = false
            } finally {
                runCatching { rec.release() }
            }
        }
        if (!stopSucceeded) {
            runCatching { file?.delete() }
            return null to 0L
        }
        return file to duration
    }

    fun cancelRecording() {
        val (file, _) = stopRecording()
        runCatching { file?.delete() }
    }

    fun playVoiceNote(filePath: String, onCompletion: () -> Unit): Result<Unit> = runCatching {
        stopPlayback()
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val mp = MediaPlayer().apply {
            setAudioAttributes(attrs)
            setDataSource(filePath)
            prepare()
            setOnCompletionListener {
                stopPlayback()
                onCompletion()
            }
            setOnErrorListener { _, _, _ ->
                stopPlayback()
                onCompletion()
                true
            }
            start()
        }
        player = mp
    }

    fun stopPlayback() {
        val mp = player ?: return
        player = null
        try {
            if (runCatching { mp.isPlaying }.getOrDefault(false)) {
                mp.stop()
            }
        } catch (_: Throwable) {
        } finally {
            runCatching { mp.release() }
        }
    }

    fun release() {
        cancelRecording()
        stopPlayback()
    }
}
