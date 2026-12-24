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



## Android Auto audio route diagnostic

This isolated branch starts from the earlier lightweight projection build (commit `a05cb13631fa44d1af92cc6696d320b7141410ea`). It deliberately does **not** include the additional `MediaBrowserServiceCompat`, `MediaSessionCompat`, or media-playback foreground service introduced in later audio experiments.

The car screen has a **Test tiếng** button. While safely parked, tap it once:
- The app requests normal `USAGE_MEDIA` / `CONTENT_TYPE_MOVIE` audio focus.
- It plays a quiet 320 ms PCM tone directly through Android `AudioTrack`.
- The overlay reports whether focus was granted and which output devices Android reports.

Interpretation:
- If the test tone is audible through the car speakers, Android Auto's app audio path works and the remaining problem is in GeckoView's web-media audio path.
- If focus is denied or the tone is not audible, investigate Android Auto/head-unit audio routing and focus before changing GeckoView or YouTube.

This branch is diagnostic only; a successful CI build does not prove that audio is audible on the vehicle.
