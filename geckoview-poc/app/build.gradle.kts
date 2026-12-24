plugins {
    id("com.android.application")
}

android {
    namespace = "com.ltdat.ytcar.geckoviewpoc"
    compileSdk {
        // GeckoView Stable and its AndroidX dependencies require Android 17 QPR2 APIs.
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        // A separate applicationId keeps this proof-of-concept installable
        // alongside the existing YouTube Car APK.
        applicationId = "com.ltdat.ytcar.geckoviewpoc"
        // GeckoView 162 declares API 26 as its minimum supported Android version.
        minSdk = 26
        // Android 15 restricts audio-focus requests for targetSdk 35+ unless
        // the app is top/foreground or owns a media-playback foreground service.
        // Keep this projection POC at 34 while validating the legacy AA host.
        targetSdk = 34
        versionCode = 1
        versionName = "0.1.0"

        // This POC targets ARM64 Android head units/phones only.
        // Excluding other ABIs avoids packaging GeckoView native libraries
        // for x86 and 32-bit ARM devices in the same APK.
        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

val legacyAautoSdk by configurations.creating {
    isCanBeResolved = true
    isCanBeConsumed = false
}

tasks.register("resolveLegacyAautoSdkArtifacts") {
    doLast {
        legacyAautoSdk.files.forEach { artifact ->
            println("RESOLVED_LEGACY_AAUTO_ARTIFACT=${artifact.absolutePath}")
        }
    }
}

dependencies {
    // Pinned GeckoView Stable build for reproducible proof-of-concept builds.
    implementation("org.mozilla.geckoview:geckoview:162.0.20261218144139")

    // Android Auto MediaBrowserServiceCompat / MediaSessionCompat integration.
    implementation("androidx.media:media:1.8.0")

    // Resolve the upstream legacy OEM projection SDK in a separate configuration.
    // CI patches its malformed legacy ID resources into a local AAR before the app build.
    legacyAautoSdk("com.github.martoreto:aauto-sdk:v4.7")
    implementation(files("libs/aauto-sdk-patched.aar"))

    // Transitive dependencies declared by the upstream AAuto SDK POM.
    implementation("com.android.support:support-v4:21.0.3")
    implementation("com.android.support:appcompat-v7:21.0.3")
    implementation("com.android.support:recyclerview-v7:21.0.3")
    implementation("com.google.android.gms:play-services-base:11.4.0")

    // OptIn and RequiresOptIn annotations used by the experimental GeckoView API.
    implementation("androidx.annotation:annotation:1.9.1")

    // Newer AndroidX artifacts have unique namespaces under current AGP.
    implementation("androidx.vectordrawable:vectordrawable:1.1.0")
    implementation("androidx.vectordrawable:vectordrawable-animated:1.1.0")
}
