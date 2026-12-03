package com.instareader.next.tts

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import java.io.File

/**
 * Handles recording and playing per-audiobook voice notes in AAC `.m4a` format.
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
    }

    fun stopRecording(): Pair<File?, Long> {
        val file = currentOutputFile
        val duration = if (recordStartMs > 0L) (System.currentTimeMillis() - recordStartMs).coerceAtLeast(0L) else 0L
        runCatching {
            recorder?.stop()
            recorder?.release()
        }
        recorder = null
        currentOutputFile = null
        recordStartMs = 0L
        return file to duration
    }

    fun cancelRecording() {
        val (file, _) = stopRecording()
        file?.delete()
    }

    fun playVoiceNote(filePath: String, onCompletion: () -> Unit): Result<Unit> = runCatching {
        stopPlayback()
        val mp = MediaPlayer().apply {
            setDataSource(filePath)
            prepare()
            setOnCompletionListener {
                stopPlayback()
                onCompletion()
            }
            start()
        }
        player = mp
    }

    fun stopPlayback() {
        runCatching {
            player?.stop()
            player?.release()
        }
        player = null
    }

    fun release() {
        stopRecording()
        stopPlayback()
    }
}
