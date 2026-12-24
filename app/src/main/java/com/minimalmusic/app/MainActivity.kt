package com.minimalmusic.app

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.lang.ref.WeakReference

class MainActivity : Activity() {

    private lateinit var webView: WebView

    companion object {
        private var activityRef: WeakReference<MainActivity>? = null

        fun sendPlayerCommand(command: String) {
            val activity = activityRef?.get() ?: return
            activity.runOnUiThread {
                if (!activity::webView.isInitialized) return@runOnUiThread
                val safeCommand = when (command) {
                    "play", "pause", "next", "previous" -> command
                    else -> return@runOnUiThread
                }
                val script = """
                    (() => {
                      const bar = document.querySelector('ytmusic-player-bar');
                      if (!bar) return;
                      const selectors = {
                        play: '#play-pause-button',
                        pause: '#play-pause-button',
                        next: '#next-button',
                        previous: '#previous-button'
                      };
                      const button = bar.querySelector(selectors['$safeCommand']);
                      if (button) button.click();
                    })();
                """.trimIndent()
                activity.webView.evaluateJavascript(script, null)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        activityRef = WeakReference(this)
        requestNotificationPermission()
        setupWebView(savedInstanceState)
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(
                this, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(
                this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 100
            )
        }
    }

    private fun setupWebView(savedInstanceState: Bundle?) {
        webView = WebView(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )

            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                mediaPlaybackRequiresUserGesture = true
                loadsImagesAutomatically = true
                javaScriptCanOpenWindowsAutomatically = false
                setSupportMultipleWindows(false)
            }

            val cookieManager = CookieManager.getInstance()
            cookieManager.setAcceptCookie(true)
            cookieManager.setAcceptThirdPartyCookies(this, true)

            addJavascriptInterface(MusicBridge(this@MainActivity), "AndroidMusic")
            webChromeClient = WebChromeClient()

            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val uri = request?.url ?: return true
                    return uri.scheme != "https"
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    injectPlaybackObserver()
                }
            }
        }

        setContentView(webView)
        if (savedInstanceState != null) {
            webView.restoreState(savedInstanceState)
        } else {
            webView.loadUrl("https://music.youtube.com/")
        }
    }

    private fun injectPlaybackObserver() {
        val script = """
            (() => {
              if (window.__minimalMusicObserverInstalled) return;
              window.__minimalMusicObserverInstalled = true;

              const readText = (selector) =>
                document.querySelector(selector)?.textContent?.trim() || '';

              let lastSignature = '';
              const update = () => {
                const video = document.querySelector('video.html5-main-video')
                  || document.querySelector('video');
                if (!video || !window.AndroidMusic) return;

                const title = readText('ytmusic-player-bar .title') || document.title;
                const artist = readText('ytmusic-player-bar .byline');
                const isPlaying = !video.paused && !video.ended;
                const duration = Number.isFinite(video.duration) ? video.duration : 0;
                const position = Number.isFinite(video.currentTime) ? video.currentTime : 0;
                const signature = [title, artist, isPlaying].join('|');

                const now = Date.now();
                if (signature !== lastSignature ||
                    now - (window.__minimalMusicLastTick || 0) > 5000) {
                  lastSignature = signature;
                  window.__minimalMusicLastTick = now;
                  AndroidMusic.onPlaybackUpdate(title, artist, isPlaying, duration, position);
                }
              };

              document.addEventListener('play', update, true);
              document.addEventListener('pause', update, true);
              document.addEventListener('ended', update, true);
              setInterval(update, 2000);
              update();
            })();
        """.trimIndent()

        webView.evaluateJavascript(script, null)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        if (::webView.isInitialized) webView.saveState(outState)
        super.onSaveInstanceState(outState)
    }

    @Deprecated("Deprecated in Android API; retained for WebView back navigation")
    override fun onBackPressed() {
        if (::webView.isInitialized && webView.canGoBack()) {
            webView.goBack()
        } else {
            super.onBackPressed()
        }
    }

    override fun onDestroy() {
        if (activityRef?.get() === this) activityRef = null
        if (::webView.isInitialized) {
            webView.removeJavascriptInterface("AndroidMusic")
            webView.stopLoading()
            webView.destroy()
        }
        super.onDestroy()
    }
}
