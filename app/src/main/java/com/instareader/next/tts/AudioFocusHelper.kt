package com.instareader.next.tts

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager

/**
 * Coordinates Android transient and permanent AudioFocus so TTS reading yields gracefully to phone
 * calls, voice messages, TalkBack interruptions, or media playback from other apps.
 */
class AudioFocusHelper(
    context: Context,
    private val onLost: (temporary: Boolean, canDuck: Boolean) -> Unit,
    private val onGained: () -> Unit
) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> onGained()
            AudioManager.AUDIOFOCUS_LOSS -> onLost(false, false)
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> onLost(true, false)
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> onLost(true, true)
        }
    }

    private val focusRequest: AudioFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(attributes)
        .setAcceptsDelayedFocusGain(true)
        .setWillPauseWhenDucked(true)
        .setOnAudioFocusChangeListener(focusListener)
        .build()

    fun requestFocus(): Boolean =
        audioManager.requestAudioFocus(focusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED

    fun abandonFocus() {
        runCatching { audioManager.abandonAudioFocusRequest(focusRequest) }
    }
}
