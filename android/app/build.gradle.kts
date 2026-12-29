import com.android.build.api.artifact.SingleArtifact
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Properties
import java.util.zip.ZipFile

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Without a signing file, release builds are unsigned.
val externalSigningProperties = providers.environmentVariable("GOVORUN_SIGNING_PROPERTIES_FILE").orNull
val signingPropertiesFile = externalSigningProperties?.let { file(it) }
    ?: rootProject.file("keystore.properties")
require(externalSigningProperties == null || signingPropertiesFile.isFile) {
    "Explicit release signing properties are unavailable"
}
val keystoreProps = Properties().apply {
    if (signingPropertiesFile.isFile) signingPropertiesFile.inputStream().use { load(it) }
}

val localBuildProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) load(f.inputStream())
}

val buildId = providers.gradleProperty("FLUFFY_BUILD_ID")
    .orElse(providers.environmentVariable("FLUFFY_BUILD_ID"))
    .orElse(providers.environmentVariable("GOVORUN_BUILD_ID"))
    .orNull
    ?.trim()
    ?.takeIf(String::isNotEmpty)
    ?: DateTimeFormatter.ofPattern("yyyyMMdd.HHmm'Z'")
        .withZone(ZoneOffset.UTC)
        .format(Instant.now())
require(Regex("^[0-9]{8}\\.[0-9]{4}Z$").matches(buildId)) {
    "FLUFFY_BUILD_ID must use the UTC format yyyyMMdd.HHmmZ"
}

android {
    namespace = "app.fluffy.voice"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }


    defaultConfig {
        applicationId = "app.fluffy.voice"
        minSdk = 31
        targetSdk = 35
        versionCode = 1000
        versionName = "1.0.0 (2.3.2)"
        buildConfigField("String", "BUILD_ID", "\"$buildId\"")
        manifestPlaceholders["fluffyApplicationClass"] = "app.fluffy.voice.LiteApp"
        manifestPlaceholders["fluffyAppLabel"] = "@string/app_name"
        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    signingConfigs {
        if (keystoreProps.containsKey("storeFile")) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            // Default Android debug signing.
            buildConfigField("boolean", "FORCE_ACCESSIBILITY_FALLBACK", "false")
        }

        release {
            buildConfigField("boolean", "FORCE_ACCESSIBILITY_FALLBACK", "false")
            // Model assets dominate the APK (~365 MB); R8 would only risk
            // stripping reflection/JNI entry points (sherpa-onnx, Rust core)
            // for a few MB of code savings. Keep release unminified.
            isMinifyEnabled = false
            isShrinkResources = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }

    }

    buildFeatures {
        buildConfig = true
        aidl = true
        compose = true
    }

    // Bundled GigaAM .onnx files are already highly-compressed tensor data;
    // compressing them in the APK adds ~5% at best and forces a full unpack
    // to /data/app_extracted on install. Skipping compression lets the PM
    // store them uncompressed and means our filesDir copy can use plain
    // buffered IO without extra decompression.
    // Both pinned AARs ship the identical ARM64 ONNX Runtime (verified by the downloader).
    packaging.jniLibs.pickFirsts += "lib/arm64-v8a/libonnxruntime.so"
    androidResources {
        noCompress += listOf("onnx", "rup")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}


kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":product-ui"))
    implementation(platform("androidx.compose:compose-bom:${providers.gradleProperty("fluffyComposeBom").get()}"))
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
    implementation("com.adamglin:phosphor-icon:1.0.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-ktx:1.9.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    // sherpa-onnx v2.0.3: Silero VAD, sharing ONNX Runtime 1.28.2 with GigaAM v4.
    // AARs live in app/libs but are not committed: download-model.sh fetches
    // them (together with the model) from the Fluffy model-gigaam-v4 GitHub release.
    implementation(fileTree(mapOf("dir" to "libs", "include" to listOf("*.aar"))))
}

val appSource = project.buildFile.canonicalFile.parentFile.resolve("src")
val bundledVoiceAssets = listOf(
    "silero_vad.onnx",
    "models/gigaam-v4/encoder.int8.onnx",
    "models/gigaam-v4/decoder.onnx",
    "models/gigaam-v4/tokens.txt",
).associateWith { appSource.resolve("main/assets/$it") }
val checkVoiceAssets by tasks.registering {
    doLast {
        val missing = bundledVoiceAssets.filterValues { !it.isFile || it.length() == 0L }.keys
        check(missing.isEmpty()) {
            "Missing bundled voice assets: ${missing.joinToString()}. Run android/scripts/download-model.sh."
        }
    }
}
tasks.named("preBuild") { dependsOn(checkVoiceAssets) }
androidComponents.onVariants { variant ->
    val variantName = variant.name.replaceFirstChar(Char::uppercaseChar)
    val apkDirectory = variant.artifacts.get(SingleArtifact.APK)
    val verifyVoiceApk = tasks.register("verify${variantName}VoiceApk") {
        inputs.dir(apkDirectory)
        inputs.files(bundledVoiceAssets.values)
        doLast {
            val apks = apkDirectory.get().asFile.listFiles { file -> file.extension == "apk" }.orEmpty()
            check(apks.isNotEmpty()) { "No APK available to verify for $variantName" }
            apks.forEach { apk ->
                ZipFile(apk).use { archive ->
                    val invalid = bundledVoiceAssets.filter { (path, source) ->
                        val packaged = archive.getEntry("assets/$path")
                        packaged == null || packaged.size == 0L || packaged.size != source.length()
                    }.keys
                    check(invalid.isEmpty()) {
                        "${apk.name} has missing or incomplete dictation assets: ${invalid.joinToString()}"
                    }
                }
            }
        }
    }
    tasks.matching { it.name == "assemble$variantName" }.configureEach { dependsOn(verifyVoiceApk) }
}

// Optional build customization supplied explicitly by the caller.
providers.gradleProperty("govorunBuildExtension").orNull?.let { apply(from = it) }
android.buildTypes.configureEach {
    val sources = android.sourceSets.getByName(name)
    sources.java.srcDir(appSource.resolve("microphone/java"))
    sources.java.srcDir(appSource.resolve("standardUpdates/java"))
}
apply(from = rootProject.file("settings.gradle.kts").canonicalFile.parentFile.resolve("app/shared-business.gradle"))
