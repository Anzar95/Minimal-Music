# Minimal Music Browser experiment

Experimental separate Android browser engine variant, without picture-in-picture. GeckoView is configured with normal inactive-session background media support and tracking protection. Playback and ad behavior depend on the website and the account. No guarantee of background playback on YouTube Music.

Build from this directory with Gradle 9.6.0, JDK 21, Android SDK 37.2, and build tools 37.0.0:

```sh
gradle :app:assembleDebug
```

Only arm64-v8a is packaged. Target SDK 35, minimum SDK 26. This package is separate from the WebView version.
