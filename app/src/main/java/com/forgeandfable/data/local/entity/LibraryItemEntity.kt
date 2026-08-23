package com.forgeandfable.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Ignore
import androidx.room.Index
import androidx.room.PrimaryKey
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.search.SourceQuality

@Entity(
    tableName = "library_items",
    indices = [
        Index(value = ["title", "author"]),
        Index(value = ["source", "source_id"], unique = true),
        Index(value = ["edition_group_id"]),
    ],
)
data class LibraryItemEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,

    val title: String,
    val author: String,
    /** Multiple narrators are stored as a normalized comma-separated display string. */
    val narrator: String = "",
    val language: String = "",
    val abridged: Boolean? = null,
    val edition: String = "",
    val description: String = "",

    val genres: String = "",

    @ColumnInfo(name = "series_name")
    val seriesName: String = "",

    @ColumnInfo(name = "series_number")
    val seriesNumber: Double? = null,

    @ColumnInfo(name = "cover_url")
    val coverUrl: String? = null,

    @ColumnInfo(name = "media_type")
    val mediaType: MediaType,

    val format: MediaFormat,

    val source: ContentSource,

    @ColumnInfo(name = "source_id")
    val sourceId: String = "",

    @ColumnInfo(name = "file_size")
    val fileSize: Long = 0L,

    @ColumnInfo(name = "duration_ms")
    val durationMs: Long = 0L,

    @ColumnInfo(name = "page_count")
    val pageCount: Int = 0,

    @ColumnInfo(name = "added_at")
    val addedAt: Long = System.currentTimeMillis(),

    @ColumnInfo(name = "last_opened_at")
    val lastOpenedAt: Long? = null,

    @ColumnInfo(name = "is_finished")
    val isFinished: Boolean = false,

    @ColumnInfo(name = "remote_url")
    val remoteUrl: String? = null,

    @ColumnInfo(name = "local_file_path")
    val localFilePath: String? = null,

    @ColumnInfo(name = "local_part_paths")
    val localPartPaths: String? = null,

    /** JSON `List<Long>` of per-part durations, parallel to [localPartPaths]. */
    @ColumnInfo(name = "local_part_durations_ms", defaultValue = "NULL")
    val localPartDurationsMs: String? = null,

    @ColumnInfo(name = "torbox_audio_parts")
    val torBoxAudioParts: String? = null,

    @ColumnInfo(name = "torbox_torrent_id")
    val torBoxTorrentId: Int? = null,

    @ColumnInfo(name = "torbox_file_id")
    val torBoxFileId: Int? = null,

    @ColumnInfo(name = "real_debrid_torrent_id")
    val realDebridTorrentId: String? = null,

    @ColumnInfo(name = "real_debrid_file_id")
    val realDebridFileId: Int? = null,

    @ColumnInfo(name = "download_status")
    val downloadStatus: DownloadStatus = DownloadStatus.NONE,

    @ColumnInfo(name = "download_error")
    val downloadError: String? = null,

    /**
     * Fraction of the active transfer that has completed, 0f..1f.
     *
     * Written by the transfer worker on the same throttle as the download
     * notification, and reset to 0f whenever a transfer ends (completed,
     * failed, or cancelled) so a stale bar never outlives its download.
     * Pause keeps this fraction so Home and the notification can still show
     * how far the transfer got. Meaningful while [downloadStatus] is
     * DOWNLOADING or PAUSED.
     */
    @ColumnInfo(name = "download_progress", defaultValue = "0")
    val downloadProgress: Float = 0f,

    /** Number of automatic background retry attempts consumed so far for this download. */
    @ColumnInfo(name = "retry_count", defaultValue = "0")
    val retryCount: Int = 0,

    /** Durable user cancellation marker consumed by the transfer worker. */
    @ColumnInfo(name = "download_cancellation_requested", defaultValue = "0")
    val downloadCancellationRequested: Boolean = false,

    @ColumnInfo(name = "audiobookDeliveryOverride", defaultValue = "NULL")
    val audiobookDeliveryOverride: String? = null,

    /**
     * Publication date of *this* edition, held as a partial ISO-8601 string:
     * `YYYY`, `YYYY-MM`, or `YYYY-MM-DD`. Providers disagree about how much of a
     * date they know — Audible gives a full day, Open Library often only a year —
     * so the stored precision is whatever the source or the user supplied rather
     * than a timestamp padded with invented months and days. Null when unknown.
     *
     * See [com.forgeandfable.domain.metadata.ReleaseDateFormat] for parsing,
     * normalisation, and display.
     *
     * Deliberately declared without a `defaultValue`: the v27 migration adds the
     * column with a bare `ALTER TABLE … ADD COLUMN`, which SQLite does not record
     * in `PRAGMA table_info`. Declaring a default here would make upgraded and
     * fresh databases disagree, the way `audiobookDeliveryOverride` did before
     * MIGRATION_25_26.
     */
    @ColumnInfo(name = "release_date")
    val releaseDate: String? = null,

    /**
     * Opaque id shared by every edition of the same work, or null when this item
     * stands alone. Two items carrying the same group id (an audiobook and its
     * ebook, say) mirror reading position to each other; see
     * [com.forgeandfable.domain.edition.EditionProgressMapper].
     *
     * Deliberately declared without a `defaultValue`: the v28 migration adds the
     * column with a bare `ALTER TABLE … ADD COLUMN`, which SQLite does not record
     * in `PRAGMA table_info`. Declaring a default here would make upgraded and
     * fresh databases disagree, the way `audiobookDeliveryOverride` did before
     * MIGRATION_25_26.
     */
    @ColumnInfo(name = "edition_group_id")
    val editionGroupId: String? = null,

    /**
     * Provider torrent id for a debrid stream that is still being prepared, or
     * null when no stream preparation is in flight.
     *
     * Stream preparation submits the magnet and then waits for the provider to
     * pull the torrent into its cache — minutes, for an uncached torrent. That
     * wait used to live only in a screen-scoped coroutine, so leaving the
     * detail screen discarded the torrent id while the provider carried on
     * caching regardless. Persisting it lets
     * [com.forgeandfable.domain.download.DebridStreamPrepareWorker] finish the
     * wait in the background and lets a returning user rejoin it instead of
     * re-submitting the same magnet.
     *
     * Held separately from [downloadStatus], which stays `NONE` throughout: a
     * stream must never look like a pending device download to the download
     * worker or to detail auto-resume. See
     * [com.forgeandfable.domain.player.DebridStreamPreparePolicy].
     *
     * Deliberately declared without a `defaultValue`: the v29 migration adds
     * the column with a bare `ALTER TABLE … ADD COLUMN`, which SQLite does not
     * record in `PRAGMA table_info`. Declaring a default here would make
     * upgraded and fresh databases disagree, the way `audiobookDeliveryOverride`
     * did before MIGRATION_25_26.
     */
    @ColumnInfo(name = "stream_prepare_torrent_id")
    val streamPrepareTorrentId: String? = null,

    /**
     * Which provider is preparing [streamPrepareTorrentId] — the name of a
     * [com.forgeandfable.domain.player.DebridCacheProvider]. Null when no
     * preparation is in flight. See [streamPrepareTorrentId] for why this
     * column carries no `defaultValue`.
     */
    @ColumnInfo(name = "stream_prepare_provider")
    val streamPrepareProvider: String? = null,

    /**
     * Epoch millis when the in-flight stream preparation was submitted, used to
     * show honest elapsed time and to expire a preparation the provider never
     * finished. See [streamPrepareTorrentId] for why this column carries no
     * `defaultValue`.
     */
    @ColumnInfo(name = "stream_prepare_started_at")
    val streamPrepareStartedAt: Long? = null,
) {
    /**
     * Provider-supplied quality for this search hit. Transient: Room does not
     * persist it, backups do not include it, and a saved library row reads back
     * as null. Used only to rank and label source candidates.
     *
     * A body property rather than a constructor `@Ignore` field, because Room
     * requires the primary constructor to match persisted columns only.
     */
    @Ignore
    var sourceQuality: SourceQuality? = null
}

fun LibraryItemEntity.withSourceQuality(quality: SourceQuality?): LibraryItemEntity = apply {
    sourceQuality = quality
}

fun LibraryItemEntity.keepingSourceQuality(from: LibraryItemEntity): LibraryItemEntity = apply {
    sourceQuality = from.sourceQuality
}
