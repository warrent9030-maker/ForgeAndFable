// AGP provides built-in Android Kotlin support. Keep Compose and serialization on the same Kotlin version.
plugins {
    id("com.android.application") version "9.5.3" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.5.0" apply false
    id("com.google.dagger.hilt.android") version "2.61" apply false
    id("com.google.devtools.ksp") version "2.3.15" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.5.0" apply false
}
