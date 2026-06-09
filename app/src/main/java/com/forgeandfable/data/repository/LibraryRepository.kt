package com.forgeandfable.data.repository

import com.forgeandfable.data.local.dao.LibraryItemDao
import com.forgeandfable.data.local.dao.LibraryWithProgress
import com.forgeandfable.data.local.dao.ProgressDao
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.local.entity.ProgressEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.LibraryItem
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.model.Progress
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Single source of truth for the local library.  All writes go through
 * Room first; read flows expose reactive updates.
 */
class LibraryRepository(
    private val libraryItemDao: LibraryItemDao,
    private val progressDao: ProgressDao,
) {

    // ── Library items ────────────────────────────────────────────

    fun observeAll(): Flow<List<LibraryWithProgress>> =
        libraryItemDao.observeAllWithProgress()

    fun observeInProgress(): Flow<List<LibraryItemEntity>> =
        libraryItemDao.observeInProgress()

    fun observeDownloadedItems(): Flow<List<LibraryItemEntity>> =
        libraryItemDao.observeDownloadedItems()

    fun countActiveDownloads(): Flow<Int> =
        libraryItemDao.countActiveDownloads()

    suspend fun getDownloadedItems(): List<LibraryItemEntity> =
        libraryItemDao.getDownloadedItems()

    fun search(query: String): Flow<List<LibraryItemEntity>> =
        libraryItemDao.search(query)

    suspend fun getById(id: Long): LibraryItemEntity? =
        libraryItemDao.getById(id)

    suspend fun getPendingDebridDownloads(): List<LibraryItemEntity> =
        libraryItemDao.getPendingDebridDownloads()

    suspend fun findBySource(source: String, sourceId: String): LibraryItemEntity? =
        libraryItemDao.getBySource(source, sourceId)

    suspend fun insert(item: LibraryItemEntity): Long =
        libraryItemDao.insert(item)

    suspend fun update(item: LibraryItemEntity) =
        libraryItemDao.update(item)

    suspend fun updateMetadata(
        id: Long,
        title: String,
        author: String,
        description: String,
        seriesName: String,
        seriesNumber: Double?,
    ) = libraryItemDao.updateMetadata(
        id = id,
        title = title,
        author = author,
        description = description,
        seriesName = seriesName,
        seriesNumber = seriesNumber,
    )

    suspend fun delete(id: Long) =
        libraryItemDao.deleteById(id)

    suspend fun clearDownloadStateForItem(itemId: Long) =
        libraryItemDao.clearDownloadStateForItem(itemId)

    suspend fun clearAllDownloadStates() =
        libraryItemDao.clearAllDownloadStates()

    // ── Progress ─────────────────────────────────────────────────

    fun observeLastActive(): Flow<ProgressEntity?> =
        progressDao.observeLastActive()

    suspend fun getProgress(itemId: Long): ProgressEntity? =
        progressDao.getByItemId(itemId)

    suspend fun upsertProgress(progress: ProgressEntity) =
        progressDao.upsert(progress)

    /** Save progress and update the parent item's lastOpenedAt in one shot. */
    suspend fun saveProgress(
        itemId: Long,
        progress: Double,
        positionMs: Long = 0L,
        currentPage: Int = 0,
        chapterIndex: Int = 0,
        currentChapter: String? = null,
    ) {
        val existing = progressDao.getByItemId(itemId)
        val entity = (existing ?: ProgressEntity(libraryItemId = itemId)).copy(
            progress = progress,
            positionMs = positionMs,
            currentPage = currentPage,
            chapterIndex = chapterIndex,
            currentChapter = currentChapter,
            lastUpdatedAt = System.currentTimeMillis(),
            isCompleted = progress >= 1.0,
        )
        progressDao.upsert(entity)
        libraryItemDao.getById(itemId)?.let { item ->
            libraryItemDao.update(item.copy(
                lastOpenedAt = System.currentTimeMillis(),
                isFinished = progress >= 1.0,
            ))
        }
    }

    // ── Domain mapping ───────────────────────────────────────────

    fun LibraryItemEntity.toDomain(): LibraryItem = LibraryItem(
        id = id,
        title = title,
        author = author,
        description = description,
        seriesName = seriesName,
        seriesNumber = seriesNumber,
        coverUrl = coverUrl,
        mediaType = mediaType,
        format = format,
        source = source,
        sourceId = sourceId,
        fileSize = fileSize,
        durationMs = durationMs,
        pageCount = pageCount,
        addedAt = addedAt,
        lastOpenedAt = lastOpenedAt,
        isFinished = isFinished,
        remoteUrl = remoteUrl,
        localFilePath = localFilePath,
        localPartPaths = localPartPaths,
        torBoxAudioParts = torBoxAudioParts,
        torBoxTorrentId = torBoxTorrentId,
        torBoxFileId = torBoxFileId,
        realDebridTorrentId = realDebridTorrentId,
        realDebridFileId = realDebridFileId,
        downloadStatus = downloadStatus,
        downloadError = downloadError,
    )

    fun LibraryItemEntity.toDomainWithProgress(progress: ProgressEntity?): LibraryItem =
        toDomain().copy(progress = progress?.progress ?: 0.0)
}
