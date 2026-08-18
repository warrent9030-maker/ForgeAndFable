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
