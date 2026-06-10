package com.forgeandfable.domain.player

sealed interface SleepTimerPreset {
    data object Off : SleepTimerPreset
    data class FixedDuration(val minutes: Int) : SleepTimerPreset
    data object EndOfChapter : SleepTimerPreset
}
