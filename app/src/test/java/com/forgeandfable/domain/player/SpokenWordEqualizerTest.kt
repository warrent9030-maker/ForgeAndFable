package com.forgeandfable.domain.player

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy
import kotlin.math.abs

/** idea-2026-10-30-2: spoken-word equalizer presets, level matching, and global vs per-book choice. */
class SpokenWordEqualizerTest {
    /** The stock five-band Equalizer on Android and the emulator. */
    private val fiveBands = listOf(60, 230, 910, 3_600, 14_000)
    private val range = -1_500..1_500

    private fun levels(preset: EqualizerPreset, bands: List<Int> = fiveBands) =
        EqualizerCurves.bandLevelsMb(EqualizerSetting(preset), bands, range)

    @Test
    fun `off is flat`() {
        assertEquals(listOf(0, 0, 0, 0, 0), levels(EqualizerPreset.OFF))
    }

    @Test
    fun `each preset clearly shapes the sound where it should`() {
        val bass = levels(EqualizerPreset.BASS_CUT)
        assertTrue(bass.toString(), bass[0] <= -900 && bass[1] <= -400)

        val soften = levels(EqualizerPreset.SOFTEN)
        assertTrue(soften.toString(), soften[4] - soften[2] <= -800)

        val clarity = levels(EqualizerPreset.VOCAL_CLARITY)
        assertTrue(clarity.toString(), clarity[3] - clarity[0] >= 800)

        // De-ess lands even on five bands, whose centres straddle the 5–8 kHz sibilance...
        val deEss = levels(EqualizerPreset.DE_ESS)
        assertTrue(deEss.toString(), deEss[3] - deEss[2] <= -400 && deEss[4] - deEss[2] <= -400)
        // ...and more sharply on ten.
        val tenBands = listOf(31, 62, 125, 250, 500, 1_000, 2_000, 4_000, 8_000, 16_000)
        val deEssTen = EqualizerCurves.bandLevelsMb(EqualizerSetting(EqualizerPreset.DE_ESS), tenBands, range)
        assertTrue(deEssTen.toString(), deEssTen[8] - deEssTen[5] <= -800)
    }

    @Test
    fun `presets keep speech at the same loudness and never lift a band past the cap`() {
        val speech = fiveBands.indices.filter { fiveBands[it] in 300..2_000 }
        listOf(EqualizerPreset.VOCAL_CLARITY, EqualizerPreset.SOFTEN, EqualizerPreset.DE_ESS, EqualizerPreset.BASS_CUT).forEach { preset ->
            val mb = levels(preset)
            val speechMean = speech.map { mb[it] }.average()
            assertTrue("$preset $mb", abs(speechMean) <= 60)
            assertTrue("$preset $mb", mb.all { it <= EqualizerCurves.MAX_LIFT_DB * 100 })
        }
    }

    @Test
    fun `levels stay inside the device's range`() {
        val narrow = -600..600
        val mb = EqualizerCurves.bandLevelsMb(EqualizerSetting(EqualizerPreset.BASS_CUT), fiveBands, narrow)
        assertTrue(mb.toString(), mb.all { it in narrow })
    }

    @Test
    fun `custom follows the sliders, interpolated between them`() {
        val setting = EqualizerSetting(EqualizerPreset.CUSTOM, customDb = listOf(-6, 0, 0, 0, 12))
        val mb = EqualizerCurves.bandLevelsMb(setting, listOf(100, 1_000, 8_000, 20_000), range)

        assertEquals(listOf(-600, 0, 1_200, 1_200), mb)
        assertEquals(0.0, EqualizerCurves.interpolate(listOf(100 to -6.0, 300 to 0.0), 300), 0.0001)
    }

    @Test
    fun `one choice for every book, until a book gets its own`() {
        val prefs = EqualizerPreferences(InMemorySharedPreferences().instance)
        assertEquals(EqualizerSetting(), prefs.settingFor(7L))

        prefs.save(7L, EqualizerSetting(EqualizerPreset.BASS_CUT))
        assertEquals(EqualizerPreset.BASS_CUT, prefs.settingFor(7L).preset)
        assertEquals(EqualizerPreset.BASS_CUT, prefs.settingFor(8L).preset)
        assertFalse(prefs.settingFor(8L).forThisBookOnly)

        prefs.save(8L, EqualizerSetting(EqualizerPreset.DE_ESS, forThisBookOnly = true))
        assertEquals(EqualizerSetting(EqualizerPreset.DE_ESS, forThisBookOnly = true), prefs.settingFor(8L))
        assertEquals(EqualizerPreset.BASS_CUT, prefs.settingFor(7L).preset)

        // Turning "this book only" off hands the book back to the shared choice, now this one.
        prefs.save(8L, EqualizerSetting(EqualizerPreset.SOFTEN, forThisBookOnly = false))
        assertEquals(EqualizerSetting(EqualizerPreset.SOFTEN), prefs.settingFor(8L))
        assertEquals(EqualizerPreset.SOFTEN, prefs.settingFor(7L).preset)
    }

    @Test
    fun `custom levels are kept, and bad stored values read as unset`() {
        val backing = InMemorySharedPreferences()
        val prefs = EqualizerPreferences(backing.instance)
        prefs.save(null, EqualizerSetting(EqualizerPreset.CUSTOM, customDb = listOf(1, 2, 3, 4, 5)))
        assertEquals(listOf(1, 2, 3, 4, 5), prefs.settingFor(null).customDb)

        backing.values["global_preset"] = "nonsense"
        assertEquals(EqualizerSetting(), prefs.settingFor(null))
    }

    /** Just enough SharedPreferences: strings, remove, commit/apply. */
    private class InMemorySharedPreferences {
        val values = linkedMapOf<String, Any?>()
        val instance: SharedPreferences = Proxy.newProxyInstance(
            SharedPreferences::class.java.classLoader,
            arrayOf(SharedPreferences::class.java),
        ) { _, method, args ->
            when (method.name) {
                "getString" -> values[args!![0]] as? String ?: args[1]
                "edit" -> editor()
                else -> null
            }
        } as SharedPreferences

        private fun editor(): SharedPreferences.Editor {
            val pending = linkedMapOf<String, Any?>()
            val removed = mutableSetOf<String>()
            lateinit var editor: SharedPreferences.Editor
            editor = Proxy.newProxyInstance(
                SharedPreferences.Editor::class.java.classLoader,
                arrayOf(SharedPreferences.Editor::class.java),
            ) { _, method, args ->
                when (method.name) {
                    "putString" -> editor.also { pending[args!![0] as String] = args[1] }
                    "remove" -> editor.also { removed += args!![0] as String }
                    "commit" -> true.also { removed.forEach(values::remove); values.putAll(pending) }
                    "apply" -> Unit.also { removed.forEach(values::remove); values.putAll(pending) }
                    else -> editor
                }
            } as SharedPreferences.Editor
            return editor
        }
    }
}
