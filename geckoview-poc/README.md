# GeckoView POC

A standalone Android Gradle project to validate GeckoView before migrating any part of the existing YouTube Car application.

## Scope

- Uses Java 17 and a pinned GeckoView Stable dependency.
- Requires Android 8.0 (API 26) or later, matching GeckoView's declared minimum SDK.
- Compiles against Android 17 QPR2 (API 37.2), required by the pinned GeckoView and AndroidX dependencies.
- Opens `https://m.youtube.com/` in a GeckoView session.
- Includes a small address field to test another URL.
- Uses a separate application ID (`com.ltdat.ytcar.geckoviewpoc`) so it can be installed beside the current YouTube Car APK.
- Does not change the existing APK, Smali patch scripts, or production build workflows.
- Does not bundle uBlock Origin yet. Extension compatibility will be evaluated only after this engine-only POC builds and runs.

## Open in Android Studio

Open the `geckoview-poc` directory as an existing Gradle project. Use JDK 17 and install Android SDK Platform 37.2 / Build Tools 36.0.0 when prompted.

## Build from a command line

From this directory, with Gradle 9.6.0 and Android SDK Platform 37.2 installed:

```bash
gradle --no-daemon :app:assembleDebug
```

The debug APK is generated at:

```
app/build/outputs/apk/debug/app-debug.apk
```

The dedicated GitHub Actions workflow also builds and uploads this debug APK when manually dispatched or when files under this directory change on the POC branch.

## Next validation steps

1. Confirm the debug APK builds.
2. Install it on a test device and confirm YouTube loads and plays.
3. Check video/fullscreen behavior and device compatibility.
4. Only then test packaging and installation of uBlock Origin as a GeckoView WebExtension.
5. Do not replace the production WebView app until these checks pass.
