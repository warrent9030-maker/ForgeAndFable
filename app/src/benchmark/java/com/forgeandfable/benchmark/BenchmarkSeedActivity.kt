package com.forgeandfable.benchmark

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import com.forgeandfable.MainActivity
import com.forgeandfable.data.local.AppDatabase
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import kotlinx.coroutines.runBlocking
import java.io.File
import android.os.Trace
import android.widget.TextView
import com.forgeandfable.data.local.entity.ScraperConfigEntity
import com.forgeandfable.domain.model.ScraperSourceType
import com.forgeandfable.domain.scraper.ScraperEngine
import com.forgeandfable.ui.screens.detail.SourceSearchCoordinator
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody

@EntryPoint
@InstallIn(SingletonComponent::class)
interface BenchmarkDatabaseEntryPoint { fun database(): AppDatabase }

/** Seeds only the benchmark application id, then hands control to the real UI. */
class BenchmarkSeedActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        check(applicationContext.packageName == "com.forgeandfable.benchmark")
        if (intent.getBooleanExtra("sourceFixture", false)) {
            Trace.beginSection("ForgeSourceFixture")
            try { runBlocking { sourceFixture() } } finally { Trace.endSection() }
            setContentView(TextView(this).apply { text = "Source fixture complete" })
            return
        }
        val db = EntryPointAccessors.fromApplication(application, BenchmarkDatabaseEntryPoint::class.java).database()
        runBlocking { seed(db) }
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        finish()
    }

    private suspend fun sourceFixture() {
        val rows = (0 until 120).joinToString(",") {
            """{"title":"Benchmark Book","author":"Fixture Author","url":"https://fixture.example/$it.m4b","format":"m4b"}"""
        }
        var requests = 0
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            requests++
            val body = if (requests == 1) """{"results":[]}""" else """{"results":[$rows]}"""
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(body.toResponseBody("application/json".toMediaType())).build()
        }.build()
        val config = ScraperConfigEntity(name = "Benchmark fixture", sourceType = ScraperSourceType.PASTED_JSON,
            configJson = """{"name":"Benchmark fixture","baseUrl":"https://fixture.example","endpoints":{"search":{"path":"/search","params":{"q":"{query}"},"responseMapping":{"itemsPath":"$.results","titlePath":"$.title","authorPath":"$.author","mediaUrlPath":"$.url","formatPath":"$.format"}}}}""")
        val result = SourceSearchCoordinator(ScraperEngine(client)).search(config, "Benchmark Book", "Many Contributors", MediaType.AUDIOBOOK)
        check(result?.getOrThrow()?.usedFallback == true && result.getOrThrow().items.size == 120 && requests == 2)
    }

    private suspend fun seed(db: AppDatabase) {
        val dao = db.libraryItemDao()
        if (dao.getAllSync().size >= FIXTURE_SIZE) return
        val wav = File(filesDir, "benchmark-fixture.wav").also { if (!it.exists()) it.writeBytes(TINY_WAV) }
        dao.insertAll((0 until FIXTURE_SIZE).map { index ->
            LibraryItemEntity(
                title = "Benchmark Book %03d".format(index),
                author = "Benchmark Author ${index % 20}",
                mediaType = MediaType.AUDIOBOOK,
                format = MediaFormat.MP3,
                source = ContentSource.LOCAL,
                sourceId = "benchmark-$index",
                // Stable ordering keeps the playable row visible on every run.
                addedAt = (FIXTURE_SIZE - index).toLong(),
                localFilePath = if (index == 0) wav.absolutePath else null,
                downloadStatus = if (index == 0) DownloadStatus.DOWNLOADED else DownloadStatus.NONE,
            )
        })
    }

    private companion object {
        const val FIXTURE_SIZE = 500
        // RIFF/WAVE PCM mono silence, 8 kHz, 16-bit, thirty seconds.
        val TINY_WAV = ByteArray(480044).apply {
            fun putIntAt(offset: Int, value: Int) { for (i in 0..3) this[offset + i] = (value ushr (i * 8)).toByte() }
            fun putShortAt(offset: Int, value: Int) { this[offset] = value.toByte(); this[offset + 1] = (value ushr 8).toByte() }
            "RIFF".forEachIndexed { i, c -> this[i] = c.code.toByte() }
            "WAVEfmt ".forEachIndexed { i, c -> this[8 + i] = c.code.toByte() }
            putIntAt(4, size - 8); putIntAt(16, 16); putShortAt(20, 1); putShortAt(22, 1)
            putIntAt(24, 8000); putIntAt(28, 16000); putShortAt(32, 2); putShortAt(34, 16)
            "data".forEachIndexed { i, c -> this[36 + i] = c.code.toByte() }; putIntAt(40, size - 44)
        }
    }
}
