package com.forgeandfable.domain.player

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy
import java.time.ZoneId
import java.time.ZonedDateTime

/** idea-2026-10-30-1: the automatic bedtime sleep timer, on an injected clock. */
class BedtimeSleepTimerTest {
    private val zone = ZoneId.of("Europe/London")
    private var now = at(2026, 10, 30, 21, 0)
    private val prefs = InMemorySharedPreferences()
    private val timer = BedtimeSleepTimer(prefs.instance) { now }

    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int) =
        ZonedDateTime.of(year, month, day, hour, minute, 0, 0, zone)

    @Test
    fun `same-day windows include the start and stop at the end`() {
        assertFalse(BedtimeTimerPolicy.isInWindow(13 * 60, 15 * 60, 13 * 60 - 1))
        assertTrue(BedtimeTimerPolicy.isInWindow(13 * 60, 15 * 60, 13 * 60))
        assertTrue(BedtimeTimerPolicy.isInWindow(13 * 60, 15 * 60, 15 * 60 - 1))
        assertFalse(BedtimeTimerPolicy.isInWindow(13 * 60, 15 * 60, 15 * 60))
    }

    @Test
    fun `windows across midnight cover the evening and the early morning`() {
        val start = 22 * 60
        val end = 6 * 60
        assertFalse(BedtimeTimerPolicy.isInWindow(start, end, 21 * 60 + 59))
        assertTrue(BedtimeTimerPolicy.isInWindow(start, end, 22 * 60))
        assertTrue(BedtimeTimerPolicy.isInWindow(start, end, 23 * 60 + 59))
        assertTrue(BedtimeTimerPolicy.isInWindow(start, end, 0))
        assertTrue(BedtimeTimerPolicy.isInWindow(start, end, 5 * 60 + 59))
        assertFalse(BedtimeTimerPolicy.isInWindow(start, end, 6 * 60))
        assertFalse(BedtimeTimerPolicy.isInWindow(start, end, 12 * 60))
        // An empty window never applies.
        assertFalse(BedtimeTimerPolicy.isInWindow(start, start, start))
    }

    @Test
    fun `the window that crossed midnight closes the next morning`() {
        assertEquals(at(2026, 10, 31, 6, 0), BedtimeTimerPolicy.windowEndsAt(at(2026, 10, 30, 23, 15), 22 * 60, 6 * 60))
        assertEquals(at(2026, 10, 31, 6, 0), BedtimeTimerPolicy.windowEndsAt(at(2026, 10, 31, 2, 0), 22 * 60, 6 * 60))
        assertEquals(at(2026, 10, 30, 15, 0), BedtimeTimerPolicy.windowEndsAt(at(2026, 10, 30, 13, 30), 13 * 60, 15 * 60))
    }

    @Test
    fun `off by default, and outside the window nothing starts`() {
        assertNull(timer.presetToStart(timerRunning = false))

        timer.update(BedtimeTimerSettings(enabled = true, startMinute = 22 * 60, endMinute = 6 * 60, length = 30))
        now = at(2026, 10, 30, 21, 59)
        assertNull(timer.presetToStart(timerRunning = false))
        now = at(2026, 10, 31, 6, 0)
        assertNull(timer.presetToStart(timerRunning = false))
    }

    @Test
    fun `playing inside the window starts the timer once, and a running or hand-set timer is never replaced`() {
        timer.update(BedtimeTimerSettings(enabled = true, startMinute = 22 * 60, endMinute = 6 * 60, length = 45))
        now = at(2026, 10, 30, 22, 30)

        assertEquals(SleepTimerPreset.FixedDuration(45), timer.presetToStart(timerRunning = false))
        // Once it runs (or the user set one by hand) a resume doesn't start another.
        assertNull(timer.presetToStart(timerRunning = true))
    }

    @Test
    fun `turning it off inside the window lasts until the window closes, and it is back the next night`() {
        timer.update(BedtimeTimerSettings(enabled = true, startMinute = 22 * 60, endMinute = 6 * 60, length = 30))
        now = at(2026, 10, 30, 23, 0)
        timer.turnOffForThisWindow()

        assertNull(timer.presetToStart(timerRunning = false))
        now = at(2026, 10, 31, 5, 59)
        assertNull(timer.presetToStart(timerRunning = false))
        now = at(2026, 10, 31, 22, 0)
        assertEquals(SleepTimerPreset.FixedDuration(30), timer.presetToStart(timerRunning = false))
    }

    @Test
    fun `end of chapter is offered as such, and changing the hours clears tonight's off`() {
        timer.update(BedtimeTimerSettings(enabled = true, startMinute = 22 * 60, endMinute = 6 * 60, length = BedtimeTimerSettings.END_OF_CHAPTER))
        now = at(2026, 10, 30, 22, 5)
        timer.turnOffForThisWindow()
        assertNull(timer.presetToStart(timerRunning = false))

        timer.update(timer.settings().copy(startMinute = 21 * 60))

        assertEquals(SleepTimerPreset.EndOfChapter, timer.presetToStart(timerRunning = false))
    }

    @Test
    fun `turning off outside the window changes nothing for later tonight`() {
        timer.update(BedtimeTimerSettings(enabled = true, startMinute = 22 * 60, endMinute = 6 * 60, length = 30))
        now = at(2026, 10, 30, 20, 0)
        timer.turnOffForThisWindow()

        now = at(2026, 10, 30, 22, 1)
        assertEquals(SleepTimerPreset.FixedDuration(30), timer.presetToStart(timerRunning = false))
    }

    /** Just enough SharedPreferences for the timer: ints, longs, booleans, remove, commit/apply. */
    private class InMemorySharedPreferences {
        val values = linkedMapOf<String, Any?>()
        val instance: SharedPreferences = Proxy.newProxyInstance(
            SharedPreferences::class.java.classLoader,
            arrayOf(SharedPreferences::class.java),
        ) { _, method, args ->
            when (method.name) {
                "getBoolean", "getInt", "getLong" -> values[args!![0]] ?: args[1]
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
                    "putBoolean", "putInt", "putLong" -> editor.also { pending[args!![0] as String] = args[1] }
                    "remove" -> editor.also { removed += args!![0] as String }
                    "commit" -> true.also { apply(pending, removed) }
                    "apply" -> Unit.also { apply(pending, removed) }
                    else -> editor
                }
            } as SharedPreferences.Editor
            return editor
        }

        private fun apply(pending: Map<String, Any?>, removed: Set<String>) {
            removed.forEach(values::remove)
            values.putAll(pending)
        }
    }
}
