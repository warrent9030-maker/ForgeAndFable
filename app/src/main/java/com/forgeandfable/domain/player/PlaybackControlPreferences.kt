package com.forgeandfable.domain.player

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Small persistent store for the transport skip intervals and silence skipping. */
@Singleton
class PlaybackControlPreferences internal constructor(private val preferences: SharedPreferences) {
    @Inject constructor(@ApplicationContext context: Context) :
        this(context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE))

    fun rewindSeconds(): Int = PlaybackControlPolicy.validSeconds(preferences.getInt(KEY_REWIND, PlaybackControlPolicy.DEFAULT_SECONDS))
    fun forwardSeconds(): Int = PlaybackControlPolicy.validSeconds(preferences.getInt(KEY_FORWARD, PlaybackControlPolicy.DEFAULT_SECONDS))
    fun setRewindSeconds(seconds: Int) = preferences.edit { putInt(KEY_REWIND, PlaybackControlPolicy.validSeconds(seconds)) }
    fun setForwardSeconds(seconds: Int) = preferences.edit { putInt(KEY_FORWARD, PlaybackControlPolicy.validSeconds(seconds)) }

    /** Skip silence in audiobooks; off until the user turns it on. */
    fun skipSilence(): Boolean = preferences.getBoolean(KEY_SKIP_SILENCE, false)
    fun setSkipSilence(enabled: Boolean) = preferences.edit { putBoolean(KEY_SKIP_SILENCE, enabled) }

    private companion object {
        const val FILE_NAME = "playback_controls"
        const val KEY_REWIND = "rewind_seconds"
        const val KEY_FORWARD = "forward_seconds"
        const val KEY_SKIP_SILENCE = "skip_silence"
    }
}

object PlaybackControlPolicy {
    const val DEFAULT_SECONDS = 10
    val allowedSeconds = listOf(10, 15, 30, 45, 60)
    fun validSeconds(seconds: Int): Int = allowedSeconds.minByOrNull { kotlin.math.abs(it - seconds) } ?: DEFAULT_SECONDS
    fun label(seconds: Int): String = "${validSeconds(seconds)}s"
    fun accessibilityLabel(direction: String, seconds: Int): String = "$direction ${validSeconds(seconds)} seconds"
}

object SleepTimerPolicy {
    fun extendedEndAt(currentEndAtMs: Long?, nowMs: Long, extensionMs: Long): Long? {
        if (currentEndAtMs == null || extensionMs <= 0L || currentEndAtMs <= nowMs) return null
        if (currentEndAtMs > Long.MAX_VALUE - extensionMs) return Long.MAX_VALUE
        return currentEndAtMs + extensionMs
    }
}
