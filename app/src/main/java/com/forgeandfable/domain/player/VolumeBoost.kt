package com.forgeandfable.domain.player

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Extra gain for quiet recordings, applied through the player's LoudnessEnhancer. */
enum class VolumeBoost(val id: String, val decibels: Int) {
    OFF("off", 0),
    PLUS_3("plus3", 3),
    PLUS_6("plus6", 6),
    PLUS_9("plus9", 9);

    val label: String get() = if (this == OFF) "Off" else "+$decibels dB"

    companion object {
        fun fromId(id: String?): VolumeBoost? = entries.firstOrNull { it.id == id }
    }
}

/**
 * The single LoudnessEnhancer gain, in millibels. Normalization's small lift
 * and the user's boost add up in one effect rather than two stacked ones, and
 * the total is capped so a bad value can never push the output further.
 */
object LoudnessGainPolicy {
    /** What "Loudness normalization" has always applied: about +2 dB. */
    const val NORMALIZATION_MB = 200
    const val MAX_TOTAL_MB = NORMALIZATION_MB + 900

    fun targetGainMb(normalizationEnabled: Boolean, boost: VolumeBoost): Int =
        ((if (normalizationEnabled) NORMALIZATION_MB else 0) + boost.decibels * 100).coerceIn(0, MAX_TOTAL_MB)

    /** With nothing to add the effect is switched off, as normalization-off always did. */
    fun enabled(gainMb: Int): Boolean = gainMb > 0
}

/**
 * Volume boost per book, falling back to a global default (Off unless set).
 * SharedPreferences, no Room change; unknown or wrongly typed values read as unset.
 */
@Singleton
class VolumeBoostPreferences internal constructor(private val preferences: SharedPreferences) {
    @Inject constructor(@ApplicationContext context: Context) :
        this(context.getSharedPreferences(FILE, Context.MODE_PRIVATE))

    fun boostFor(itemId: Long?): VolumeBoost =
        itemId?.let { read(itemKey(it)) } ?: read(KEY_DEFAULT) ?: VolumeBoost.OFF

    fun setBoost(itemId: Long?, boost: VolumeBoost) {
        preferences.edit { putString(itemId?.let(::itemKey) ?: KEY_DEFAULT, boost.id) }
    }

    fun setDefault(boost: VolumeBoost) {
        preferences.edit { putString(KEY_DEFAULT, boost.id) }
    }

    private fun read(key: String): VolumeBoost? =
        VolumeBoost.fromId(runCatching { preferences.getString(key, null) }.getOrNull())

    private fun itemKey(itemId: Long) = "item_$itemId"

    companion object {
        const val FILE = "volume_boost"
        const val KEY_DEFAULT = "default"
    }
}
