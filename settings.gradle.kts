pluginManagement {
    repositories {

        maven("https://dl.google.com/dl/android/maven2/")
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        maven("https://dl.google.com/dl/android/maven2/")
        google()
        mavenCentral()
        maven("https://api.xposed.info/")
    }
}

rootProject.name = "Stay"
include(":app")
