package com.forgeandfable.data.repository

import android.content.Context
import androidx.work.Data
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.forgeandfable.data.local.dao.BulkExportJobDao
import com.forgeandfable.data.local.entity.BulkExportJobEntity
import com.forgeandfable.domain.export.BulkExportJob
import com.forgeandfable.domain.export.BulkExportJobQueue
import com.forgeandfable.domain.export.KindleExportWorker
import com.forgeandfable.domain.export.toDomain
import com.forgeandfable.domain.export.toEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

/**
 * Repository that persists bulk-export job metadata to Room and enqueues
 * the actual work via WorkManager.
 *
 * In tests the [WorkManager] dependency can be faked by providing a
 * test-double [Context] or by mocking the enqueue call.
 */
open class BulkExportRepository constructor(
    private val jobDao: BulkExportJobDao,
    // Nullable to keep unit-test fakes cheap: test subclasses override
    // [createAndEnqueue] so the Context is never read. Production DI
    // always supplies a non-null Context via @ApplicationContext.
    private val appContext: Context? = null,
) : BulkExportJobQueue {

    /** Observe a single job by its ID. */
    open fun observeJob(jobId: String): Flow<BulkExportJob?> =
        jobDao.observeById(jobId).map { it?.toDomain() }

    /** Observe all jobs, newest first. */
    open fun observeAllJobs(): Flow<List<BulkExportJob>> =
        jobDao.observeAll().map { list -> list.map { it.toDomain() } }

    /** Get recent jobs synchronously (for diagnostics / admin). */
    open suspend fun getRecentJobs(limit: Int = 50): List<BulkExportJob> =
        jobDao.getRecent(limit).map { it.toDomain() }

    /** Get exactly one job without relying on its position in the recent-jobs list. */
    open suspend fun getJob(jobId: String): BulkExportJob? =
        jobDao.getById(jobId)?.toDomain()

    /**
     * Persist a job record with [BulkExportJob.Status.QUEUED] and enqueue
     * the [KindleExportWorker] via WorkManager.
     *
     * @return The generated [BulkExportJobQueue.CreatedJob] containing both IDs.
     */
    open override suspend fun createAndEnqueue(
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

        val input = Data.Builder()
            .putLongArray(KindleExportWorker.KEY_ITEM_IDS, bookIds.toLongArray())
            .putString(KindleExportWorker.KEY_KINDLE_EMAIL, destinationEmail)
            .putString(KindleExportWorker.KEY_JOB_ID, jobId)
            .build()

        val workRequest = OneTimeWorkRequestBuilder<KindleExportWorker>()
            .setInputData(input)
            .build()

        WorkManager.getInstance(requireNotNull(appContext) { "BulkExportRepository.appContext was null; production DI should inject via @ApplicationContext" }).enqueue(workRequest)

        return BulkExportJobQueue.CreatedJob(jobId = jobId, workId = workRequest.id)
    }

    /** Update the status of an existing job. */
    open suspend fun updateStatus(
        jobId: String,
        status: BulkExportJob.Status,
        failureLog: String? = null,
    ) {
        val entity = jobDao.getById(jobId) ?: return
        val now = System.currentTimeMillis()
        jobDao.update(
            entity.copy(
                status = status.name,
                updatedAt = now,
                completedAt = if (status == BulkExportJob.Status.DONE || status == BulkExportJob.Status.FAILED) now else entity.completedAt,
                failureLog = failureLog ?: entity.failureLog,
            )
        )
    }

    /** House-keeping: delete jobs older than the given retention. */
    open suspend fun pruneJobs(olderThanMillis: Long) {
        val cutoff = System.currentTimeMillis() - olderThanMillis
        jobDao.deleteOlderThan(cutoff)
    }
}
