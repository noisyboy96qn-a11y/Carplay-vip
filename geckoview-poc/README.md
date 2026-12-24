# GeckoView + uBlock Origin POC

A standalone Android Gradle project to validate GeckoView and a signed uBlock Origin WebExtension before migrating any part of the existing YouTube Car application.

## Scope

- Uses Java 17 and pinned GeckoView Stable `162.0.20261218144139`.
- Requires Android 8.0 (API 26) or later on a 64-bit ARM device.
- Packages native libraries for `arm64-v8a` only; x86 and 32-bit ARM devices are not supported by this POC APK.
- Compiles against Android 17 QPR2 (API 37.2), required by GeckoView and AndroidX dependencies.
- Downloads the official Mozilla-signed Firefox XPI for uBlock Origin `1.78.2` at build time and verifies its SHA-256 before packaging it in APK assets.
- On first launch, asks the user before granting uBlock Origin permissions. Private-browsing permission and data-collection permission are not granted.
- Opens `https://m.youtube.com/` after extension installation succeeds or fails, and displays the installation status.
- Uses a separate application ID (`com.ltdat.ytcar.geckoviewpoc`) so it can be installed beside the current YouTube Car APK.
- Does not change the existing APK, Smali patch scripts, or production build workflows.

## Build

Use JDK 17, Gradle 9.6.0, Android SDK Platform 37.2 and Build Tools 36.0.0.

From the repository root:

```bash
bash geckoview-poc/scripts/download-ublock-origin.sh
gradle --no-daemon -p geckoview-poc :app:assembleDebug
```

The debug APK is generated at:

```
geckoview-poc/app/build/outputs/apk/debug/app-debug.apk
```

The GitHub Actions workflow downloads and verifies the same XPI, builds the APK, checks that `arm64-v8a` is the only packaged native ABI, reports the APK size, and uploads it as `GeckoView-POC-uBlock-Origin-debug`.

## Important validation limits

A successful Android build only proves that GeckoView and the signed XPI can be packaged. It does not prove the extension installs or that YouTube ads are blocked at runtime. Test installation, extension permissions, YouTube playback, video controls, and ad behavior on a real device before making any production migration.

## Third-party component

uBlock Origin is by Raymond Hill and contributors, licensed under GPL-3.0-only. This POC packages the unmodified official signed XPI from the upstream `gorhill/uBlock` 1.78.2 release. The upstream source and license are available at https://github.com/gorhill/uBlock/tree/1.78.2.

The release asset used is `uBlock0_1.78.2.firefox.signed.xpi`, SHA-256:
`8e2ab7a53250b3543318fe5bf98c5017333296b5d24d6070add67142818d10fe`.


## Android Auto projection smoke test

This branch also declares a separate legacy OEM projection service:

- `GeckoCarService` extends the same `CarActivityService` model used by the existing YouTube Car APK.
- `GeckoCarActivity` displays a GeckoView session and opens `https://m.youtube.com/`.
- Phone and car activities share one process-wide `GeckoRuntime`.
- The car activity reuses the uBlock Origin profile created when the POC was first opened on the phone. Open the phone app once and allow the uBlock Origin installation before testing the projection service.
- The application ID remains `com.ltdat.ytcar.geckoviewpoc`; the production app and its workflows are not modified.

This is an **Android Auto engine/projection smoke test**, not a full port of the original YouTube Car interface. It does not yet include the original browser tabs, bookmarks, custom player controls, gestures, account UI, or every WebView bridge in `PlayerScreen`. Those need a separate port because the original app is an APK/Smali-based project and its screen depends on many Android WebView and AndroidX WebKit APIs.

The projection path uses an unofficial legacy Android Auto OEM SDK. Whether Android Auto lists and launches a sideloaded projection app depends on the Android Auto build, phone settings, and head-unit compatibility. A successful APK build does not prove that the car will accept the service. Keep the production WebView app installed as the fallback.

### Smoke-test steps

1. Install this debug APK alongside the production app.
2. Open **YouTube Car GeckoView AA POC** on the phone once. Confirm that uBlock Origin is installed and YouTube loads.
3. Connect the phone to Android Auto and check whether **YouTube Car GeckoView AA POC** appears in the available custom/unknown-source apps.
4. Launch it and check screen rendering, touch/navigation input, video playback, audio, and whether uBlock Origin still filters requests.
5. Exit the POC and confirm the original YouTube Car app still launches normally.



## Android Auto audio-focus handling

The projection activity now:

- Sets GeckoView's `media.cubeb.backend=opensl` user preference before opening the first browser session as an experimental compatibility fallback for head units where the default AAudio backend cannot initialize audio reliably. This is a diagnostic workaround, not a confirmed fix for every device.
- Enables GeckoView's `media.geckoview.audio_session_type.enabled` preference before opening the session. GeckoView ships this preference disabled by default for backwards compatibility.
- Receives `MediaSession.Delegate` callbacks for media start/stop and W3C audio-session type changes.
- Requests Android media audio focus when YouTube begins playback, using durable focus for normal video playback and transient focus for transient audio types.
- Pauses/resumes or ducks the web media when Android reports focus changes, and releases focus when playback stops or the activity is destroyed.
- Logs focus grant/denial and focus-change results with the `GeckoCarActivity` tag.

This targets the missing audio-focus integration observed on the first real-car test. It still needs a real Android Auto retest because the head unit and phone audio-routing behavior are outside CI.



## Android Auto audio-focus diagnostics

The projection POC targets API 34 while validating audio on Android 15+ devices. Android 15 restricts audio-focus requests for apps targeting API 35+ unless the app is top/foreground or running a foreground service. The POC requests focus as soon as GeckoView reports its W3C audio-session type and displays a small audio-focus status label on the car screen. The label reports whether Android granted focus; Logcat also records available audio output devices.

This is a diagnostic build, not a production target-SDK decision. After confirming audio on the test head unit, choose a production-compliant foreground media service or another supported focus path before raising target SDK to 35+.


## Android Auto system media-session and audio routing

The projection POC now mirrors the original app's media-service shape:

- `GeckoPlaybackService` exposes a `MediaBrowserServiceCompat` and active `MediaSessionCompat` to Android Auto/system media controllers.
- The session is explicitly associated with `AudioManager.STREAM_MUSIC` for local media-volume routing.
- Android Auto Play/Pause/Stop/Seek commands are forwarded to GeckoView's active web `MediaSession`.
- GeckoView playback events update the system MediaSessionCompat state.
- A foreground service of type `mediaPlayback` and a low-priority notification are started while video is playing; the manifest declares the corresponding Android 14+ permissions.
- The diagnostic label still reports audio-focus grant/denial and Logcat records the audio output devices visible to Android.

A successful build cannot prove audible output. Re-test this APK on the same phone/head unit. The uBlock Origin XPI and filter configuration are unchanged.


### Audio backend fallback test

The AA test branch now tries to select GeckoView/Cubeb's OpenSL ES backend before opening the session. Mozilla has documented an Android-specific AAudio initialization issue on some devices and a verified `media.cubeb.backend=opensl` workaround. Whether this applies to this head unit is not yet known. A successful CI build only confirms the preference code compiles; the same head unit must be retested for audible playback.
