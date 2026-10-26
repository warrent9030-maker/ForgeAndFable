package com.forgeandfable.domain.readaloud

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Read-aloud voice and speed. A focused SharedPreferences store; no Room schema involved. */
@Singleton
class ReadAloudPreferences internal constructor(private val preferences: SharedPreferences) {
    @Inject constructor(@ApplicationContext context: Context) :
        this(context.getSharedPreferences(FILE, Context.MODE_PRIVATE))

    /** The engine voice name the reader picked, or null to let the app choose an offline voice. */
    fun voiceName(): String? =
        runCatching { preferences.getString(KEY_VOICE, null) }.getOrNull()?.takeIf { it.isNotBlank() }

    fun setVoiceName(name: String?) {
        preferences.edit { if (name.isNullOrBlank()) remove(KEY_VOICE) else putString(KEY_VOICE, name) }
    }

    fun speechRate(): Float = clampRate(runCatching { preferences.getFloat(KEY_RATE, DEFAULT_RATE) }.getOrDefault(DEFAULT_RATE))

    fun setSpeechRate(rate: Float) {
        preferences.edit { putFloat(KEY_RATE, clampRate(rate)) }
    }

    companion object {
        const val FILE = "read_aloud_preferences"
        const val KEY_VOICE = "voice_name"
        const val KEY_RATE = "speech_rate"
        const val DEFAULT_RATE = 1.0f
        const val MIN_RATE = 0.5f
        const val MAX_RATE = 2.5f
        val RATE_STEPS = listOf(0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)

        fun clampRate(rate: Float): Float =
            if (rate.isNaN()) DEFAULT_RATE else rate.coerceIn(MIN_RATE, MAX_RATE)

        /** The next speed in [RATE_STEPS] after [rate], wrapping round. */
        fun nextRate(rate: Float): Float =
            RATE_STEPS.firstOrNull { it > rate + 0.01f } ?: RATE_STEPS.first()
    }
}
