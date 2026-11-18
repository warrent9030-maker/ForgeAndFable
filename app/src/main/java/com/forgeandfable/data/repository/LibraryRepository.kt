package com.forgeandfable.data.repository

import com.forgeandfable.data.local.dao.ChapterDao
import com.forgeandfable.data.local.dao.CollectionDao
import com.forgeandfable.data.local.dao.BookmarkDao
import com.forgeandfable.data.local.dao.LibraryItemDao
import com.forgeandfable.data.local.dao.LibraryWithProgress
import com.forgeandfable.data.local.dao.ListeningPositionHistoryDao
import com.forgeandfable.data.local.dao.ProgressDao
import com.forgeandfable.data.local.entity.BookmarkEntity
import com.forgeandfable.data.local.entity.CollectionEntity
import com.forgeandfable.data.local.entity.CollectionItemCrossRef
import com.forgeandfable.data.local.entity.HighlightEntity
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.local.entity.ProgressEntity
import com.forgeandfable.data.local.entity.ListeningPositionHistoryEntity
import com.forgeandfable.domain.edition.EditionProgressMapper
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.LibraryItem
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.model.RealDebridSourceIdentity
import com.forgeandfable.domain.model.TorBoxSourceIdentity
import com.forgeandfable.security.SensitiveDataRedactor
import com.forgeandfable.domain.model.Progress
import java.util.UUID
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/**
 * Single source of truth for the local library.  All writes go through
 * Room first; read flows expose reactive updates.
 */
class LibraryRepository(
    private val libraryItemDao: LibraryItemDao,
    private val progressDao: ProgressDao,
    private val collectionDao: CollectionDao,
    private val bookmarkDao: BookmarkDao,
    private val listeningPositionHistoryDao: ListeningPositionHistoryDao,
    private val chapterDao: ChapterDao,
) {
    private val finishedItemEvents = MutableSharedFlow<Long>(extraBufferCapacity = 16)

    /** Emits a book's id when saved progress first marks it finished. */
    val finishedItems: SharedFlow<Long> = finishedItemEvents.asSharedFlow()

    // ── Library items ────────────────────────────────────────────

    fun observeAll(): Flow<List<LibraryWithProgress>> =
        libraryItemDao.observeAllWithProgress()

    suspend fun getAllItems(): List<LibraryItemEntity> =
        libraryItemDao.getAllSync()

    /** Reactive single-item read; emits as background workers mutate the row. */
    fun observeById(itemId: Long): Flow<LibraryItemEntity?> =
        libraryItemDao.observeById(itemId)

    fun observeInProgress(): Flow<List<LibraryItemEntity>> =
        libraryItemDao.observeInProgress()

    fun observeDownloadedItems(): Flow<List<LibraryItemEntity>> =
        libraryItemDao.observeDownloadedItems()

    fun countActiveDownloads(): Flow<Int> =
        libraryItemDao.countActiveDownloads()

    suspend fun getDownloadedItems(): List<LibraryItemEntity> =
        libraryItemDao.getDownloadedItems()

    fun search(
        query: String,
        limit: Int = LIBRARY_SEARCH_RESULT_LIMIT,
    ): Flow<List<LibraryItemEntity>> = libraryItemDao.search(query, limit)

    /**
     * Library search constrained to the visible view, then bounded.
     *
     * [mediaType] is the open tab and the two flags mirror the finished filter,
     * so the bound applies after filtering and a filtered tab keeps its matches.
     */
    fun searchWithProgress(
        query: String,
        mediaType: MediaType? = null,
        includeFinished: Boolean = true,
        includeUnfinished: Boolean = true,
        limit: Int = LIBRARY_SEARCH_RESULT_LIMIT,
    ): Flow<List<LibraryWithProgress>> = libraryItemDao.searchWithProgress(
        query = query,
        mediaType = mediaType?.name,
        includeFinished = includeFinished,
        includeUnfinished = includeUnfinished,
        limit = limit,
    )

    fun observeAuthors(): Flow<List<String>> = observeAll().map { entries ->
        entries.flatMap { splitPeople(it.item.author) }.distinctBy(String::lowercase).sortedBy(String::lowercase)
    }

    fun observeNarrators(): Flow<List<String>> = observeAll().map { entries ->
        entries.flatMap { splitPeople(it.item.narrator) }.distinctBy(String::lowercase).sortedBy(String::lowercase)
    }

    fun observeItemsByAuthor(name: String): Flow<List<LibraryItemEntity>> = observeAll().map { entries ->
        filterItemsByPerson(entries.map(LibraryWithProgress::item), name) { it.author }
    }

    fun observeItemsByNarrator(name: String): Flow<List<LibraryItemEntity>> = observeAll().map { entries ->
        filterItemsByPerson(entries.map(LibraryWithProgress::item), name) { it.narrator }
    }

    suspend fun getById(id: Long): LibraryItemEntity? =
        libraryItemDao.getById(id)

    suspend fun getPendingDebridDownloads(): List<LibraryItemEntity> =
        libraryItemDao.getPendingDebridDownloads()

    suspend fun getPausedDownloads(): List<LibraryItemEntity> =
        libraryItemDao.getPausedDownloads()

    suspend fun getRetryableFailedDownloads(maxAttempts: Int): List<LibraryItemEntity> =
        libraryItemDao.getRetryableFailedDownloads(maxAttempts)

    suspend fun findBySource(source: String, sourceId: String): LibraryItemEntity? =
        libraryItemDao.getBySource(source, sourceId)

    suspend fun insert(item: LibraryItemEntity): Long =
        libraryItemDao.insert(item.sanitizeProviderData())

    suspend fun update(item: LibraryItemEntity) =
        libraryItemDao.update(item.sanitizeProviderData())

    /**
     * Persists a transfer worker's view of [item] without touching anything the
     * worker does not own. The worker's copy of the row can be minutes or hours
     * old by the time it is written back.
     */
    suspend fun updateTransferState(item: LibraryItemEntity) {
        val safe = item.sanitizeProviderData()
        libraryItemDao.updateTransferState(
            id = safe.id,
            mediaType = safe.mediaType,
            format = safe.format,
            fileSize = safe.fileSize,
            remoteUrl = safe.remoteUrl,
            localFilePath = safe.localFilePath,
            localPartPaths = safe.localPartPaths,
            torBoxAudioParts = safe.torBoxAudioParts,
            torBoxTorrentId = safe.torBoxTorrentId,
            torBoxFileId = safe.torBoxFileId,
            realDebridTorrentId = safe.realDebridTorrentId,
            realDebridFileId = safe.realDebridFileId,
            downloadStatus = safe.downloadStatus,
            downloadError = safe.downloadError,
            retryCount = safe.retryCount,
            downloadCancellationRequested = safe.downloadCancellationRequested,
        )
    }

    suspend fun updateAudiobookDeliveryOverride(itemId: Long, value: String?) =
        libraryItemDao.updateAudiobookDeliveryOverride(itemId, value)

    /** Durable transfer progress, 0f..1f. See [LibraryItemEntity.downloadProgress]. */
    suspend fun updateDownloadProgress(itemId: Long, progress: Float) =
        libraryItemDao.updateDownloadProgress(itemId, progress.coerceIn(0f, 1f))

    suspend fun updateMetadata(
        id: Long,
        title: String,
        author: String,
        description: String,
        narrator: String,
        language: String,
        abridged: Boolean?,
        edition: String,
        releaseDate: String?,
        coverUrl: String?,
        seriesName: String,
        seriesNumber: Double?,
    ) = libraryItemDao.updateMetadata(
        id = id,
        title = title,
        author = author,
        description = description,
        narrator = narrator,
        language = language,
        abridged = abridged,
        edition = edition,
        releaseDate = releaseDate,
        coverUrl = coverUrl,
        seriesName = seriesName,
        seriesNumber = seriesNumber,
    )

    suspend fun delete(id: Long) =
        libraryItemDao.deleteById(id)

    suspend fun requestDownloadCancellation(itemId: Long): Boolean =
        libraryItemDao.requestDownloadCancellation(itemId) > 0

    suspend fun isDownloadCancellationRequested(itemId: Long): Boolean =
        libraryItemDao.isDownloadCancellationRequested(itemId) == true

    suspend fun isDownloadPauseRequested(itemId: Long): Boolean =
        libraryItemDao.getDownloadStatus(itemId) == DownloadStatus.PAUSED.name

    suspend fun requestDownloadPause(itemId: Long): Boolean =
        libraryItemDao.requestDownloadPause(itemId) > 0

    suspend fun requestDownloadResume(itemId: Long): Boolean =
        libraryItemDao.requestDownloadResume(itemId) > 0

    suspend fun clearDownloadCancellation(itemId: Long, status: String, error: String?): Boolean =
        libraryItemDao.clearDownloadCancellation(itemId, status, error) > 0

    suspend fun clearDownloadStateForItem(itemId: Long) =
        libraryItemDao.clearDownloadStateForItem(itemId)

    suspend fun repairMissingDownloadRecord(itemId: Long) {
        val item = libraryItemDao.getById(itemId) ?: return
        val remoteParts = DebridAudioParts.decode(item.torBoxAudioParts)
            .map { it.copy(localPath = null) }
            .takeIf { it.isNotEmpty() }
            ?.let(DebridAudioParts::encode)
        libraryItemDao.repairMissingDownloadState(itemId, remoteParts)
    }

    suspend fun clearAllDownloadStates() =
        libraryItemDao.clearAllDownloadStates()

    /**
     * Provider URLs are transient response data. Once a durable provider identity is present,
     * Room keeps only that identity and any local progress; multipart encoding also strips URLs.
     * Direct legacy provider links remain available only until a durable identity is known so
     * existing one-shot flows continue to work.
     */
    private fun LibraryItemEntity.sanitizeProviderData(): LibraryItemEntity {
        val durableProviderIdentity = when {
            source == ContentSource.TORBOX -> torBoxTorrentId != null ||
                TorBoxSourceIdentity.hasTorBoxSourceId(sourceId)
            source == ContentSource.REAL_DEBRID -> realDebridTorrentId != null ||
                RealDebridSourceIdentity.isRealDebridSourceId(sourceId)
            TorBoxSourceIdentity.hasTorBoxSourceId(sourceId) ||
                RealDebridSourceIdentity.isRealDebridSourceId(sourceId) -> true
            else -> false
        }
        val sanitizedParts = torBoxAudioParts
            ?.let { DebridAudioParts.decode(it) }
            ?.takeIf { it.isNotEmpty() }
            ?.let(DebridAudioParts::encode)
        return copy(
            remoteUrl = if (durableProviderIdentity) {
                null
            } else {
                SensitiveDataRedactor.retainSafeUrl(remoteUrl)
            },
            torBoxAudioParts = sanitizedParts,
        )
    }

    // ── Collections ──────────────────────────────────────────────

    fun observeAllCollections(): Flow<List<CollectionEntity>> =
        collectionDao.observeAll()

    fun observeNonEmptyCollections(): Flow<List<CollectionEntity>> =
        collectionDao.observeNonEmptyCollections()

    fun observeCollectionsForItem(itemId: Long): Flow<List<CollectionEntity>> =
        collectionDao.observeCollectionsForItem(itemId)

    fun observeItemsInCollection(collectionId: Long): Flow<List<LibraryItemEntity>> =
        collectionDao.observeItemsInCollection(collectionId)

    fun observeCollectionItemRefs(): Flow<List<CollectionItemCrossRef>> =
        collectionDao.observeAllItemRefs()

    suspend fun createCollection(name: String): Long {
        val cleaned = name.trim()
        require(cleaned.isNotBlank()) { "Collection name is required" }
        if (collectionDao.getByName(cleaned) != null) {
            throw IllegalArgumentException("A collection named '$cleaned' already exists")
        }
        return collectionDao.insert(CollectionEntity(name = cleaned))
    }

    suspend fun renameCollection(id: Long, name: String) {
        val collection = collectionDao.getById(id)
            ?: throw IllegalArgumentException("Collection not found")
        if (collection.isDefault) {
            throw IllegalArgumentException("Default collections cannot be renamed")
        }
        val cleaned = name.trim()
        require(cleaned.isNotBlank()) { "Collection name is required" }
        val duplicate = collectionDao.getByName(cleaned)
        if (duplicate != null && duplicate.id != id) {
            throw IllegalArgumentException("A collection named '$cleaned' already exists")
        }
        collectionDao.update(collection.copy(name = cleaned))
    }

    suspend fun deleteCollection(id: Long) {
        val collection = collectionDao.getById(id)
            ?: throw IllegalArgumentException("Collection not found")
        if (collection.isDefault) {
            throw IllegalArgumentException("Default collections cannot be deleted")
        }
        collectionDao.delete(collection)
    }

    suspend fun addItemToCollection(collectionId: Long, itemId: Long) {
        if (libraryItemDao.getById(itemId) == null) return
        collectionDao.addItem(CollectionItemCrossRef(collectionId = collectionId, libraryItemId = itemId))
    }

    suspend fun removeItemFromCollection(collectionId: Long, itemId: Long) =
        collectionDao.removeItem(collectionId, itemId)

    // ── Bookmarks / Highlights ───────────────────────────────────

    fun observeBookmarks(itemId: Long): Flow<List<BookmarkEntity>> =
        bookmarkDao.observeBookmarks(itemId)

    fun observeHighlights(itemId: Long): Flow<List<HighlightEntity>> =
        bookmarkDao.observeHighlights(itemId)

    suspend fun addOrUpdateBookmark(
        bookmark: BookmarkEntity,
        toleranceMs: Long = 30_000L,
    ): Long {
        val existing = bookmarkDao.findNearbyBookmark(
            itemId = bookmark.libraryItemId,
            chapterIndex = bookmark.chapterIndex,
            pageNumber = bookmark.pageNumber,
            positionMs = bookmark.positionMs,
            toleranceMs = toleranceMs,
        )
        return if (existing != null) {
            bookmarkDao.updateBookmark(
                BookmarkMergePolicy.mergeNearby(existing, bookmark, System.currentTimeMillis()),
            )
            existing.id
        } else {
            bookmarkDao.insertBookmark(bookmark)
        }
    }

    suspend fun updateBookmark(bookmark: BookmarkEntity) =
        bookmarkDao.updateBookmark(bookmark.copy(updatedAt = System.currentTimeMillis()))

    suspend fun deleteBookmark(bookmarkId: Long) =
        bookmarkDao.deleteBookmarkById(bookmarkId)

    suspend fun addHighlight(highlight: HighlightEntity): Long =
        bookmarkDao.insertHighlight(highlight)

    suspend fun updateHighlight(highlight: HighlightEntity) =
        bookmarkDao.updateHighlight(highlight.copy(updatedAt = System.currentTimeMillis()))

    suspend fun deleteHighlight(highlightId: Long) =
        bookmarkDao.deleteHighlightById(highlightId)

    // ── Progress ─────────────────────────────────────────────────

    fun observeLastActive(): Flow<ProgressEntity?> =
        progressDao.observeLastActive()

    fun observeProgress(itemId: Long): Flow<ProgressEntity?> =
        progressDao.observeByItemId(itemId)

    suspend fun getProgress(itemId: Long): ProgressEntity? =
        progressDao.getByItemId(itemId)

    suspend fun allProgress(): List<ProgressEntity> = progressDao.getAllSync()

    suspend fun upsertProgress(progress: ProgressEntity) =
        progressDao.upsert(progress)

    /**
     * Records that the user opened, resumed, paused or closed this book, which
     * is what "recently opened" and the library's default order mean.
     *
     * Deliberately separate from [saveProgress]: `last_opened_at` is the first
     * column in every library `ORDER BY`, so rewriting it on a ten-second
     * position tick re-queries and re-sorts the whole grid while a book plays.
     * Progress keeps the position; this keeps the opening.
     */
    suspend fun markOpened(itemId: Long) {
        libraryItemDao.updateLastOpenedAt(itemId, System.currentTimeMillis())
    }

    /** Save progress. Completion state changes here; "recently opened" does not. */
    suspend fun saveProgress(
        itemId: Long,
        progress: Double,
        positionMs: Long = 0L,
        currentPage: Int = 0,
        chapterIndex: Int = 0,
        currentChapter: String? = null,
    ) {
        // The book can be removed while the player or reader still holds it;
        // a progress row for a missing item would fail its foreign key.
        val item = libraryItemDao.getById(itemId) ?: return
        val existing = progressDao.getByItemId(itemId)
        val now = System.currentTimeMillis()
        val entity = (existing ?: ProgressEntity(libraryItemId = itemId)).copy(
            progress = progress,
            positionMs = positionMs,
            currentPage = currentPage,
            chapterIndex = chapterIndex,
            currentChapter = currentChapter,
            lastUpdatedAt = now,
            isCompleted = progress >= 1.0,
            // This is a first-hand position, so it supersedes any mirror that
            // an edition peer previously wrote here.
            mirroredFromItemId = null,
        )
        progressDao.upsert(entity)
        // Only write the completion flag when it actually flips, so a position
        // tick does not invalidate the `library_items` observers at all.
        val finished = progress >= 1.0
        if (item.isFinished != finished) {
            libraryItemDao.updateFinishedState(itemId, finished)
            if (finished) finishedItemEvents.tryEmit(itemId)
        }
        item.editionGroupId?.let { mirrorProgressToEditions(entity, it, itemId) }
    }

    // ── Linked editions ──────────────────────────────────────────

    /**
     * Pushes a freshly saved position onto every other edition of the same work.
     *
     * Mirrored rows are written straight to the DAO rather than back through
     * [saveProgress], which both avoids a fan-out loop and keeps `lastOpenedAt`
     * pinned to the edition the user actually opened.
     */
    private suspend fun mirrorProgressToEditions(
        source: ProgressEntity,
        groupId: String,
        sourceItemId: Long,
    ) {
        libraryItemDao.getEditionGroupPeers(groupId, sourceItemId).forEach { peer ->
            progressDao.upsert(
                EditionProgressMapper.mirroredProgress(
                    source = source,
                    target = peer,
                    existing = progressDao.getByItemId(peer.id),
                    targetChapters = chapterDao.getForItem(peer.id),
                ),
            )
        }
    }

    /** The other editions linked to [itemId], if any. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeLinkedEditions(itemId: Long): Flow<List<LibraryItemEntity>> =
        libraryItemDao.observeById(itemId).flatMapLatest { item ->
            val groupId = item?.editionGroupId
            if (groupId == null) flowOf(emptyList())
            else libraryItemDao.observeEditionGroupPeers(groupId, itemId)
        }

    /**
     * Links [itemId] and [otherItemId] as editions of one work and immediately
     * mirrors whichever side has the more recent position, so the link takes
     * effect without waiting for the next read.
     *
     * If either item already belongs to a group, that group absorbs the other.
     */
    suspend fun linkEditions(itemId: Long, otherItemId: Long) {
        if (itemId == otherItemId) return
        val item = libraryItemDao.getById(itemId) ?: return
        val other = libraryItemDao.getById(otherItemId) ?: return
        val groupId = item.editionGroupId ?: other.editionGroupId ?: UUID.randomUUID().toString()
        if (item.editionGroupId != groupId) libraryItemDao.updateEditionGroup(itemId, groupId)
        if (other.editionGroupId != groupId) libraryItemDao.updateEditionGroup(otherItemId, groupId)

        val itemProgress = progressDao.getByItemId(itemId)
        val otherProgress = progressDao.getByItemId(otherItemId)
        val newest = listOfNotNull(itemProgress, otherProgress)
            .filter { it.mirroredFromItemId == null }
            .maxByOrNull { it.lastUpdatedAt }
            ?: return
        mirrorProgressToEditions(newest, groupId, newest.libraryItemId)
    }

    /**
     * Removes [itemId] from its edition group, leaving its own position intact.
     *
     * A group of one is meaningless, so the last remaining peer is unlinked too.
     */
    suspend fun unlinkEdition(itemId: Long) {
        val groupId = libraryItemDao.getById(itemId)?.editionGroupId ?: return
        libraryItemDao.updateEditionGroup(itemId, null)
        val remaining = libraryItemDao.getEditionGroupPeers(groupId, itemId)
        if (remaining.size == 1) libraryItemDao.updateEditionGroup(remaining.first().id, null)
    }

    /**
     * Unlinked items of the opposite media type, best matches first.
     *
     * Titles that normalise to the same work key are surfaced at the top as
     * suggestions; the rest follow so the user can link an edition our
     * normalisation was too crude to spot.
     */
    suspend fun editionLinkCandidates(itemId: Long): List<LibraryItemEntity> {
        val item = libraryItemDao.getById(itemId) ?: return emptyList()
        val key = EditionProgressMapper.workKey(item.title, item.author)
        return libraryItemDao.getEditionLinkCandidates(item.mediaType.name)
            .filter { it.id != itemId }
            .sortedByDescending { EditionProgressMapper.workKey(it.title, it.author) == key }
    }

    suspend fun getListeningPositionHistory(itemId: Long, limit: Int = 20): List<ListeningPositionHistoryEntity> =
        listeningPositionHistoryDao.getForItem(itemId, limit)

    suspend fun saveListeningPositionCheckpoint(
        itemId: Long,
        positionMs: Long,
        durationMs: Long,
        recordedAt: Long = System.currentTimeMillis(),
        retain: Int = 20,
    ) = listeningPositionHistoryDao.insertAndTrim(
        ListeningPositionHistoryEntity(
            libraryItemId = itemId,
            positionMs = positionMs,
            durationMs = durationMs,
            recordedAt = recordedAt,
        ),
        retain,
    )

    // ── Domain mapping ───────────────────────────────────────────

    fun LibraryItemEntity.toDomain(): LibraryItem = LibraryItem(
        id = id,
        title = title,
        author = author,
        description = description,
        genres = genres.split(",").map { it.trim() }.filter { it.isNotBlank() },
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

    companion object {
        /**
         * Most rows one search may return, newest first.
         *
         * Chosen well above what a phone screen shows so a keystroke result is
         * never visibly clipped during normal use, but small enough that the
         * query stays bounded: the search predicate is an unindexable substring
         * match, so the only way to keep it cheap is to stop reading early.
         */
        const val LIBRARY_SEARCH_RESULT_LIMIT = 200
    }
}

fun splitPeople(value: String): List<String> =
    value.split(',', ';', '\n').map(String::trim).filter(String::isNotBlank)

fun filterItemsByPerson(
    items: List<LibraryItemEntity>,
    name: String,
    field: (LibraryItemEntity) -> String,
): List<LibraryItemEntity> = items.filter { item ->
    splitPeople(field(item)).any { it.equals(name.trim(), ignoreCase = true) }
}
