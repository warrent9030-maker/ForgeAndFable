package com.forgeandfable.data.remote

import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.forgeandfable.ForgeAndFableApp
import com.forgeandfable.data.remote.auth.EncryptedScraperSecretStore
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.scraper.ScraperEngine
import com.forgeandfable.ui.screens.detail.SourceSearchCoordinator
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

/** Opt-in source diagnosis. Emits counts only, never configs, credentials or result URLs. */
class ForgeSourceLiveDiagnosticTest {
    @Test fun multiContributorSearchRecoversUsableTitleMatches() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("forgeLiveSource") == "true")
        val app = ApplicationProvider.getApplicationContext<ForgeAndFableApp>()
        val config = app.scraperConfigRepository.observeActive().first()
            .first { it.name.startsWith("Forge & Fable Best Search") }
        val engine = ScraperEngine(
            OkHttpClient.Builder().connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS).build(),
            secretStore = EncryptedScraperSecretStore(app),
        )
        val started = System.nanoTime()
        val result = SourceSearchCoordinator(engine).search(
            config, "DUNE",
            "Brian Herbert, Kevin J. Anderson, Frank Herbert, Raúl Allén, Patricia Martín, Bill Sienkiewicz",
            MediaType.AUDIOBOOK,
        )
        assertTrue("Live source search timed out or failed; sensitive details omitted", result?.isSuccess == true)
        val outcome = result!!.getOrThrow()
        val usable = outcome.items.count { it.mediaType == MediaType.AUDIOBOOK && !it.remoteUrl.isNullOrBlank() }
        assertTrue("No usable audiobook candidates returned", usable > 0)
        InstrumentationRegistry.getInstrumentation().sendStatus(0, Bundle().apply {
            putString("stream", "SOURCE FALLBACK QA: broader=${outcome.usedFallback}, usableAudio=$usable, ms=${(System.nanoTime() - started) / 1_000_000}\n")
        })
    }

    @Test fun compareSearchQueries() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("forgeLiveSource") == "true")
        val app = ApplicationProvider.getApplicationContext<ForgeAndFableApp>()
        val config = app.scraperConfigRepository.observeActive().first()
            .first { it.name.startsWith("Forge & Fable Best Search") }
        val engine = ScraperEngine(
            OkHttpClient.Builder().connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS).build(),
            secretStore = EncryptedScraperSecretStore(app),
        )
        val queries = linkedMapOf(
            "connection-test" to "test",
            "dune-title-only" to "Dune",
            "dune-author" to "Dune Frank Herbert",
            "dune-first-contributor" to "DUNE Brian Herbert",
            "dune-six-contributors" to "DUNE Brian Herbert, Kevin J. Anderson, Frank Herbert, Raúl Allén, Patricia Martín, Bill Sienkiewicz",
            "alice-author" to "Alice's Adventures in Wonderland Lewis Carroll",
        )
        var successful = 0
        for ((label, query) in queries) {
            val started = System.nanoTime()
            val result = withTimeoutOrNull(15_000L) { engine.search(config, query) }
            val millis = (System.nanoTime() - started) / 1_000_000
            val summary = result?.fold(
                onSuccess = { items ->
                    successful++
                    "$label: total=${items.size}, audio=${items.count { it.mediaType == MediaType.AUDIOBOOK }}, ebooks=${items.count { it.mediaType == MediaType.EBOOK }}, usableLinks=${items.count { !it.remoteUrl.isNullOrBlank() }}, ms=$millis"
                },
                onFailure = { "$label: failed=${it.javaClass.simpleName}, ms=$millis (details omitted)" },
            ) ?: "$label: app search timeout, ms=$millis"
            InstrumentationRegistry.getInstrumentation().sendStatus(0, Bundle().apply {
                putString("stream", "SOURCE QA: $summary\n")
            })
        }
        assertTrue("No source requests succeeded; sensitive details omitted", successful > 0)
    }
}
