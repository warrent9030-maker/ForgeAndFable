# Forge & Fable ProGuard Rules

# Keep Hilt
-keep class dagger.hilt.** { *; }
-keep class javax.inject.** { *; }
-keep class * extends dagger.hilt.android.internal.managers.ViewComponentManager$FragmentContextWrapper { *; }

# Keep Room entities
-keep class com.forgeandfable.data.local.entity.** { *; }

# Keep TorBox API DTOs (serialization)
-keep class com.forgeandfable.data.remote.model.** { *; }
-keep class com.forgeandfable.domain.scraper.** { *; }

# Kotlin serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.forgeandfable.**$$serializer { *; }
-keepclassmembers class com.forgeandfable.** {
    *** Companion;
}
-keepclasseswithmembers class com.forgeandfable.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Media3
-dontwarn androidx.media3.**
-keep class androidx.media3.** { *; }

# EPUB / XML parsing
-dontwarn nl.siegmann.epublib.**
-dontwarn org.slf4j.**
-dontwarn javax.xml.**
-keep class nl.siegmann.epublib.** { *; }

# OkHttp / Retrofit
-dontwarn okhttp3.**
-dontwarn retrofit2.**
-keepattributes Signature
-keepattributes Exceptions

# Coil
-dontwarn coil.**
