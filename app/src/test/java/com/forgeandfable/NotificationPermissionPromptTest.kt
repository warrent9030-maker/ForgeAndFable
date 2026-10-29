package com.forgeandfable

import com.forgeandfable.NotificationPermissionPrompt.Step
import org.junit.Assert.assertEquals
import org.junit.Test

/** Lens ux-2026-10-27-3: ask in context, once, never on launch or rotation. */
class NotificationPermissionPromptTest {
    @Test
    fun firstPlaybackOrDownloadAsksOnceAndNeverAgainThisProcess() {
        val prompt = NotificationPermissionPrompt()

        assertEquals(Step.REQUEST, prompt.onWorkStarted(sdkInt = 34, granted = false, declinedBefore = false))
        // Playing again, a second download, or the activity recreated by a rotation.
        assertEquals(Step.NONE, prompt.onWorkStarted(sdkInt = 34, granted = false, declinedBefore = true))
        assertEquals(Step.NONE, prompt.onWorkStarted(sdkInt = 34, granted = false, declinedBefore = false))
    }

    @Test
    fun aUserWhoDeclinedBeforeIsToldWhyFirst() {
        assertEquals(
            Step.EXPLAIN_FIRST,
            NotificationPermissionPrompt().onWorkStarted(sdkInt = 33, granted = false, declinedBefore = true),
        )
    }

    @Test
    fun grantedOrOlderAndroidNeverAsks() {
        assertEquals(Step.NONE, NotificationPermissionPrompt().onWorkStarted(sdkInt = 34, granted = true, declinedBefore = false))
        assertEquals(Step.NONE, NotificationPermissionPrompt().onWorkStarted(sdkInt = 32, granted = false, declinedBefore = false))
    }
}
