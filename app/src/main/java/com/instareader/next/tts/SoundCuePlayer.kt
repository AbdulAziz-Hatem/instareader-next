package com.instareader.next.tts

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Generates soft, non-intrusive PCM audio cues (page turn, processing tick, process complete)
 * without external audio assets.
 */
class SoundCuePlayer {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun playProcessingTick() {
        playTone(freqHz = 520.0, durationMs = 70, gain = 0.14)
    }

    fun playPageTurn() {
        playTone(freqHz = 440.0, durationMs = 85, gain = 0.16)
    }

    fun playProcessComplete() {
        scope.launch {
            playToneSuspending(freqHz = 523.25, durationMs = 110, gain = 0.2)
            playToneSuspending(freqHz = 659.25, durationMs = 160, gain = 0.22)
        }
    }

    fun release() {
        scope.cancel()
    }

    private fun playTone(freqHz: Double, durationMs: Int, gain: Double) {
        scope.launch {
            playToneSuspending(freqHz, durationMs, gain)
        }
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
                delay(durationMs.toLong() + 30L)
            } finally {
                runCatching { track.stop() }
                track.release()
            }
        }
    }
}
