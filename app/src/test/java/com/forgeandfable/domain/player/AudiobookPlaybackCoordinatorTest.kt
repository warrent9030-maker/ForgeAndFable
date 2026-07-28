package com.forgeandfable.domain.player

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.local.entity.ProgressEntity
import com.forgeandfable.data.local.entity.UserSettingsEntity
import com.forgeandfable.data.repository.DebridAudioPart
import com.forgeandfable.data.repository.DebridAudioParts
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class AudiobookPlaybackCoordinatorTest {
    @Test
    fun `missing settings safely use stream first`() = runTest {
        val source = item(id = 1, sourceId = "remote")
        val resolver = RecordingResolver(mapOf("remote" to playable("https://audio/book.m4b")))
        val player = RecordingPlayer()
        val coordinator = coordinator(settings = null, resolver = resolver, player = player)

        assertEquals(AudiobookPlaybackResult.Started, coordinator.playDefault(source))
        assertEquals(listOf("remote"), resolver.resolvedIds)
        assertEquals(listOf("https://audio/book.m4b"), player.calls.single().urls)
    }

    @Test
    fun `global download first setting returns download required without resolving`() = runTest {
        val source = item(id = 3, sourceId = "remote")
        val resolver = RecordingResolver(mapOf("remote" to playable("https://audio/book.m4b")))
        val coordinator = coordinator(
            settings = UserSettingsEntity(
                audiobookDeliveryPreference = AudiobookDeliveryPreference.DOWNLOAD_FIRST.storageValue,
            ),
            resolver = resolver,
        )

        assertEquals(AudiobookPlaybackResult.DownloadRequired(source), coordinator.playDefault(source))
        assertEquals(emptyList<String>(), resolver.resolvedIds)
    }

    @Test
    fun `per book download first override wins over global stream first`() = runTest {
        val source = item(id = 2, sourceId = "remote").copy(
            audiobookDeliveryOverride = AudiobookDeliveryPreference.DOWNLOAD_FIRST.storageValue,
        )
        val resolver = RecordingResolver(mapOf("remote" to playable("https://audio/book.m4b")))
        val coordinator = coordinator(
            settings = UserSettingsEntity(
                audiobookDeliveryPreference = AudiobookDeliveryPreference.STREAM_FIRST.storageValue,
            ),
            resolver = resolver,
        )

        assertEquals(AudiobookPlaybackResult.DownloadRequired(source), coordinator.playDefault(source))
        assertEquals(emptyList<String>(), resolver.resolvedIds)
    }

    @Test
    fun `stream first attempts ranked candidates in supplied order until one is eligible`() = runTest {
        val target = item(id = 10, sourceId = "target")
        val first = item(id = 11, sourceId = "rank-1")
        val second = item(id = 12, sourceId = "rank-2")
        val resolver = RecordingResolver(
            mapOf(
                "rank-1" to AudiobookStreamResult.NoPlayableAudio,
                "rank-2" to playable("https://audio/rank-2.m4b"),
            ),
        )
        val player = RecordingPlayer()
        val coordinator = coordinator(resolver = resolver, player = player)

        assertEquals(AudiobookPlaybackResult.Started, coordinator.playDefault(target, listOf(first, second)))
        assertEquals(listOf("rank-1", "rank-2"), resolver.resolvedIds)
        assertEquals(listOf("https://audio/rank-2.m4b"), player.calls.single().urls)
        assertEquals(target.id, player.calls.single().libraryItemId)
    }

    @Test
    fun `play exact resolves exactly the supplied alternate once`() = runTest {
        val alternate = item(id = 22, sourceId = "exact")
        val resolver = RecordingResolver(mapOf("exact" to playable("https://audio/exact.m4b")))
        val coordinator = coordinator(resolver = resolver)

        assertEquals(AudiobookPlaybackResult.Started, coordinator.playExact(alternate))
        assertEquals(listOf("exact"), resolver.resolvedIds)
    }

    @Test
    fun `stream failure returns typed failure and never starts playback`() = runTest {
        val source = item(id = 30, sourceId = "failed")
        val failure = AudiobookStreamResult.ProviderUnavailable("TorBox")
        val resolver = RecordingResolver(mapOf("failed" to failure))
        val player = RecordingPlayer()
        val coordinator = coordinator(resolver = resolver, player = player)

        assertEquals(AudiobookPlaybackResult.Failed(failure), coordinator.playExact(source))
        assertEquals(emptyList<PlaybackCall>(), player.calls)
    }

    @Test
    fun `download first local playback preserves multipart order durations and progress`() = runTest {
        val paths = listOf("/books/part-01.mp3", "/books/part-02.mp3")
        val durations = listOf(60_000L, 90_000L)
        val source = item(id = 40, sourceId = "local").copy(
            localPartPaths = DebridAudioParts.encodeLocalPaths(paths),
            localPartDurationsMs = DebridAudioParts.encodeLocalDurations(durations),
            audiobookDeliveryOverride = AudiobookDeliveryPreference.DOWNLOAD_FIRST.storageValue,
        )
        val player = RecordingPlayer()
        val coordinator = coordinator(
            progress = ProgressEntity(libraryItemId = source.id, positionMs = 75_000L),
            player = player,
            localPathExists = { it in paths },
        )

        assertEquals(AudiobookPlaybackResult.Started, coordinator.playDefault(source))
        assertEquals(paths, player.calls.single().urls)
        assertEquals(durations, player.calls.single().partDurationsMs)
        assertEquals(75_000L, player.calls.single().seekToMs)
        assertEquals(source.id, player.calls.single().libraryItemId)
    }

    @Test
    fun `download first uses aligned local paths retained in provider part metadata`() = runTest {
        val paths = listOf("/books/provider-01.mp3", "/books/provider-02.mp3")
        val durations = listOf(30_000L, 40_000L)
        val source = item(id = 45, sourceId = "provider-local").copy(
            torBoxAudioParts = DebridAudioParts.encode(
                listOf(
                    DebridAudioPart(1, "Part 1", path = "01.mp3", localPath = paths[0]),
                    DebridAudioPart(2, "Part 2", path = "02.mp3", localPath = paths[1]),
                ),
            ),
            localPartDurationsMs = DebridAudioParts.encodeLocalDurations(durations),
            audiobookDeliveryOverride = AudiobookDeliveryPreference.DOWNLOAD_FIRST.storageValue,
        )
        val player = RecordingPlayer()
        val coordinator = coordinator(player = player, localPathExists = { it in paths })

        assertEquals(AudiobookPlaybackResult.Started, coordinator.playDefault(source))
        assertEquals(paths, player.calls.single().urls)
        assertEquals(durations, player.calls.single().partDurationsMs)
    }

    @Test
    fun `remote multipart playback preserves resolver alignment and target progress`() = runTest {
        val target = item(id = 50, sourceId = "target")
        val candidate = item(id = 51, sourceId = "multipart")
        val resolved = AudiobookStreamResult.Playable(
            urls = listOf("https://audio/1.mp3", "https://audio/2.mp3"),
            stablePartIds = listOf("file-1", "file-2"),
            partDurationsMs = listOf(10_000L, 20_000L),
            refreshDescriptor = null,
        )
        val player = RecordingPlayer()
        val coordinator = coordinator(
            resolver = RecordingResolver(mapOf("multipart" to resolved)),
            progress = ProgressEntity(libraryItemId = target.id, positionMs = 12_000L),
            player = player,
        )

        assertEquals(AudiobookPlaybackResult.Started, coordinator.playDefault(target, listOf(candidate)))
        assertEquals(resolved.urls, player.calls.single().urls)
        assertEquals(resolved.partDurationsMs, player.calls.single().partDurationsMs)
        assertEquals(12_000L, player.calls.single().seekToMs)
    }

    private fun coordinator(
        settings: UserSettingsEntity? = UserSettingsEntity(),
        resolver: AudiobookStreamResolver = RecordingResolver(emptyMap()),
        progress: ProgressEntity? = null,
        player: RecordingPlayer = RecordingPlayer(),
        localPathExists: (String) -> Boolean = { false },
    ) = AudiobookPlaybackCoordinator(
        streamResolver = resolver,
        settingsReader = { settings },
        progressReader = { progress },
        playbackStarter = player::start,
        localPathExists = localPathExists,
    )

    private class RecordingResolver(
        private val results: Map<String, AudiobookStreamResult>,
    ) : AudiobookStreamResolver {
        val resolvedIds = mutableListOf<String>()

        override suspend fun resolve(source: LibraryItemEntity): AudiobookStreamResult {
            resolvedIds += source.sourceId
            return results.getValue(source.sourceId)
        }

        override suspend fun refresh(descriptor: StreamRefreshDescriptor): AudiobookStreamResult =
            error("Refresh is outside coordinator selection")
    }

    private class RecordingPlayer {
        val calls = mutableListOf<PlaybackCall>()
        suspend fun start(call: PlaybackCall) {
            calls += call
        }
    }

    private fun playable(url: String) = AudiobookStreamResult.Playable(
        urls = listOf(url),
        stablePartIds = listOf("part"),
        partDurationsMs = listOf(0L),
        refreshDescriptor = null,
    )

    private fun item(id: Long, sourceId: String) = LibraryItemEntity(
        id = id,
        title = "Book $id",
        author = "Author",
        coverUrl = "https://covers/$id.jpg",
        mediaType = MediaType.AUDIOBOOK,
        format = MediaFormat.M4B,
        source = ContentSource.CUSTOM_SCRAPER,
        sourceId = sourceId,
    )
}
