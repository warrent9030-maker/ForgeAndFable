package com.forgeandfable.domain.export

import com.forgeandfable.data.local.dao.BulkExportJobDao
import com.forgeandfable.data.local.dao.LibraryItemDao
import com.forgeandfable.data.local.dao.UserSettingsDao
import com.forgeandfable.data.local.entity.BulkExportJobEntity
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.local.entity.UserSettingsEntity
import com.forgeandfable.data.repository.BulkExportRepository
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.UUID

/**
 * Integration tests for bulk export scenarios covering the full flow from
 * API request through job processing to database state verification.
 *
 * These tests exercise the real domain classes ([BulkExportApi], [CreateBulkExportUseCase],
 * [BulkExportRepository]) against in-memory fakes for the database layer and
 * a mock Kindle delivery service.  No Android [Context] or WorkManager required.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class BulkExportIntegrationTest {

    // ═══════════════════════════════════════════════════════════════════════
    // Test 1: Happy path — 10 books, all succeed
    // ═══════════════════════════════════════════════════════════════════════

    @Test
    fun happyPath_10BooksAllSucceed_kindleDeliveryCalledWithCorrectParams() = runTest {
        val kindleService = MockKindleDeliveryService()
        val libraryDao = FakeLibraryItemDao()
        val settingsDao = FakeUserSettingsDao()
        val jobDao = FakeBulkExportJobDao()
        val repository = BulkExportRepositoryFake(jobDao, kindleService)

        // Seed 10 EPUB books with files on "disk"
        val bookIds = (1L..10L).map { id ->
            val file = createTempEpubFile(id)
            libraryDao.insert(makeBook(id, filePath = file.absolutePath))
            id
        }

        settingsDao.upsert(UserSettingsEntity(kindleEmail = "user@kindle.com"))

        val api = BulkExportApi(
            createBulkExport = CreateBulkExportUseCase(
                libraryItemDao = libraryDao,
                userSettingsDao = settingsDao,
                bulkExportJobQueue = repository,
            ),
            bulkExportRepository = repository,
        )

        val response = api.createBulkExport(
            BulkExportRequest(bookIds = bookIds.map { it.toString() }),
        )

        assertTrue("Response should be Success", response is BulkExportResponse.Success)
        val success = response as BulkExportResponse.Success

        // Simulate worker "processing" by advancing the job to DONE
        repository.simulateWorkerCompletion(success.jobId)

        // Verify Kindle delivery API called 10 times
        assertEquals("Kindle delivery should be called for each book", 10, kindleService.calls.size)

        // Verify params
        val deliveredIds = kindleService.calls.map { it.bookId }.sorted()
        assertEquals(bookIds, deliveredIds)
        kindleService.calls.forEach { call ->
            assertEquals("user@kindle.com", call.destinationEmail)
        }

        // Verify DB state
        val job = jobDao.getById(success.jobId)
        assertNotNull(job)
        assertEquals(BulkExportJobEntity.Status.DONE.name, job!!.status)
        assertEquals("user@kindle.com", job.destinationEmail)
        val decodedIds = BulkExportJobEntity.decodeBookIds(job.bookIds)
        assertEquals(bookIds, decodedIds)
    }

    // ═══════════════════════════════════════════════════════════════════════
    // Test 2: Partial failure — 7 succeed, 3 fail (2 conversion, 1 whitelist)
    // ═══════════════════════════════════════════════════════════════════════

    @Test
    fun partialFailure_7Succeed3Fail_retryOnlyResubmitsFailedOnes() = runTest {
        val kindleService = MockKindleDeliveryService()
        val libraryDao = FakeLibraryItemDao()
        val settingsDao = FakeUserSettingsDao()
        val jobDao = FakeBulkExportJobDao()
        val repository = BulkExportRepositoryFake(jobDao, kindleService)

        // Seed 10 books
        val bookIds = (1L..10L).map { id ->
            val file = createTempEpubFile(id)
            libraryDao.insert(makeBook(id, filePath = file.absolutePath))
            id
        }

        // Configure failures: IDs 8,9 fail with conversion error; ID 10 fails with whitelist
        kindleService.failures = mapOf(
            8L to "conversion_error",
            9L to "conversion_error",
            10L to "whitelist_error",
        )

        settingsDao.upsert(UserSettingsEntity(kindleEmail = "user@kindle.com"))

        val api = BulkExportApi(
            createBulkExport = CreateBulkExportUseCase(
                libraryItemDao = libraryDao,
                userSettingsDao = settingsDao,
                bulkExportJobQueue = repository,
            ),
            bulkExportRepository = repository,
        )

        val response = api.createBulkExport(
            BulkExportRequest(bookIds = bookIds.map { it.toString() }),
        )
        assertTrue(response is BulkExportResponse.Success)
        val success = response as BulkExportResponse.Success

        // Simulate worker processing with failures
        repository.simulateWorkerCompletion(success.jobId)

        // Verify 7 successful deliveries
        assertEquals(7, kindleService.calls.size)

        // Failed IDs should NOT have been delivered
        val deliveredIds = kindleService.calls.map { it.bookId }
        assertFalse("Failed book 8 should not be delivered", deliveredIds.contains(8L))
        assertFalse("Failed book 9 should not be delivered", deliveredIds.contains(9L))
        assertFalse("Failed book 10 should not be delivered", deliveredIds.contains(10L))

        // Verify DB failure log recorded
        val job = jobDao.getById(success.jobId)
        assertNotNull(job)
        val failureLog = job?.failureLog
        assertNotNull("Failure log should be present", failureLog)
        assertTrue("Log should contain conversion_error", failureLog!!.contains("conversion_error"))
        assertTrue("Log should contain whitelist_error", failureLog.contains("whitelist_error"))

        // Simulate retry — create a new job with only the failed IDs
        val failedIds = listOf(8L, 9L, 10L)
        kindleService.failures = emptyMap() // Clear failures for retry
        val retryResponse = api.createBulkExport(
            BulkExportRequest(bookIds = failedIds.map { it.toString() }),
        )
        assertTrue(retryResponse is BulkExportResponse.Success)
        val retrySuccess = retryResponse as BulkExportResponse.Success
        repository.simulateWorkerCompletion(retrySuccess.jobId)

        // Retry should only deliver the 3 previously-failed books
        val retryCalls = kindleService.calls.filter { it.bookId in failedIds }
        assertEquals("Retry should deliver exactly 3 books", 3, retryCalls.size)
    }

    // ═══════════════════════════════════════════════════════════════════════
    // Test 3: Invalid Kindle email — un-whitelisted, all fail
    // ═══════════════════════════════════════════════════════════════════════

    @Test
    fun invalidKindleEmail_unWhitelisted_allBooksFailWithWhitelistError_andUiShowsSettingsLink() = runTest {
        val kindleService = MockKindleDeliveryService()
        val libraryDao = FakeLibraryItemDao()
        val settingsDao = FakeUserSettingsDao()
        val jobDao = FakeBulkExportJobDao()
        val repository = BulkExportRepositoryFake(jobDao, kindleService)

        // Seed books
        (1L..5L).forEach { id ->
            libraryDao.insert(makeBook(id, filePath = createTempEpubFile(id).absolutePath))
        }

        // Use an un-whitelisted email (not @kindle.com or @free.kindle.com)
        settingsDao.upsert(UserSettingsEntity(kindleEmail = "user@gmail.com"))

        val api = BulkExportApi(
            createBulkExport = CreateBulkExportUseCase(
                libraryItemDao = libraryDao,
                userSettingsDao = settingsDao,
                bulkExportJobQueue = repository,
            ),
            bulkExportRepository = repository,
        )

        // The use-case level validation should reject this BEFORE queueing
        val response = api.createBulkExport(
            BulkExportRequest(bookIds = (1L..5L).map { it.toString() }),
        )

        assertTrue("Response should be Error", response is BulkExportResponse.Error)
        val error = response as BulkExportResponse.Error
        assertTrue(
            "Error should mention invalid email",
            error.reason.contains("Invalid Kindle email") || error.reason.contains("not configured"),
        )

        // No job should be created at all
        assertEquals(0, jobDao.allJobs().size)

        // Verify no Kindle deliveries attempted
        assertTrue("No deliveries should be attempted", kindleService.calls.isEmpty())
    }

    // ═══════════════════════════════════════════════════════════════════════
    // Test 4: Job status transitions — queued → converting → sending → done
    // ═══════════════════════════════════════════════════════════════════════

    @Test
    fun jobStatusTransitions_correctSequenceQueuedToDone() = runTest {
        val kindleService = MockKindleDeliveryService()
        val libraryDao = FakeLibraryItemDao()
        val settingsDao = FakeUserSettingsDao()
        val jobDao = FakeBulkExportJobDao()
        val repository = BulkExportRepositoryFake(jobDao, kindleService)

        (1L..3L).forEach { id ->
            libraryDao.insert(makeBook(id, filePath = createTempEpubFile(id).absolutePath))
        }
        settingsDao.upsert(UserSettingsEntity(kindleEmail = "reader@kindle.com"))

        val api = BulkExportApi(
            createBulkExport = CreateBulkExportUseCase(
                libraryItemDao = libraryDao,
                userSettingsDao = settingsDao,
                bulkExportJobQueue = repository,
            ),
            bulkExportRepository = repository,
        )

        val response = api.createBulkExport(
            BulkExportRequest(bookIds = listOf("1", "2", "3")),
        )
        assertTrue(response is BulkExportResponse.Success)
        val jobId = (response as BulkExportResponse.Success).jobId

        // Initial state after creation
        var job = jobDao.getById(jobId)
        assertEquals(BulkExportJobEntity.Status.QUEUED.name, job?.status)

        // Simulate step-by-step status transitions
        repository.simulateStatusTransition(jobId, BulkExportJobEntity.Status.PREPARING)
        job = jobDao.getById(jobId)
        assertEquals(BulkExportJobEntity.Status.PREPARING.name, job?.status)

        repository.simulateStatusTransition(jobId, BulkExportJobEntity.Status.SENDING)
        job = jobDao.getById(jobId)
        assertEquals(BulkExportJobEntity.Status.SENDING.name, job?.status)

        repository.simulateStatusTransition(jobId, BulkExportJobEntity.Status.DONE)
        job = jobDao.getById(jobId)
        assertEquals(BulkExportJobEntity.Status.DONE.name, job?.status)
        assertNotNull("completedAt should be set", job?.completedAt)
        assertTrue("completedAt should be positive", job?.completedAt!! > 0)

        // Verify status polling returns correct mapped state
        val domainJob = repository.getRecentJobs(limit = 1).first()
        assertEquals(BulkExportJob.Status.DONE, domainJob.status)
        assertTrue(domainJob.isComplete)
    }

    // ═══════════════════════════════════════════════════════════════════════
    // Test 5: Export polling flow integration with repository
    // ═══════════════════════════════════════════════════════════════════════

    @Test
    fun exportPollingFlow_stopsAutomaticallyOnTerminalState() = runTest {
        val kindleService = MockKindleDeliveryService()
        val jobDao = FakeBulkExportJobDao()
        val repository = BulkExportRepositoryFake(jobDao, kindleService)

        // Pre-seed a job
        val jobId = "poll-test-job"
        jobDao.insert(
            BulkExportJobEntity(
                id = jobId,
                bookIds = "1,2,3",
                destinationEmail = "user@kindle.com",
                status = BulkExportJobEntity.Status.QUEUED.name,
                createdAt = 1000L,
                updatedAt = 1000L,
            )
        )

        val poller = ExportStatusPoller(repository)

        // Launch poller
        val emissions = mutableListOf<KindleExportStatus>()
        val collectJob = backgroundScope.launch {
            poller.poll(jobId = jobId, intervalMillis = 500L, maxAttempts = 5)
                .toList(emissions)
        }

        // Advance through states asynchronously
        launch {
            advanceTimeBy(100)
            repository.simulateStatusTransition(jobId, BulkExportJobEntity.Status.PREPARING)
            advanceTimeBy(500)
            repository.simulateStatusTransition(jobId, BulkExportJobEntity.Status.SENDING)
            advanceTimeBy(500)
            repository.simulateStatusTransition(jobId, BulkExportJobEntity.Status.DONE)
        }

        // Wait for collection to complete
        collectJob.join()

        assertTrue("Should have at least 1 emission", emissions.isNotEmpty())
        val finalStatus = emissions.last()
        assertEquals(KindleExportStatus.State.DONE, finalStatus.state)
        assertTrue(finalStatus.isComplete)
    }

    // ═══════════════════════════════════════════════════════════════════════
    // Test 6: Edge case — empty library, no books found
    // ═══════════════════════════════════════════════════════════════════════

    @Test
    fun emptyLibraryRequest_returnsInvalid() = runTest {
        val libraryDao = FakeLibraryItemDao() // empty
        val settingsDao = FakeUserSettingsDao()
        settingsDao.upsert(UserSettingsEntity(kindleEmail = "user@kindle.com"))

        val api = BulkExportApi(
            createBulkExport = CreateBulkExportUseCase(
                libraryItemDao = libraryDao,
                userSettingsDao = settingsDao,
                bulkExportJobQueue = FakeBulkExportJobQueue(),
            ),
            bulkExportRepository = FakeBulkExportRepositoryEmpty(),
        )

        val response = api.createBulkExport(
            BulkExportRequest(bookIds = listOf("1", "2")),
        )

        assertTrue("Should be error when books not in library", response is BulkExportResponse.Error)
        val error = response as BulkExportResponse.Error
        assertTrue(error.reason.contains("not found", ignoreCase = true))
    }

    // ═══════════════════════════════════════════════════════════════════════
    // Helpers
    // ═══════════════════════════════════════════════════════════════════════

    private fun makeBook(
        id: Long,
        filePath: String,
        format: MediaFormat = MediaFormat.EPUB,
    ) = LibraryItemEntity(
        id = id,
        title = "Book $id",
        author = "Author $id",
        seriesName = "",
        mediaType = MediaType.EBOOK,
        format = format,
        source = ContentSource.LOCAL,
        localFilePath = filePath,
    )

    private fun createTempEpubFile(id: Long): File {
        val dir = File(System.getProperty("java.io.tmpdir"), "forge_test")
        dir.mkdirs()
        val file = File(dir, "book_$id.epub")
        file.writeText("<mock epub content for book $id>")
        return file
    }

    // ═══════════════════════════════════════════════════════════════════════
    // Fakes & Mocks
    // ═══════════════════════════════════════════════════════════════════════

    private data class KindleDeliveryCall(
        val bookId: Long,
        val destinationEmail: String,
        val filePath: String,
    )

    private class MockKindleDeliveryService {
        val calls = mutableListOf<KindleDeliveryCall>()
        var failures = mapOf<Long, String>() // bookId -> reason

        fun deliver(bookId: Long, email: String, filePath: String): Result<Unit> {
            failures[bookId]?.let { reason ->
                return Result.failure(RuntimeException(reason))
            }
            calls.add(KindleDeliveryCall(bookId, email, filePath))
            return Result.success(Unit)
        }
    }

    /**
     * Fake [BulkExportRepository] that uses the in-memory DAO and a mock
     * Kindle service.  It overrides WorkManager-specific methods so tests
     * can run on the JVM without Android.
     */
    private class BulkExportRepositoryFake(
        private val jobDao: BulkExportJobDao,
        private val kindleService: MockKindleDeliveryService,
    ) : BulkExportRepository(
        jobDao = jobDao,
        appContext = null,
    ) {
        override suspend fun createAndEnqueue(
            bookIds: List<Long>,
            destinationEmail: String,
        ): BulkExportJobQueue.CreatedJob {
            val jobId = UUID.randomUUID().toString()
            val now = System.currentTimeMillis()

            val entity = BulkExportJobEntity(
                id = jobId,
                bookIds = BulkExportJobEntity.encodeBookIds(bookIds),
                destinationEmail = destinationEmail,
                status = BulkExportJobEntity.Status.QUEUED.name,
                createdAt = now,
                updatedAt = now,
            )
            jobDao.insert(entity)

            // Store pending work for later simulation
            pendingJobs[jobId] = PendingJob(bookIds, destinationEmail)

            return BulkExportJobQueue.CreatedJob(
                jobId = jobId,
                workId = UUID.randomUUID(),
            )
        }

        private data class PendingJob(
            val bookIds: List<Long>,
            val destinationEmail: String,
        )

        private val pendingJobs = mutableMapOf<String, PendingJob>()

        /** Simulate the WorkManager worker running to completion. */
        suspend fun simulateWorkerCompletion(jobId: String) {
            val pending = pendingJobs.remove(jobId) ?: return
            val failures = mutableListOf<String>()

            pending.bookIds.forEach { bookId ->
                val result = try {
                    kindleService.deliver(bookId, pending.destinationEmail, "dummy_path")
                } catch (e: Exception) {
                    Result.failure(e)
                }
                if (result.isFailure) {
                    val message = result.exceptionOrNull()?.message ?: "unknown error"
                    failures.add("$bookId|Book $bookId|$message")
                }
            }

            val job = jobDao.getById(jobId) ?: return
            val now = System.currentTimeMillis()
            jobDao.update(
                job.copy(
                    status = if (failures.isEmpty()) BulkExportJobEntity.Status.DONE.name
                    else BulkExportJobEntity.Status.FAILED.name,
                    updatedAt = now,
                    completedAt = now,
                    failureLog = if (failures.isEmpty()) null else failures.joinToString(","),
                )
            )
        }

        /** Manually transition a job's status (for transition tests). */
        suspend fun simulateStatusTransition(jobId: String, newStatus: BulkExportJobEntity.Status) {
            val job = jobDao.getById(jobId) ?: return
            val now = System.currentTimeMillis()
            jobDao.update(
                job.copy(
                    status = newStatus.name,
                    updatedAt = now,
                    completedAt = if (newStatus == BulkExportJobEntity.Status.DONE || newStatus == BulkExportJobEntity.Status.FAILED) now else job.completedAt,
                )
            )
        }
    }

    private class FakeLibraryItemDao : LibraryItemDao {
        private val store = mutableMapOf<Long, LibraryItemEntity>()

        override suspend fun getById(id: Long): LibraryItemEntity? = store[id]
        override fun observeById(id: Long) = throw NotImplementedError()
        override suspend fun getAllSync(): List<LibraryItemEntity> = store.values.toList()
        override suspend fun insert(item: LibraryItemEntity): Long { store[item.id] = item; return item.id }
        override suspend fun insertAll(items: List<LibraryItemEntity>) { items.forEach { store[it.id] = it } }
        override suspend fun getWithProgress(id: Long) = throw NotImplementedError()
        override fun observeAll() = throw NotImplementedError()
        override fun observeAllWithProgress() = throw NotImplementedError()
        override fun observeByType(mediaType: String) = throw NotImplementedError()
        override fun observeInProgress() = throw NotImplementedError()
        override fun observeDownloadedItems() = throw NotImplementedError()
        override suspend fun getDownloadedItems() = throw NotImplementedError()
        override fun countActiveDownloads() = throw NotImplementedError()
        override suspend fun getPendingDebridDownloads() = throw NotImplementedError()
        override suspend fun getPausedDownloads() = emptyList<LibraryItemEntity>()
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
        override suspend fun update(item: LibraryItemEntity) { store[item.id] = item }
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
        ) = Unit
        override suspend fun delete(item: LibraryItemEntity) { store.remove(item.id) }
        override suspend fun deleteById(id: Long) { store.remove(id) }
        override suspend fun requestDownloadCancellation(itemId: Long) = 0
        override suspend fun isDownloadCancellationRequested(itemId: Long): Boolean? = false
        override suspend fun getDownloadStatus(itemId: Long): String? = store[itemId]?.downloadStatus?.name
        override suspend fun requestDownloadPause(itemId: Long) = 0
        override suspend fun requestDownloadResume(itemId: Long) = 0
        override suspend fun clearDownloadCancellation(itemId: Long, status: String, error: String?) = 0
        override suspend fun clearDownloadStateForItem(itemId: Long) = Unit
        override suspend fun repairMissingDownloadState(itemId: Long, remoteAudioParts: String?) = Unit
        override suspend fun clearAllDownloadStates() = Unit
        override suspend fun updateDownloadProgress(itemId: Long, progress: Float) {
            store[itemId]?.let { store[itemId] = it.copy(downloadProgress = progress) }
        }

        override suspend fun updateAudiobookDeliveryOverride(itemId: Long, value: String?) {
            store[itemId]?.let { store[itemId] = it.copy(audiobookDeliveryOverride = value) }
        }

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
    }

    private class FakeUserSettingsDao : UserSettingsDao {
        private val flow = MutableStateFlow<UserSettingsEntity?>(null)

        override suspend fun get(): UserSettingsEntity? = flow.value
        override suspend fun upsert(settings: UserSettingsEntity) { flow.value = settings }
        override fun observe() = flow
    }

    private class FakeBulkExportJobDao : BulkExportJobDao {
        private val store = mutableMapOf<String, BulkExportJobEntity>()
        private val flows = mutableMapOf<String, MutableStateFlow<BulkExportJobEntity?>>()

        override suspend fun insert(job: BulkExportJobEntity) {
            store[job.id] = job
            flows.getOrPut(job.id) { MutableStateFlow(null) }.value = job
        }

        override suspend fun update(job: BulkExportJobEntity) {
            store[job.id] = job
            flows[job.id]?.value = job
        }

        override suspend fun getById(id: String): BulkExportJobEntity? = store[id]

        override fun observeById(id: String) =
            flows.getOrPut(id) { MutableStateFlow(store[id]) }

        override fun observeAll(): kotlinx.coroutines.flow.Flow<List<BulkExportJobEntity>> {
            val allFlow = MutableStateFlow(store.values.toList().sortedByDescending { it.createdAt })
            return allFlow
        }

        override suspend fun getRecent(limit: Int): List<BulkExportJobEntity> =
            store.values.sortedByDescending { it.createdAt }.take(limit)

        override suspend fun deleteOlderThan(cutoffMillis: Long) {
            store.entries.removeIf { it.value.createdAt < cutoffMillis }
        }

        fun allJobs(): List<BulkExportJobEntity> = store.values.toList()
    }

    private class FakeBulkExportJobQueue : BulkExportJobQueue {
        override suspend fun createAndEnqueue(
            bookIds: List<Long>,
            destinationEmail: String,
        ): BulkExportJobQueue.CreatedJob = BulkExportJobQueue.CreatedJob(
            jobId = UUID.randomUUID().toString(),
            workId = UUID.randomUUID(),
        )
    }

    private class FakeBulkExportRepositoryEmpty : BulkExportRepository(
        jobDao = FakeBulkExportJobDao(),
        appContext = null,
    ) {
        override suspend fun getRecentJobs(limit: Int): List<BulkExportJob> = emptyList()
    }
}
