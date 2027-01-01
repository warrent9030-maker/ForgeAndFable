package com.forgeandfable.domain.player

import android.util.Log
import com.forgeandfable.BuildConfig
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.remote.auth.DebridProviderKey
import com.forgeandfable.data.remote.auth.TokenProvider
import com.forgeandfable.data.repository.DebridAudioParts
import com.forgeandfable.data.repository.DebridAudioProvider
import com.forgeandfable.data.repository.RealDebridDownloadUrlResolution
import com.forgeandfable.data.repository.RealDebridDownloadableFile
import com.forgeandfable.data.repository.RealDebridRepository
import com.forgeandfable.data.repository.TorBoxRepository
import com.forgeandfable.data.repository.TorBoxSourceType
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import kotlinx.coroutines.CancellationException
import retrofit2.HttpException
import javax.inject.Inject

fun interface TorBoxAudioGateway {
    suspend fun resolve(token: String, sourceType: TorBoxSourceType, itemId: Int, fileId: Int): String
}

interface RealDebridAudioGateway {
    suspend fun resolveSingle(torrentId: String, fileId: Int): RealDebridAudioResolution
    suspend fun resolveMultipart(torrentId: String, fileIds: List<Int>): List<RealDebridAudioResolution>
}

data class RealDebridAudioResolution(val fileId: Int?, val url: String)

internal class RepositoryTorBoxAudioGateway @Inject constructor(
    private val repository: TorBoxRepository,
) : TorBoxAudioGateway {
    override suspend fun resolve(token: String, sourceType: TorBoxSourceType, itemId: Int, fileId: Int): String =
        repository.resolveDownloadUrl(token, sourceType, itemId, fileId, null).getOrThrow().url
}

internal class RepositoryRealDebridAudioGateway @Inject constructor(
    private val repository: RealDebridRepository,
) : RealDebridAudioGateway {
    override suspend fun resolveSingle(torrentId: String, fileId: Int): RealDebridAudioResolution =
        repository.resolveDownloadUrl(torrentId, fileId).getOrThrow().toAudioResolution()

    override suspend fun resolveMultipart(
        torrentId: String,
        fileIds: List<Int>,
    ): List<RealDebridAudioResolution> {
        val resolutions = repository.resolveGroupedAudioDownloadUrls(
            torrentId,
            fileIds.map { id ->
                RealDebridDownloadableFile(
                    id = id,
                    name = "part-$id",
                    size = 0L,
                    mediaType = MediaType.AUDIOBOOK,
                    format = MediaFormat.UNKNOWN,
                )
            },
        ).getOrThrow()
        return alignRealDebridResolutions(fileIds, resolutions.map { it.toAudioResolution() })
            ?: throw IllegalStateException("Real-Debrid multipart resolution missing requested file IDs")
    }

    private fun RealDebridDownloadUrlResolution.toAudioResolution() =
        RealDebridAudioResolution(file?.id, downloadUrl)
}

/** Reorder provider resolutions to match the requested file-ID sequence. */
internal fun alignRealDebridResolutions(
    fileIds: List<Int>,
    resolutions: List<RealDebridAudioResolution>,
): List<RealDebridAudioResolution>? {
    val byId = resolutions.mapNotNull { resolution ->
        resolution.fileId?.let { id -> id to resolution.copy(fileId = id) }
    }.toMap()
    if (fileIds.isEmpty() || fileIds.any { it !in byId }) return null
    return fileIds.map { byId.getValue(it) }
}

/**
 * A safe log line for provider stream failures: exception class names plus numeric
 * Retrofit HTTP status codes. Arbitrary exception messages are omitted so provider
 * tokens, signed URLs, response bodies, and book filenames cannot reach Logcat.
 */
internal fun streamFailureLogLine(error: Throwable): String =
    generateSequence(error) { it.cause }
        .joinToString(" <- ") { cause ->
            val type = cause::class.java.simpleName.ifBlank { "Throwable" }
            val statusCode = (cause as? HttpException)?.code()
            if (statusCode == null) type else "$type($statusCode)"
        }

class DefaultAudiobookStreamResolver internal constructor(
    private val tokenProvider: TokenProvider,
    private val torBoxGateway: TorBoxAudioGateway,
    private val realDebridGateway: RealDebridAudioGateway,
) : AudiobookStreamResolver {
    @Inject constructor(
        tokenProvider: TokenProvider,
        torBoxRepository: TorBoxRepository,
        realDebridRepository: RealDebridRepository,
    ) : this(
        tokenProvider,
        RepositoryTorBoxAudioGateway(torBoxRepository),
        RepositoryRealDebridAudioGateway(realDebridRepository),
    )

    override suspend fun resolve(source: LibraryItemEntity): AudiobookStreamResult {
        if (source.mediaType != MediaType.AUDIOBOOK) return AudiobookStreamResult.UnsupportedSource
        return when (source.source) {
            ContentSource.TORBOX -> resolveTorBox(source)
            ContentSource.REAL_DEBRID -> resolveRealDebrid(source)
            else -> resolveDirect(source)
        }
    }

    override suspend fun refresh(descriptor: StreamRefreshDescriptor): AudiobookStreamResult =
        catchingProviderFailure {
            when (descriptor.sourceType) {
                StreamRefreshDescriptor.SourceType.TORBOX -> refreshTorBox(descriptor)
                StreamRefreshDescriptor.SourceType.REAL_DEBRID -> refreshRealDebrid(descriptor)
            }
        }

    private fun resolveDirect(item: LibraryItemEntity): AudiobookStreamResult {
        val url = item.remoteUrl?.trim()
        if (!RemoteAudioUrlPolicy.isAllowedForPlayback(url, BuildConfig.DEBUG) ||
            !(hasKnownAudioExtension(url) || hasSupportedAudioFormat(item.format))
        ) return AudiobookStreamResult.NoPlayableAudio
        return playable(listOf(url!!), listOf(item.sourceId.ifBlank { "direct" }), listOf(item.durationMs), null)
    }

    private suspend fun resolveTorBox(item: LibraryItemEntity): AudiobookStreamResult {
        val token = tokenProvider.getToken() ?: return AudiobookStreamResult.ProviderUnavailable("TorBox")
        val itemId = item.torBoxTorrentId ?: return invalidIdentity()
        val sourceType = TorBoxSourceType.fromSourceId(item.sourceId)
        val parts = DebridAudioParts.decode(item.torBoxAudioParts)
            .filter { it.provider == DebridAudioProvider.TORBOX }
        val fileIds = if (parts.isNotEmpty()) parts.map { it.id } else listOfNotNull(item.torBoxFileId)
        if (!validIds(fileIds)) return invalidIdentity()
        val durations = alignedDurations(item.localPartDurationsMs, fileIds.size)
            ?: return AudiobookStreamResult.NoPlayableAudio
        val descriptor = StreamRefreshDescriptor(
            sourceType = StreamRefreshDescriptor.SourceType.TORBOX,
            itemId = itemId.toString(),
            fileIds = fileIds.map(Int::toString),
            torBoxSourceType = sourceType,
            partDurationsMs = durations,
        )
        return catchingProviderFailure { resolveTorBox(token, descriptor, itemId, fileIds) }
    }

    private suspend fun refreshTorBox(descriptor: StreamRefreshDescriptor): AudiobookStreamResult {
        val token = tokenProvider.getToken() ?: return AudiobookStreamResult.ProviderUnavailable("TorBox")
        val itemId = descriptor.itemId.strictPositiveInt() ?: return invalidIdentity()
        val sourceType = descriptor.torBoxSourceType ?: return invalidIdentity()
        val fileIds = descriptor.strictFileIds() ?: return invalidIdentity()
        return resolveTorBox(token, descriptor, itemId, fileIds)
    }

    private suspend fun resolveTorBox(
        token: String,
        descriptor: StreamRefreshDescriptor,
        itemId: Int,
        fileIds: List<Int>,
    ): AudiobookStreamResult {
        val urls = fileIds.map { fileId -> torBoxGateway.resolve(token, descriptor.torBoxSourceType!!, itemId, fileId) }
        val durations = alignedDescriptorDurations(descriptor, fileIds.size)
        return playable(urls, descriptor.fileIds, durations, descriptor)
    }

    private suspend fun resolveRealDebrid(item: LibraryItemEntity): AudiobookStreamResult {
        tokenProvider.getToken(DebridProviderKey.REAL_DEBRID)
            ?: return AudiobookStreamResult.ProviderUnavailable("Real-Debrid")
        val torrentId = item.realDebridTorrentId?.takeIf { it.isNotBlank() } ?: return invalidIdentity()
        val parts = DebridAudioParts.decode(item.torBoxAudioParts)
            .filter { it.provider == DebridAudioProvider.REAL_DEBRID }
        val fileIds = when {
            parts.size > 1 -> parts.map { it.id }
            item.realDebridFileId != null && (parts.isEmpty() || parts.single().id == item.realDebridFileId) ->
                listOf(item.realDebridFileId)
            else -> emptyList()
        }
        if (!validIds(fileIds)) return invalidIdentity()
        val durations = alignedDurations(item.localPartDurationsMs, fileIds.size)
            ?: return AudiobookStreamResult.NoPlayableAudio
        val descriptor = StreamRefreshDescriptor(
            sourceType = StreamRefreshDescriptor.SourceType.REAL_DEBRID,
            itemId = torrentId,
            fileIds = fileIds.map(Int::toString),
            partDurationsMs = durations,
        )
        return catchingProviderFailure { resolveRealDebrid(descriptor, torrentId, fileIds) }
    }

    private suspend fun refreshRealDebrid(descriptor: StreamRefreshDescriptor): AudiobookStreamResult {
        tokenProvider.getToken(DebridProviderKey.REAL_DEBRID)
            ?: return AudiobookStreamResult.ProviderUnavailable("Real-Debrid")
        val torrentId = descriptor.itemId.takeIf { it.isNotBlank() } ?: return invalidIdentity()
        val fileIds = descriptor.strictFileIds() ?: return invalidIdentity()
        return resolveRealDebrid(descriptor, torrentId, fileIds)
    }

    private suspend fun resolveRealDebrid(
        descriptor: StreamRefreshDescriptor,
        torrentId: String,
        fileIds: List<Int>,
    ): AudiobookStreamResult {
        val resolutions = if (fileIds.size == 1) {
            listOf(realDebridGateway.resolveSingle(torrentId, fileIds.single()))
        } else {
            realDebridGateway.resolveMultipart(torrentId, fileIds)
        }
        if (resolutions.size != fileIds.size ||
            resolutions.map { it.fileId } != fileIds ||
            resolutions.mapNotNull { it.fileId }.distinct().size != fileIds.size
        ) return AudiobookStreamResult.NoPlayableAudio
        val durations = alignedDescriptorDurations(descriptor, fileIds.size)
        return playable(
            resolutions.map { it.url },
            descriptor.fileIds,
            durations,
            descriptor,
        )
    }

    private fun playable(
        urls: List<String>,
        ids: List<String>,
        durations: List<Long>?,
        descriptor: StreamRefreshDescriptor?,
    ): AudiobookStreamResult {
        if (urls.isEmpty() || urls.any { !RemoteAudioUrlPolicy.isAllowedForPlayback(it, BuildConfig.DEBUG) } ||
            ids.size != urls.size
        ) {
            return AudiobookStreamResult.NoPlayableAudio
        }
        if (durations == null) return AudiobookStreamResult.NoPlayableAudio
        if (durations.isNotEmpty() && durations.size != urls.size) {
            return AudiobookStreamResult.NoPlayableAudio
        }
        if (durations.isNotEmpty() && urls.size > 1 && durations.any { it <= 0L }) {
            return AudiobookStreamResult.NoPlayableAudio
        }
        return AudiobookStreamResult.Playable(urls, ids, durations, descriptor)
    }

    private fun StreamRefreshDescriptor.strictFileIds(): List<Int>? {
        if (fileIds.isEmpty()) return null
        val parsed = fileIds.map { it.strictPositiveInt() ?: return null }
        return parsed.takeIf { it.distinct().size == it.size }
    }

    private fun validIds(ids: List<Int>): Boolean = ids.isNotEmpty() && ids.all { it >= 0 } && ids.distinct().size == ids.size
    private fun String.strictPositiveInt(): Int? = toIntOrNull()?.takeIf { it >= 0 && it.toString() == this }

    /**
     * Returns aligned durations, empty when unknown (progressive discovery), or null when
     * present metadata is invalid for [count] parts.
     */
    private fun alignedDurations(raw: String?, count: Int): List<Long>? {
        if (count == 1) {
            val durations = DebridAudioParts.decodeLocalDurations(raw)
            return durations.takeIf { it.size == 1 } ?: listOf(0L)
        }
        if (raw.isNullOrBlank()) return emptyList()
        val durations = DebridAudioParts.decodeLocalDurations(raw)
        return durations.takeIf { it.size == count && it.all { duration -> duration > 0L } }
    }

    private fun alignedDescriptorDurations(descriptor: StreamRefreshDescriptor, count: Int): List<Long>? {
        if (count == 1) return descriptor.partDurationsMs.takeIf { it.size == 1 } ?: listOf(0L)
        if (descriptor.partDurationsMs.isEmpty()) return emptyList()
        return descriptor.partDurationsMs.takeIf { it.size == count && it.all { duration -> duration > 0L } }
    }
    private fun invalidIdentity() = AudiobookStreamResult.NoPlayableAudio
    private fun hasSupportedAudioFormat(format: MediaFormat): Boolean = format in AUDIO_FORMATS
    private fun hasTrustedAudioMetadata(item: LibraryItemEntity): Boolean {
        val parts = DebridAudioParts.decode(item.torBoxAudioParts)
        return parts.isNotEmpty() && parts.all { part ->
            part.format in AUDIO_FORMATS && part.provider in setOf(
                DebridAudioProvider.TORBOX,
                DebridAudioProvider.REAL_DEBRID,
            )
        }
    }

    private fun hasKnownAudioExtension(url: String?): Boolean =
        RemoteAudioUrlPolicy.isAllowedForPlayback(url, BuildConfig.DEBUG) &&
        url!!.substringBefore('?').substringBefore('#').lowercase().let { path -> AUDIO_EXTS.any(path::endsWith) }

    private suspend fun catchingProviderFailure(block: suspend () -> AudiobookStreamResult): AudiobookStreamResult = try {
        block()
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: Exception) {
        Log.w(TAG, "Provider stream resolution failed: ${streamFailureLogLine(error)}")
        AudiobookStreamResult.ResolutionFailed("Unable to resolve audiobook audio.")
    }

    companion object {
        private const val TAG = "AudiobookStreamResolver"
        private val AUDIO_FORMATS = setOf(MediaFormat.MP3, MediaFormat.M4B, MediaFormat.M4A, MediaFormat.OGG, MediaFormat.AAC, MediaFormat.FLAC)
        private val AUDIO_EXTS = setOf(".mp3", ".m4b", ".m4a", ".ogg", ".aac", ".flac", ".wav")
    }
}
