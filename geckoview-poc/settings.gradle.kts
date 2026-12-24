pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven {
            url = uri("https://maven.mozilla.org/maven2/")
        }
        // Legacy Android Auto OEM projection SDK used by the existing app.
        maven {
            url = uri("https://jitpack.io")
        }
    }
}

rootProject.name = "GeckoViewPoc"
include(":app")
