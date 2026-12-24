package com.minimalmusic.app

import android.content.Context
import android.content.Intent
import android.webkit.JavascriptInterface
import androidx.core.content.ContextCompat

class MusicBridge(private val context: Context) {

    @JavascriptInterface
    fun onPlaybackUpdate(
        title: String,
        artist: String,
        playing: Boolean,
        duration: Double,
        position: Double
    ) {
        val intent = Intent(context, PlaybackService::class.java).apply {
            action = PlaybackService.ACTION_UPDATE
            putExtra(PlaybackService.EXTRA_TITLE, title.take(200))
            putExtra(PlaybackService.EXTRA_ARTIST, artist.take(200))
            putExtra(PlaybackService.EXTRA_PLAYING, playing)
            putExtra(PlaybackService.EXTRA_DURATION, duration)
            putExtra(PlaybackService.EXTRA_POSITION, position)
        }
        ContextCompat.startForegroundService(context, intent)
    }
}
