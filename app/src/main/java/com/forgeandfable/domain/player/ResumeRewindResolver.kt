package com.forgeandfable.domain.player

object ResumeRewindResolver {
    val allowedSeconds = listOf(0, 10, 15, 20, 30)

    fun settingsSeconds(seconds: Int): Int =
        allowedSeconds.firstOrNull { it == seconds } ?: DEFAULT_SECONDS

    fun label(seconds: Int): String =
        if (settingsSeconds(seconds) == 0) "Off" else "${settingsSeconds(seconds)}s"

    const val DEFAULT_SECONDS = 10
}
