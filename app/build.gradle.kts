import java.util.Properties

import com.android.build.api.artifact.SingleArtifact

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}
val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties()
if (keystorePropertiesFile.exists()) {
    keystorePropertiesFile.inputStream().use { keystoreProperties.load(it) }
}
android {
    namespace = "com.stay"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }
    signingConfigs {
        if (keystorePropertiesFile.exists()) {
            create("release") {
                storeFile = rootProject.file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }
    defaultConfig {
        applicationId = "com.stay"
        minSdk = 31
        targetSdk = 34
        versionCode = 105
        versionName = "1.5"
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }
    flavorDimensions += "mode"
    productFlavors {
        create("lsp") {
            dimension = "mode"
        }
        create("ui") {
            dimension = "mode"
        }
    }
    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (keystorePropertiesFile.exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint {
        checkReleaseBuilds = false
    }
    sourceSets {
        getByName("main") {
            val shared = rootProject.file("shared/src/main/java").absolutePath
            java.directories.add(shared)
            kotlin.directories.add(shared)
        }
        getByName("lsp") {
            val common = rootProject.file("common/src/main/java").absolutePath
            java.directories.add(common)
            kotlin.directories.add(common)
        }
    }
    packaging {
        resources {
            merges += "META-INF/xposed/*"
            excludes += setOf("META-INF/*.kotlin_module", "kotlin/**", "DebugProbesKt.bin")
        }
        jniLibs {
            useLegacyPackaging = true
        }
    }
}
kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}
dependencies {
    add("lspCompileOnly", "io.github.libxposed:api:102.0.0")
    add("lspImplementation", "io.github.libxposed:service:102.0.0")
    implementation("org.luckypray:dexkit:2.2.0")
    implementation("org.osmdroid:osmdroid-android:6.1.20")
    implementation("androidx.graphics:graphics-shapes:1.1.0")
    implementation("io.github.neoruaa.glasmio:glasmio-scaffold:0.1.7") {
        exclude(group = "androidx.navigation3")
        exclude(group = "androidx.compose.material", module = "material-icons-extended")
        exclude(group = "top.yukonga.miuix.kmp")
    }
    implementation("io.github.neoruaa.glasmio:glasmio-preference:0.1.7")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.runtime:runtime")
    implementation("androidx.compose.material3:material3")
    implementation("top.yukonga.miuix.kmp:miuix-android:0.8.8")
    implementation("top.yukonga.miuix.kmp:miuix-icons:0.8.8")
    implementation("io.github.itoseo:coui:17.0.2")
    implementation("io.github.itoseo:coui-material3:17.0.2")
    implementation("io.github.itoseo:coui-icons:17.0.2")
}

abstract class CompactGlasmioAssets : DefaultTask() {
    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sourceAssets: DirectoryProperty
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE)
    abstract val packer: RegularFileProperty
    @get:OutputDirectory abstract val packedAssets: DirectoryProperty
    @get:javax.inject.Inject abstract val files: org.gradle.api.file.FileSystemOperations
    @get:javax.inject.Inject abstract val runner: org.gradle.process.ExecOperations

    @TaskAction fun pack() {
        val icons = "glasmio/sfcompose"
        files.sync {
            from(sourceAssets)
            into(packedAssets)
            exclude("$icons/**")
        }
        val sourcePaths = sources.files.filter { it.exists() }.map { it.absolutePath }
        runner.exec {
            commandLine("py", "-3", "-X", "utf8", packer.get().asFile.absolutePath,
                sourceAssets.dir(icons).get().asFile.absolutePath,
                packedAssets.dir(icons).get().asFile.absolutePath,
                *sourcePaths.toTypedArray())
        }
    }
}

androidComponents.onVariants { variant ->
    val compact = tasks.register<CompactGlasmioAssets>(
        "compact" + variant.name.replaceFirstChar(Char::uppercaseChar) + "GlasmioAssets"
    ) {
        packer.set(rootProject.layout.projectDirectory.file("tools/compact_glasmio.py"))
        sources.from(
            layout.projectDirectory.dir("src/main/java"),
            layout.projectDirectory.dir("src/lsp/java"),
            rootProject.layout.projectDirectory.dir("common/src/main/java"),
            rootProject.layout.projectDirectory.dir("shared/src/main/java"),
        )
    }
    variant.artifacts.use(compact)
        .wiredWithDirectories(CompactGlasmioAssets::sourceAssets, CompactGlasmioAssets::packedAssets)
        .toTransform(SingleArtifact.ASSETS)
}

val stayVersionName = android.defaultConfig.versionName
val moduleOutputDir = layout.buildDirectory.dir("outputs/module")
val uiReleaseApk = layout.buildDirectory.file("outputs/apk/ui/release/app-ui-release.apk")
val lspReleaseApk = layout.buildDirectory.file("outputs/apk/lsp/release/app-lsp-release.apk")

val assembleStayModuleZip = tasks.register<Zip>("assembleStayModuleZip") {
    group = "build"
    description = "Build flashable Stay module zip with plain UI APK"
    dependsOn(":zygisk:assembleRelease", "assembleUiRelease")
    archiveFileName.set("Stay-${stayVersionName}-module.zip")
    destinationDirectory.set(moduleOutputDir)
    duplicatesStrategy = DuplicatesStrategy.FAIL
    from(rootProject.file("module")) {
        include(
            "module.prop",
            "customize.sh",
            "service.sh",
            "action.sh",
            "uninstall.sh",
            "META-INF/com/google/android/update-binary",
            "META-INF/com/google/android/updater-script",
        )
    }
    from(uiReleaseApk) {
        rename { "stay.apk" }
    }
    from(rootProject.layout.projectDirectory.dir("zygisk/build/intermediates/merged_magisk/release")) {
        include("classes*.dex")
        into("assets/stay_module")
    }
    from(rootProject.layout.projectDirectory.dir("zygisk/build/intermediates/merged_magisk/release")) {
        include("zygisk/arm64-v8a.so")
        into("assets/stay_module")
    }
    from(rootProject.file("app/src/main/jniLibs/arm64-v8a/libstay_hook.so")) {
        into("lib/arm64-v8a")
    }
    from(rootProject.layout.projectDirectory.dir("zygisk/build/intermediates/merged_magisk/release/lib/arm64-v8a/libdexkit.so")) {
        into("lib/arm64-v8a")
    }
}

val exportStayApk = tasks.register<Copy>("exportStayApk") {
    group = "build"
    description = "Copy signed LSPosed Stay APK to module output directory"
    dependsOn("assembleLspRelease")
    from(lspReleaseApk) {
        rename { "Stay-${stayVersionName}.apk" }
    }
    into(moduleOutputDir)
}
