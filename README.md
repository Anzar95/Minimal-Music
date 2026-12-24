# Minimal Music

A minimal Android WebView shell for YouTube Music with a native Android media notification and MediaSession controls.

## Build without Android Studio

Every push to `main` and every manual workflow run triggers a GitHub Actions build. When it succeeds, download **MinimalMusic-debug-apk** from the run's **Artifacts** section and install the APK on your Android device.

## Project

- Android WebView opens https://music.youtube.com/
- Native Android media notification and lock-screen session controls.
- Notification permission is requested on Android 13+.

## Important limitations

This is an experimental WebView wrapper, not an official YouTube Music client. YouTube Music does not provide a supported public API for controlling its internal web player; the DOM selectors may break when the website changes. A foreground service and MediaSession do not guarantee playback if Android suspends or kills the WebView. Notification controls work only while the WebView activity is alive. This app does not block ads or bypass YouTube Premium restrictions.

Use YouTube's supported subscription options for ad-free playback and supported background playback. Review YouTube's terms and current Android policies before distributing this app.