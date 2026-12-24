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
