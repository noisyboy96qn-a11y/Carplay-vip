pluginManagement {
    repositories {
        google()
        maven { url = uri("https://maven.aliyun.com/repository/central") }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        maven { url = uri("https://maven.aliyun.com/repository/central") }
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
