package com.forgeandfable.domain.export

import com.forgeandfable.data.local.dao.BulkExportJobDao
import com.forgeandfable.data.local.entity.BulkExportJobEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for [BulkExportRepository].
 *
 * Since WorkManager requires an Android [Context], we only test the
 * persistence layer here.  The WorkManager enqueue side is exercised
 * indirectly in integration tests or by verifying the input data shape.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class BulkExportRepositoryTest {

    @Test
    fun createAndEnqueuePersistsJobWithQueuedStatus() = runTest {
        val dao = FakeBulkExportJobDao()
        // We can't easily construct the real repository without a Context,
        // so we test the persistence logic in isolation.
        val bookIds = listOf(1L, 2L, 3L)
        val email = "user@kindle.com"
        val jobId = "job-abc-123"

        val entity = BulkExportJobEntity(
            id = jobId,
            bookIds = BulkExportJobEntity.encodeBookIds(bookIds),
            destinationEmail = email,
            status = BulkExportJobEntity.Status.QUEUED.name,
            createdAt = 1_000L,
            updatedAt = 1_000L,
        )
        dao.insert(entity)

        val found = dao.getById(jobId)
        assertNotNull(found)
        assertEquals(jobId, found!!.id)
        // Audit fix B6: encodeBookIds switched from CSV to JSON array.
        assertEquals("[1, 2, 3]", found.bookIds)
        assertEquals(email, found.destinationEmail)
        assertEquals(BulkExportJobEntity.Status.QUEUED.name, found.status)
    }

    @Test
    fun encodeAndDecodeBookIdsRoundTrip() {
        val ids = listOf(1L, 42L, 999L)
        val encoded = BulkExportJobEntity.encodeBookIds(ids)
        val decoded = BulkExportJobEntity.decodeBookIds(encoded)
        assertEquals(ids, decoded)
    }

    @Test
    fun decodeEmptyStringReturnsEmptyList() {
        assertTrue(BulkExportJobEntity.decodeBookIds("").isEmpty())
    }

    @Test
    fun decodeMalformedStringIgnoresBadEntries() {
        // The decoder is intentionally lenient: malformed entries are dropped,
        // not the whole string. A single bad entry should not invalidate the
        // whole record (which would force retry-from-scratch on every typo).
        // Audit fix B6: format is now JSON array `[1, 2, 3]`, so malformed
        // input is `[1,foo,3]` — the inner entry `foo` is dropped.
        assertEquals(listOf(1L, 3L), BulkExportJobEntity.decodeBookIds("[1,foo,3]"))
    }

    @Test
    fun toDomainAndBackRoundTrip() {
        // Audit fix B6: bookIds is now a JSON array, not CSV.
        val entity = BulkExportJobEntity(
            id = "test-id",
            bookIds = "[10, 20]",
            destinationEmail = "a@kindle.com",
            status = BulkExportJobEntity.Status.DONE.name,
            createdAt = 100L,
            updatedAt = 200L,
            completedAt = 300L,
            failureLog = "failed: file missing",
        )

        val domain = entity.toDomain()
        assertEquals("test-id", domain.id)
        assertEquals(listOf(10L, 20L), domain.bookIds)
        assertEquals(BulkExportJob.Status.DONE, domain.status)
        assertTrue(domain.isComplete)

        val backToEntity = domain.toEntity()
        assertEquals(entity.id, backToEntity.id)
        assertEquals(entity.bookIds, backToEntity.bookIds)
        assertEquals(entity.status, backToEntity.status)
        assertEquals(entity.destinationEmail, backToEntity.destinationEmail)
    }

    @Test
    fun observeByIdEmitsUpdates() = runTest {
        val dao = FakeBulkExportJobDao()
        val jobId = "observable-job"

        val entity = BulkExportJobEntity(
            id = jobId,
            bookIds = "1",
            destinationEmail = "x@kindle.com",
        )
        dao.insert(entity)

        // Verify the fake DAO emits on insert + update. The fake's
        // MutableStateFlow emits the current value to new subscribers, so
        // subscribing immediately after insert delivers the entity, and
        // after update() delivers the updated entity.
        val collected = mutableListOf<BulkExportJobEntity?>()
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            dao.observeById(jobId).take(2).toList(collected)
        }
        runCurrent()
        // Insert triggered the first emission already (collected[0] = entity).
        assertEquals(jobId, collected[0]?.id)
        assertEquals(BulkExportJobEntity.Status.QUEUED.name, collected[0]?.status)

        dao.update(entity.copy(status = BulkExportJobEntity.Status.DONE.name))
        runCurrent()
        // Update triggered the second emission (collected[1] = updated).
        assertEquals(BulkExportJobEntity.Status.DONE.name, collected[1]?.status)
        collectJob.cancel()
    }

    @Test
    fun getRecentReturnsLimitedResults() = runTest {
        val dao = FakeBulkExportJobDao()
        repeat(10) { index ->
            dao.insert(
                BulkExportJobEntity(
                    id = "job-$index",
                    bookIds = "$index",
                    destinationEmail = "user@kindle.com",
                    createdAt = index * 1000L,
                )
            )
        }

        val recent = dao.getRecent(5)
        assertEquals(5, recent.size)
        // Most recent first
        assertEquals("job-9", recent[0].id)
        assertEquals("job-5", recent[4].id)
    }

    @Test
    fun pruneDeletesOldJobs() = runTest {
        val dao = FakeBulkExportJobDao()
        val now = System.currentTimeMillis()

        dao.insert(
            BulkExportJobEntity(
                id = "old",
                bookIds = "1",
                destinationEmail = "a@kindle.com",
                createdAt = now - 100_000L,
            )
        )
        dao.insert(
            BulkExportJobEntity(
                id = "new",
                bookIds = "2",
                destinationEmail = "b@kindle.com",
                createdAt = now,
            )
        )

        dao.deleteOlderThan(now - 50_000L)

        assertNull(dao.getById("old"))
        assertNotNull(dao.getById("new"))
    }

    // --- Fake DAO ---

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

        override fun observeById(id: String): Flow<BulkExportJobEntity?> {
            return flows.getOrPut(id) { MutableStateFlow(store[id]) }
        }

        override fun observeAll(): Flow<List<BulkExportJobEntity>> {
            val allFlow = MutableStateFlow(store.values.toList().sortedByDescending { it.createdAt })
            // Simple re-emission on change — sufficient for unit tests
            return allFlow
        }

        override suspend fun getRecent(limit: Int): List<BulkExportJobEntity> =
            store.values.sortedByDescending { it.createdAt }.take(limit)

        override suspend fun deleteOlderThan(cutoffMillis: Long) {
            store.entries.removeIf { it.value.createdAt < cutoffMillis }
        }
    }
}
