package com.instareader.next.tts

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Generates soft PCM audio cues sequentially via a bounded conflated channel with cooldown throttling
 * so rapid page extraction never exhausts Android AudioFlinger `AudioTrack` handles.
 */
class SoundCuePlayer {

    private enum class CueType {
        PROCESSING_TICK,
        PAGE_TURN,
        PROCESS_COMPLETE
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cueChannel = Channel<CueType>(Channel.CONFLATED)

    @Volatile
    private var lastTickAtMs = 0L

    init {
        scope.launch {
            for (cue in cueChannel) {
                when (cue) {
                    CueType.PROCESSING_TICK -> playToneSuspending(520.0, 65, 0.14)
                    CueType.PAGE_TURN -> playToneSuspending(440.0, 80, 0.16)
                    CueType.PROCESS_COMPLETE -> {
                        playToneSuspending(523.25, 110, 0.2)
                        playToneSuspending(659.25, 160, 0.22)
                    }
                }
            }
        }
    }

    fun playProcessingTick() {
        val now = System.currentTimeMillis()
        if (now - lastTickAtMs < MIN_TICK_COOLDOWN_MS) return
        lastTickAtMs = now
        cueChannel.trySend(CueType.PROCESSING_TICK)
    }

    fun playPageTurn() {
        cueChannel.trySend(CueType.PAGE_TURN)
    }

    fun playProcessComplete() {
        cueChannel.trySend(CueType.PROCESS_COMPLETE)
    }

    fun release() {
        cueChannel.close()
        scope.cancel()
    }

    private suspend fun playToneSuspending(freqHz: Double, durationMs: Int, gain: Double) {
        runCatching {
            val sampleRate = 22050
            val count = (sampleRate * durationMs) / 1000
            val samples = ShortArray(count)
            for (i in 0 until count) {
                val t = i.toDouble() / sampleRate
                val envelope = exp(-4.0 * i / count)
                val v = sin(2.0 * PI * freqHz * t) * gain * envelope
                samples[i] = (v * Short.MAX_VALUE).toInt().toShort()
            }

            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val format = AudioFormat.Builder()
                .setSampleRate(sampleRate)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()

            val track = AudioTrack.Builder()
                .setAudioAttributes(attrs)
                .setAudioFormat(format)
                .setBufferSizeInBytes(samples.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            try {
                track.write(samples, 0, samples.size)
                track.play()
                delay(durationMs.toLong() + 25L)
            } finally {
                runCatching { track.stop() }
                runCatching { track.release() }
            }
        }
    }

    companion object {
        private const val MIN_TICK_COOLDOWN_MS = 350L
    }
}
