plugins {
    id("com.android.application")
    id("com.github.aerath-stuff.ZygoteLoader")
    id("org.jetbrains.kotlin.plugin.compose")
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
        versionCode = 106
        versionName = "1.6"
    }
    buildFeatures {
        compose = true
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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
    implementation("androidx.graphics:graphics-shapes:1.1.0")
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.runtime:runtime")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("io.github.neoruaa.glasmio:glasmio-scaffold:0.1.7") {
        exclude(group = "androidx.navigation3")
        exclude(group = "androidx.compose.material", module = "material-icons-extended")
        exclude(group = "top.yukonga.miuix.kmp")
    }
    implementation("top.yukonga.miuix.kmp:miuix-android:0.8.8")
}

