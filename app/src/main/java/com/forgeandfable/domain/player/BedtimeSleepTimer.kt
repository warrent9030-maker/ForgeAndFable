package com.forgeandfable.domain.player

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** The automatic sleep timer as set in Settings › Playback. Times are minutes after midnight. */
data class BedtimeTimerSettings(
    val enabled: Boolean = false,
    val startMinute: Int = 22 * 60,
    val endMinute: Int = 6 * 60,
    /** Minutes, or [END_OF_CHAPTER]. */
    val length: Int = 30,
) {
    val preset: SleepTimerPreset
        get() = if (length == END_OF_CHAPTER) SleepTimerPreset.EndOfChapter else SleepTimerPreset.FixedDuration(length)

    companion object {
        const val END_OF_CHAPTER = -1
    }
}

/**
 * When the automatic ("bedtime") sleep timer applies. It is decided only when
 * playback starts or resumes: nothing happens at the moment a window opens,
 * so a window starting mid-listen never seeks or rewinds (Audiobookshelf
 * issue #1693).
 */
object BedtimeTimerPolicy {
    /** Inside [start, end), wrapping past midnight when start > end. An empty window (start == end) never applies. */
    fun isInWindow(startMinute: Int, endMinute: Int, minuteOfDay: Int): Boolean = when {
        startMinute == endMinute -> false
        startMinute < endMinute -> minuteOfDay in startMinute until endMinute
        else -> minuteOfDay >= startMinute || minuteOfDay < endMinute
    }

    /** When the window [now] is in closes; a window that crossed midnight closes the next morning. */
    fun windowEndsAt(now: ZonedDateTime, startMinute: Int, endMinute: Int): ZonedDateTime {
        val endToday = now.toLocalDate().atTime(LocalTime.of(endMinute / 60, endMinute % 60)).atZone(now.zone)
        val minuteOfDay = now.hour * 60 + now.minute
        return if (startMinute > endMinute && minuteOfDay >= startMinute) endToday.plusDays(1) else endToday
    }

    /**
     * Whether playback starting [now] gets the automatic timer: switched on,
     * inside the window, not turned off for this window, and no timer
     * running. A timer set by hand is never replaced.
     */
    fun shouldStart(settings: BedtimeTimerSettings, now: ZonedDateTime, offUntilMs: Long, timerRunning: Boolean): Boolean =
        settings.enabled &&
            !timerRunning &&
            now.toInstant().toEpochMilli() >= offUntilMs &&
            isInWindow(settings.startMinute, settings.endMinute, now.hour * 60 + now.minute)

    fun formatMinute(minute: Int): String = String.format(Locale.US, "%02d:%02d", minute / 60, minute % 60)
}

/**
 * The automatic sleep timer shared by the audiobook player and read-aloud.
 * Settings live in SharedPreferences, so the Room schema is untouched.
 */
@Singleton
class BedtimeSleepTimer internal constructor(
    private val preferences: SharedPreferences,
    private val now: () -> ZonedDateTime,
) {
    @Inject constructor(@ApplicationContext context: Context) :
        this(context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE), { ZonedDateTime.now() })

    fun settings(): BedtimeTimerSettings = BedtimeTimerSettings(
        enabled = preferences.getBoolean(KEY_ENABLED, false),
        startMinute = preferences.getInt(KEY_START, DEFAULTS.startMinute).coerceIn(0, MINUTES_PER_DAY - 1),
        endMinute = preferences.getInt(KEY_END, DEFAULTS.endMinute).coerceIn(0, MINUTES_PER_DAY - 1),
        length = preferences.getInt(KEY_LENGTH, DEFAULTS.length),
    )

    fun update(settings: BedtimeTimerSettings) = preferences.edit {
        putBoolean(KEY_ENABLED, settings.enabled)
        putInt(KEY_START, settings.startMinute)
        putInt(KEY_END, settings.endMinute)
        putInt(KEY_LENGTH, settings.length)
        // New hours are a fresh start: an earlier "off tonight" no longer applies.
        remove(KEY_OFF_UNTIL)
    }

    /** The preset to start now, or null when the automatic timer doesn't apply. */
    fun presetToStart(timerRunning: Boolean): SleepTimerPreset? {
        val settings = settings()
        return settings.preset.takeIf {
            BedtimeTimerPolicy.shouldStart(settings, now(), preferences.getLong(KEY_OFF_UNTIL, 0L), timerRunning)
        }
    }

    /** The user cancelled an automatic timer: it stays off until this window closes and is back the next night. */
    fun turnOffForThisWindow() {
        val settings = settings()
        val current = now()
        if (!BedtimeTimerPolicy.isInWindow(settings.startMinute, settings.endMinute, current.hour * 60 + current.minute)) return
        val endsAt = BedtimeTimerPolicy.windowEndsAt(current, settings.startMinute, settings.endMinute)
        preferences.edit { putLong(KEY_OFF_UNTIL, endsAt.toInstant().toEpochMilli()) }
    }

    /** "06:00", when an automatic timer cancelled now would come back; for the cancel button. */
    fun backAtLabel(): String = BedtimeTimerPolicy.formatMinute(settings().endMinute)

    private companion object {
        const val FILE_NAME = "bedtime_sleep_timer"
        const val KEY_ENABLED = "enabled"
        const val KEY_START = "start_minute"
        const val KEY_END = "end_minute"
        const val KEY_LENGTH = "length"
        const val KEY_OFF_UNTIL = "off_until_ms"
        const val MINUTES_PER_DAY = 24 * 60
        val DEFAULTS = BedtimeTimerSettings()
    }
}
