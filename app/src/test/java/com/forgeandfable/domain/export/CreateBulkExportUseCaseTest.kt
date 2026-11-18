package com.forgeandfable.domain.export

import com.forgeandfable.data.local.dao.LibraryItemDao
import com.forgeandfable.data.local.dao.UserSettingsDao
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.local.entity.UserSettingsEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.export.BulkExportJobQueue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for [CreateBulkExportUseCase].
 *
 * These tests validate the API-endpoint behaviour: validation rules,
 * settings retrieval, and delegation to the repository.
 */
class CreateBulkExportUseCaseTest {

    @Test
    fun emptyBookListReturnsInvalid() = runTest {
        val useCase = createUseCase()

        val result = useCase(emptyList())

        assertTrue(result is BulkExportResult.Invalid)
        assertEquals("No books selected", (result as BulkExportResult.Invalid).reason)
    }

    @Test
    fun missingBookIdReturnsInvalid() = runTest {
        val libraryDao = FakeLibraryItemDao(mapOf(1L to book(id = 1L)))
        val useCase = createUseCase(libraryItemDao = libraryDao)

        val result = useCase(listOf(1L, 2L))

        assertTrue(result is BulkExportResult.Invalid)
        assertEquals("Book(s) not found: 2", (result as BulkExportResult.Invalid).reason)
    }

    @Test
    fun noKindleEmailConfiguredReturnsInvalid() = runTest {
        val libraryDao = FakeLibraryItemDao(
            mapOf(1L to book(id = 1L), 2L to book(id = 2L)),
        )
        val settingsDao = FakeUserSettingsDao(settings = null)
        val useCase = createUseCase(
            libraryItemDao = libraryDao,
            userSettingsDao = settingsDao,
        )

        val result = useCase(listOf(1L, 2L))

        assertTrue(result is BulkExportResult.Invalid)
        assertEquals(
            "Kindle email not configured. Set it in Settings → Send-to-Kindle.",
            (result as BulkExportResult.Invalid).reason,
        )
    }

    @Test
    fun invalidKindleEmailReturnsInvalid() = runTest {
        val libraryDao = FakeLibraryItemDao(mapOf(1L to book(id = 1L)))
        val settingsDao = FakeUserSettingsDao(
            settings = UserSettingsEntity(kindleEmail = "not-an-email"),
        )
        val useCase = createUseCase(
            libraryItemDao = libraryDao,
            userSettingsDao = settingsDao,
        )

        val result = useCase(listOf(1L))

        assertTrue(result is BulkExportResult.Invalid)
        assertEquals(
            "Invalid Kindle email: not-an-email",
            (result as BulkExportResult.Invalid).reason,
        )
    }

    @Test
    fun validRequestReturnsQueued() = runTest {
        val libraryDao = FakeLibraryItemDao(
            mapOf(1L to book(id = 1L), 2L to book(id = 2L)),
        )
        val settingsDao = FakeUserSettingsDao(
            settings = UserSettingsEntity(kindleEmail = "reader@kindle.com"),
        )
        val repo = FakeBulkExportJobQueue()
        val useCase = createUseCase(
            libraryItemDao = libraryDao,
            userSettingsDao = settingsDao,
            repository = repo,
        )

        val result = useCase(listOf(1L, 2L))

        assertTrue(result is BulkExportResult.Queued)
        val queued = result as BulkExportResult.Queued
        assertEquals("queued", queued.status)
        assertEquals(listOf(1L, 2L), repo.lastEnqueuedBookIds)
        assertEquals("reader@kindle.com", repo.lastEnqueuedEmail)
    }

    @Test
    fun queuedResultContainsWorkId() = runTest {
        val libraryDao = FakeLibraryItemDao(mapOf(1L to book(id = 1L)))
        val settingsDao = FakeUserSettingsDao(
            settings = UserSettingsEntity(kindleEmail = "user@kindle.com"),
        )
        val repo = FakeBulkExportJobQueue()
        val useCase = createUseCase(
            libraryItemDao = libraryDao,
            userSettingsDao = settingsDao,
            repository = repo,
        )

        val result = useCase(listOf(1L))

        assertTrue(result is BulkExportResult.Queued)
        val queued = result as BulkExportResult.Queued
        assertEquals("test-job-id", queued.jobId)
        assertEquals(java.util.UUID.fromString("00000000-0000-0000-0000-000000000001"), queued.workId)
    }

    @Test
    fun deduplicatesBookIds() = runTest {
        val libraryDao = FakeLibraryItemDao(mapOf(1L to book(id = 1L)))
        val settingsDao = FakeUserSettingsDao(
            settings = UserSettingsEntity(kindleEmail = "user@free.kindle.com"),
        )
        val repo = FakeBulkExportJobQueue()
        val useCase = createUseCase(
            libraryItemDao = libraryDao,
            userSettingsDao = settingsDao,
            repository = repo,
        )

        useCase(listOf(1L, 1L, 1L))

        assertEquals(listOf(1L), repo.lastEnqueuedBookIds)
    }

    // --- Helpers ---

    private fun createUseCase(
        libraryItemDao: LibraryItemDao = FakeLibraryItemDao(emptyMap()),
        userSettingsDao: UserSettingsDao = FakeUserSettingsDao(null),
        repository: BulkExportJobQueue = FakeBulkExportJobQueue(),
    ): CreateBulkExportUseCase = CreateBulkExportUseCase(
        libraryItemDao = libraryItemDao,
        userSettingsDao = userSettingsDao,
        bulkExportJobQueue = repository,
    )

    private fun book(id: Long) = LibraryItemEntity(
        id = id,
        title = "Book $id",
        author = "Author",
        seriesName = "",
        mediaType = MediaType.EBOOK,
        format = MediaFormat.EPUB,
        source = ContentSource.LOCAL,
    )

    // Fake DAOs

    private class FakeLibraryItemDao(
        private val items: Map<Long, LibraryItemEntity>,
    ) : LibraryItemDao {
        override fun observeAll() = throw NotImplementedError()
        override suspend fun getById(id: Long): LibraryItemEntity? = items[id]
        override fun observeById(id: Long) = throw NotImplementedError()
        override suspend fun getAllSync() = throw NotImplementedError()
        override suspend fun getPendingDebridDownloads() = throw NotImplementedError()
        override suspend fun getPausedDownloads() = throw NotImplementedError()
        override suspend fun getRetryableFailedDownloads(maxAttempts: Int) = throw NotImplementedError()
        override suspend fun getBySource(source: String, sourceId: String) = throw NotImplementedError()
        override fun search(query: String, limit: Int) = throw NotImplementedError()
        override fun searchWithProgress(
            query: String,
            mediaType: String?,
            includeFinished: Boolean,
            includeUnfinished: Boolean,
            limit: Int,
        ) = throw NotImplementedError()
        override fun observeByType(mediaType: String) = throw NotImplementedError()
        override fun observeInProgress() = throw NotImplementedError()
        override fun observeDownloadedItems() = throw NotImplementedError()
        override suspend fun getDownloadedItems() = throw NotImplementedError()
        override fun countActiveDownloads() = throw NotImplementedError()
        override suspend fun insert(item: LibraryItemEntity) = throw NotImplementedError()
        override suspend fun insertAll(items: List<LibraryItemEntity>) = throw NotImplementedError()
        override suspend fun update(item: LibraryItemEntity) = throw NotImplementedError()
        override suspend fun updateMetadata(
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
        ) = throw NotImplementedError()
        override suspend fun delete(item: LibraryItemEntity) = throw NotImplementedError()
        override suspend fun deleteById(id: Long) = throw NotImplementedError()
        override suspend fun requestDownloadCancellation(itemId: Long) = throw NotImplementedError()
        override suspend fun isDownloadCancellationRequested(itemId: Long) = throw NotImplementedError()
        override suspend fun getDownloadStatus(itemId: Long) = throw NotImplementedError()
        override suspend fun requestDownloadPause(itemId: Long) = throw NotImplementedError()
        override suspend fun requestDownloadResume(itemId: Long) = throw NotImplementedError()
        override suspend fun clearDownloadCancellation(itemId: Long, status: String, error: String?) =
            throw NotImplementedError()
        override suspend fun clearDownloadStateForItem(itemId: Long) = throw NotImplementedError()
        override suspend fun repairMissingDownloadState(itemId: Long, remoteAudioParts: String?) =
            throw NotImplementedError()
        override suspend fun clearAllDownloadStates() = throw NotImplementedError()
        override suspend fun updateAudiobookDeliveryOverride(itemId: Long, value: String?) =
            throw NotImplementedError()

        override suspend fun getEditionGroupPeers(groupId: String, excludeId: Long): List<LibraryItemEntity> =
            emptyList()

        override fun observeEditionGroupPeers(
            groupId: String,
            excludeId: Long,
        ): Flow<List<LibraryItemEntity>> = throw NotImplementedError()

        override suspend fun countEditionGroup(groupId: String): Int = 0

        override suspend fun updateEditionGroup(itemId: Long, groupId: String?) = Unit

        override suspend fun updateTransferState(
            id: Long,
            mediaType: com.forgeandfable.domain.model.MediaType,
            format: com.forgeandfable.domain.model.MediaFormat,
            fileSize: Long,
            remoteUrl: String?,
            localFilePath: String?,
            localPartPaths: String?,
            torBoxAudioParts: String?,
            torBoxTorrentId: Int?,
            torBoxFileId: Int?,
            realDebridTorrentId: String?,
            realDebridFileId: Int?,
            downloadStatus: com.forgeandfable.domain.model.DownloadStatus,
            downloadError: String?,
            retryCount: Int,
            downloadCancellationRequested: Boolean,
        ) = Unit

        override suspend fun updateLastOpenedAt(itemId: Long, lastOpenedAt: Long) = Unit

        override suspend fun updateFinishedState(itemId: Long, isFinished: Boolean) = Unit

        override suspend fun getEditionLinkCandidates(mediaType: String): List<LibraryItemEntity> =
            emptyList()

        override suspend fun updateDownloadProgress(itemId: Long, progress: Float) =
            throw NotImplementedError()
        override suspend fun getWithProgress(id: Long) = throw NotImplementedError()
        override fun observeAllWithProgress() = throw NotImplementedError()
    }

    private class FakeUserSettingsDao(
        private val settings: UserSettingsEntity?,
    ) : UserSettingsDao {
        override fun observe() = throw NotImplementedError()
        override suspend fun get(): UserSettingsEntity? = settings
        override suspend fun upsert(settings: UserSettingsEntity) = throw NotImplementedError()
    }

    private class FakeBulkExportJobQueue : BulkExportJobQueue {
        var lastEnqueuedBookIds: List<Long> = emptyList()
            private set
        var lastEnqueuedEmail: String = ""
            private set

        override suspend fun createAndEnqueue(bookIds: List<Long>, destinationEmail: String): BulkExportJobQueue.CreatedJob {
            lastEnqueuedBookIds = bookIds
            lastEnqueuedEmail = destinationEmail
            return BulkExportJobQueue.CreatedJob(
                jobId = "test-job-id",
                workId = java.util.UUID.fromString("00000000-0000-0000-0000-000000000001"),
            )
        }
    }
}
