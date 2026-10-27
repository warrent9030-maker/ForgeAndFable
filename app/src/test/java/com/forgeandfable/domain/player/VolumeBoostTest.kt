package com.forgeandfable.domain.player

import android.content.SharedPreferences
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VolumeBoostTest {
    @Test
    fun stepsMapToMillibelsOnTopOfNormalization() {
        assertEquals(200, LoudnessGainPolicy.targetGainMb(normalizationEnabled = true, boost = VolumeBoost.OFF))
        assertEquals(500, LoudnessGainPolicy.targetGainMb(true, VolumeBoost.PLUS_3))
        assertEquals(800, LoudnessGainPolicy.targetGainMb(true, VolumeBoost.PLUS_6))
        assertEquals(1100, LoudnessGainPolicy.targetGainMb(true, VolumeBoost.PLUS_9))
        assertEquals(0, LoudnessGainPolicy.targetGainMb(false, VolumeBoost.OFF))
        assertEquals(900, LoudnessGainPolicy.targetGainMb(false, VolumeBoost.PLUS_9))
    }

    /** Boost Off leaves normalization exactly as it was: +200 mB when on, effect off when off. */
    @Test
    fun boostOffBehavesLikeNormalizationAlone() {
        assertTrue(LoudnessGainPolicy.enabled(LoudnessGainPolicy.targetGainMb(true, VolumeBoost.OFF)))
        assertFalse(LoudnessGainPolicy.enabled(LoudnessGainPolicy.targetGainMb(false, VolumeBoost.OFF)))
    }

    @Test
    fun totalGainNeverExceedsTheCap() {
        VolumeBoost.entries.forEach { boost ->
            listOf(true, false).forEach { normalization ->
                val gain = LoudnessGainPolicy.targetGainMb(normalization, boost)
                assertTrue("$boost $normalization -> $gain", gain in 0..LoudnessGainPolicy.MAX_TOTAL_MB)
            }
        }
    }

    @Test
    fun perBookBoostFallsBackToTheDefaultThenOff() {
        val backing = InMemoryPreferences()
        val store = VolumeBoostPreferences(backing.instance)

        assertEquals(VolumeBoost.OFF, store.boostFor(7L))
        assertEquals(VolumeBoost.OFF, store.boostFor(null))

        store.setDefault(VolumeBoost.PLUS_3)
        assertEquals(VolumeBoost.PLUS_3, store.boostFor(7L))

        store.setBoost(7L, VolumeBoost.PLUS_9)
        assertEquals(VolumeBoost.PLUS_9, store.boostFor(7L))
        assertEquals(VolumeBoost.PLUS_3, store.boostFor(8L))
        // A new store over the same file stands in for an app restart.
        assertEquals(VolumeBoost.PLUS_9, VolumeBoostPreferences(backing.instance).boostFor(7L))
    }

    @Test
    fun unknownOrMistypedValuesReadAsUnset() {
        val backing = InMemoryPreferences()
        backing.values["item_1"] = "plus99"
        backing.values["item_2"] = 6
        backing.values[VolumeBoostPreferences.KEY_DEFAULT] = "plus6"
        val store = VolumeBoostPreferences(backing.instance)

        assertEquals(VolumeBoost.PLUS_6, store.boostFor(1L))
        assertEquals(VolumeBoost.PLUS_6, store.boostFor(2L))
    }

    private class InMemoryPreferences {
        val values = linkedMapOf<String, Any?>()
        val instance: SharedPreferences = Proxy.newProxyInstance(
            SharedPreferences::class.java.classLoader,
            arrayOf(SharedPreferences::class.java),
        ) { _, method, args ->
            when (method.name) {
                "getString" -> when (val value = values[args!![0]]) {
                    null -> args[1]
                    is String -> value
                    else -> throw ClassCastException("not a String")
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
