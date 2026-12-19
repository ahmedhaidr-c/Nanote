import java.io.FileInputStream
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
    id("com.google.dagger.hilt.android")
}

val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) {
        load(FileInputStream(keystorePropsFile))
    }
}

android {
    namespace = "com.nanote.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.nanote.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 32
        versionName = "2.3.12"
        // The on-device translation engine (ML Kit) ships per-ABI native
        // libraries (~16 MB each). x86 / x86_64 only serve emulators — dropping
        // them halves the APK size while covering all physical devices.
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    signingConfigs {
        if (keystorePropsFile.exists()) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
                // v2.3.12 install-reliability: sign with ALL schemes
                // (v1 JAR + v2 Signing Block + v3 rotation-aware). Some OEM
                // package installers still want a v1 JAR signature even on
                // API 26+ devices; explicit flags guarantee the APK installs
                // everywhere regardless of installer quirks.
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // When no keystore is configured (e.g. CI), fall back to debug signing
            // so the release APK is still installable.
            signingConfig = if (keystorePropsFile.exists()) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
        resources.excludes += "/META-INF/DEPENDENCIES"
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    // Compose
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")

    // Core / lifecycle
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")

    // Navigation
    implementation("androidx.navigation:navigation-compose:2.8.5")

    // Hilt
    implementation("androidx.hilt:hilt-navigation-compose:1.2.0")
    implementation("com.google.dagger:hilt-android:2.52")
    ksp("com.google.dagger:hilt-compiler:2.52")

    // Room
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    // DataStore
    implementation("androidx.datastore:datastore-preferences:1.1.1")

    // Serialization / coroutines
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // PDF engines
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")
    implementation("androidx.documentfile:documentfile:1.0.1")

    // OCR for scanned PDFs — thin Google Play Services wrapper; the model is
    // downloaded on demand the first time the user runs OCR (Latin scripts).
    implementation("com.google.android.gms:play-services-mlkit-text-recognition:19.0.2")

    // Quality test suite for the Learning Engine (runs the full offline
    // pipeline on the bundled corpus; the in-app self-test uses the same code).
    testImplementation("junit:junit:4.13.2")

    // NaNote Translation Engine — on-device offline translation (language packs
    // downloaded on demand) + on-device language identification.
    implementation("com.google.mlkit:translate:17.0.3")
    implementation("com.google.mlkit:language-id:17.0.6")
    // Encrypted storage for user-entered provider API keys (with plain-prefs fallback).
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    // kotlinx-coroutines await() for Play-services Tasks (ML Kit).
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")
}

// ---------------------------------------------------------------------------
// Patch layer: source fixes ship as patches/*.patch and are applied here
// before compilation (CI builds straight from this). Idempotent: a patch that
// no longer applies (because it was already merged into the sources) is
// detected with `git apply --check` and skipped. Applied in sorted name order
// so the stack is deterministic on every filesystem.
//
// v2.3.10: after the stack is applied the build VERIFIES the highlighter
// marker-overlay fix is actually present in the sources — a patch that
// fails to apply can never ship a silent regression build again.
// ---------------------------------------------------------------------------

val applyV238AuditPatches = tasks.register("applyV238AuditPatches") {
    doLast {
        val patchesDir = rootProject.file("patches")
        if (!patchesDir.isDirectory) return@doLast
        patchesDir.listFiles { f -> f.extension == "patch" }
            ?.sortedBy { it.name }
            ?.forEach { p ->
                val check = ProcessBuilder("git", "apply", "--check", "--unidiff-zero", p.absolutePath)
                    .directory(rootProject.file("."))
                    .redirectErrorStream(true)
                    .start()
                val applies = check.waitFor() == 0
                if (applies) {
                    val apply = ProcessBuilder("git", "apply", "--unidiff-zero", p.absolutePath)
                        .directory(rootProject.file("."))
                        .redirectErrorStream(true)
                        .start()
                    if (apply.waitFor() != 0) throw GradleException("git apply failed: ${p.name}")
                    logger.lifecycle("patch applied: ${p.name}")
                } else {
                    logger.lifecycle("patch skipped (already applied): ${p.name}")
                }
            }
        // v2.3.10 gate: the highlighter fix MUST be in the sources — whether
        // it landed via the patch stack above or was merged directly.
        val painter = rootProject.file("app/src/main/java/com/nanote/app/ink/PagePainter.kt")
        if (!painter.readText().contains("class MarkerOverlay")) {
            throw GradleException("v2.3.10 marker-overlay fix missing from PagePainter.kt - refusing to build")
        }
        logger.lifecycle("v2.3.10 marker-overlay fix verified in sources")
        // v2.3.11 gate: the nine-fix patch stack must be present too — a
        // v2311 patch that fails to apply can never ship a silent regression.
        val notecanvas = rootProject.file("app/src/main/java/com/nanote/app/ui/editor/NoteCanvas.kt")
        if (!notecanvas.readText().contains("eraseCirclePos")) {
            throw GradleException("v2.3.11 fixes missing from NoteCanvas.kt - refusing to build")
        }
        if (!painter.readText().contains("class SelectionFrame")) {
            throw GradleException("v2.3.11 fixes missing from PagePainter.kt - refusing to build")
        }
        val vmFile = rootProject.file("app/src/main/java/com/nanote/app/ui/editor/EditorViewModel.kt")
        if (!vmFile.readText().contains("pruneLaserMarks")) {
            throw GradleException("v2.3.11 fixes missing from EditorViewModel.kt - refusing to build")
        }
        val render = rootProject.file("app/src/main/java/com/nanote/app/pdf/PdfRenderManager.kt")
        if (!render.readText().contains("renderVisiblePage")) {
            throw GradleException("v2.3.11 fixes missing from PdfRenderManager.kt - refusing to build")
        }
        val settings = rootProject.file("app/src/main/java/com/nanote/app/data/SettingsRepository.kt")
        if (!settings.readText().contains("lastViewedPage")) {
            throw GradleException("v2.3.11 fixes missing from SettingsRepository.kt - refusing to build")
        }
        logger.lifecycle("v2.3.11 fixes verified in sources")
    }
}
tasks.matching { it.name == "preBuild" }.configureEach { dependsOn(applyV238AuditPatches) }
