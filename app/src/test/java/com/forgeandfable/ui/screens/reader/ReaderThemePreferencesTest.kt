package com.forgeandfable.ui.screens.reader

import android.content.SharedPreferences
import com.forgeandfable.domain.epub.ReaderLineSpacing
import com.forgeandfable.domain.epub.ReaderMargin
import com.forgeandfable.domain.epub.ReaderTheme
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Test

class ReaderThemePreferencesTest {
    @Test
    fun emptyStoreReadsDefaults() {
        val store = ReaderThemePreferences(InMemorySharedPreferences().instance)
        assertEquals(ReaderTheme.DARK, store.read())
        assertEquals(ReaderMargin.NORMAL, store.readMargin())
        assertEquals(ReaderLineSpacing.NORMAL, store.readLineSpacing())
    }

    /** A new store over the same file stands in for reopening the reader or restarting the app. */
    @Test
    fun writtenValuesSurviveANewStoreInstance() {
        val backing = InMemorySharedPreferences()
        ReaderThemePreferences(backing.instance).apply {
            write(ReaderTheme.LIGHT)
            writeMargin(ReaderMargin.WIDE)
            writeLineSpacing(ReaderLineSpacing.RELAXED)
        }

        val reopened = ReaderThemePreferences(backing.instance)
        assertEquals(ReaderTheme.LIGHT, reopened.read())
        assertEquals(ReaderMargin.WIDE, reopened.readMargin())
        assertEquals(ReaderLineSpacing.RELAXED, reopened.readLineSpacing())
    }

    @Test
    fun invalidStoredValuesFallBackToDefaults() {
        val backing = InMemorySharedPreferences()
        backing.values[ReaderThemePreferences.KEY] = "neon"
        backing.values[ReaderThemePreferences.KEY_MARGIN] = 99
        backing.values[ReaderThemePreferences.KEY_LINE_SPACING] = ""

        val store = ReaderThemePreferences(backing.instance)
        assertEquals(ReaderTheme.DARK, store.read())
        assertEquals(ReaderMargin.NORMAL, store.readMargin())
        assertEquals(ReaderLineSpacing.NORMAL, store.readLineSpacing())
    }

    private class InMemorySharedPreferences {
        val values = linkedMapOf<String, Any?>()
        val instance: SharedPreferences = Proxy.newProxyInstance(
            SharedPreferences::class.java.classLoader,
            arrayOf(SharedPreferences::class.java),
        ) { _, method, args ->
            when (method.name) {
                // Mirrors the platform: a value of another type throws rather than coercing.
                "getString" -> when (val value = values[args!![0]]) {
                    null -> args[1]
                    is String -> value
                    else -> throw ClassCastException("${value::class.java.name} cannot be cast to String")
                }
                "edit" -> editor()
                else -> null
            }
        } as SharedPreferences

        private fun editor(): SharedPreferences.Editor {
            val pending = linkedMapOf<String, Any?>()
            lateinit var editor: SharedPreferences.Editor
            editor = Proxy.newProxyInstance(
                SharedPreferences.Editor::class.java.classLoader,
                arrayOf(SharedPreferences.Editor::class.java),
            ) { _, method, args ->
                when (method.name) {
                    "putString" -> editor.also { pending[args!![0] as String] = args[1] }
                    "commit" -> true.also { values.putAll(pending) }
                    "apply" -> Unit.also { values.putAll(pending) }
                    else -> editor
                }
            } as SharedPreferences.Editor
            return editor
        }
    }
}
