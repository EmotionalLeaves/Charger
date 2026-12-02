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
        mavenLocal { content { includeModule("org.robolectric", "android-all-instrumented") } }
        google()
        mavenCentral()
    }
}

rootProject.name = "GameLibrary"
include(":app")
