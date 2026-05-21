package com.forgeandfable.domain.player

object PlaybackSpeedResolver {

    fun settingsSpeed(speed: Float): Float =
        PlaybackUx.closestSpeed(speed)

    fun activeItemSpeed(
        itemOverrideSpeed: Float?,
        globalDefaultSpeed: Float,
    ): Float =
        PlaybackUx.closestSpeed(itemOverrideSpeed ?: globalDefaultSpeed)
}
