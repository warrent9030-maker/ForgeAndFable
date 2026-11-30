package com.forgeandfable.domain.player

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

/** Skip silence: an opt-in setting that survives restarts and is reflected in state. */
class SkipSilenceTest {
    @Test
    fun offUntilTurnedOnAndKeptAcrossRestarts() {
        val backing = InMemorySharedPreferences()
        assertFalse(PlaybackControlPreferences(backing.instance).skipSilence())

        PlaybackControlPreferences(backing.instance).setSkipSilence(true)

        // A new instance reads the same file, as after an app restart.
        assertTrue(PlaybackControlPreferences(backing.instance).skipSilence())
        PlaybackControlPreferences(backing.instance).setSkipSilence(false)
        assertFalse(PlaybackControlPreferences(backing.instance).skipSilence())
    }

    @Test
    fun theSettingDoesNotDisturbTheSkipIntervals() {
        val backing = InMemorySharedPreferences()
        val store = PlaybackControlPreferences(backing.instance)
        store.setRewindSeconds(30)

        store.setSkipSilence(true)

        assertEquals(30, store.rewindSeconds())
        assertTrue(store.skipSilence())
    }

    @Test
    fun playbackStateDefaultsToOff() {
        assertFalse(PlaybackState().skipSilence)
        assertTrue(PlaybackState(skipSilence = true).skipSilence)
    }

    private class InMemorySharedPreferences {
        val values = linkedMapOf<String, Any?>()
        val instance: SharedPreferences = Proxy.newProxyInstance(
            SharedPreferences::class.java.classLoader,
            arrayOf(SharedPreferences::class.java),
        ) { _, method, args ->
            when (method.name) {
                "getBoolean" -> values[args!![0]] as? Boolean ?: args[1]
                "getInt" -> values[args!![0]] as? Int ?: args[1]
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
                    "putBoolean", "putInt" -> editor.also { pending[args!![0] as String] = args[1] }
                    "commit" -> true.also { values.putAll(pending) }
                    "apply" -> Unit.also { values.putAll(pending) }
                    else -> editor
                }
            } as SharedPreferences.Editor
            return editor
        }
    }
}
