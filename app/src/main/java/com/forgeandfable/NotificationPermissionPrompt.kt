package com.forgeandfable

/**
 * When to ask for POST_NOTIFICATIONS: the first time playback or a download
 * starts, since the player and download notifications are what it is for, not
 * on launch with no context (lens ux-2026-10-27-3). One instance lives for the
 * process, so it asks at most once and a rotation or density change never asks
 * again. Playback and downloads work either way.
 */
internal class NotificationPermissionPrompt {
    enum class Step { NONE, REQUEST, EXPLAIN_FIRST }

    private var asked = false

    /**
     * [declinedBefore] is Android's shouldShowRequestPermissionRationale: the
     * user said no once, so say why before the system dialog comes back.
     */
    fun onWorkStarted(sdkInt: Int, granted: Boolean, declinedBefore: Boolean): Step {
        if (sdkInt < TIRAMISU || granted || asked) return Step.NONE
        asked = true
        return if (declinedBefore) Step.EXPLAIN_FIRST else Step.REQUEST
    }

    private companion object {
        /** Android 13, where POST_NOTIFICATIONS became a runtime permission. */
        const val TIRAMISU = 33
    }
}
