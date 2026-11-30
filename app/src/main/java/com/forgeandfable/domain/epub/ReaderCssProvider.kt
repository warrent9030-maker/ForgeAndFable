package com.forgeandfable.domain.epub

import com.forgeandfable.data.local.entity.UserSettingsEntity
import javax.inject.Inject
import javax.inject.Singleton

enum class ReaderTheme(
    val id: String,
    val label: String,
    val backgroundColor: String,
    val textColor: String,
    val accentColor: String,
    /**
     * Drives the CSS `color-scheme`, which the WebView applies to anything the
     * page leaves to the user agent — scrollbars, selection, form controls.
     * Sepia is a dark scheme despite the name: its page is near-black.
     */
    val colorScheme: String,
) {
    AMOLED("amoled", "AMOLED", "#000000", "#FFFFFF", "#D8B15F", "dark"),
    DARK("dark", "Dark", "#0B0B0A", "#F1EEE6", "#D8B15F", "dark"),
    SEPIA("sepia", "Sepia", "#1F1B16", "#E8DEC8", "#C29B48", "dark"),
    LIGHT("light", "Light", "#FAF7F2", "#1A1816", "#9E7628", "light");

    companion object {
        fun fromId(id: String?): ReaderTheme =
            entries.firstOrNull { it.id == id?.lowercase() } ?: DARK
    }
}

/** Horizontal page padding. [NORMAL] matches the padding the reader always had. */
enum class ReaderMargin(val id: String, val label: String, val paddingPx: Int) {
    NARROW("narrow", "Narrow", 12),
    NORMAL("normal", "Normal", 24),
    WIDE("wide", "Wide", 48);

    companion object {
        fun fromId(id: String?): ReaderMargin =
            entries.firstOrNull { it.id == id?.lowercase() } ?: NORMAL
    }
}

/** Body line height. [NORMAL] matches the line height the reader always had. */
enum class ReaderLineSpacing(val id: String, val label: String, val lineHeight: String) {
    COMPACT("compact", "Compact", "1.4"),
    NORMAL("normal", "Normal", "1.65"),
    RELAXED("relaxed", "Relaxed", "1.9");

    companion object {
        fun fromId(id: String?): ReaderLineSpacing =
            entries.firstOrNull { it.id == id?.lowercase() } ?: NORMAL
    }
}

@Singleton
class ReaderCssProvider @Inject constructor() {
    fun generateCss(
        settings: UserSettingsEntity,
        direction: String = "ltr",
        theme: ReaderTheme = ReaderTheme.DARK,
        margin: ReaderMargin = ReaderMargin.NORMAL,
        lineSpacing: ReaderLineSpacing = ReaderLineSpacing.NORMAL,
    ): String = generateCss(
        settings = settings,
        direction = direction,
        backgroundColor = theme.backgroundColor,
        textColor = theme.textColor,
        accentColor = theme.accentColor,
        colorScheme = theme.colorScheme,
        margin = margin,
        lineSpacing = lineSpacing,
    )

    fun generateCss(
        settings: UserSettingsEntity,
        direction: String = "ltr",
        backgroundColor: String = "#0B0B0A",
        textColor: String = "#F1EEE6",
        accentColor: String = "#D8B15F",
        colorScheme: String = "dark",
        margin: ReaderMargin = ReaderMargin.NORMAL,
        lineSpacing: ReaderLineSpacing = ReaderLineSpacing.NORMAL,
    ): String {
        val fontSize = settings.fontSize.coerceIn(12, 28)
        val fontStack = fontStackFor(settings.fontFamily)
        return """
            :root { color-scheme: $colorScheme; }
            $FONT_FACES
            html, body {
              margin: 0;
              padding: 0;
              background: $backgroundColor !important;
              color: $textColor !important;
              direction: $direction;
              font-family: $fontStack !important;
              font-size: ${fontSize}px !important;
              line-height: ${lineSpacing.lineHeight} !important;
            }
            body { padding: 24px ${margin.paddingPx}px; box-sizing: border-box; }
            * { max-width: 100%; }
            h1, h2, h3, h4, h5, h6 {
              color: $textColor !important;
              line-height: 1.25 !important;
            }
            a[href] { color: $accentColor !important; }
            img, svg, video { max-width: 100%; height: auto; }
            table { width: 100%; border-collapse: collapse; overflow-wrap: anywhere; }
            blockquote {
              border-inline-start: 3px solid $accentColor;
              margin-inline-start: 0;
              padding-inline-start: 16px;
              color: $textColor !important;
            }
        """.trimIndent()
    }

    /**
     * Maps a stored font-family preference to a concrete CSS font stack. Only the
     * faces actually bundled in assets/fonts are referenced by name; anything else
     * (including the "System" option) falls back to the platform serif/sans.
     */
    private fun fontStackFor(preference: String): String = when (preference.trim().lowercase()) {
        "literata" -> "'Literata', Georgia, serif"
        "inter" -> "'Inter', system-ui, sans-serif"
        else -> "system-ui, -apple-system, sans-serif"
    }

    private companion object {
        // WebViewAssetLoader exposes bundled assets through the same HTTPS origin as EPUB resources.
        // Faces here mirror the static instances copied into assets/fonts.
        val FONT_FACES = """
            @font-face {
              font-family: 'Literata';
              font-weight: 400;
              src: url('https://appassets.androidplatform.net/assets/fonts/literata_regular.ttf');
            }
            @font-face {
              font-family: 'Literata';
              font-weight: 600 700;
              src: url('https://appassets.androidplatform.net/assets/fonts/literata_semibold.ttf');
            }
            @font-face {
              font-family: 'Inter';
              font-weight: 400 500;
              src: url('https://appassets.androidplatform.net/assets/fonts/inter_regular.ttf');
            }
            @font-face {
              font-family: 'Inter';
              font-weight: 600 700;
              src: url('https://appassets.androidplatform.net/assets/fonts/inter_semibold.ttf');
            }
        """.trimIndent()
    }
}
