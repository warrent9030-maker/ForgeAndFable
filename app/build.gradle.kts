import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.dagger.hilt.android")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
    id("androidx.baselineprofile") version "1.3.4"
}

android {
    namespace = "com.forgeandfable"
    compileSdk = 36

    val ciVersionCode = providers.gradleProperty("versionCode")
        .map(String::toInt)
        .getOrElse(1)

    defaultConfig {
        applicationId = "com.forgeandfable"
        minSdk = 26
        targetSdk = 36
        versionCode = ciVersionCode
        versionName = "0.1.0-alpha"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    // Audit fix B24: enable returnDefaultValues for unit tests so calls to
    // android.util.Log (and similar) return safe defaults instead of
    // throwing "not mocked" RuntimeException. Without this, the new Log.w
    // calls in KindleExportProgressPoller / ForgePlayerManager /
    // SearchViewModel would kill the test coroutine the first time they
    // fire. Add this once for the whole app; new code can call android.util.Log
    // freely.
    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    signingConfigs {
        getByName("debug") {
            storeFile = file("keystores/forgeandfable-debug.jks")
            storePassword = "forgeandfable"
            keyAlias = "forgeandfable-debug"
            keyPassword = "forgeandfable"
        }
        create("release") {
            // Optional: CI stays unsigned when these values are absent.
            // Never commit the upload keystore or passwords.
            val storePath = releaseSigningValue("FORGE_RELEASE_STORE_FILE")
            if (!storePath.isNullOrBlank()) {
                storeFile = file(storePath)
                storePassword = releaseSigningValue("FORGE_RELEASE_STORE_PASSWORD")
                keyAlias = releaseSigningValue("FORGE_RELEASE_KEY_ALIAS")
                keyPassword = releaseSigningValue("FORGE_RELEASE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            val storePath = releaseSigningValue("FORGE_RELEASE_STORE_FILE")
            if (!storePath.isNullOrBlank()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        debug {
            isMinifyEnabled = false
            applicationIdSuffix = ".debug"
            signingConfig = signingConfigs.getByName("debug")
        }
        create("performance") {
            initWith(getByName("release"))
            applicationIdSuffix = ".benchmark"
            matchingFallbacks += listOf("release")
            isDebuggable = false
            signingConfig = signingConfigs.getByName("debug")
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
        buildConfig = true
        compose = true
    }

    // K2 migration: kotlinCompilerExtensionVersion removed; the Compose
    // Compiler is now selected by the org.jetbrains.kotlin.plugin.compose
    // plugin declared in the root build.gradle.kts.

    sourceSets {
        getByName("androidTest").assets.srcDir("$projectDir/schemas")
        getByName("performance") {
            java.srcDir("src/benchmark/java")
            manifest.srcFile("src/benchmark/AndroidManifest.xml")
        }
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "/META-INF/DEPENDENCIES"
        }
    }

    lint {
        // Dependency vulnerability checks run through OSV in CI; avoid noisy freshness warnings in lint.
        disable += "GradleDependency"
    }
}

fun releaseSigningValue(name: String): String? {
    val fromGradle = findProperty(name) as String?
    if (!fromGradle.isNullOrBlank()) return fromGradle
    val fromEnv = System.getenv(name)
    if (!fromEnv.isNullOrBlank()) return fromEnv
    return rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { stream ->
        Properties().apply { load(stream) }.getProperty(name)?.takeIf { it.isNotBlank() }
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

hilt {
    enableAggregatingTask = false
}

dependencies {
    baselineProfile(project(":benchmark"))
    // ═══ Compose BOM ═══════════════════════════════════════════
    // K2 migration: bumped 2024.12.01 -> 2025.09.00 to pick up Material3 1.4+,
    // which exposes the `indicator` slot on NavigationBarItem (used by
    // ForgeBottomNavBar for the gold active-tab border).
    val composeBom = platform("androidx.compose:compose-bom:2025.09.00")
    implementation(composeBom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.webkit:webkit:1.11.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    // ═══ Core & Lifecycle ══════════════════════════════════════
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")

    // ═══ Navigation ════════════════════════════════════════════
    implementation("androidx.navigation:navigation-compose:2.8.5")

    // ═══ Hilt (DI) ═════════════════════════════════════════════
    implementation("com.google.dagger:hilt-android:2.52")
    ksp("com.google.dagger:hilt-android-compiler:2.52")
    implementation("androidx.hilt:hilt-navigation-compose:1.2.0")
    ksp("androidx.hilt:hilt-compiler:1.2.0")

    // ═══ Room (Local DB) ═══════════════════════════════════════
    val roomVersion = "2.6.1"
    implementation("androidx.room:room-runtime:$roomVersion")
    implementation("androidx.room:room-ktx:$roomVersion")
    ksp("androidx.room:room-compiler:$roomVersion")

    // ═══ Retrofit + OkHttp (Network) ══════════════════════════
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.3")
    implementation("com.squareup.retrofit2:converter-kotlinx-serialization:2.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-guava:1.8.1")

    // ═══ Coil (Image Loading) ═════════════════════════════════
    implementation("io.coil-kt:coil-compose:2.6.0")
    // Audit fix L2: coil base artifact required to register a global
    // ImageLoader factory that rejects http:// URLs (see
    // ForgeAndFableApp.onCreate). Without this we'd need the standalone
    // ArtifactRegistry pattern; the base artifact provides it directly.
    implementation("io.coil-kt:coil:2.6.0")

    // ═══ Media3 / ExoPlayer ═══════════════════════════════════
    val media3Version = "1.3.1"
    implementation("androidx.media3:media3-exoplayer:$media3Version")
    implementation("androidx.media3:media3-extractor:$media3Version")
    implementation("androidx.media3:media3-session:$media3Version")
    implementation("androidx.media3:media3-datasource-okhttp:$media3Version")

    // ═══ WorkManager ═══════════════════════════════════════════
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("androidx.hilt:hilt-work:1.2.0")

    // ═══ Security (Encrypted Prefs) ═══════════════════════════
    implementation("androidx.security:security-crypto:1.1.0")
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")

    // ═══ Play Billing ═════════════════════════════════════════
    // Current stable library. Its manifest merges com.android.vending.BILLING.
    // PBL 7 is past Play's new-app deadline (31 Aug 2026).
    implementation("com.android.billingclient:billing:9.1.0")

    // ═══ Testing ═══════════════════════════════════════════════
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:core:1.6.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
    androidTestImplementation("androidx.room:room-testing:$roomVersion")
    androidTestImplementation("androidx.navigation:navigation-testing:2.8.5")
    androidTestImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
}

baselineProfile {
    automaticGenerationDuringBuild = false
    filter { exclude("com.forgeandfable.benchmark.**") }
}

// Promote measured rules from the isolated fixture app into the normal app's
// profile source. Ordinary builds consume this file without running a device.
tasks.register<Copy>("updateMeasuredBaselineProfile") {
    dependsOn("generatePerformanceBaselineProfile")
    from("src/performance/generated/baselineProfiles") { include("baseline-prof.txt") }
    into("src/main")
}
