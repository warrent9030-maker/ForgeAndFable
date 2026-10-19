// Top-level build file
// K2 migration (2026-07-07): bumped Kotlin 1.9.24 -> 2.0.21, KSP and serialization
// plugin matching; AGP 8.6.1 -> 8.7.3 for Kotlin 2.0 compatibility; Compose Compiler
// Extension 1.5.14 (composeOptions.kotlinCompilerExtensionVersion) removed in favour
// of the org.jetbrains.kotlin.plugin.compose plugin (bundled with K2). Required to
// pick up Material3 1.4+ via the newer Compose BOM (the gold active-tab border).
plugins {
    id("com.android.application") version "8.12.3" apply false
    id("org.jetbrains.kotlin.android") version "2.0.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false
    id("com.google.dagger.hilt.android") version "2.52" apply false
    id("com.google.devtools.ksp") version "2.0.21-1.0.27" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.0.21" apply false
    id("androidx.baselineprofile") version "1.3.4" apply false
}
