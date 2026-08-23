package com.forgeandfable.domain.player

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CarAutomotiveManifestTest {
    @Test
    fun automotiveAppDescDeclaresMediaUse() {
        val xml = repoFile("src/main/res/xml/automotive_app_desc.xml").readText()
        assertTrue(
            "automotive_app_desc.xml must declare <uses name=\"media\"/>",
            Regex("""<uses\s+name="media"\s*/>""").containsMatchIn(xml),
        )
    }

    @Test
    fun applicationDeclaresGoogleCarMediaMetadata() {
        val manifest = repoFile("src/main/AndroidManifest.xml").readText()
        assertTrue(
            "AndroidManifest.xml must declare com.google.android.gms.car.application",
            manifest.contains("com.google.android.gms.car.application"),
        )
        assertTrue(
            "AndroidManifest.xml must point car application metadata at automotive_app_desc",
            manifest.contains("@xml/automotive_app_desc"),
        )
        assertTrue(
            "PlaybackService must declare MEDIA_PLAY_FROM_SEARCH for Android Auto voice",
            manifest.contains("android.media.action.MEDIA_PLAY_FROM_SEARCH"),
        )
    }

    /**
     * Play rejects a bundle that declares both the Automotive OS device feature
     * and the Android Auto car-application metadata — they mark mutually
     * exclusive form factors. This app is Android Auto only, so the feature
     * must not come back. Regression guard for an upload failure on 18 August
     * 2026: "The app cannot declare 'android.hardware.type.automotive' device
     * feature and 'com.google.android.gms.car.application' metadata at the same
     * time."
     */
    @Test
    fun doesNotDeclareAutomotiveFeatureAlongsideCarMetadata() {
        val manifest = repoFile("src/main/AndroidManifest.xml").readText()
        val declaresCarMetadata = manifest.contains("com.google.android.gms.car.application")
        // Match a real uses-feature element, not prose in a comment.
        val declaresAutomotiveFeature = Regex(
            """<uses-feature[^>]*android:name\s*=\s*"android\.hardware\.type\.automotive"""",
            RegexOption.DOT_MATCHES_ALL,
        ).containsMatchIn(manifest)

        assertTrue(
            "This app declares Android Auto metadata, so it must not also declare the " +
                "Automotive OS device feature — Play rejects the combination at upload.",
            !(declaresCarMetadata && declaresAutomotiveFeature),
        )
    }

    private fun repoFile(pathFromApp: String): File {
        val fromApp = File(pathFromApp)
        if (fromApp.isFile) return fromApp
        val fromRepo = File("app/$pathFromApp")
        check(fromRepo.isFile) {
            "Missing $pathFromApp (cwd=${File(".").canonicalPath})"
        }
        return fromRepo
    }
}
