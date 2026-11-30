package com.forgeandfable.data.backup

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.forgeandfable.data.local.AppDatabase
import com.forgeandfable.data.local.dao.BookmarkDao
import com.forgeandfable.data.local.dao.ChapterDao
import com.forgeandfable.data.local.dao.CollectionDao
import com.forgeandfable.data.local.dao.LibraryItemDao
import com.forgeandfable.data.local.dao.ListeningSessionDao
import com.forgeandfable.data.local.dao.PlaybackSpeedOverrideDao
import com.forgeandfable.data.local.dao.ProgressDao
import com.forgeandfable.data.local.dao.ScraperConfigDao
import com.forgeandfable.data.local.dao.UserSettingsDao
import com.forgeandfable.data.local.entity.BookmarkEntity
import com.forgeandfable.data.local.entity.ChapterEntity
import com.forgeandfable.data.local.entity.CollectionEntity
import com.forgeandfable.data.local.entity.CollectionItemCrossRef
import com.forgeandfable.data.local.entity.HighlightEntity
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.local.entity.ListeningSessionEntity
import com.forgeandfable.data.local.entity.ProgressEntity
import com.forgeandfable.data.local.entity.ScraperConfigEntity
import com.forgeandfable.data.local.entity.UserSettingsEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.model.ScraperSourceType
import com.forgeandfable.domain.model.ScraperStatus
import com.forgeandfable.domain.player.AudiobookDeliveryPreference
import com.forgeandfable.domain.scraper.ScraperConfigSecurity
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.zip.GZIPInputStream
import java.io.Reader
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.jsonObject

@Singleton
class BackupImportUseCase @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: AppDatabase,
    private val libraryItemDao: LibraryItemDao,
    private val progressDao: ProgressDao,
    private val userSettingsDao: UserSettingsDao,
    private val scraperConfigDao: ScraperConfigDao,
    private val playbackSpeedOverrideDao: PlaybackSpeedOverrideDao,
    private val bookmarkDao: BookmarkDao,
    private val collectionDao: CollectionDao,
    private val chapterDao: ChapterDao,
    private val listeningSessionDao: ListeningSessionDao,
) {
    operator fun invoke(uri: Uri): Flow<BackupImportSummary> = flow {
        val raw = withContext(Dispatchers.IO) {
            val input = context.contentResolver.openInputStream(uri)
                ?: error("Could not open backup file")
            GZIPInputStream(input).bufferedReader().use { it.readTextLimited(MAX_BACKUP_CHARS) }
        }
        emit(restore(raw))
    }

    /**
     * The automatic copy the app wrote for itself, restored through exactly the
     * checks a user-picked file goes through: the checksum still has to match and
     * the payload is sanitized again before it reaches Room.
     */
    suspend fun restoreSnapshot(encoded: String): BackupImportSummary = restore(encoded)

    private suspend fun restore(raw: String): BackupImportSummary {
        val file = BackupJsonCodec.decodeFile(raw)
        val rawPayload = BackupJsonCodec.json.parseToJsonElement(raw).jsonObject["payload"]
            ?: error("Backup payload is missing.")
        val checksumCandidates = buildSet {
            add(BackupChecksum.sha256(BackupJsonCodec.encodePayload(file.payload)))
            add(BackupChecksum.sha256(rawPayload.toString()))
        }
        require(file.manifest.checksum in checksumCandidates) { "Backup checksum did not match." }
        val validationErrors = BackupSchemaValidator.validate(file, AppDatabase.VERSION)
        require(validationErrors.isEmpty()) { validationErrors.joinToString("\n") }

        val safePayload = BackupSanitizer.sanitizePayload(file.payload)
        return db.withTransaction {
            importPayload(safePayload)
        }
    }

    internal suspend fun importPayload(payload: BackupPayloadDto): BackupImportSummary {
        val existing = libraryItemDao.getAllSync().toMutableList()
        val idMap = mutableMapOf<Long, Long>()
        val redownloadableIds = mutableListOf<Long>()
        val skipped = mutableMapOf<String, Int>()
        fun recordSkip(kind: String) {
            skipped[kind] = (skipped[kind] ?: 0) + 1
        }
        var imported = 0
        var merged = 0

        payload.libraryItems.forEach { dto ->
            val match = BackupConflictResolver.findMatch(dto, existing)
            if (match == null) {
                val entity = dto.toEntity(id = 0L)
                val newId = libraryItemDao.insert(entity)
                idMap[dto.id] = newId
                existing += entity.copy(id = newId)
                imported++
                if (dto.hasRedownloadableSource()) redownloadableIds += newId
            } else {
                // The backup DTO never carries real local-file/download-state fields (they're
                // intentionally excluded from backups — BackupSanitizer also nulls every
                // part.localPath inside torBoxAudioParts), so on a merge we must preserve all
                // of them from the existing row rather than let toEntity() null them out —
                // otherwise restoring onto a library that already has this book wipes its
                // downloaded file(s), including per-part paths for multi-part downloads.
                val mergedEntity = dto.toEntity(id = match.id).copy(
                    localFilePath = match.localFilePath,
                    localPartPaths = match.localPartPaths,
                    localPartDurationsMs = match.localPartDurationsMs,
                    torBoxAudioParts = match.torBoxAudioParts,
                    downloadStatus = match.downloadStatus,
                    downloadError = match.downloadError,
                    // A link the user made on this device outlives a restore that
                    // simply has nothing to say about editions.
                    editionGroupId = dto.editionGroupId ?: match.editionGroupId,
                    streamPrepareTorrentId = match.streamPrepareTorrentId,
                    streamPrepareProvider = match.streamPrepareProvider,
                    streamPrepareStartedAt = match.streamPrepareStartedAt,
                )
                libraryItemDao.update(mergedEntity)
                idMap[dto.id] = match.id
                merged++
                if (match.localFilePath == null && dto.hasRedownloadableSource()) {
                    redownloadableIds += match.id
                }
            }
        }

        payload.progress.forEach { dto ->
            val newItemId = idMap[dto.libraryItemId] ?: run { recordSkip("progress entries"); return@forEach }
            val existingProgress = progressDao.getByItemId(newItemId)
            if (BackupConflictResolver.shouldUseBackupProgress(dto, existingProgress?.lastUpdatedAt)) {
                // The mirror marker points at another library item, so it has to
                // be remapped like any other id. If that edition did not come
                // across, drop the marker: an unresolvable one would make the
                // reader re-derive a position against a link that no longer exists.
                progressDao.upsert(
                    dto.toEntity(
                        libraryItemId = newItemId,
                        mirroredFrom = dto.mirroredFromItemId?.let { idMap[it] },
                    ),
                )
            }
        }

        payload.userSettings?.let { userSettingsDao.upsert(it.toEntity()) }

        val existingScraperConfigs = scraperConfigDao.getAllSync()
        payload.scraperConfigs.forEach { dto ->
            val existingConfig = BackupConflictResolver.findScraperMatch(dto, existingScraperConfigs)
            if (existingConfig == null) {
                scraperConfigDao.insert(dto.toEntity(id = 0L))
            } else {
                scraperConfigDao.update(dto.toEntity(id = existingConfig.id))
            }
        }

        payload.playbackSpeedOverrides.forEach { dto ->
            val newItemId = idMap[dto.libraryItemId] ?: run { recordSkip("playback speed overrides"); return@forEach }
            playbackSpeedOverrideDao.upsert(
                libraryItemId = newItemId,
                playbackSpeed = dto.playbackSpeed,
                updatedAt = dto.updatedAt,
            )
        }

        payload.bookmarks.forEach { dto ->
            val newItemId = idMap[dto.libraryItemId] ?: run { recordSkip("bookmarks"); return@forEach }
            // Restoring onto a library that already holds this bookmark (the same
            // backup imported twice, or a restore onto the original device) must
            // not double it. The copy already here wins: it may carry a newer note.
            val bookmark = dto.toEntity(libraryItemId = newItemId)
            val alreadyPresent = bookmarkDao.countBookmarksAt(
                itemId = newItemId,
                mediaType = bookmark.mediaType,
                positionMs = bookmark.positionMs,
                chapterIndex = bookmark.chapterIndex,
                pageNumber = bookmark.pageNumber,
                scrollFraction = bookmark.scrollFraction,
            ) > 0
            if (!alreadyPresent) bookmarkDao.insertBookmark(bookmark)
        }

        payload.highlights.forEach { dto ->
            val newItemId = idMap[dto.libraryItemId] ?: run { recordSkip("highlights"); return@forEach }
            val highlight = dto.toEntity(libraryItemId = newItemId)
            val alreadyPresent = bookmarkDao.countHighlightsAt(
                itemId = newItemId,
                chapterIndex = highlight.chapterIndex,
                pageNumber = highlight.pageNumber,
                selectedText = highlight.selectedText,
                locator = highlight.locator,
            ) > 0
            if (!alreadyPresent) bookmarkDao.insertHighlight(highlight)
        }

        val collectionMap = mutableMapOf<Long, Long>()
        payload.collections.forEach { dto ->
            val existingCollection = collectionDao.getByName(dto.name)
            val id = existingCollection?.id ?: collectionDao.insert(
                CollectionEntity(
                    name = dto.name,
                    description = dto.description,
                    sortOrder = dto.sortOrder,
                    isDefault = dto.isDefault,
                    createdAt = dto.createdAt.takeIf { it > 0L } ?: System.currentTimeMillis(),
                ),
            )
            collectionMap[dto.id] = id
        }
        payload.collectionItems.forEach { ref ->
            val collectionId = collectionMap[ref.collectionId] ?: run { recordSkip("collection entries"); return@forEach }
            val itemId = idMap[ref.libraryItemId] ?: run { recordSkip("collection entries"); return@forEach }
            collectionDao.addItem(CollectionItemCrossRef(collectionId, itemId, ref.addedAt.takeIf { it > 0L } ?: System.currentTimeMillis()))
        }
        payload.chapters.groupBy { it.libraryItemId }.forEach { (oldId, chapters) ->
            val itemId = idMap[oldId] ?: run { recordSkip("chapter sets"); return@forEach }
            chapterDao.replaceForItem(itemId, chapters.sortedWith(compareBy<ChapterBackupDto> { it.chapterIndex }.thenBy { it.startMs }).map {
                ChapterEntity(0L, itemId, it.chapterIndex, it.title, it.startMs, it.endMs, it.sourcePartIndex, it.sourceOffsetMs)
            })
        }
        payload.listeningSessions.forEach { session ->
            val itemId = idMap[session.libraryItemId] ?: run { recordSkip("listening sessions"); return@forEach }
            if (listeningSessionDao.countIdentical(itemId, session.startedAt, session.durationMs) == 0) {
                listeningSessionDao.insert(ListeningSessionEntity(0L, itemId, session.startedAt, session.durationMs))
            }
        }

        return BackupImportSummary(
            importedItems = imported,
            mergedItems = merged,
            needingRedownload = redownloadableIds.size,
            listeningSessions = payload.listeningSessions.count { idMap.containsKey(it.libraryItemId) },
            warnings = skipped.map { (kind, count) -> "$count $kind skipped (unmatched item)" },
            redownloadableItemIds = redownloadableIds,
        )
    }

    private fun LibraryItemBackupDto.hasRedownloadableSource(): Boolean =
        torBoxTorrentId != null || torBoxFileId != null || realDebridTorrentId != null || realDebridFileId != null

    private fun LibraryItemBackupDto.toEntity(id: Long): LibraryItemEntity =
        LibraryItemEntity(
            id = id,
            title = title,
            author = author,
            description = description,
            narrator = narrator,
            language = language,
            abridged = abridged,
            edition = edition,
            releaseDate = releaseDate,
            seriesName = seriesName,
            seriesNumber = seriesNumber,
            coverUrl = coverUrl,
            mediaType = enumValue(mediaType, MediaType.EBOOK),
            format = enumValue(format, MediaFormat.UNKNOWN),
            source = enumValue(source, ContentSource.LOCAL),
            sourceId = sourceId,
            fileSize = fileSize,
            durationMs = durationMs,
            pageCount = pageCount,
            addedAt = addedAt.takeIf { it > 0L } ?: System.currentTimeMillis(),
            lastOpenedAt = lastOpenedAt,
            isFinished = isFinished,
            genres = genres,
            remoteUrl = remoteUrl,
            // Local file paths are intentionally cleared: backups are cloud-only metadata,
            // so restored items must be re-downloaded from remoteUrl or re-imported.
            localFilePath = null,
            localPartPaths = null,
            torBoxAudioParts = torBoxAudioParts,
            torBoxTorrentId = torBoxTorrentId,
            torBoxFileId = torBoxFileId,
            realDebridTorrentId = realDebridTorrentId,
            realDebridFileId = realDebridFileId,
            audiobookDeliveryOverride = normalizeAudiobookDeliveryOverride(audiobookDeliveryOverride),
            editionGroupId = editionGroupId,
            downloadStatus = DownloadStatus.NONE,
            downloadError = null,
        )

    private fun ProgressBackupDto.toEntity(
        libraryItemId: Long,
        mirroredFrom: Long? = null,
    ): ProgressEntity =
        ProgressEntity(
            libraryItemId = libraryItemId,
            progress = progress,
            currentChapter = currentChapter,
            chapterIndex = chapterIndex,
            currentPage = currentPage,
            positionMs = positionMs,
            lastUpdatedAt = lastUpdatedAt,
            isCompleted = isCompleted,
            mirroredFromItemId = mirroredFrom,
        )

    private fun BookmarkBackupDto.toEntity(libraryItemId: Long): BookmarkEntity =
        BookmarkEntity(
            libraryItemId = libraryItemId,
            mediaType = enumValue(mediaType, MediaType.EBOOK),
            positionMs = positionMs,
            chapterIndex = chapterIndex,
            pageNumber = pageNumber,
            scrollFraction = scrollFraction,
            label = label,
            note = note,
            createdAt = createdAt.takeIf { it > 0L } ?: System.currentTimeMillis(),
            updatedAt = updatedAt.takeIf { it > 0L } ?: System.currentTimeMillis(),
        )

    private fun HighlightBackupDto.toEntity(libraryItemId: Long): HighlightEntity =
        HighlightEntity(
            libraryItemId = libraryItemId,
            chapterIndex = chapterIndex,
            pageNumber = pageNumber,
            selectedText = selectedText,
            locator = locator,
            color = color,
            note = note,
            createdAt = createdAt.takeIf { it > 0L } ?: System.currentTimeMillis(),
            updatedAt = updatedAt.takeIf { it > 0L } ?: System.currentTimeMillis(),
        )

    private fun UserSettingsBackupDto.toEntity(): UserSettingsEntity =
        UserSettingsEntity(
            id = 1L,
            torBoxEnabled = torBoxEnabled,
            realDebridEnabled = realDebridEnabled,
            playbackSpeed = playbackSpeed,
            resumeRewindSeconds = resumeRewindSeconds,
            fontSize = fontSize,
            fontFamily = fontFamily,
            autoDownload = autoDownload,
            allowMobileDataDownloads = allowMobileDataDownloads,
            loudnessNormalizationEnabled = loudnessNormalizationEnabled,
            downloadQuality = downloadQuality,
            dailyPageGoal = dailyPageGoal,
            dailyMinutesGoal = dailyMinutesGoal,
            weeklyPageGoal = weeklyPageGoal,
            weeklyMinutesGoal = weeklyMinutesGoal,
            shakeResetWindowStart = shakeResetWindowStart,
            shakeResetWindowEnd = shakeResetWindowEnd,
            fadeOutAtChapterEnd = fadeOutAtChapterEnd,
            kindleEmail = kindleEmail,
            audiobookDeliveryPreference = normalizeAudiobookDeliveryPreference(audiobookDeliveryPreference),
        )

    private fun ScraperConfigBackupDto.toEntity(id: Long): ScraperConfigEntity =
        ScraperConfigSecurity.restoreFromBackup(ScraperConfigEntity(
            id = id,
            name = name,
            description = description,
            version = version,
            configJson = configJson,
            sourceType = enumValue(sourceType, ScraperSourceType.URL),
            sourceUrl = sourceUrl,
            isDefault = isDefault,
            isActive = isActive,
            status = enumValue(status, ScraperStatus.ACTIVE),
            lastSyncAt = lastSyncAt,
            errorMessage = errorMessage,
        ))

    private inline fun <reified T : Enum<T>> enumValue(name: String, fallback: T): T =
        runCatching { enumValueOf<T>(name) }.getOrDefault(fallback)

    private fun Reader.readTextLimited(limit: Int): String {
        val output = StringBuilder(minOf(limit, 64 * 1024))
        val buffer = CharArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            val read = read(buffer)
            if (read < 0) break
            require(output.length + read <= limit) { "Backup expands beyond the allowed size" }
            output.append(buffer, 0, read)
        }
        return output.toString()
    }

    private companion object {
        const val MAX_BACKUP_CHARS = 25 * 1024 * 1024
    }
}

internal fun normalizeAudiobookDeliveryPreference(value: String?): String =
    AudiobookDeliveryPreference.fromStorage(value).storageValue

internal fun normalizeAudiobookDeliveryOverride(value: String?): String? =
    value?.takeIf { AudiobookDeliveryPreference.fromStorage(it).storageValue == it }
