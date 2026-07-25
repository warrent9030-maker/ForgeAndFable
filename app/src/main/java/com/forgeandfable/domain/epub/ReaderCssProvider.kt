package com.forgeandfable.domain.epub

import com.forgeandfable.data.local.entity.UserSettingsEntity
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ReaderCssProvider @Inject constructor() {
    fun generateCss(
        settings: UserSettingsEntity,
        direction: String = "ltr",
        backgroundColor: String = "#0B0B0A",
        textColor: String = "#F1EEE6",
        accentColor: String = "#D8B15F",
    ): String {
        val fontSize = settings.fontSize.coerceIn(12, 28)
        val fontStack = fontStackFor(settings.fontFamily)
        return """
            :root { color-scheme: dark; }
            $FONT_FACES
            html, body {
              margin: 0;
              padding: 0;
              background: $backgroundColor !important;
              color: $textColor !important;
              direction: $direction;
              font-family: $fontStack !important;
              font-size: ${fontSize}px !important;
              line-height: 1.65 !important;
            }
            body { padding: 24px; box-sizing: border-box; }
            * { max-width: 100%; }
            h1, h2, h3, h4, h5, h6 {
              color: $textColor !important;
              line-height: 1.25 !important;
            }
            a { color: $accentColor !important; }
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
