package com.forgeandfable.benchmark

import android.content.Intent
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.TraceSectionMetric
import androidx.benchmark.macro.ExperimentalMetricApi
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.Assert.assertTrue
import android.os.Bundle
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry

private const val TARGET_PACKAGE = "com.forgeandfable.benchmark"
private fun measuredCompilation(): CompilationMode =
    if (InstrumentationRegistry.getArguments().getString("forgeCompilation") == "profile")
        CompilationMode.Partial(baselineProfileMode = BaselineProfileMode.Require)
    else CompilationMode.None()
private fun seedIntent() = Intent().setClassName(TARGET_PACKAGE, "$TARGET_PACKAGE.BenchmarkSeedActivity")

private fun MacrobenchmarkScope.waitForFreshPlaying(playing: Boolean): Boolean {
    val deadline = SystemClock.elapsedRealtime() + 10_000
    do {
        // Repeated profile collection can retain an obsolete Compose node even
        // while rendered playback advances. Refresh the platform cache each poll.
        if (android.os.Build.VERSION.SDK_INT >= 34) {
            InstrumentationRegistry.getInstrumentation().uiAutomation.clearCache()
        }
        val reached = if (playing) device.hasObject(By.desc("Pause"))
            else !device.hasObject(By.desc("Stop and close player"))
        if (reached) return true
        SystemClock.sleep(100)
    } while (SystemClock.elapsedRealtime() < deadline)
    return false
}

private fun MacrobenchmarkScope.seed() {
    if (android.os.Build.VERSION.SDK_INT >= 33) {
        device.executeShellCommand("pm grant $TARGET_PACKAGE android.permission.POST_NOTIFICATIONS")
    }
    startActivityAndWait(seedIntent())
    assertTrue("Fixture did not launch Home", device.wait(Until.hasObject(By.text("Home")), 10_000))
}

private fun MacrobenchmarkScope.sourceSearch() {
    startActivityAndWait(seedIntent().putExtra("sourceFixture", true))
    assertTrue("Source fixture failed", device.wait(Until.hasObject(By.text("Source fixture complete")), 10_000))
}

private fun MacrobenchmarkScope.library() {
    device.wait(Until.findObject(By.text("Library")), 5_000)?.click() ?: error("Library tab missing")
    assertTrue("Seeded library is empty", device.wait(Until.hasObject(By.textContains("Benchmark Book")), 10_000))
}

private fun MacrobenchmarkScope.scrollLibrary() {
    library()
    val width = device.displayWidth
    val height = device.displayHeight
    repeat(3) { device.swipe(width / 2, height * 3 / 4, width / 2, height / 3, 20) }
}

private fun MacrobenchmarkScope.playLocal() {
    library()
    device.waitForIdle()
    var opened = false
    for (attempt in 0 until 3) {
        try {
            device.wait(Until.findObject(By.desc("Benchmark Book 000")), 10_000)?.click()
                ?: error("Playable fixture missing")
            opened = true
            break
        } catch (stale: androidx.test.uiautomator.StaleObjectException) {
            if (attempt == 2) throw stale
            device.waitForIdle()
        }
    }
    check(opened)
    val play = device.wait(Until.findObject(By.text(java.util.regex.Pattern.compile("Play|Resume.*|Play again"))), 10_000)
        ?: device.wait(Until.findObject(By.desc("Play audiobook")), 5_000)
        ?: error("Play action missing")
    val started = SystemClock.elapsedRealtime()
    play.click()
    assertTrue("Playback did not start", waitForFreshPlaying(true))
    InstrumentationRegistry.getInstrumentation().sendStatus(0, Bundle().apply {
        putString("stream", "FIXTURE Play-to-playing UI observation: ${SystemClock.elapsedRealtime() - started} ms\n")
    })
    device.wait(Until.findObject(By.desc("Stop and close player")), 5_000)?.click()
        ?: error("Playback stop action missing")
    assertTrue("Playback did not stop", waitForFreshPlaying(false))
}

@RunWith(AndroidJUnit4::class)
class ForgeAndFableStartupBenchmark {
    @get:Rule val benchmarkRule = MacrobenchmarkRule()

    @Test fun warmStartup() = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(StartupTimingMetric()), iterations = 5,
        startupMode = StartupMode.WARM, compilationMode = measuredCompilation(),
        setupBlock = { seed(); pressHome() },
    ) { startActivityAndWait() }

    @OptIn(ExperimentalMetricApi::class)
    @Test fun sourceSearchFixture() = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(TraceSectionMetric("ForgeSourceFixture", TraceSectionMetric.Mode.First)),
        iterations = 5, compilationMode = measuredCompilation(),
        setupBlock = { pressHome() },
    ) { sourceSearch() }

    @Test
    fun coldStartup() = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(StartupTimingMetric()),
        iterations = 5,
        startupMode = StartupMode.COLD,
        compilationMode = measuredCompilation(),
        setupBlock = { seed(); pressHome(); killProcess() },
    ) {
        startActivityAndWait()
        assertTrue(device.wait(Until.hasObject(By.text("Home")), 5_000))
    }

    @Test
    fun homeScrollFixture() = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        iterations = 5,
        startupMode = StartupMode.WARM,
        compilationMode = measuredCompilation(),
        setupBlock = { seed() },
    ) {
        scrollLibrary()
    }

    @Test
    fun libraryScrollAndLocalPlaybackJourney() = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        iterations = 5,
        startupMode = StartupMode.WARM,
        compilationMode = measuredCompilation(),
        setupBlock = { seed() },
    ) {
        playLocal()
    }
}

@RunWith(AndroidJUnit4::class)
class ForgeAndFableBaselineProfile {
    @get:Rule val profileRule = BaselineProfileRule()

    @Test
    fun criticalJourneys() = profileRule.collect(TARGET_PACKAGE) {
        pressHome()
        seed()
        playLocal()
        seed()
        scrollLibrary()
        sourceSearch()
    }
}
