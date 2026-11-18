import java.util.Properties
import java.util.zip.ZipFile

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.dagger.hilt.android")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
}

// ── Release version: one source of truth ────────────────────────────────────
// -PversionCode / -PversionName (or the same names in gradle.properties) are the
// only inputs. validateReleaseInputs refuses a release build that has none, so an
// upload can never quietly carry versionCode 1 or the 0.1.0-alpha debug name.
// release/shipped-version-code.txt records the highest code that reached Play.
val releaseVersionCode: Provider<Int> = providers.gradleProperty("versionCode").map { raw ->
    raw.trim().toIntOrNull()?.takeIf { it > 0 }
        ?: throw GradleException("-PversionCode must be a positive integer, but was \"$raw\".")
}
val releaseVersionName: Provider<String> = providers.gradleProperty("versionName")
    .map { it.trim() }
    .filter { it.isNotEmpty() }

// A check build (CI, or a local lint/R8 run) may be unsigned, but only on purpose.
val allowUnsignedRelease: Boolean = providers.gradleProperty("allowUnsigned")
    .map(String::toBoolean)
    .getOrElse(false)

val shippedVersionCodeFile: File = rootProject.file("release/shipped-version-code.txt")

val debugVersionCode = 1
val debugVersionName = "0.1.0-alpha"

android {
    namespace = "com.forgeandfable"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.forgeandfable"
        minSdk = 26
        targetSdk = 36
        // These fallbacks apply to debug builds; a release build without explicit
        // values stops at validateReleaseInputs instead of shipping them.
        versionCode = releaseVersionCode.orNull ?: debugVersionCode
        versionName = releaseVersionName.orNull ?: debugVersionName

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
            // Debug builds only, deliberately committed so contributors and CI
            // sign identically. Never reuse this keystore for a Play upload —
            // the release block below is where FORGE_RELEASE_* values belong.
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
        // What the baseline profile is generated against: the release build,
        // R8 and resource shrinking included, signed with the committed debug
        // key so the benchmark instrumentation can target it. Never shipped.
        create("benchmark") {
            initWith(getByName("release"))
            isDebuggable = false
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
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

// ── Release guards ──────────────────────────────────────────────────────────
// Wired into :app:assembleRelease and :app:bundleRelease at the bottom of this
// file, which is what `bash release-build` and CI run.

val validateReleaseInputs = tasks.register("validateReleaseInputs") {
    group = "verification"
    description = "Fails a release build that has no explicit version or no upload signing."
    val versionCode = releaseVersionCode.orNull
    val versionName = releaseVersionName.orNull
    val unsignedAllowed = allowUnsignedRelease
    val missingSigningValues = listOf(
        "FORGE_RELEASE_STORE_FILE",
        "FORGE_RELEASE_STORE_PASSWORD",
        "FORGE_RELEASE_KEY_ALIAS",
        "FORGE_RELEASE_KEY_PASSWORD",
    ).filter { releaseSigningValue(it).isNullOrBlank() }
    val floorFile = shippedVersionCodeFile
    outputs.upToDateWhen { false }
    doLast {
        if (versionCode == null || versionName == null) {
            throw GradleException(
                """
                Release builds need an explicit version and nothing was built.
                  ./gradlew :app:bundleRelease -PversionCode=<n> -PversionName=<x.y.z>
                  e.g. ./gradlew :app:bundleRelease -PversionCode=5 -PversionName=1.0.0
                versionCode must be above the last one uploaded to Play, which is
                recorded in release/shipped-version-code.txt. See BUILD.md, "Play upload signing".
                """.trimIndent(),
            )
        }
        if (unsignedAllowed) return@doLast // check build: unsigned by explicit request
        if (missingSigningValues.isNotEmpty()) {
            throw GradleException(
                """
                Refusing to build an unsigned Play upload artifact.
                  Missing: ${missingSigningValues.joinToString(", ")}
                Set those upload-key values (BUILD.md, "Play upload signing"), or pass
                -PallowUnsigned=true for a check build that will never be uploaded.
                """.trimIndent(),
            )
        }
        val shipped = floorFile.readLines()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() && !it.startsWith("#") }
            ?.toIntOrNull()
            ?: throw GradleException("release/shipped-version-code.txt must hold the last versionCode uploaded to Play.")
        if (versionCode <= shipped) {
            throw GradleException(
                """
                versionCode $versionCode has already been shipped, so Play will refuse it.
                  Last uploaded code: $shipped (release/shipped-version-code.txt).
                  Build with -PversionCode=${shipped + 1} or higher, then raise that file
                  to the code you actually uploaded.
                """.trimIndent(),
            )
        }
    }
}

val verifyReleaseBundle = tasks.register("verifyReleaseBundle") {
    group = "verification"
    description = "Checks that the release AAB is signed (unless -PallowUnsigned=true) and reports its version."
    val bundleOutputDir = layout.buildDirectory.dir("outputs/bundle/release").get().asFile
    val versionCode = releaseVersionCode.orNull
    val versionName = releaseVersionName.orNull
    val unsignedAllowed = allowUnsignedRelease
    val floorFile = shippedVersionCodeFile
    outputs.upToDateWhen { false }
    doLast {
        val aab = bundleOutputDir.walkTopDown()
            .filter { it.isFile && it.extension == "aab" }
            .maxByOrNull { it.lastModified() }
            ?: throw GradleException("No .aab in ${bundleOutputDir.path}; :app:bundleRelease did not produce one.")
        val entries = ZipFile(aab).use { zip -> zip.entries().asSequence().map { it.name }.toList() }
        val signed = entries.any { Regex("""META-INF/[^/]+\.(RSA|DSA|EC)""").matches(it) } &&
            entries.any { Regex("""META-INF/[^/]+\.SF""").matches(it) }
        if (!signed && !unsignedAllowed) {
            throw GradleException(
                """
                ${aab.name} is not signed, so Play will reject it.
                  Set the FORGE_RELEASE_* upload-key values (BUILD.md, "Play upload signing")
                  and rebuild, or pass -PallowUnsigned=true for a check build.
                """.trimIndent(),
            )
        }
        val shipped = floorFile.takeIf { it.exists() }?.readLines()
            ?.map { it.trim() }
            ?.firstOrNull { it.isNotEmpty() && !it.startsWith("#") }
            ?.toIntOrNull()
        println(
            "verifyReleaseBundle: ${aab.name} " +
                "${if (signed) "signed" else "UNSIGNED (check build)"}, " +
                "versionCode ${versionCode ?: "unset"}, versionName ${versionName ?: "unset"}, " +
                "last shipped versionCode ${shipped ?: "unknown"}",
        )
    }
}

tasks.matching { it.name == "assembleRelease" || it.name == "bundleRelease" }.configureEach {
    dependsOn(validateReleaseInputs)
}

tasks.matching { it.name == "bundleRelease" }.configureEach {
    finalizedBy(verifyReleaseBundle)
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

    // ═══ Testing ═══════════════════════════════════════════════
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    // Plain SQLite for the library query-plan test: Room needs an Android
    // SQLite, so the search query's cost is measured against the exported
    // schema in a desktop SQLite instead.
    testImplementation("org.xerial:sqlite-jdbc:3.50.3.0")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:core:1.6.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
    androidTestImplementation("androidx.room:room-testing:$roomVersion")
    androidTestImplementation("androidx.navigation:navigation-testing:2.8.5")
    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
}
