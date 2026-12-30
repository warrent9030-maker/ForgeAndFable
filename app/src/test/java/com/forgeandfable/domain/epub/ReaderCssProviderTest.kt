package com.forgeandfable.domain.epub

import com.forgeandfable.data.local.entity.UserSettingsEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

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

    @Test
    fun generateCssWithAmoledThemeAppliesPitchBlackBackground() {
        val css = ReaderCssProvider().generateCss(
            settings = UserSettingsEntity(fontSize = 18),
            theme = ReaderTheme.AMOLED,
        )
        assertTrue(css.contains("background: #000000"))
        assertTrue(css.contains("color: #FFFFFF"))
    }

    /**
     * The light theme must not declare a dark color-scheme: the WebView would
     * then paint scrollbars, selection and form controls for a dark page on top
     * of a near-white one.
     */
    @Test
    fun colorSchemeFollowsTheThemeRatherThanAlwaysBeingDark() {
        val settings = UserSettingsEntity()
        assertTrue(
            ReaderCssProvider().generateCss(settings, theme = ReaderTheme.LIGHT)
                .contains("color-scheme: light"),
        )
        listOf(ReaderTheme.DARK, ReaderTheme.AMOLED, ReaderTheme.SEPIA).forEach { theme ->
            assertTrue(
                "expected a dark color-scheme for ${theme.id}",
                ReaderCssProvider().generateCss(settings, theme = theme)
                    .contains("color-scheme: dark"),
            )
        }
    }

    /**
     * Many EPUBs (Project Gutenberg's among them) wrap body text in `<a id>`
     * anchors. Only real links take the accent, or whole chapters render in it.
     */
    @Test
    fun accentColourAppliesToLinksNotBareAnchors() {
        val css = ReaderCssProvider().generateCss(UserSettingsEntity(), theme = ReaderTheme.LIGHT)
        assertTrue(css.contains("a[href] { color: #9E7628"))
        assertTrue(!css.contains("\na {"))
    }

    /** The defaults reproduce the page the reader rendered before margins and spacing were adjustable. */
    @Test
    fun defaultMarginAndLineSpacingMatchThePreviousFixedLayout() {
        val css = ReaderCssProvider().generateCss(UserSettingsEntity(), theme = ReaderTheme.DARK)
        assertTrue(css.contains("body { padding: 24px 24px;"))
        assertTrue(css.contains("line-height: 1.65 !important"))
    }

    @Test
    fun marginPresetSetsHorizontalBodyPadding() {
        val provider = ReaderCssProvider()
        assertTrue(
            provider.generateCss(UserSettingsEntity(), margin = ReaderMargin.NARROW)
                .contains("body { padding: 24px 12px;"),
        )
        assertTrue(
            provider.generateCss(UserSettingsEntity(), margin = ReaderMargin.WIDE)
                .contains("body { padding: 24px 48px;"),
        )
    }

    /** Spacing applies to body text only; headings keep their tighter line height. */
    @Test
    fun lineSpacingPresetSetsBodyLineHeightButNotHeadings() {
        val css = ReaderCssProvider().generateCss(
            UserSettingsEntity(),
            lineSpacing = ReaderLineSpacing.RELAXED,
        )
        assertTrue(css.contains("line-height: 1.9 !important"))
        assertTrue(css.contains("line-height: 1.25 !important"))
        assertTrue(!css.contains("line-height: 1.65"))
    }

    @Test
    fun everyMarginAndSpacingPresetProducesDistinctCss() {
        val provider = ReaderCssProvider()
        val settings = UserSettingsEntity()
        val margins = ReaderMargin.entries.map { provider.generateCss(settings, margin = it) }.toSet()
        val spacings = ReaderLineSpacing.entries.map { provider.generateCss(settings, lineSpacing = it) }.toSet()
        assertEquals(ReaderMargin.entries.size, margins.size)
        assertEquals(ReaderLineSpacing.entries.size, spacings.size)
    }

    /**
     * ReaderScreen parses these same strings into Compose colours for the
     * native chrome, so a malformed one would throw during composition rather
     * than merely look wrong in the WebView.
     */
    @Test
    fun themeColorsAreWellFormedSixDigitHex() {
        val hex = Regex("^#[0-9A-Fa-f]{6}$")
        ReaderTheme.entries.forEach { theme ->
            listOf(theme.backgroundColor, theme.textColor, theme.accentColor).forEach { color ->
                assertTrue("${theme.id} has malformed colour $color", hex.matches(color))
                // Mirrors the screen's parse; throws if the digits are not hex.
                ("FF" + color.removePrefix("#")).toLong(16)
            }
        }
    }

    /**
     * ReaderThemePreferences writes each preset's id and reads it back through
     * fromId. If those ever drift, or two presets share an id, a saved choice
     * silently reverts to the default on the next open instead of failing loudly.
     */
    @Test
    fun presetIdsRoundTripAndAreUnique() {
        ReaderTheme.entries.forEach { assertEquals(it, ReaderTheme.fromId(it.id)) }
        ReaderMargin.entries.forEach { assertEquals(it, ReaderMargin.fromId(it.id)) }
        ReaderLineSpacing.entries.forEach { assertEquals(it, ReaderLineSpacing.fromId(it.id)) }
        assertEquals(ReaderTheme.entries.size, ReaderTheme.entries.map { it.id }.toSet().size)
        assertEquals(ReaderMargin.entries.size, ReaderMargin.entries.map { it.id }.toSet().size)
        assertEquals(ReaderLineSpacing.entries.size, ReaderLineSpacing.entries.map { it.id }.toSet().size)
    }

    @Test
    fun fontFamilyStorageValuesRoundTripAndAreUnique() {
        ReaderFontFamily.entries.forEach { family ->
            assertEquals(family, ReaderFontFamily.fromStorageValue(family.storageValue))
        }
        assertEquals(ReaderFontFamily.entries.size, ReaderFontFamily.entries.map { it.storageValue }.toSet().size)
    }

    @Test
    fun fontFamilyFromStorageValueHandlesCaseWhitespaceAndFallbacks() {
        assertEquals(ReaderFontFamily.INTER, ReaderFontFamily.fromStorageValue(null))
        assertEquals(ReaderFontFamily.INTER, ReaderFontFamily.fromStorageValue("inter"))
        assertEquals(ReaderFontFamily.INTER, ReaderFontFamily.fromStorageValue("  INTER  "))
        assertEquals(ReaderFontFamily.LITERATA, ReaderFontFamily.fromStorageValue("Literata"))
        assertEquals(ReaderFontFamily.LITERATA, ReaderFontFamily.fromStorageValue("  literata "))
        assertEquals(ReaderFontFamily.SYSTEM, ReaderFontFamily.fromStorageValue("system"))
        assertEquals(ReaderFontFamily.SYSTEM, ReaderFontFamily.fromStorageValue("  SYStEm "))
        assertEquals(ReaderFontFamily.SYSTEM, ReaderFontFamily.fromStorageValue("Comic Sans"))
    }

    @Test
    fun everyFontFamilyProducesDistinctCssWithItsExpectedStack() {
        val provider = ReaderCssProvider()
        val cssByFamily = ReaderFontFamily.entries.associateWith { family ->
            provider.generateCss(UserSettingsEntity(fontFamily = family.storageValue))
        }
        ReaderFontFamily.entries.forEach { family ->
            val css = cssByFamily.getValue(family)
            assertTrue(css.contains("font-family: ${family.cssStack} !important"))
        }
        assertEquals(ReaderFontFamily.entries.size, cssByFamily.values.toSet().size)
    }

    @Test
    fun fontSizeBoundsAndClampMatchTheReaderStepper() {
        assertEquals(12, ReaderFontSize.MIN)
        assertEquals(28, ReaderFontSize.MAX)
        assertEquals(16, ReaderFontSize.DEFAULT)
        assertEquals(12, ReaderFontSize.clamp(4))
        assertEquals(12, ReaderFontSize.clamp(12))
        assertEquals(20, ReaderFontSize.clamp(20))
        assertEquals(28, ReaderFontSize.clamp(28))
        assertEquals(28, ReaderFontSize.clamp(42))
    }

    @Test
    fun sliderStepsMapCleanlyToEveryIntegerFontSize() {
        val ticks = (0..(ReaderFontSize.SLIDER_STEPS + 1)).map { step ->
            val span = (ReaderFontSize.MAX - ReaderFontSize.MIN).toFloat()
            val position = ReaderFontSize.MIN + step * span / (ReaderFontSize.SLIDER_STEPS + 1)
            position.roundToInt()
        }
        assertEquals((ReaderFontSize.MIN..ReaderFontSize.MAX).toList(), ticks)
        assertEquals(ticks.size, ticks.toSet().size)
    }

    @Test
    fun generateCssClampsOutOfRangeFontSizes() {
        val provider = ReaderCssProvider()
        assertTrue(provider.generateCss(UserSettingsEntity(fontSize = 4)).contains("font-size: 12px !important"))
        assertTrue(provider.generateCss(UserSettingsEntity(fontSize = 99)).contains("font-size: 28px !important"))
    }

    @Test
    fun fromIdHandlesCaseAndFallsBackToDefaults() {
        assertEquals(ReaderTheme.AMOLED, ReaderTheme.fromId("amoled"))
        assertEquals(ReaderTheme.SEPIA, ReaderTheme.fromId("SEPIA"))
        assertEquals(ReaderTheme.DARK, ReaderTheme.fromId("unknown"))
        assertEquals(ReaderTheme.DARK, ReaderTheme.fromId(null))
        assertEquals(ReaderMargin.WIDE, ReaderMargin.fromId("Wide"))
        assertEquals(ReaderMargin.NORMAL, ReaderMargin.fromId("enormous"))
        assertEquals(ReaderMargin.NORMAL, ReaderMargin.fromId(null))
        assertEquals(ReaderLineSpacing.COMPACT, ReaderLineSpacing.fromId("COMPACT"))
        assertEquals(ReaderLineSpacing.NORMAL, ReaderLineSpacing.fromId("1.5"))
        assertEquals(ReaderLineSpacing.NORMAL, ReaderLineSpacing.fromId(null))
    }
}
