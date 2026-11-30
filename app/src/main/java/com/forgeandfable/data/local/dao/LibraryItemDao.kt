package com.forgeandfable.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Update
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.local.entity.ProgressEntity
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import kotlinx.coroutines.flow.Flow

@Dao
interface LibraryItemDao {

    @Query("SELECT * FROM library_items ORDER BY last_opened_at DESC, added_at DESC")
    fun observeAll(): Flow<List<LibraryItemEntity>>

    @Query("SELECT * FROM library_items WHERE id = :id")
    suspend fun getById(id: Long): LibraryItemEntity?

    /** Reactive single-item read; emits as background workers mutate the row. */
    @Query("SELECT * FROM library_items WHERE id = :id")
    fun observeById(id: Long): Flow<LibraryItemEntity?>

    @Query("SELECT * FROM library_items")
    suspend fun getAllSync(): List<LibraryItemEntity>

    @Query("""
        SELECT * FROM library_items
        WHERE (local_file_path IS NULL OR local_file_path = '')
            AND download_status IN ('QUEUED', 'WAITING', 'READY', 'DOWNLOADING')
        ORDER BY added_at ASC
    """)
    suspend fun getPendingDebridDownloads(): List<LibraryItemEntity>

    @Query("""
        SELECT * FROM library_items
        WHERE (local_file_path IS NULL OR local_file_path = '')
            AND download_status = 'PAUSED'
            AND download_cancellation_requested = 0
        ORDER BY added_at ASC
    """)
    suspend fun getPausedDownloads(): List<LibraryItemEntity>

    @Query("""
        SELECT * FROM library_items
        WHERE download_status = 'FAILED'
            AND retry_count < :maxAttempts
            AND (local_file_path IS NULL OR local_file_path = '')
        ORDER BY added_at ASC
    """)
    suspend fun getRetryableFailedDownloads(maxAttempts: Int): List<LibraryItemEntity>

    @Query("SELECT * FROM library_items WHERE source = :source AND source_id = :sourceId")
    suspend fun getBySource(source: String, sourceId: String): LibraryItemEntity?

    /**
     * Case-insensitive substring search over title, author and file path.
     *
     * A leading `%` cannot use an index, so the read is bounded instead: the
     * `added_at` index supplies the ordering, which lets SQLite walk rows newest
     * first and stop at [limit] matches. Without the bound every keystroke
     * materialised every match in the library.
     */
    @Query("""
        SELECT * FROM library_items 
        WHERE title LIKE '%' || :query || '%' 
           OR author LIKE '%' || :query || '%'
           OR local_file_path LIKE '%' || :query || '%'
        ORDER BY added_at DESC, id DESC
        LIMIT :limit
    """)
    fun search(query: String, limit: Int): Flow<List<LibraryItemEntity>>

    @Query("SELECT * FROM library_items WHERE media_type = :mediaType ORDER BY added_at DESC")
    fun observeByType(mediaType: String): Flow<List<LibraryItemEntity>>

    @Query("SELECT * FROM library_items WHERE is_finished = 0 ORDER BY last_opened_at DESC")
    fun observeInProgress(): Flow<List<LibraryItemEntity>>

    @Query("SELECT * FROM library_items WHERE download_status = 'DOWNLOADED' ORDER BY last_opened_at DESC, added_at DESC")
    fun observeDownloadedItems(): Flow<List<LibraryItemEntity>>

    @Query("SELECT * FROM library_items WHERE download_status = 'DOWNLOADED' ORDER BY last_opened_at DESC, added_at DESC")
    suspend fun getDownloadedItems(): List<LibraryItemEntity>

    @Query("SELECT COUNT(*) FROM library_items WHERE download_status IN ('QUEUED','WAITING','READY','DOWNLOADING','PAUSED')")
    fun countActiveDownloads(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: LibraryItemEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<LibraryItemEntity>)

    @Update
    suspend fun update(item: LibraryItemEntity)

    @Query("""
        UPDATE library_items
        SET title = :title,
            author = :author,
            description = :description,
            narrator = :narrator,
            language = :language,
            abridged = :abridged,
            edition = :edition,
            release_date = :releaseDate,
            cover_url = :coverUrl,
            series_name = :seriesName,
            series_number = :seriesNumber
        WHERE id = :id
    """)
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
    )

    @Delete
    suspend fun delete(item: LibraryItemEntity)

    @Query("DELETE FROM library_items WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("UPDATE library_items SET download_status = 'NONE', download_error = 'Cancelled', download_cancellation_requested = 1, download_progress = 0 WHERE id = :itemId AND download_status IN ('QUEUED','WAITING','READY','DOWNLOADING','PAUSED','FAILED')")
    suspend fun requestDownloadCancellation(itemId: Long): Int

    @Query("SELECT download_cancellation_requested FROM library_items WHERE id = :itemId")
    suspend fun isDownloadCancellationRequested(itemId: Long): Boolean?

    @Query("SELECT download_status FROM library_items WHERE id = :itemId")
    suspend fun getDownloadStatus(itemId: Long): String?

    @Query("""
        UPDATE library_items
        SET download_status = 'PAUSED', download_error = 'Paused'
        WHERE id = :itemId
            AND download_cancellation_requested = 0
            AND (
                download_status IN ('QUEUED','WAITING','DOWNLOADING')
                OR (download_status = 'READY' AND media_type != 'AUDIOBOOK')
            )
    """)
    suspend fun requestDownloadPause(itemId: Long): Int

    @Query("""
        UPDATE library_items
        SET download_status = 'QUEUED', download_error = NULL, download_cancellation_requested = 0
        WHERE id = :itemId
            AND download_status = 'PAUSED'
            AND download_cancellation_requested = 0
    """)
    suspend fun requestDownloadResume(itemId: Long): Int

    @Query("UPDATE library_items SET download_status = :status, download_error = :error, download_cancellation_requested = 0 WHERE id = :itemId")
    suspend fun clearDownloadCancellation(itemId: Long, status: String, error: String?): Int

    @Query("UPDATE library_items SET download_status = 'NONE', local_file_path = NULL, local_part_paths = NULL, local_part_durations_ms = NULL, download_error = NULL, retry_count = 0, download_cancellation_requested = 0, download_progress = 0 WHERE id = :itemId")
    suspend fun clearDownloadStateForItem(itemId: Long)

    @Query("UPDATE library_items SET download_status = 'NONE', local_file_path = NULL, local_part_paths = NULL, local_part_durations_ms = NULL, torbox_audio_parts = :remoteAudioParts, download_error = NULL, retry_count = 0, download_progress = 0 WHERE id = :itemId")
    suspend fun repairMissingDownloadState(itemId: Long, remoteAudioParts: String?)

    @Query("UPDATE library_items SET download_status = 'NONE', local_file_path = NULL, local_part_paths = NULL, local_part_durations_ms = NULL, download_error = NULL, retry_count = 0, download_progress = 0 WHERE download_status = 'DOWNLOADED'")
    suspend fun clearAllDownloadStates()

    @Query("UPDATE library_items SET audiobookDeliveryOverride = :value WHERE id = :itemId")
    suspend fun updateAudiobookDeliveryOverride(itemId: Long, value: String?)

    // ── Linked editions ──────────────────────────────────────────

    @Query("SELECT * FROM library_items WHERE edition_group_id = :groupId AND id != :excludeId")
    suspend fun getEditionGroupPeers(groupId: String, excludeId: Long): List<LibraryItemEntity>

    @Query("SELECT * FROM library_items WHERE edition_group_id = :groupId AND id != :excludeId")
    fun observeEditionGroupPeers(groupId: String, excludeId: Long): Flow<List<LibraryItemEntity>>

    @Query("SELECT COUNT(*) FROM library_items WHERE edition_group_id = :groupId")
    suspend fun countEditionGroup(groupId: String): Int

    @Query("UPDATE library_items SET edition_group_id = :groupId WHERE id = :itemId")
    suspend fun updateEditionGroup(itemId: Long, groupId: String?)

    /** Candidates for linking: the other media type, not already in a group. */
    @Query("""
        SELECT * FROM library_items
        WHERE media_type != :mediaType AND edition_group_id IS NULL
        ORDER BY title
    """)
    suspend fun getEditionLinkCandidates(mediaType: String): List<LibraryItemEntity>

    /**
     * Targeted progress write used by the transfer worker. Deliberately narrow:
     * a full entity update would race the status writes happening around it.
     */
    @Query("UPDATE library_items SET download_progress = :progress WHERE id = :itemId")
    suspend fun updateDownloadProgress(itemId: Long, progress: Float)

    /**
     * Writes only the columns a transfer owns. The worker holds a snapshot of
     * the row for the whole download, so a full entity update would revert
     * anything the user changed in the meantime (metadata, edition links,
     * reading state).
     */
    @Query("""
        UPDATE library_items
        SET media_type = :mediaType,
            format = :format,
            file_size = :fileSize,
            remote_url = :remoteUrl,
            local_file_path = :localFilePath,
            local_part_paths = :localPartPaths,
            torbox_audio_parts = :torBoxAudioParts,
            torbox_torrent_id = :torBoxTorrentId,
            torbox_file_id = :torBoxFileId,
            real_debrid_torrent_id = :realDebridTorrentId,
            real_debrid_file_id = :realDebridFileId,
            download_status = :downloadStatus,
            download_error = :downloadError,
            retry_count = :retryCount,
            download_cancellation_requested = :downloadCancellationRequested
        WHERE id = :id
    """)
    suspend fun updateTransferState(
        id: Long,
        mediaType: MediaType,
        format: MediaFormat,
        fileSize: Long,
        remoteUrl: String?,
        localFilePath: String?,
        localPartPaths: String?,
        torBoxAudioParts: String?,
        torBoxTorrentId: Int?,
        torBoxFileId: Int?,
        realDebridTorrentId: String?,
        realDebridFileId: Int?,
        downloadStatus: DownloadStatus,
        downloadError: String?,
        retryCount: Int,
        downloadCancellationRequested: Boolean,
    )

    /**
     * Targeted "recently opened" write, used when a book is opened, resumed,
     * paused or closed. It must not run on a progress tick: `last_opened_at` is
     * the ordering key of every library query, so writing it re-sorts the grid
     * under the reader's thumb.
     */
    @Query("UPDATE library_items SET last_opened_at = :lastOpenedAt WHERE id = :itemId")
    suspend fun updateLastOpenedAt(itemId: Long, lastOpenedAt: Long)

    /**
     * Targeted completion write, used when saved progress crosses 0% or 100%,
     * so it cannot overwrite a download status written between a read and a
     * full update.
     */
    @Query("UPDATE library_items SET is_finished = :isFinished WHERE id = :itemId")
    suspend fun updateFinishedState(itemId: Long, isFinished: Boolean)

    // ── Progress (convenience, embedded in item queries) ──

    @Transaction
    @Query("SELECT * FROM library_items WHERE id = :id")
    suspend fun getWithProgress(id: Long): LibraryWithProgress?

    @Transaction
    @Query("SELECT * FROM library_items ORDER BY last_opened_at DESC, added_at DESC")
    fun observeAllWithProgress(): Flow<List<LibraryWithProgress>>

    /**
     * [search] joined with each match's progress row, bounded the same way.
     *
     * The library's media-type tab and finished filter are applied here, before
     * the bound, so a filtered view cannot lose its own matches to the LIMIT:
     * this returns the newest [limit] matches *within the filter*, not the newest
     * [limit] matches overall. [includeFinished] and [includeUnfinished] mirror
     * the library's finished filter and never exclude rows the caller's own
     * filtering would have kept.
     */
    @Transaction
    @Query("""
        SELECT * FROM library_items
        WHERE (title LIKE '%' || :query || '%'
            OR author LIKE '%' || :query || '%'
            OR local_file_path LIKE '%' || :query || '%')
          AND (:mediaType IS NULL OR media_type = :mediaType)
          AND (:includeFinished = 1 OR (is_finished = 0 AND NOT EXISTS (
                SELECT 1 FROM progress
                WHERE progress.library_item_id = library_items.id AND progress.is_completed = 1)))
          AND (:includeUnfinished = 1 OR (is_finished = 1 OR EXISTS (
                SELECT 1 FROM progress
                WHERE progress.library_item_id = library_items.id AND progress.is_completed = 1)))
        ORDER BY added_at DESC, id DESC
        LIMIT :limit
    """)
    fun searchWithProgress(
        query: String,
        mediaType: String?,
        includeFinished: Boolean,
        includeUnfinished: Boolean,
        limit: Int,
    ): Flow<List<LibraryWithProgress>>
}

/** Result wrapper that joins an item with its progress row. */
data class LibraryWithProgress(
    @Embedded val item: LibraryItemEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "library_item_id",
    )
    val progress: ProgressEntity?,
)
