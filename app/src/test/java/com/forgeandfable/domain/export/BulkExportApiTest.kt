package com.forgeandfable.domain.export

import com.forgeandfable.data.local.dao.BulkExportJobDao
import com.forgeandfable.data.local.dao.LibraryItemDao
import com.forgeandfable.data.local.dao.UserSettingsDao
import com.forgeandfable.data.local.entity.BulkExportJobEntity
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.local.entity.UserSettingsEntity
import com.forgeandfable.data.repository.BulkExportRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for [BulkExportApi] — the REST-like API endpoint wrapper.
 *
 * These tests validate:
 * - String ID parsing (including invalid/mixed IDs)
 * - Empty input handling
 * - Delegation to the underlying use case
 * - Response shape: {jobId, status} or {reason}
 * - GET /api/exports/:jobId status polling
 */
class BulkExportApiTest {

    @Test
    fun validRequestReturnsSuccess() = runTest {
        val api = BulkExportApi(
            createBulkExport = FakeCreateBulkExportUseCase(
                result = BulkExportResult.Queued(
                    jobId = "job-123",
                    workId = java.util.UUID.randomUUID(),
                ),
            ),
            bulkExportRepository = FakeBulkExportRepository(),
        )

        val response = api.createBulkExport(
            BulkExportRequest(bookIds = listOf("1", "2", "3")),
        )

        assertTrue(response is BulkExportResponse.Success)
        val success = response as BulkExportResponse.Success
        assertEquals("job-123", success.jobId)
        assertEquals("queued", success.status)
    }

    @Test
    fun successResponseContainsWorkId() = runTest {
        val workId = java.util.UUID.fromString("11111111-2222-3333-4444-555555555555")
        val api = BulkExportApi(
            createBulkExport = FakeCreateBulkExportUseCase(
                result = BulkExportResult.Queued(jobId = "job-789", workId = workId),
            ),
            bulkExportRepository = FakeBulkExportRepository(),
        )

        val response = api.createBulkExport(BulkExportRequest(bookIds = listOf("9")))

        assertTrue(response is BulkExportResponse.Success)
        val success = response as BulkExportResponse.Success
        assertEquals(workId, success.workId)
    }

    @Test
    fun invalidBookIdsAreFilteredOut() = runTest {
        val useCase = FakeCreateBulkExportUseCase(
            result = BulkExportResult.Queued(
                jobId = "job-456",
                workId = java.util.UUID.randomUUID(),
            ),
        )
        val api = BulkExportApi(
            createBulkExport = useCase,
            bulkExportRepository = FakeBulkExportRepository(),
        )

        val response = api.createBulkExport(
            BulkExportRequest(bookIds = listOf("abc", "42", "", "7")),
        )

        assertTrue(response is BulkExportResponse.Success)
        // Only the two parseable IDs should reach the use case
        assertEquals(listOf(42L, 7L), useCase.lastReceivedBookIds)
    }

    @Test
    fun emptyBookIdListReturnsError() = runTest {
        val api = BulkExportApi(
            createBulkExport = FakeCreateBulkExportUseCase(
                result = BulkExportResult.Queued(
                    jobId = "unused",
                    workId = java.util.UUID.randomUUID(),
                ),
            ),
            bulkExportRepository = FakeBulkExportRepository(),
        )

        val response = api.createBulkExport(BulkExportRequest(bookIds = emptyList()))

        assertTrue(response is BulkExportResponse.Error)
        assertEquals("No valid book IDs provided", (response as BulkExportResponse.Error).reason)
    }

    @Test
    fun allNonNumericIdsReturnError() = runTest {
        val api = BulkExportApi(
            createBulkExport = FakeCreateBulkExportUseCase(
                result = BulkExportResult.Queued(
                    jobId = "unused",
                    workId = java.util.UUID.randomUUID(),
                ),
            ),
            bulkExportRepository = FakeBulkExportRepository(),
        )

        val response = api.createBulkExport(
            BulkExportRequest(bookIds = listOf("abc", "xyz", "@#$")),
        )

        assertTrue(response is BulkExportResponse.Error)
        assertEquals("No valid book IDs provided", (response as BulkExportResponse.Error).reason)
    }

    @Test
    fun useCaseInvalidReturnsError() = runTest {
        val api = BulkExportApi(
            createBulkExport = FakeCreateBulkExportUseCase(
                result = BulkExportResult.Invalid("Kindle email not configured"),
            ),
            bulkExportRepository = FakeBulkExportRepository(),
        )

        val response = api.createBulkExport(
            BulkExportRequest(bookIds = listOf("1")),
        )

        assertTrue(response is BulkExportResponse.Error)
        assertEquals("Kindle email not configured", (response as BulkExportResponse.Error).reason)
    }

    @Test
    fun singleBookIdReturnsSuccess() = runTest {
        val api = BulkExportApi(
            createBulkExport = FakeCreateBulkExportUseCase(
                result = BulkExportResult.Queued(
                    jobId = "single-job",
                    workId = java.util.UUID.randomUUID(),
                ),
            ),
            bulkExportRepository = FakeBulkExportRepository(),
        )

        val response = api.createBulkExport(BulkExportRequest(bookIds = listOf("99")))

        assertTrue(response is BulkExportResponse.Success)
        assertEquals("single-job", (response as BulkExportResponse.Success).jobId)
    }

    @Test
    fun duplicateIdsArePreservedForUseCaseToDeduplicate() = runTest {
        val useCase = FakeCreateBulkExportUseCase(
            result = BulkExportResult.Queued(
                jobId = "job-dup",
                workId = java.util.UUID.randomUUID(),
            ),
        )
        val api = BulkExportApi(
            createBulkExport = useCase,
            bulkExportRepository = FakeBulkExportRepository(),
        )

        api.createBulkExport(BulkExportRequest(bookIds = listOf("5", "5", "5")))

        // The use case receives the list; deduplication is its responsibility
        assertEquals(listOf(5L, 5L, 5L), useCase.lastReceivedBookIds)
    }

    @Test
    fun getExportStatusReturnsNullWhenJobNotFound() = runTest {
        val api = BulkExportApi(
            createBulkExport = FakeCreateBulkExportUseCase(
                result = BulkExportResult.Queued(
                    jobId = "job-1",
                    workId = java.util.UUID.randomUUID(),
                ),
            ),
            bulkExportRepository = FakeBulkExportRepository(),
        )

        val status = api.getExportStatus("nonexistent")
        assertNull(status)
    }

    @Test
    fun getExportStatusReturnsMappedStatus() = runTest {
        val repo = FakeBulkExportRepository()
        repo.stubJobs = listOf(
            BulkExportJob(
                id = "job-abc",
                userId = "local",
                bookIds = listOf(1L, 2L),
                destinationEmail = "kindle@test.com",
                status = BulkExportJob.Status.DONE,
                createdAt = 0L,
                updatedAt = 0L,
            )
        )
        val api = BulkExportApi(
            createBulkExport = FakeCreateBulkExportUseCase(
                result = BulkExportResult.Queued(
                    jobId = "job-1",
                    workId = java.util.UUID.randomUUID(),
                ),
            ),
            bulkExportRepository = repo,
        )

        val status = api.getExportStatus("job-abc")
        assertTrue(status != null)
        assertEquals(KindleExportStatus.State.DONE, status!!.state)
        assertEquals(2, status.totalBooks)
    }

    // --- Fakes ---

    private class FakeCreateBulkExportUseCase(
        private val result: BulkExportResult,
    ) : CreateBulkExportUseCase(
        libraryItemDao = StubLibraryItemDao(),
        userSettingsDao = StubUserSettingsDao(),
        bulkExportJobQueue = StubBulkExportJobQueue(),
    ) {
        var lastReceivedBookIds: List<Long> = emptyList()
            private set

        override suspend operator fun invoke(bookIds: List<Long>): BulkExportResult {
            lastReceivedBookIds = bookIds
            return result
        }
    }

    private class FakeBulkExportRepository : BulkExportRepository(
        jobDao = FakeBulkExportJobDao(),
        appContext = null,
    ) {
        var stubJobs: List<BulkExportJob> = emptyList()

        override suspend fun getRecentJobs(limit: Int): List<BulkExportJob> =
            stubJobs.take(limit)
    }

    private class StubLibraryItemDao : LibraryItemDao {
        override fun observeAll() = throw NotImplementedError()
        override suspend fun getById(id: Long): LibraryItemEntity? = null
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

    private class StubUserSettingsDao : UserSettingsDao {
        override fun observe() = throw NotImplementedError()
        override suspend fun get(): UserSettingsEntity? = null
        override suspend fun upsert(settings: UserSettingsEntity) = throw NotImplementedError()
    }

    private class StubBulkExportJobQueue : BulkExportJobQueue {
        override suspend fun createAndEnqueue(
            bookIds: List<Long>,
            destinationEmail: String,
        ): BulkExportJobQueue.CreatedJob = throw NotImplementedError()
    }

    private class FakeBulkExportJobDao : BulkExportJobDao {
        override suspend fun insert(job: BulkExportJobEntity) = Unit
        override suspend fun update(job: BulkExportJobEntity) = Unit
        override suspend fun getById(id: String): BulkExportJobEntity? = null
        override fun observeById(id: String) = throw NotImplementedError()
        override fun observeAll() = throw NotImplementedError()
        override suspend fun getRecent(limit: Int) = emptyList<BulkExportJobEntity>()
        override suspend fun deleteOlderThan(cutoffMillis: Long) = Unit
    }
}
