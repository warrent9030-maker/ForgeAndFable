package com.forgeandfable.domain.player

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.remote.auth.DebridProviderKey
import com.forgeandfable.data.remote.auth.TokenProvider
import com.forgeandfable.data.repository.DebridAudioParts
import com.forgeandfable.data.repository.RealDebridDownloadableFile
import com.forgeandfable.data.repository.RealDebridRepository
import com.forgeandfable.data.repository.TorBoxDownloadableFile
import com.forgeandfable.data.repository.TorBoxRepository
import com.forgeandfable.data.repository.TorBoxSourceType
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import javax.inject.Inject

class DefaultAudiobookStreamResolver @Inject constructor(
    private val tokenProvider: TokenProvider,
    private val torBoxRepository: TorBoxRepository,
    private val realDebridRepository: RealDebridRepository,
) : AudiobookStreamResolver {
    override suspend fun resolve(source: LibraryItemEntity): AudiobookStreamResult {
        if (source.mediaType != MediaType.AUDIOBOOK) return AudiobookStreamResult.UnsupportedSource
        return when (source.source) {
            ContentSource.TORBOX -> resolveTorBox(source)
            ContentSource.REAL_DEBRID -> resolveRealDebrid(source)
            else -> resolveDirect(source)
        }
    }

    override suspend fun refresh(descriptor: StreamRefreshDescriptor): AudiobookStreamResult = try {
        when (descriptor.sourceType) {
            StreamRefreshDescriptor.SourceType.DIRECT -> AudiobookStreamResult.UnsupportedSource
            StreamRefreshDescriptor.SourceType.TORBOX -> {
                val token = tokenProvider.getToken()
                    ?: return AudiobookStreamResult.ProviderUnavailable("TorBox")
                val sourceType = TorBoxSourceType.fromSourceId(descriptor.itemId)
                val parts = descriptor.fileIds
                val urls = if (parts.isEmpty()) listOf(torBoxRepository.resolveDownloadUrl(
                    token, sourceType, descriptor.itemId.toIntOrNull(), null, null).getOrThrow().url
                ) else parts.mapIndexed { _, fileId ->
                    torBoxRepository.resolveDownloadUrl(token, sourceType, descriptor.itemId.toIntOrNull(), fileId.toIntOrNull(), null).getOrThrow().url
                }
                playable(urls, parts.ifEmpty { listOf(descriptor.itemId) }, null, descriptor)
            }
            StreamRefreshDescriptor.SourceType.REAL_DEBRID -> {
                val token = tokenProvider.getToken(DebridProviderKey.REAL_DEBRID)
                    ?: return AudiobookStreamResult.ProviderUnavailable("Real-Debrid")
                val ids = descriptor.fileIds.mapNotNull { it.toIntOrNull() }
                val result = if (ids.size > 1) {
                    realDebridRepository.resolveGroupedAudioDownloadUrls(descriptor.itemId,
                        ids.map { RealDebridDownloadableFile(it, "part-$it", size = 0L, mediaType = MediaType.AUDIOBOOK, format = MediaFormat.UNKNOWN) }).getOrThrow()
                } else listOf(realDebridRepository.resolveDownloadUrl(descriptor.itemId, ids.firstOrNull()).getOrThrow())
                playable(result.map { it.downloadUrl }, result.map { it.file?.id?.toString() ?: descriptor.itemId }, null, descriptor)
            }
        }
    } catch (_: Throwable) { AudiobookStreamResult.ResolutionFailed("Unable to resolve audiobook audio.") }

    private suspend fun resolveDirect(item: LibraryItemEntity): AudiobookStreamResult {
        val url = item.remoteUrl?.trim()
        if (!isAudioUrl(url, item.format)) return AudiobookStreamResult.NoPlayableAudio
        return playable(listOf(url!!), listOf(item.sourceId.ifBlank { "direct" }), listOf(item.durationMs), StreamRefreshDescriptor(StreamRefreshDescriptor.SourceType.DIRECT, item.sourceId))
    }

    private suspend fun resolveTorBox(item: LibraryItemEntity): AudiobookStreamResult {
        val token = tokenProvider.getToken() ?: return AudiobookStreamResult.ProviderUnavailable("TorBox")
        val parts = DebridAudioParts.decode(item.torBoxAudioParts).filter { it.provider.name == "TORBOX" }
        val ids = parts.map { it.id.toString() }.ifEmpty { item.torBoxFileId?.let { listOf(it.toString()) } ?: emptyList() }
        val descriptor = StreamRefreshDescriptor(StreamRefreshDescriptor.SourceType.TORBOX, item.torBoxTorrentId?.toString() ?: item.sourceId, ids)
        return try {
            val urls = if (ids.isEmpty()) listOf(torBoxRepository.resolveDownloadUrl(token, TorBoxSourceType.fromSourceId(item.sourceId), item.torBoxTorrentId, item.torBoxFileId, item.remoteUrl).getOrThrow().url)
            else ids.map { torBoxRepository.resolveDownloadUrl(token, TorBoxSourceType.fromSourceId(item.sourceId), item.torBoxTorrentId, it.toInt(), null).getOrThrow().url }
            playable(urls, ids.ifEmpty { listOf(item.sourceId) }, parts.map { item.durationMs }, descriptor)
        } catch (_: Throwable) { AudiobookStreamResult.ResolutionFailed("Unable to resolve TorBox audiobook audio.") }
    }

    private suspend fun resolveRealDebrid(item: LibraryItemEntity): AudiobookStreamResult {
        val token = tokenProvider.getToken(DebridProviderKey.REAL_DEBRID) ?: return AudiobookStreamResult.ProviderUnavailable("Real-Debrid")
        val torrent = item.realDebridTorrentId ?: return AudiobookStreamResult.UnsupportedSource
        val parts = DebridAudioParts.decode(item.torBoxAudioParts).filter { it.provider.name == "REAL_DEBRID" }
        val ids = parts.map { it.id }
        return try {
            val results = if (ids.size > 1) realDebridRepository.resolveGroupedAudioDownloadUrls(torrent, ids.map { RealDebridDownloadableFile(it, "part-$it", size = 0L, mediaType = MediaType.AUDIOBOOK, format = MediaFormat.UNKNOWN) }).getOrThrow()
            else listOf(realDebridRepository.resolveDownloadUrl(torrent, item.realDebridFileId ?: ids.firstOrNull()).getOrThrow())
            val descriptor = StreamRefreshDescriptor(StreamRefreshDescriptor.SourceType.REAL_DEBRID, torrent, ids.map(Int::toString))
            playable(results.map { it.downloadUrl }, results.map { it.file?.id?.toString() ?: torrent }, parts.map { item.durationMs }, descriptor)
        } catch (_: Throwable) { AudiobookStreamResult.ResolutionFailed("Unable to resolve Real-Debrid audiobook audio.") }
    }

    private fun playable(urls: List<String>, ids: List<String>, durations: List<Long>?, descriptor: StreamRefreshDescriptor): AudiobookStreamResult {
        if (urls.isEmpty() || urls.any { !isHttp(it) } || ids.size != urls.size) return AudiobookStreamResult.NoPlayableAudio
        val aligned = durations?.takeIf { it.size == urls.size } ?: List(urls.size) { 0L }
        return AudiobookStreamResult.Playable(urls, ids, aligned, descriptor)
    }

    private fun isAudioUrl(url: String?, format: MediaFormat): Boolean = isHttp(url) && (format in AUDIO_FORMATS || url!!.substringBefore('?').lowercase().let { AUDIO_EXTS.any(it::endsWith) })
    private fun isHttp(url: String?): Boolean = url?.startsWith("https://", true) == true || url?.startsWith("http://", true) == true
    companion object { private val AUDIO_FORMATS = setOf(MediaFormat.MP3, MediaFormat.M4B, MediaFormat.M4A, MediaFormat.OGG, MediaFormat.AAC, MediaFormat.FLAC); private val AUDIO_EXTS = setOf(".mp3", ".m4b", ".m4a", ".ogg", ".aac", ".flac", ".wav") }
}
