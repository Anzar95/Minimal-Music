package com.minimalmusic.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.app.Notification.MediaStyle
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState

class PlaybackService : Service() {

    companion object {
        const val ACTION_UPDATE = "com.minimalmusic.app.UPDATE"
        const val ACTION_PLAY = "com.minimalmusic.app.PLAY"
        const val ACTION_PAUSE = "com.minimalmusic.app.PAUSE"
        const val ACTION_NEXT = "com.minimalmusic.app.NEXT"
        const val ACTION_PREVIOUS = "com.minimalmusic.app.PREVIOUS"

        const val EXTRA_TITLE = "title"
        const val EXTRA_ARTIST = "artist"
        const val EXTRA_PLAYING = "playing"
        const val EXTRA_DURATION = "duration"
        const val EXTRA_POSITION = "position"

        private const val CHANNEL_ID = "minimal_music_playback"
        private const val NOTIFICATION_ID = 101
        private var current: PlaybackService? = null

        fun deliverUpdate(intent: Intent): Boolean {
            val service = current ?: return false
            service.onStartCommand(intent, 0, 0)
            return true
        }

        fun clearSession() {
            current?.stopSelf()
        }
    }

    private lateinit var mediaSession: MediaSession
    private var title = "Minimal Music"
    private var artist = "YouTube Music"
    private var playing = false
    private var durationMs = 0L
    private var positionMs = 0L

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        initializeMediaSession()
        startForeground(NOTIFICATION_ID, buildNotification())
        current = this
    }

    private fun initializeMediaSession() {
        mediaSession = MediaSession(this, "MinimalMusic").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() = MainActivity.sendPlayerCommand("play")
                override fun onPause() = MainActivity.sendPlayerCommand("pause")
                override fun onSkipToNext() = MainActivity.sendPlayerCommand("next")
                override fun onSkipToPrevious() = MainActivity.sendPlayerCommand("previous")
            })
            isActive = true
        }
        publishPlaybackState()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_UPDATE -> {
                title = intent.getStringExtra(EXTRA_TITLE) ?: title
                artist = intent.getStringExtra(EXTRA_ARTIST) ?: artist
                playing = intent.getBooleanExtra(EXTRA_PLAYING, false)
                durationMs = (intent.getDoubleExtra(EXTRA_DURATION, 0.0) * 1000).toLong()
                positionMs = (intent.getDoubleExtra(EXTRA_POSITION, 0.0) * 1000).toLong()
                publishMetadata()
                publishPlaybackState()
                updateNotification()
            }
            ACTION_PLAY -> MainActivity.sendPlayerCommand("play")
            ACTION_PAUSE -> MainActivity.sendPlayerCommand("pause")
            ACTION_NEXT -> MainActivity.sendPlayerCommand("next")
            ACTION_PREVIOUS -> MainActivity.sendPlayerCommand("previous")
        }
        return START_NOT_STICKY
    }

    private fun publishMetadata() {
        mediaSession.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, artist)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, durationMs)
                .build()
        )
    }

    private fun publishPlaybackState() {
        val state = if (playing) {
            PlaybackState.STATE_PLAYING
        } else {
            PlaybackState.STATE_PAUSED
        }

        val actions = PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_SKIP_TO_NEXT or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS

        mediaSession.setPlaybackState(
            PlaybackState.Builder()
                .setActions(actions)
                .setState(state, positionMs, if (playing) 1f else 0f)
                .build()
        )
    }

    private fun buildNotification(): Notification {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
        val contentPendingIntent = launchIntent?.let {
            PendingIntent.getActivity(
                this, 0, it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(title)
            .setContentText(artist)
            .setContentIntent(contentPendingIntent)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setOngoing(playing)
            .addAction(
                android.R.drawable.ic_media_previous, "Previous",
                servicePendingIntent(ACTION_PREVIOUS)
            )
            .addAction(
                if (playing) android.R.drawable.ic_media_pause
                else android.R.drawable.ic_media_play,
                if (playing) "Pause" else "Play",
                servicePendingIntent(if (playing) ACTION_PAUSE else ACTION_PLAY)
            )
            .addAction(
                android.R.drawable.ic_media_next, "Next",
                servicePendingIntent(ACTION_NEXT)
            )
            .setStyle(
                MediaStyle()
                    .setMediaSession(mediaSession.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2)
            )
            .build()
    }

    private fun servicePendingIntent(action: String): PendingIntent {
        val intent = Intent(this, PlaybackService::class.java).setAction(action)
        return PendingIntent.getService(
            this, action.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun updateNotification() {
        getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION_ID, buildNotification())
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Music playback",
                NotificationManager.IMPORTANCE_LOW
            ).apply { description = "Playback controls for Minimal Music" }
            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        if (current === this) current = null
        if (::mediaSession.isInitialized) {
            mediaSession.isActive = false
            mediaSession.release()
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
