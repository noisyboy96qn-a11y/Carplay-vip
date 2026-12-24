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
        targetSdk = 35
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

dependencies {
    // Pinned GeckoView Stable build for reproducible proof-of-concept builds.
    implementation("org.mozilla.geckoview:geckoview:162.0.20261218144139")

    // The legacy OEM projection SDK matches the service model used by the
    // existing YouTube Car APK (CarActivityService -> CarActivity).
    implementation("com.github.martoreto:aauto-sdk:v4.7")

    // Newer AndroidX artifacts have unique namespaces under current AGP.
    implementation("androidx.vectordrawable:vectordrawable:1.1.0")
    implementation("androidx.vectordrawable:vectordrawable-animated:1.1.0")
}
