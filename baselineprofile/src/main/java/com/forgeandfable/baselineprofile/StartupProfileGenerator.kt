package com.forgeandfable.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Generates the app's baseline profile.
 *
 * What this run is worth on an emulator: the profile records *which methods
 * executed*, not how fast they executed, so a software-rendered emulator that
 * cannot produce a meaningful frame time still produces a valid method set. No
 * timing may be read out of this lane.
 *
 * The target is the `benchmark` variant, which is the release build type signed
 * with the debug key, so ART profiles the same dex and R8 the same rules as a
 * shipped build.
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class StartupProfileGenerator {

    @get:Rule
    val baselineProfileRule = BaselineProfileRule()

    @Test
    fun startupThenLibrary() = baselineProfileRule.collect(packageName = "com.forgeandfable") {
        pressHome()
        // Cold start: ForgeAndFableApp.onCreate, the Hilt graph, the ExoPlayer
        // construction and Home's own composition.
        startActivityAndWait()
        device.wait(Until.hasObject(By.text("Library")), LAUNCH_TIMEOUT_MS)

        // The bottom bar labels the destination and sets the same string as the
        // icon's content description, so either locator finds it. Devices wide
        // enough for the rail use the same labels.
        val library = device.findObject(By.desc("Library")) ?: device.findObject(By.text("Library"))
            ?: error("The Library destination was not on screen; the shell did not reach the bottom bar.")
        library.click()
        device.wait(Until.hasObject(By.text("Library")), LAUNCH_TIMEOUT_MS)
        device.waitForIdle()

        // A session on this screen touches the grid, the cover requests and the
        // series shelving, which is the largest app-owned block after startup. A
        // plain swipe down the middle is used rather than a scrollable-node
        // lookup, which Compose does not always expose.
        repeat(2) {
            val middleX = device.displayWidth / 2
            device.swipe(
                middleX,
                (device.displayHeight * 0.75f).toInt(),
                middleX,
                (device.displayHeight * 0.30f).toInt(),
                20,
            )
            device.waitForIdle()
        }
    }

    private companion object {
        const val LAUNCH_TIMEOUT_MS = 20_000L
    }
}
