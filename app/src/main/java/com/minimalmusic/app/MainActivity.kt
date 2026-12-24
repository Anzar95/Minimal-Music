package com.minimalmusic.app

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.MutableContextWrapper
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import java.io.ByteArrayInputStream
import java.lang.ref.WeakReference
import java.util.UUID

class MainActivity : Activity() {
    companion object {
        private const val HOME = "https://music.youtube.com/"
        private var retained: WebView? = null
        private var wrapper: MutableContextWrapper? = null
        private var activityRef: WeakReference<MainActivity>? = null
        internal var visible = false
            private set
        private val main = Handler(Looper.getMainLooper())
        private var nonce = ""

        private fun musicUrl(url: String?): Boolean {
            val uri = try { android.net.Uri.parse(url ?: "") } catch (_: Exception) { return false }
            return uri.scheme == "https" && uri.host == "music.youtube.com"
        }

        private fun allowedTopLevel(url: String?): Boolean {
            val uri = try { android.net.Uri.parse(url ?: "") } catch (_: Exception) { return false }
            return uri.scheme == "https" && (uri.host == "music.youtube.com" || uri.host == "accounts.google.com")
        }

        internal fun validBridgeToken(token: String): Boolean =
            token == nonce && musicUrl(retained?.url)

        private val blockedHosts = setOf("doubleclick.net", "googlesyndication.com",
            "googleadservices.com", "adservice.google.com", "google-analytics.com",
            "analytics.google.com")

        private fun blocked(host: String?): Boolean {
            val name = host?.lowercase() ?: return false
            return blockedHosts.any { name == it || name.endsWith(".$it") }
        }

        private fun rememberUrl(context: Context, url: String?) {
            if (musicUrl(url)) context.getSharedPreferences("player", Context.MODE_PRIVATE)
                .edit().putString("last_url", url).apply()
        }

        private fun createWebView(context: Context): WebView {
            val app = context.applicationContext
            val contextWrapper = MutableContextWrapper(context)
            wrapper = contextWrapper
            nonce = UUID.randomUUID().toString()
            return WebView(contextWrapper).apply {
                layoutParams = ViewGroup.LayoutParams(-1, -1)
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    mediaPlaybackRequiresUserGesture = true
                    loadsImagesAutomatically = true
                    javaScriptCanOpenWindowsAutomatically = false
                    setSupportMultipleWindows(false)
                    allowFileAccess = false
                    allowContentAccess = false
                }
                CookieManager.getInstance().setAcceptCookie(true)
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                addJavascriptInterface(MusicBridge(app), "AndroidMusic")
                webChromeClient = WebChromeClient()
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                        if (request == null) return true
                        return request.isForMainFrame && !allowedTopLevel(request.url.toString())
                    }

                    override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                        if (request != null && !request.isForMainFrame && blocked(request.url.host)) {
                            return WebResourceResponse("text/plain", "UTF-8", 204, "No Content",
                                emptyMap(), ByteArrayInputStream(ByteArray(0)))
                        }
                        return null
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        if (musicUrl(url)) {
                            rememberUrl(app, url)
                            view?.let { injectPlaybackObserver(it) }
                        }
                    }

                    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                        if (retained === view) {
                            (view.parent as? ViewGroup)?.removeView(view)
                            retained = null
                            wrapper = null
                            view.destroy()
                            PlaybackService.clearSession()
                            val activity = activityRef?.get()
                            if (visible && activity != null) activity.attachWebView(null)
                        } else {
                            (view.parent as? ViewGroup)?.removeView(view)
                            view.destroy()
                        }
                        return true
                    }
                }
            }
        }

        fun sendPlayerCommand(command: String) = main.post {
            val view = retained ?: return@post
            if (!musicUrl(view.url)) return@post
            val safeCommand = when (command) {
                "play", "pause", "next", "previous" -> command
                else -> return@post
            }
            val script = """
                (() => {
                  const bar = document.querySelector('ytmusic-player-bar');
                  if (!bar) return;
                  const video = document.querySelector('video.html5-main-video, video, audio');
                  if ('$safeCommand' === 'play' && video && !video.paused) return;
                  if ('$safeCommand' === 'pause' && video && video.paused) return;
                  const selectors = {
                    play: '#play-pause-button', pause: '#play-pause-button',
                    next: '#next-button', previous: '#previous-button'
                  };
                  bar.querySelector(selectors['$safeCommand'])?.click();
                })();
            """.trimIndent()
            view.evaluateJavascript(script, null)
        }.let { Unit }

        private fun injectPlaybackObserver(view: WebView) {
            val token = nonce
            val script = """
                (() => {
                  if (location.origin !== 'https://music.youtube.com' ||
                    window.__minimalMusicObserverInstalled) return;
                  window.__minimalMusicObserverInstalled = true;
                  const text = s => document.querySelector(s)?.textContent?.trim() || '';
                  let lastSignature = '', lastTick = 0;
                  const update = () => {
                    const media = document.querySelector('video.html5-main-video, video, audio');
                    if (!media || !window.AndroidMusic) return;
                    const title = text('ytmusic-player-bar .title') || document.title;
                    const artist = text('ytmusic-player-bar .byline');
                    const playing = !media.paused && !media.ended;
                    const duration = Number.isFinite(media.duration) ? media.duration : 0;
                    const position = Number.isFinite(media.currentTime) ? media.currentTime : 0;
                    const sig = [title, artist, playing].join('|');
                    if (sig !== lastSignature || Date.now() - lastTick > 5000) {
                      lastSignature = sig;
                      lastTick = Date.now();
                      AndroidMusic.onPlaybackUpdate('$token', title, artist, playing, duration, position);
                    }
                  };
                  ['play','playing','pause','ended','loadedmetadata','seeked'].forEach(
                    name => document.addEventListener(name, update, true));
                  document.addEventListener('visibilitychange', update);
                  setInterval(update, 1000);
                  update();
                })();
            """.trimIndent()
            view.evaluateJavascript(script, null)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        activityRef = WeakReference(this)
        attachWebView(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 100)
        }
    }

    private fun attachWebView(state: Bundle?) {
        val kept = retained
        if (kept != null) {
            wrapper?.baseContext = this
            (kept.parent as? ViewGroup)?.removeView(kept)
            setContentView(kept)
            return
        }
        val view = createWebView(this)
        retained = view
        setContentView(view)
        val restored = try { state?.let { view.restoreState(it) } } catch (_: Exception) { null }
        if (restored == null || restored.size == 0) {
            val last = getSharedPreferences("player", MODE_PRIVATE).getString("last_url", HOME)
            view.loadUrl(if (musicUrl(last)) last!! else HOME)
        }
    }

    override fun onStart() {
        super.onStart()
        activityRef = WeakReference(this)
        visible = true
        if (retained == null) attachWebView(null)
    }

    override fun onStop() {
        visible = false
        rememberUrl(this, retained?.url)
        CookieManager.getInstance().flush()
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        retained?.saveState(outState)
        super.onSaveInstanceState(outState)
    }

    @Deprecated("WebView navigation")
    override fun onBackPressed() {
        val view = retained
        if (view != null && view.canGoBack()) view.goBack()
        else moveTaskToBack(true)
    }

    override fun onDestroy() {
        if (activityRef?.get() === this) {
            retained?.let { (it.parent as? ViewGroup)?.removeView(it) }
            wrapper?.baseContext = applicationContext
            activityRef = null
            visible = false
        }
        super.onDestroy()
    }
}
