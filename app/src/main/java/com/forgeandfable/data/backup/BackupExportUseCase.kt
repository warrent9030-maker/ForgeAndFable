package com.forgeandfable.data.backup

import android.content.Context
import android.net.Uri
import com.forgeandfable.BuildConfig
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
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.local.entity.BookmarkEntity
import com.forgeandfable.data.local.entity.HighlightEntity
import com.forgeandfable.data.local.entity.PlaybackSpeedOverrideEntity
import com.forgeandfable.data.local.entity.ProgressEntity
import com.forgeandfable.data.local.entity.ScraperConfigEntity
import com.forgeandfable.data.local.entity.UserSettingsEntity
import com.forgeandfable.data.repository.DebridAudioParts
import com.forgeandfable.domain.scraper.ScraperConfigSecurity
import com.forgeandfable.security.SensitiveDataRedactor
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.zip.GZIPOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext

@Singleton
class BackupExportUseCase @Inject constructor(
    @ApplicationContext private val context: Context,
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
    operator fun invoke(uri: Uri): Flow<Float> = flow {
        emit(0.05f)
        val file = createBackupFile()
        emit(0.5f)
        val fileJson = BackupJsonCodec.encodeFile(file)
        withContext(Dispatchers.IO) {
            val output = context.contentResolver.openOutputStream(uri)
                ?: error("Could not open backup destination")
            GZIPOutputStream(output).bufferedWriter().use { writer ->
                writer.write(fileJson)
            }
        }
        emit(1f)
    }

    /**
     * The same sanitized payload [invoke] writes to a chosen file, built for the
     * automatic copy instead. Sharing the builder is the point: the snapshot
     * that rides Android's backup cannot drift from the manual export, and
     * everything that leaves the app passes [BackupSanitizer] either way.
     */
    suspend fun createBackupFile(): ForgeBackupFileDto = withContext(Dispatchers.IO) {
        val payload = BackupSanitizer.sanitizePayload(BackupPayloadDto(
            libraryItems = libraryItemDao.getAllSync().map { it.toBackupDto() },
            progress = progressDao.getAllSync().map { it.toBackupDto() },
            userSettings = userSettingsDao.get()?.toBackupDto(),
            scraperConfigs = scraperConfigDao.getAllSync().map { it.toBackupDto() },
            playbackSpeedOverrides = playbackSpeedOverrideDao.getAllSync().map { it.toBackupDto() },
            bookmarks = bookmarkDao.getAllBookmarksSync().map { it.toBackupDto() },
            highlights = bookmarkDao.getAllHighlightsSync().map { it.toBackupDto() },
            collections = collectionDao.getAllSync().map {
                CollectionBackupDto(it.id, it.name, it.description, it.sortOrder, it.isDefault, it.createdAt)
            },
            collectionItems = collectionDao.getAllItemRefsSync().map {
                CollectionItemBackupDto(it.collectionId, it.libraryItemId, it.addedAt)
            },
            chapters = chapterDao.getAllSync().map {
                ChapterBackupDto(it.id, it.libraryItemId, it.chapterIndex, it.title, it.startMs, it.endMs, it.sourcePartIndex, it.sourceOffsetMs)
            },
            listeningSessions = listeningSessionDao.getAllSync().map {
                ListeningSessionBackupDto(it.id, it.libraryItemId, it.startedAt, it.durationMs)
            },
        ))
        val payloadJson = BackupJsonCodec.encodePayload(payload)
        ForgeBackupFileDto(
            manifest = BackupManifestDto(
                    formatVersion = 2,
                    appVersionName = BuildConfig.VERSION_NAME,
                    appVersionCode = BuildConfig.VERSION_CODE,
                databaseVersion = AppDatabase.VERSION,
                exportedAt = System.currentTimeMillis(),
                checksum = BackupChecksum.sha256(payloadJson),
            ),
            payload = payload,
        )
    }

    private fun LibraryItemEntity.toBackupDto(): LibraryItemBackupDto =
        LibraryItemBackupDto(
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
            mediaType = mediaType.name,
            format = format.name,
            source = source.name,
            sourceId = sourceId,
            fileSize = fileSize,
            durationMs = durationMs,
            pageCount = pageCount,
            addedAt = addedAt,
            lastOpenedAt = lastOpenedAt,
            isFinished = isFinished,
            genres = genres,
            remoteUrl = remoteUrl,
            torBoxAudioParts = torBoxAudioParts?.let { encoded ->
                DebridAudioParts.encode(DebridAudioParts.decode(encoded).map { it.copy(localPath = null) })
            },
            torBoxTorrentId = torBoxTorrentId,
            torBoxFileId = torBoxFileId,
            realDebridTorrentId = realDebridTorrentId,
            realDebridFileId = realDebridFileId,
            audiobookDeliveryOverride = audiobookDeliveryOverride,
            editionGroupId = editionGroupId,
        )

    private fun ProgressEntity.toBackupDto(): ProgressBackupDto =
        ProgressBackupDto(
            id = id,
            libraryItemId = libraryItemId,
            progress = progress,
            currentChapter = currentChapter,
            chapterIndex = chapterIndex,
            currentPage = currentPage,
            positionMs = positionMs,
            lastUpdatedAt = lastUpdatedAt,
            isCompleted = isCompleted,
            mirroredFromItemId = mirroredFromItemId,
        )

    private fun UserSettingsEntity.toBackupDto(): UserSettingsBackupDto =
        UserSettingsBackupDto(
            id = id,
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
            audiobookDeliveryPreference = audiobookDeliveryPreference,
        )

    private fun ScraperConfigEntity.toBackupDto(): ScraperConfigBackupDto =
        ScraperConfigBackupDto(
            id = id,
            name = name,
            description = description,
            version = version,
            configJson = ScraperConfigSecurity.sanitizeForBackupJson(configJson),
            sourceType = sourceType.name,
            sourceUrl = SensitiveDataRedactor.retainBackupSafeUrl(sourceUrl),
            isDefault = isDefault,
            isActive = isActive,
            status = status.name,
            lastSyncAt = lastSyncAt,
            errorMessage = SensitiveDataRedactor.redactMessage(errorMessage),
        )

    private fun PlaybackSpeedOverrideEntity.toBackupDto(): PlaybackSpeedOverrideBackupDto =
        PlaybackSpeedOverrideBackupDto(
            id = id,
            libraryItemId = libraryItemId,
            playbackSpeed = playbackSpeed,
            updatedAt = updatedAt,
        )

    private fun BookmarkEntity.toBackupDto(): BookmarkBackupDto =
        BookmarkBackupDto(
            id = id,
            libraryItemId = libraryItemId,
            mediaType = mediaType.name,
            positionMs = positionMs,
            chapterIndex = chapterIndex,
            pageNumber = pageNumber,
            scrollFraction = scrollFraction,
            label = label,
            note = note,
            createdAt = createdAt,
            updatedAt = updatedAt,
        )

    private fun HighlightEntity.toBackupDto(): HighlightBackupDto =
        HighlightBackupDto(
            id = id,
            libraryItemId = libraryItemId,
            chapterIndex = chapterIndex,
            pageNumber = pageNumber,
            selectedText = selectedText,
            locator = locator,
            color = color,
            note = note,
            createdAt = createdAt,
            updatedAt = updatedAt,
        )
}
