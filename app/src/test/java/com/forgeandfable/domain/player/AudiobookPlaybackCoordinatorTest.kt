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
    fun `linked ebook progress is forwarded when audio duration is unknown`() = runTest {
        val player = RecordingPlayer()
        val coordinator = coordinator(
            resolver = RecordingResolver(mapOf("remote" to playable("https://audio/book.m4b"))),
            player = player,
            progress = ProgressEntity(libraryItemId = 1, progress = 0.25, positionMs = 0, mirroredFromItemId = 2),
        )
        coordinator.playDefault(item(id = 1, sourceId = "remote"))
        assertEquals(0.25, player.calls.single().seekToFraction!!, 0.0)
    }

    @Test
    fun `ordinary audiobook resume retains its exact saved position`() = runTest {
        val player = RecordingPlayer()
        val coordinator = coordinator(
            resolver = RecordingResolver(mapOf("remote" to playable("https://audio/book.m4b"))),
            player = player,
            progress = ProgressEntity(libraryItemId = 1, progress = 0.25, positionMs = 12345),
        )
        coordinator.playDefault(item(id = 1, sourceId = "remote"))
        assertEquals(null, player.calls.single().seekToFraction)
        assertEquals(12345L, player.calls.single().seekToMs)
    }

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
    fun `unknown per book override inherits global download first`() = runTest {
        val source = item(id = 4, sourceId = "remote").copy(audiobookDeliveryOverride = "FUTURE_VALUE")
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
    fun `per book stream first override wins over global download first`() = runTest {
        val source = item(id = 5, sourceId = "remote").copy(
            audiobookDeliveryOverride = AudiobookDeliveryPreference.STREAM_FIRST.storageValue,
        )
        val resolver = RecordingResolver(mapOf("remote" to playable("https://audio/book.m4b")))
        val coordinator = coordinator(
            settings = UserSettingsEntity(
                audiobookDeliveryPreference = AudiobookDeliveryPreference.DOWNLOAD_FIRST.storageValue,
            ),
            resolver = resolver,
        )

        assertEquals(AudiobookPlaybackResult.Started, coordinator.playDefault(source))
        assertEquals(listOf("remote"), resolver.resolvedIds)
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
    fun `play exact forwards refresh descriptor`() = runTest {
        val alternate = item(id = 22, sourceId = "exact")
        val descriptor = StreamRefreshDescriptor(
            sourceType = StreamRefreshDescriptor.SourceType.REAL_DEBRID,
            itemId = "torrent-22",
            fileIds = listOf("file-22"),
        )
        val resolved = AudiobookStreamResult.Playable(
            urls = listOf("https://audio/exact.m4b"),
            stablePartIds = descriptor.fileIds,
            partDurationsMs = listOf(22_000L),
            refreshDescriptor = descriptor,
        )
        val player = RecordingPlayer()
        val resolver = RecordingResolver(mapOf("exact" to resolved))
        val coordinator = coordinator(resolver = resolver, player = player)

        assertEquals(AudiobookPlaybackResult.Started, coordinator.playExact(alternate))
        assertEquals(listOf("exact"), resolver.resolvedIds)
        assertEquals(descriptor, player.calls.single().refreshDescriptor)
    }

    @Test
    fun `initialize explicitly attaches resolver refresh handler`() = runTest {
        val descriptor = StreamRefreshDescriptor(
            sourceType = StreamRefreshDescriptor.SourceType.REAL_DEBRID,
            itemId = "torrent-init",
        )
        val refreshed = playable("https://audio/refreshed.m4b")
        val resolver = RecordingResolver(emptyMap(), refreshed)
        var attached: (suspend (StreamRefreshDescriptor) -> AudiobookStreamResult)? = null
        val coordinator = coordinator(
            resolver = resolver,
            refreshHandlerAttacher = { attached = it },
        )

        assertEquals(null, attached)
        coordinator.initialize()
        assertEquals(refreshed, attached!!.invoke(descriptor))
        assertEquals(listOf(descriptor), resolver.refreshedDescriptors)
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
    fun `finished book starts again from the beginning instead of resuming at its end`() = runTest {
        val path = "/books/finished.m4b"
        val source = item(id = 41, sourceId = "local").copy(
            localFilePath = path,
            audiobookDeliveryOverride = AudiobookDeliveryPreference.DOWNLOAD_FIRST.storageValue,
        )
        val player = RecordingPlayer()
        val coordinator = coordinator(
            progress = ProgressEntity(
                libraryItemId = source.id,
                progress = 1.0,
                positionMs = 3_600_000L,
                isCompleted = true,
            ),
            player = player,
            localPathExists = { it == path },
        )

        assertEquals(AudiobookPlaybackResult.Started, coordinator.playDefault(source))
        assertEquals(0L, player.calls.single().seekToMs)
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
        val refreshDescriptor = StreamRefreshDescriptor(
            sourceType = StreamRefreshDescriptor.SourceType.REAL_DEBRID,
            itemId = "torrent-50",
            fileIds = listOf("file-1", "file-2"),
        )
        val resolved = AudiobookStreamResult.Playable(
            urls = listOf("https://audio/1.mp3", "https://audio/2.mp3"),
            stablePartIds = listOf("file-1", "file-2"),
            partDurationsMs = listOf(10_000L, 20_000L),
            refreshDescriptor = refreshDescriptor,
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
        assertEquals(refreshDescriptor, player.calls.single().refreshDescriptor)
    }

    @Test
    fun `remote playback preserves named chapter metadata`() = runTest {
        val target = item(id = 55, sourceId = "target")
        val candidate = item(id = 56, sourceId = "remote")
        val player = RecordingPlayer()
        val coordinator = coordinator(
            resolver = RecordingResolver(mapOf("remote" to playable("https://audio/book.m4b"))),
            player = player,
        )

        val chapters = listOf(
            PlayerChapter("Opening", 0L, 10_000L),
            PlayerChapter("Finale", 10_000L),
        )
        assertEquals(
            AudiobookPlaybackResult.Started,
            coordinator.playDefault(target, listOf(candidate), chapterTitles = chapters),
        )
        assertEquals(chapters, player.calls.single().chapterTitles)
    }

    @Test
    fun `exact playback preserves named chapter metadata`() = runTest {
        val source = item(id = 57, sourceId = "exact")
        val player = RecordingPlayer()
        val coordinator = coordinator(
            resolver = RecordingResolver(mapOf("exact" to playable("https://audio/exact.m4b"))),
            player = player,
        )

        val chapters = listOf(PlayerChapter("Named chapter", 0L, 12_000L))
        assertEquals(
            AudiobookPlaybackResult.Started,
            coordinator.playExact(source, chapterTitles = chapters),
        )
        assertEquals(chapters, player.calls.single().chapterTitles)
    }

    @Test
    fun `unsupported source continues to next ranked candidate`() = runTest {
        assertRankedContinuation(AudiobookStreamResult.UnsupportedSource)
    }

    @Test
    fun `no playable audio continues to next ranked candidate`() = runTest {
        assertRankedContinuation(AudiobookStreamResult.NoPlayableAudio)
    }

    @Test
    fun `provider unavailable continues to lower ranked playable candidate`() = runTest {
        val failure = AudiobookStreamResult.ProviderUnavailable("TorBox")
        val resolver = RecordingResolver(
            mapOf("rank-1" to failure, "rank-2" to playable("https://audio/rank-2.m4b")),
        )
        val player = RecordingPlayer()
        val coordinator = coordinator(resolver = resolver, player = player)

        assertEquals(AudiobookPlaybackResult.Started, coordinator.playDefault(item(90, "target"), listOf(item(91, "rank-1"), item(92, "rank-2"))))
        assertEquals(listOf("rank-1", "rank-2"), resolver.resolvedIds)
        assertEquals(listOf("https://audio/rank-2.m4b"), player.calls.single().urls)
    }

    @Test
    fun `resolution failed continues to lower ranked playable candidate`() = runTest {
        val failure = AudiobookStreamResult.ResolutionFailed("Try again")
        val resolver = RecordingResolver(
            mapOf("rank-1" to failure, "rank-2" to playable("https://audio/rank-2.m4b")),
        )
        val player = RecordingPlayer()
        val coordinator = coordinator(resolver = resolver, player = player)

        assertEquals(AudiobookPlaybackResult.Started, coordinator.playDefault(item(93, "target"), listOf(item(94, "rank-1"), item(95, "rank-2"))))
        assertEquals(listOf("rank-1", "rank-2"), resolver.resolvedIds)
        assertEquals(listOf("https://audio/rank-2.m4b"), player.calls.single().urls)
    }

    @Test
    fun `all ranked failures preserve final actionable failure`() = runTest {
        val first = AudiobookStreamResult.ProviderUnavailable("TorBox")
        val final = AudiobookStreamResult.ResolutionFailed("Try again")
        val resolver = RecordingResolver(mapOf("rank-1" to first, "rank-2" to final))
        val coordinator = coordinator(resolver = resolver)

        assertEquals(AudiobookPreparationResult.Failed(final), coordinator.prepareDefault(item(96, "target"), listOf(item(97, "rank-1"), item(98, "rank-2"))))
        assertEquals(listOf("rank-1", "rank-2"), resolver.resolvedIds)
    }

    @Test
    fun `stream first plays a downloaded copy without resolving any remote candidate`() = runTest {
        val failure = AudiobookStreamResult.ProviderUnavailable("TorBox")
        val localPath = "/target/local.m4b"
        val target = item(99, "target").copy(localFilePath = localPath)
        val resolver = RecordingResolver(mapOf("rank-1" to failure, "rank-2" to AudiobookStreamResult.NoPlayableAudio))
        val player = RecordingPlayer()
        val coordinator = coordinator(resolver = resolver, player = player, localPathExists = { it == localPath })

        assertEquals(AudiobookPlaybackResult.Started, coordinator.playDefault(target, listOf(item(100, "rank-1"), item(101, "rank-2"))))
        assertEquals(emptyList<String>(), resolver.resolvedIds)
        assertEquals(listOf(localPath), player.calls.single().urls)
    }

    @Test
    fun `all ranked failures preserve final actionable failure when no local fallback`() = runTest {
        val failure = AudiobookStreamResult.ResolutionFailed("Try again")
        val resolver = RecordingResolver(mapOf("rank-1" to AudiobookStreamResult.ProviderUnavailable("TorBox"), "rank-2" to failure))
        val coordinator = coordinator(resolver = resolver)
        assertEquals(AudiobookPlaybackResult.Failed(failure), coordinator.playDefault(item(102, "target"), listOf(item(103, "rank-1"), item(104, "rank-2"))))
    }

    @Test
    fun `stream first local playback preserves multipart order durations and progress`() = runTest {
        val localPaths = listOf("/target/part-01.mp3", "/target/part-02.mp3")
        val target = item(id = 60, sourceId = "target").copy(
            title = "Target title",
            localPartPaths = DebridAudioParts.encodeLocalPaths(localPaths),
            localPartDurationsMs = DebridAudioParts.encodeLocalDurations(listOf(1_000L, 2_000L)),
        )
        val resolver = RecordingResolver(
            mapOf(
                "rank-1" to AudiobookStreamResult.UnsupportedSource,
                "rank-2" to AudiobookStreamResult.NoPlayableAudio,
            ),
        )
        val player = RecordingPlayer()
        val coordinator = coordinator(
            resolver = resolver,
            progress = ProgressEntity(libraryItemId = target.id, positionMs = 1_500L),
            player = player,
            localPathExists = { it in localPaths },
        )

        assertEquals(
            AudiobookPlaybackResult.Started,
            coordinator.playDefault(
                target,
                listOf(item(61, "rank-1"), item(62, "rank-2")),
            ),
        )
        assertEquals(emptyList<String>(), resolver.resolvedIds)
        val call = player.calls.single()
        assertEquals(localPaths, call.urls)
        assertEquals(listOf(1_000L, 2_000L), call.partDurationsMs)
        assertEquals("Target title", call.title)
        assertEquals(target.id, call.libraryItemId)
        assertEquals(1_500L, call.seekToMs)
    }

    @Test
    fun `stream first still streams when the downloaded copy is incomplete`() = runTest {
        val present = "/target/part-01.mp3"
        val target = item(id = 63, sourceId = "target").copy(
            localPartPaths = DebridAudioParts.encodeLocalPaths(listOf(present, "/target/part-02.mp3")),
        )
        val resolver = RecordingResolver(mapOf("target" to playable("https://audio/target.m4b")))
        val player = RecordingPlayer()
        val coordinator = coordinator(resolver = resolver, player = player, localPathExists = { it == present })

        assertEquals(AudiobookPlaybackResult.Started, coordinator.playDefault(target))
        assertEquals(listOf("https://audio/target.m4b"), player.calls.single().urls)
    }

    @Test
    fun `position mirrored from a linked edition is projected onto the known duration`() = runTest {
        val paths = listOf("/books/a-01.mp3", "/books/a-02.mp3")
        // Provider items often have no stored duration, so the mirror wrote 0 ms.
        val source = item(id = 64, sourceId = "local").copy(
            localPartPaths = DebridAudioParts.encodeLocalPaths(paths),
            localPartDurationsMs = DebridAudioParts.encodeLocalDurations(listOf(60_000L, 40_000L)),
        )
        val player = RecordingPlayer()
        val coordinator = coordinator(
            progress = ProgressEntity(
                libraryItemId = source.id,
                progress = 0.55,
                positionMs = 0L,
                mirroredFromItemId = 7L,
            ),
            player = player,
            localPathExists = { it in paths },
        )

        assertEquals(AudiobookPlaybackResult.Started, coordinator.playDefault(source))
        assertEquals(55_000L, player.calls.single().seekToMs)
    }

    @Test
    fun `play exact failure never falls back to local media`() = runTest {
        val localPath = "/target/book.m4b"
        val source = item(id = 70, sourceId = "exact").copy(localFilePath = localPath)
        val failure = AudiobookStreamResult.NoPlayableAudio
        val player = RecordingPlayer()
        val coordinator = coordinator(
            resolver = RecordingResolver(mapOf("exact" to failure)),
            player = player,
            localPathExists = { it == localPath },
        )

        assertEquals(AudiobookPlaybackResult.Failed(failure), coordinator.playExact(source))
        assertEquals(emptyList<PlaybackCall>(), player.calls)
    }

    @Test
    fun `download first rejects partial provider local metadata`() = runTest {
        val availablePath = "/books/provider-01.mp3"
        val source = item(id = 71, sourceId = "provider-partial").copy(
            torBoxAudioParts = DebridAudioParts.encode(
                listOf(
                    DebridAudioPart(1, "Part 1", path = "01.mp3", localPath = availablePath),
                    DebridAudioPart(2, "Part 2", path = "02.mp3", localPath = null),
                ),
            ),
            audiobookDeliveryOverride = AudiobookDeliveryPreference.DOWNLOAD_FIRST.storageValue,
        )
        val player = RecordingPlayer()
        val coordinator = coordinator(player = player, localPathExists = { it == availablePath })

        assertEquals(AudiobookPlaybackResult.DownloadRequired(source), coordinator.playDefault(source))
        assertEquals(emptyList<PlaybackCall>(), player.calls)
    }

    @Test
    fun `provider local metadata rejects durations from unrelated local path representation`() = runTest {
        val providerPaths = listOf("/provider/01.mp3", "/provider/02.mp3")
        val source = item(id = 72, sourceId = "provider-duration-mismatch").copy(
            torBoxAudioParts = DebridAudioParts.encode(
                listOf(
                    DebridAudioPart(1, "Part 1", path = "01.mp3", localPath = providerPaths[0]),
                    DebridAudioPart(2, "Part 2", path = "02.mp3", localPath = providerPaths[1]),
                ),
            ),
            localPartPaths = DebridAudioParts.encodeLocalPaths(listOf("/other/only-part.mp3")),
            localPartDurationsMs = DebridAudioParts.encodeLocalDurations(listOf(9_000L)),
            audiobookDeliveryOverride = AudiobookDeliveryPreference.DOWNLOAD_FIRST.storageValue,
        )
        val player = RecordingPlayer()
        val coordinator = coordinator(player = player, localPathExists = { it in providerPaths })

        assertEquals(AudiobookPlaybackResult.Started, coordinator.playDefault(source))
        assertEquals(providerPaths, player.calls.single().urls)
        assertEquals(emptyList<Long>(), player.calls.single().partDurationsMs)
    }

    @Test
    fun `prepare default stream first returns remote playable result`() = runTest {
        val source = item(id = 101, sourceId = "remote")
        val resolver = RecordingResolver(mapOf("remote" to playable("https://audio/remote.m4b")))
        val coordinator = coordinator(resolver = resolver)

        val result = coordinator.prepareDefault(source)

        assertEquals("https://audio/remote.m4b", (result as AudiobookPreparationResult.Ready).preparation.urls.single())
        assertEquals(listOf("remote"), resolver.resolvedIds)
    }

    @Test
    fun `prepare default stream first prefers available local media`() = runTest {
        val local = "/books/local.m4b"
        val source = item(id = 102, sourceId = "unsupported").copy(localFilePath = local)
        val resolver = RecordingResolver(mapOf("unsupported" to AudiobookStreamResult.UnsupportedSource))
        val coordinator = coordinator(resolver = resolver, localPathExists = { it == local })

        val result = coordinator.prepareDefault(source)

        assertEquals(listOf(local), (result as AudiobookPreparationResult.Ready).preparation.urls)
        assertEquals(emptyList<String>(), resolver.resolvedIds)
    }

    @Test
    fun `prepare default provider unavailable returns typed failure`() = runTest {
        val failure = AudiobookStreamResult.ProviderUnavailable("TorBox")
        val source = item(id = 103, sourceId = "unavailable")
        val resolver = RecordingResolver(mapOf("unavailable" to failure))

        val result = coordinator(resolver = resolver).prepareDefault(source)

        assertEquals(AudiobookPreparationResult.Failed(failure), result)
    }

    @Test
    fun `car browse policy preserves metadata without requiring a playable uri`() {
        val source = item(id = 104, sourceId = "remote")

        val mediaItem = CarBrowseMediaPolicy.build(source)

        assertEquals("104", mediaItem.mediaId)
        assertEquals(source.title, mediaItem.mediaMetadata.title)
        assertEquals(source.author, mediaItem.mediaMetadata.artist)
        assertEquals(null, mediaItem.localConfiguration)
    }

    private suspend fun assertRankedContinuation(firstResult: AudiobookStreamResult) {
        val resolver = RecordingResolver(
            mapOf(
                "rank-1" to firstResult,
                "rank-2" to playable("https://audio/rank-2.m4b"),
            ),
        )
        val player = RecordingPlayer()
        val coordinator = coordinator(resolver = resolver, player = player)

        assertEquals(
            AudiobookPlaybackResult.Started,
            coordinator.playDefault(item(80, "target"), listOf(item(81, "rank-1"), item(82, "rank-2"))),
        )
        assertEquals(listOf("rank-1", "rank-2"), resolver.resolvedIds)
        assertEquals(listOf("https://audio/rank-2.m4b"), player.calls.single().urls)
    }

    private fun coordinator(
        settings: UserSettingsEntity? = UserSettingsEntity(),
        resolver: AudiobookStreamResolver = RecordingResolver(emptyMap()),
        progress: ProgressEntity? = null,
        player: RecordingPlayer = RecordingPlayer(),
        localPathExists: (String) -> Boolean = { false },
        refreshHandlerAttacher: ((suspend (StreamRefreshDescriptor) -> AudiobookStreamResult) -> Unit) = {},
    ) = AudiobookPlaybackCoordinator(
        streamResolver = resolver,
        settingsReader = { settings },
        progressReader = { progress },
        playbackStarter = player::start,
        localPathExists = localPathExists,
        refreshHandlerAttacher = refreshHandlerAttacher,
    )

    private class RecordingResolver(
        private val results: Map<String, AudiobookStreamResult>,
        private val refreshResult: AudiobookStreamResult? = null,
    ) : AudiobookStreamResolver {
        val resolvedIds = mutableListOf<String>()
        val refreshedDescriptors = mutableListOf<StreamRefreshDescriptor>()

        override suspend fun resolve(source: LibraryItemEntity): AudiobookStreamResult {
            resolvedIds += source.sourceId
            return results.getValue(source.sourceId)
        }

        override suspend fun refresh(descriptor: StreamRefreshDescriptor): AudiobookStreamResult {
            refreshedDescriptors += descriptor
            return requireNotNull(refreshResult) { "Unexpected refresh" }
        }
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
