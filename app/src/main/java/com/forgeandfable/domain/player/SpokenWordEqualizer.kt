package com.forgeandfable.domain.player

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.ln
import kotlin.math.roundToInt

/** Equalizer presets for spoken word (idea-2026-10-30-2). */
enum class EqualizerPreset(val id: String, val label: String) {
    OFF("off", "Off"),
    VOCAL_CLARITY("clarity", "Vocal clarity"),
    BASS_CUT("bass_cut", "Bass cut"),
    SOFTEN("soften", "Treble cut"),
    DE_ESS("de_ess", "De-ess"),
    CUSTOM("custom", "Custom"),
    ;

    companion object {
        fun fromId(id: String?): EqualizerPreset? = entries.firstOrNull { it.id == id }
    }
}

/** What the equalizer does for a book, and whether that book has its own choice. */
data class EqualizerSetting(
    val preset: EqualizerPreset = EqualizerPreset.OFF,
    /** Decibels at [EqualizerCurves.CUSTOM_FREQUENCIES_HZ], used by [EqualizerPreset.CUSTOM]. */
    val customDb: List<Int> = EqualizerCurves.FLAT_CUSTOM,
    val forThisBookOnly: Boolean = false,
)

/**
 * Turns a preset into levels for whatever bands the device's Equalizer has.
 * Each preset is a curve of decibels at a few frequencies, averaged over the
 * span each band covers (on a log-frequency scale), so a dip between two
 * band centres still lands: on the common five-band equalizer, De-ess's
 * 5–8 kHz cut falls between its 3.6 and 14 kHz bands. The presets are then
 * level-matched on the core of speech (300 Hz–2 kHz), so a preset changes the
 * sound's colour rather than just making it louder or quieter, and no band
 * lifts more than [MAX_LIFT_DB], leaving the boost and normalization headroom.
 */
object EqualizerCurves {
    val CUSTOM_FREQUENCIES_HZ = listOf(100, 300, 1_000, 3_000, 8_000)
    val FLAT_CUSTOM = List(CUSTOM_FREQUENCIES_HZ.size) { 0 }
    const val CUSTOM_RANGE_DB = 12
    const val MAX_LIFT_DB = 6.0

    private val curves: Map<EqualizerPreset, List<Pair<Int, Double>>> = mapOf(
        // Less boom and mud, more presence where consonants live.
        EqualizerPreset.VOCAL_CLARITY to listOf(60 to -6.0, 150 to -3.0, 400 to -1.0, 1_000 to 1.0, 2_500 to 4.0, 4_000 to 4.0, 8_000 to 1.0, 14_000 to 0.0),
        // Rumble and proximity boom gone.
        EqualizerPreset.BASS_CUT to listOf(60 to -10.0, 150 to -7.0, 300 to -3.0, 600 to 0.0, 14_000 to 0.0),
        // Shrill, bright narration rounded off.
        EqualizerPreset.SOFTEN to listOf(60 to 0.0, 1_000 to 0.0, 2_500 to -2.0, 4_000 to -5.0, 8_000 to -8.0, 14_000 to -9.0),
        // Hissing s and sh sounds tamed, the rest left alone.
        EqualizerPreset.DE_ESS to listOf(60 to 0.0, 2_000 to 0.0, 3_500 to -3.0, 5_000 to -10.0, 8_500 to -10.0, 12_000 to -4.0, 16_000 to -2.0),
    )

    /**
     * Levels in millibels for bands centred on [centerHz], within the device's
     * [rangeMb]. Off is flat (and the effect is disabled anyway); Custom
     * follows the user's sliders without level matching.
     */
    fun bandLevelsMb(setting: EqualizerSetting, centerHz: List<Int>, rangeMb: IntRange): List<Int> {
        val db = when (setting.preset) {
            EqualizerPreset.OFF -> centerHz.map { 0.0 }
            EqualizerPreset.CUSTOM -> {
                val points = CUSTOM_FREQUENCIES_HZ.zip(setting.customDb.map { it.coerceIn(-CUSTOM_RANGE_DB, CUSTOM_RANGE_DB).toDouble() })
                centerHz.map { interpolate(points, it) }
            }
            else -> levelMatched(curves.getValue(setting.preset), centerHz)
        }
        return db.map { (it * 100).roundToInt().coerceIn(rangeMb.first, rangeMb.last) }
    }

    /** The curve over each band, shifted so speech keeps its loudness, with lifts capped. */
    internal fun levelMatched(curve: List<Pair<Int, Double>>, centerHz: List<Int>): List<Double> {
        val raw = centerHz.indices.map { band -> averageOverBand(curve, centerHz, band) }
        val speechBands = centerHz.indices.filter { centerHz[it] in SPEECH_HZ }
        val offset = if (speechBands.isEmpty()) 0.0 else -speechBands.map { raw[it] }.average()
        return raw.map { (it + offset).coerceAtMost(MAX_LIFT_DB) }
    }

    /**
     * The curve's mean across a band, which runs halfway (on a log scale) to
     * its neighbours' centres; the outer bands reach as far again outward.
     */
    internal fun averageOverBand(curve: List<Pair<Int, Double>>, centerHz: List<Int>, band: Int): Double {
        val logs = centerHz.map { ln(it.toDouble().coerceAtLeast(1.0)) }
        val here = logs[band]
        // Half the log distance to each neighbour; with none on one side, as far as on the other.
        val halfBelow = logs.getOrNull(band - 1)?.let { (here - it) / 2 }
        val halfAbove = logs.getOrNull(band + 1)?.let { (it - here) / 2 }
        val low = here - (halfBelow ?: halfAbove ?: HALF_OCTAVE)
        val high = here + (halfAbove ?: halfBelow ?: HALF_OCTAVE)
        return (0 until BAND_SAMPLES).map { i ->
            val hz = kotlin.math.exp(low + (high - low) * (i + 0.5) / BAND_SAMPLES)
            interpolate(curve, hz.roundToInt())
        }.average()
    }

    /** Decibels at [hz] on a log-frequency scale; flat beyond the curve's ends. */
    internal fun interpolate(points: List<Pair<Int, Double>>, hz: Int): Double {
        if (hz <= points.first().first) return points.first().second
        if (hz >= points.last().first) return points.last().second
        val upper = points.indexOfFirst { it.first >= hz }
        val (f0, g0) = points[upper - 1]
        val (f1, g1) = points[upper]
        val t = (ln(hz.toDouble()) - ln(f0.toDouble())) / (ln(f1.toDouble()) - ln(f0.toDouble()))
        return g0 + (g1 - g0) * t
    }

    private val SPEECH_HZ = 300..2_000
    private const val BAND_SAMPLES = 12
    private val HALF_OCTAVE = ln(2.0) / 2
}

/**
 * One equalizer choice for every book, with an optional choice of a book's
 * own (like a per-book speed). SharedPreferences, so no Room change.
 */
@Singleton
class EqualizerPreferences internal constructor(private val preferences: SharedPreferences) {
    @Inject constructor(@ApplicationContext context: Context) :
        this(context.getSharedPreferences(FILE, Context.MODE_PRIVATE))

    fun settingFor(itemId: Long?): EqualizerSetting =
        itemId?.let { read(itemPrefix(it))?.copy(forThisBookOnly = true) } ?: read(GLOBAL) ?: EqualizerSetting()

    /** Saves [setting] for the book, or for every book (and drops the book's own choice). */
    fun save(itemId: Long?, setting: EqualizerSetting) {
        preferences.edit {
            if (setting.forThisBookOnly && itemId != null) {
                write(itemPrefix(itemId), setting)
            } else {
                write(GLOBAL, setting)
                itemId?.let { id -> remove(itemPrefix(id) + KEY_PRESET); remove(itemPrefix(id) + KEY_CUSTOM) }
            }
        }
    }

    private fun SharedPreferences.Editor.write(prefix: String, setting: EqualizerSetting) {
        putString(prefix + KEY_PRESET, setting.preset.id)
        putString(prefix + KEY_CUSTOM, setting.customDb.joinToString(","))
    }

    private fun read(prefix: String): EqualizerSetting? {
        val preset = EqualizerPreset.fromId(runCatching { preferences.getString(prefix + KEY_PRESET, null) }.getOrNull())
            ?: return null
        val custom = runCatching { preferences.getString(prefix + KEY_CUSTOM, null) }.getOrNull()
            ?.split(",")?.mapNotNull { it.trim().toIntOrNull() }
            ?.takeIf { it.size == EqualizerCurves.CUSTOM_FREQUENCIES_HZ.size }
            ?: EqualizerCurves.FLAT_CUSTOM
        return EqualizerSetting(preset = preset, customDb = custom)
    }

    private fun itemPrefix(itemId: Long) = "item_${itemId}_"

    private companion object {
        const val FILE = "equalizer"
        const val GLOBAL = "global_"
        const val KEY_PRESET = "preset"
        const val KEY_CUSTOM = "custom"
    }
}
