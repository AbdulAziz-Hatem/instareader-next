package com.instareader.next.tts

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.media.app.NotificationCompat.MediaStyle
import androidx.media.session.MediaButtonReceiver
import com.instareader.next.InstaReaderApp
import com.instareader.next.MainActivity
import com.instareader.next.R

/**
 * Foreground media playback service keeping TTS reading alive in background/screen-off mode and
 * exposing MediaSession + Bluetooth/headset controls without needing Activity recreation.
 */
class ReaderPlaybackService : Service() {

    private var mediaSession: MediaSessionCompat? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private fun playbackController(): ReaderPlaybackController? =
        (application as? InstaReaderApp)?.container?.playbackController

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        mediaSession = MediaSessionCompat(this, "InstaReaderMediaSession").apply {
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() {
                    playbackController()?.dispatch(PlaybackAction.TOGGLE_PLAY_PAUSE)
                }

                override fun onPause() {
                    playbackController()?.dispatch(PlaybackAction.TOGGLE_PLAY_PAUSE)
                }

                override fun onSkipToNext() {
                    playbackController()?.dispatch(PlaybackAction.NEXT)
                }

                override fun onSkipToPrevious() {
                    playbackController()?.dispatch(PlaybackAction.PREVIOUS)
                }

                override fun onStop() {
                    playbackController()?.dispatch(PlaybackAction.STOP)
                    stopSelfSafely()
                }
            })
            isActive = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == Intent.ACTION_MEDIA_BUTTON) {
            MediaButtonReceiver.handleIntent(mediaSession, intent)
            return START_NOT_STICKY
        }
        when (intent?.action) {
            ACTION_PLAY_PAUSE -> playbackController()?.dispatch(PlaybackAction.TOGGLE_PLAY_PAUSE)
            ACTION_NEXT -> playbackController()?.dispatch(PlaybackAction.NEXT)
            ACTION_PREVIOUS -> playbackController()?.dispatch(PlaybackAction.PREVIOUS)
            ACTION_STOP -> {
                playbackController()?.dispatch(PlaybackAction.STOP)
                stopSelfSafely()
                return START_NOT_STICKY
            }
            ACTION_UPDATE -> {
                val title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { getString(R.string.app_name) }
                val subtitle = intent.getStringExtra(EXTRA_SUBTITLE).orEmpty()
                val isPlaying = intent.getBooleanExtra(EXTRA_IS_PLAYING, false)
                val keepAwake = intent.getBooleanExtra(EXTRA_KEEP_AWAKE, true)
                val speechRate = intent.getFloatExtra(EXTRA_SPEECH_RATE, 1.0f)
                val playLabel = intent.getStringExtra(EXTRA_PLAY_LABEL).orEmpty().ifBlank { getString(R.string.notif_play) }
                val pauseLabel = intent.getStringExtra(EXTRA_PAUSE_LABEL).orEmpty().ifBlank { getString(R.string.notif_pause) }
                val prevLabel = intent.getStringExtra(EXTRA_PREV_LABEL).orEmpty().ifBlank { getString(R.string.notif_previous) }
                val nextLabel = intent.getStringExtra(EXTRA_NEXT_LABEL).orEmpty().ifBlank { getString(R.string.notif_next) }
                val stopLabel = intent.getStringExtra(EXTRA_STOP_LABEL).orEmpty().ifBlank { getString(R.string.notif_stop) }

                updateSessionState(title, subtitle, isPlaying, speechRate)
                manageWakeLock(isPlaying && keepAwake)
                val notification = buildNotification(
                    title = title,
                    subtitle = subtitle,
                    isPlaying = isPlaying,
                    playLabel = playLabel,
                    pauseLabel = pauseLabel,
                    prevLabel = prevLabel,
                    nextLabel = nextLabel,
                    stopLabel = stopLabel
                )
                val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                } else {
                    0
                }
                ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
            }
            else -> stopSelfSafely()
        }
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val controller = playbackController()
        if (controller == null || !controller.readerState.value.isPlaying) {
            stopSelfSafely()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        releaseWakeLock()
        mediaSession?.release()
        mediaSession = null
        super.onDestroy()
    }

    private fun stopSelfSafely() {
        releaseWakeLock()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun updateSessionState(title: String, subtitle: String, isPlaying: Boolean, speechRate: Float) {
        mediaSession?.setMetadata(
            MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, title)
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, subtitle)
                .build()
        )
        val state = if (isPlaying) PlaybackStateCompat.STATE_PLAYING else PlaybackStateCompat.STATE_PAUSED
        val speed = if (isPlaying) speechRate else 0f
        mediaSession?.setPlaybackState(
            PlaybackStateCompat.Builder()
                .setActions(
                    PlaybackStateCompat.ACTION_PLAY or
                        PlaybackStateCompat.ACTION_PAUSE or
                        PlaybackStateCompat.ACTION_PLAY_PAUSE or
                        PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
                        PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS or
                        PlaybackStateCompat.ACTION_STOP
                )
                .setState(state, PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN, speed)
                .build()
        )
    }

    private fun buildNotification(
        title: String,
        subtitle: String,
        isPlaying: Boolean,
        playLabel: String,
        pauseLabel: String,
        prevLabel: String,
        nextLabel: String,
        stopLabel: String
    ): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val prevIntent = servicePendingIntent(1, ACTION_PREVIOUS)
        val toggleIntent = servicePendingIntent(2, ACTION_PLAY_PAUSE)
        val nextIntent = servicePendingIntent(3, ACTION_NEXT)
        val stopIntent = servicePendingIntent(4, ACTION_STOP)

        val toggleIcon = if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        val toggleLabel = if (isPlaying) pauseLabel else playLabel

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setContentIntent(openIntent)
            .setOngoing(isPlaying)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(android.R.drawable.ic_media_previous, prevLabel, prevIntent)
            .addAction(toggleIcon, toggleLabel, toggleIntent)
            .addAction(android.R.drawable.ic_media_next, nextLabel, nextIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, stopLabel, stopIntent)
            .setStyle(
                MediaStyle()
                    .setMediaSession(mediaSession?.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2)
            )
            .build()
    }

    private fun servicePendingIntent(reqCode: Int, action: String): PendingIntent {
        val intent = Intent(this, ReaderPlaybackService::class.java).apply { this.action = action }
        return PendingIntent.getService(
            this,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun manageWakeLock(acquire: Boolean) {
        if (acquire) {
            if (wakeLock == null) {
                val pm = getSystemService(POWER_SERVICE) as PowerManager
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "InstaReaderNext::TtsWakeLock")
            }
            if (wakeLock?.isHeld == false) {
                wakeLock?.acquire(60L * 60L * 1000L)
            }
        } else {
            releaseWakeLock()
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.playback_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.playback_channel_desc)
            }
            nm.createNotificationChannel(channel)
        }
    }

    companion object {
        private const val CHANNEL_ID = "instareader_playback"
        private const val NOTIFICATION_ID = 1001
        private const val ACTION_UPDATE = "com.instareader.next.action.UPDATE"
        private const val ACTION_PLAY_PAUSE = "com.instareader.next.action.PLAY_PAUSE"
        private const val ACTION_NEXT = "com.instareader.next.action.NEXT"
        private const val ACTION_PREVIOUS = "com.instareader.next.action.PREVIOUS"
        private const val ACTION_STOP = "com.instareader.next.action.STOP"
        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_SUBTITLE = "extra_subtitle"
        private const val EXTRA_IS_PLAYING = "extra_is_playing"
        private const val EXTRA_KEEP_AWAKE = "extra_keep_awake"
        private const val EXTRA_SPEECH_RATE = "extra_speech_rate"
        private const val EXTRA_PLAY_LABEL = "extra_play_label"
        private const val EXTRA_PAUSE_LABEL = "extra_pause_label"
        private const val EXTRA_PREV_LABEL = "extra_prev_label"
        private const val EXTRA_NEXT_LABEL = "extra_next_label"
        private const val EXTRA_STOP_LABEL = "extra_stop_label"

        fun updateNotification(
            context: Context,
            title: String,
            subtitle: String,
            isPlaying: Boolean,
            keepAwake: Boolean,
            speechRate: Float,
            playLabel: String,
            pauseLabel: String,
            prevLabel: String,
            nextLabel: String,
            stopLabel: String
        ) {
            val intent = Intent(context, ReaderPlaybackService::class.java).apply {
                action = ACTION_UPDATE
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_SUBTITLE, subtitle)
                putExtra(EXTRA_IS_PLAYING, isPlaying)
                putExtra(EXTRA_KEEP_AWAKE, keepAwake)
                putExtra(EXTRA_SPEECH_RATE, speechRate)
                putExtra(EXTRA_PLAY_LABEL, playLabel)
                putExtra(EXTRA_PAUSE_LABEL, pauseLabel)
                putExtra(EXTRA_PREV_LABEL, prevLabel)
                putExtra(EXTRA_NEXT_LABEL, nextLabel)
                putExtra(EXTRA_STOP_LABEL, stopLabel)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stopService(context: Context) {
            val intent = Intent(context, ReaderPlaybackService::class.java)
            runCatching { context.stopService(intent) }
        }
    }
}

enum class PlaybackAction {
    TOGGLE_PLAY_PAUSE,
    NEXT,
    PREVIOUS,
    STOP
}
