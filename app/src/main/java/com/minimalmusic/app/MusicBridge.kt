package com.minimalmusic.app

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface

class MusicBridge(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private var lastStart = 0L

    @JavascriptInterface
    fun onPlaybackUpdate(token: String, title: String, artist: String, playing: Boolean,
                         duration: Double, position: Double) {
        main.post {
            if (!MainActivity.validBridgeToken(token)) return@post
            val intent = Intent(context, PlaybackService::class.java).apply {
                action = PlaybackService.ACTION_UPDATE
                putExtra(PlaybackService.EXTRA_TITLE, title.take(200))
                putExtra(PlaybackService.EXTRA_ARTIST, artist.take(200))
                putExtra(PlaybackService.EXTRA_PLAYING, playing)
                putExtra(PlaybackService.EXTRA_DURATION, duration.takeIf { it.isFinite() } ?: 0.0)
                putExtra(PlaybackService.EXTRA_POSITION, position.takeIf { it.isFinite() } ?: 0.0)
            }
            if (PlaybackService.deliverUpdate(intent)) return@post
            if (!playing || !MainActivity.visible) return@post
            val now = android.os.SystemClock.elapsedRealtime()
            if (now - lastStart < 1500) return@post
            lastStart = now
            try {
                context.startForegroundService(intent)
            } catch (e: IllegalStateException) {
                android.util.Log.w("MinimalMusic", "Playback service not started", e)
            } catch (e: SecurityException) {
                android.util.Log.w("MinimalMusic", "Playback service permission denied", e)
            }
        }
    }
}
