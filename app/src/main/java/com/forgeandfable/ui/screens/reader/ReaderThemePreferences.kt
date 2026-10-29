package com.forgeandfable.ui.screens.reader

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.forgeandfable.domain.epub.ReaderLineSpacing
import com.forgeandfable.domain.epub.ReaderMargin
import com.forgeandfable.domain.epub.ReaderTheme

/**
 * Persists the reader's page appearance: theme, margins and line spacing.
 * Focused store; no Room schema or migration is involved, mirroring the
 * Library filter store.
 *
 * Reads go through each preset's `fromId`, so a value removed or renamed in a
 * later version, or one of the wrong type, degrades to the default rather than
 * failing.
 */
class ReaderThemePreferences(private val preferences: SharedPreferences) {
    fun read(): ReaderTheme = ReaderTheme.fromId(readString(KEY))

    fun write(theme: ReaderTheme) {
        preferences.edit { putString(KEY, theme.id) }
    }

    fun readMargin(): ReaderMargin = ReaderMargin.fromId(readString(KEY_MARGIN))

    fun writeMargin(margin: ReaderMargin) {
        preferences.edit { putString(KEY_MARGIN, margin.id) }
    }

    fun readLineSpacing(): ReaderLineSpacing = ReaderLineSpacing.fromId(readString(KEY_LINE_SPACING))

    fun writeLineSpacing(lineSpacing: ReaderLineSpacing) {
        preferences.edit { putString(KEY_LINE_SPACING, lineSpacing.id) }
    }

    /** Tap the left or right edge to turn a page; on unless switched off. */
    fun readTapToTurn(): Boolean = readBoolean(KEY_TAP_TO_TURN, default = true)

    fun writeTapToTurn(enabled: Boolean) {
        preferences.edit { putBoolean(KEY_TAP_TO_TURN, enabled) }
    }

    /** Volume keys turn pages; off unless switched on, as on Kindle and Kobo. */
    fun readVolumeKeysTurn(): Boolean = readBoolean(KEY_VOLUME_KEYS_TURN, default = false)

    fun writeVolumeKeysTurn(enabled: Boolean) {
        preferences.edit { putBoolean(KEY_VOLUME_KEYS_TURN, enabled) }
    }

    private fun readBoolean(key: String, default: Boolean): Boolean =
        runCatching { preferences.getBoolean(key, default) }.getOrDefault(default)

    private fun readString(key: String): String? =
        runCatching { preferences.getString(key, null) }.getOrNull()

    companion object {
        const val KEY = "reader_theme"
        const val KEY_MARGIN = "reader_margin"
        const val KEY_LINE_SPACING = "reader_line_spacing"
        const val KEY_TAP_TO_TURN = "reader_tap_to_turn"
        const val KEY_VOLUME_KEYS_TURN = "reader_volume_keys_turn"
        const val FILE = "reader_preferences"
        fun from(context: Context): ReaderThemePreferences = ReaderThemePreferences(
            context.getSharedPreferences(FILE, Context.MODE_PRIVATE),
        )
    }
}
