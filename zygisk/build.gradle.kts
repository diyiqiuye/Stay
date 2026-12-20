plugins {
    id("com.android.application")
    id("com.github.aerath-stuff.ZygoteLoader")
}

android {
    namespace = "com.stay.zygisk"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }
    defaultConfig {
        applicationId = "com.stay.zygisk"
        minSdk = 31
        targetSdk = 34
        versionCode = 102
        versionName = "1.2"
    }
    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    sourceSets {
        getByName("main") {
            val shared = rootProject.file("shared/src/main/java").absolutePath
            val hooking = rootProject.file("common/src/main/java").absolutePath
            java.directories.add(shared)
            java.directories.add(hooking)
            kotlin.directories.add(shared)
            kotlin.directories.add(hooking)
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
    }
}

zygisk {
    packages("com.tencent.mm")
    id = "Stay"
    name = "Stay"
    author = "QiuYe"
    description = "WeChat, Beyond the Ordinary"
    entrypoint = "com.stay.zygisk.StayEntry"
    archiveName = "Stay-Zygisk"
    isAddVariantToArchiveName = true
}

dependencies {
    implementation("io.github.vova7878:R8Annotations:v1.0.1")
    implementation("org.luckypray:dexkit:2.2.0")
}

