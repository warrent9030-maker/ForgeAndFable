package com.forgeandfable.domain.model

/**
 * Pure domain representation of a library item — a book or audiobook
 * owned or imported by the user.  Decoupled from the Room entity.
 */
data class LibraryItem(
    val id: Long = 0L,
    val title: String,
    val author: String,
    val description: String = "",
    val genres: List<String> = emptyList(),
    val seriesName: String = "",
    val seriesNumber: Double? = null,
    val coverUrl: String? = null,
    val mediaType: MediaType,
    val format: MediaFormat,
    val source: ContentSource,
    val sourceId: String = "",
    val fileSize: Long = 0L,
    val durationMs: Long = 0L,       // audiobook total length
    val pageCount: Int = 0,           // ebook page count
    val addedAt: Long = System.currentTimeMillis(),
    val lastOpenedAt: Long? = null,
    val isFinished: Boolean = false,
    val remoteUrl: String? = null,
    val localFilePath: String? = null,
    val localPartPaths: String? = null,
    val torBoxAudioParts: String? = null,
    val torBoxTorrentId: Int? = null,
    val torBoxFileId: Int? = null,
    val realDebridTorrentId: String? = null,
    val realDebridFileId: Int? = null,
    val downloadStatus: DownloadStatus = DownloadStatus.NONE,
    val downloadError: String? = null,
    val progress: Double = 0.0,      // 0.0 … 1.0
)

enum class MediaType { AUDIOBOOK, EBOOK }

enum class MediaFormat {
    EPUB, PDF, MOBI, AZW3, MP3, M4B, M4A, OGG, AAC, FLAC, UNKNOWN
}

enum class ContentSource {
    TORBOX, REAL_DEBRID, CUSTOM_SCRAPER, AUDIBLE, OPEN_LIBRARY, GOOGLE_BOOKS, LOCAL
}

enum class DownloadStatus {
    NONE,
    QUEUED,
    WAITING,
    READY,
    DOWNLOADING,
    PAUSED,
    DOWNLOADED,
    FAILED,
}
