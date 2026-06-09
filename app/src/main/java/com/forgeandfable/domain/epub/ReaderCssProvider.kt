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
        val fontFamily = settings.fontFamily.replace("'", "\\'")
        val fontSize = settings.fontSize.coerceIn(12, 28)
        return """
            :root { color-scheme: dark; }
            html, body {
              margin: 0;
              padding: 0;
              background: $backgroundColor !important;
              color: $textColor !important;
              direction: $direction;
              font-family: '$fontFamily', serif !important;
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
}
