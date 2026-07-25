package com.forgeandfable.domain.epub

import com.forgeandfable.data.local.entity.UserSettingsEntity
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderCssProviderTest {
    @Test
    fun generateCssInjectsReaderSettingsAndThemeColors() {
        val css = ReaderCssProvider().generateCss(
            settings = UserSettingsEntity(fontSize = 21, fontFamily = "Literata"),
            direction = "rtl",
            backgroundColor = "#111111",
            textColor = "#EEEEEE",
            accentColor = "#CAFE00",
        )

        assertTrue(css.contains("font-size: 21px"))
        assertTrue(css.contains("font-family: 'Literata'"))
        assertTrue(css.contains("direction: rtl"))
        assertTrue(css.contains("background: #111111"))
        assertTrue(css.contains("color: #EEEEEE"))
        assertTrue(css.contains("#CAFE00"))
        assertTrue(css.contains("https://appassets.androidplatform.net/assets/fonts/literata_regular.ttf"))
        assertTrue(!css.contains("file:///android_asset"))
    }
}
