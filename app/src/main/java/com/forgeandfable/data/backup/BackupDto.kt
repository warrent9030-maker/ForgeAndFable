package com.forgeandfable.data.backup

import kotlinx.serialization.Serializable

@Serializable
data class ForgeBackupFileDto(
    val manifest: BackupManifestDto,
    val payload: BackupPayloadDto,
)

@Serializable
data class BackupManifestDto(
    val formatVersion: Int = 1,
    val appVersionName: String,
    val appVersionCode: Int,
    val databaseVersion: Int,
    val exportedAt: Long,
    val checksum: String,
)

@Serializable
data class BackupPayloadDto(
    val libraryItems: List<LibraryItemBackupDto> = emptyList(),
    val progress: List<ProgressBackupDto> = emptyList(),
    val userSettings: UserSettingsBackupDto? = null,
    val scraperConfigs: List<ScraperConfigBackupDto> = emptyList(),
    val playbackSpeedOverrides: List<PlaybackSpeedOverrideBackupDto> = emptyList(),
    val bookmarks: List<BookmarkBackupDto> = emptyList(),
    val highlights: List<HighlightBackupDto> = emptyList(),
    val collections: List<CollectionBackupDto> = emptyList(),
    val collectionItems: List<CollectionItemBackupDto> = emptyList(),
    val chapters: List<ChapterBackupDto> = emptyList(),
    val listeningSessions: List<ListeningSessionBackupDto> = emptyList(),
)

@Serializable
data class CollectionBackupDto(
    val id: Long,
    val name: String,
    val description: String = "",
    val sortOrder: Int = 0,
    val isDefault: Boolean = false,
    val createdAt: Long = 0L,
)

@Serializable
data class CollectionItemBackupDto(
    val collectionId: Long,
    val libraryItemId: Long,
    val addedAt: Long = 0L,
)

@Serializable
data class ChapterBackupDto(
    val id: Long = 0L,
    val libraryItemId: Long,
    val chapterIndex: Int = 0,
    val title: String,
    val startMs: Long,
    val endMs: Long? = null,
    val sourcePartIndex: Int = 0,
    val sourceOffsetMs: Long = 0L,
)

@Serializable
data class ListeningSessionBackupDto(
    val id: Long = 0L,
    val libraryItemId: Long,
    val startedAt: Long,
    val durationMs: Long = 0L,
)

@Serializable
data class LibraryItemBackupDto(
    val id: Long,
    val title: String,
    val author: String,
    val description: String = "",
    val narrator: String = "",
    val language: String = "",
    val abridged: Boolean? = null,
    val edition: String = "",
    val releaseDate: String? = null,
    val seriesName: String = "",
    val seriesNumber: Double? = null,
    val coverUrl: String? = null,
    val mediaType: String,
    val format: String,
    val source: String,
    val sourceId: String = "",
    val fileSize: Long = 0L,
    val durationMs: Long = 0L,
    val pageCount: Int = 0,
    val addedAt: Long = 0L,
    val lastOpenedAt: Long? = null,
    val isFinished: Boolean = false,
    val genres: String = "",
    val remoteUrl: String? = null,
    val torBoxAudioParts: String? = null,
    val torBoxTorrentId: Int? = null,
    val torBoxFileId: Int? = null,
    val realDebridTorrentId: String? = null,
    val realDebridFileId: Int? = null,
    val audiobookDeliveryOverride: String? = null,
    /** Opaque id shared by linked editions of the same work; carries no user data. */
    val editionGroupId: String? = null,
)

@Serializable
data class ProgressBackupDto(
    val id: Long,
    val libraryItemId: Long,
    val progress: Double = 0.0,
    val currentChapter: String? = null,
    val chapterIndex: Int = 0,
    val currentPage: Int = 0,
    val positionMs: Long = 0L,
    val lastUpdatedAt: Long = 0L,
    val isCompleted: Boolean = false,
    /** Backup-local id of the edition this position was mirrored from, remapped on import. */
    val mirroredFromItemId: Long? = null,
)

@Serializable
data class UserSettingsBackupDto(
    val id: Long = 1L,
    val torBoxEnabled: Boolean = false,
    val realDebridEnabled: Boolean = false,
    val playbackSpeed: Float = 1.0f,
    val resumeRewindSeconds: Int = 10,
    val fontSize: Int = 16,
    val fontFamily: String = "Inter",
    val autoDownload: Boolean = false,
    val allowMobileDataDownloads: Boolean = false,
    val loudnessNormalizationEnabled: Boolean = true,
    val downloadQuality: String = "medium",
    val dailyPageGoal: Int = 0,
    val dailyMinutesGoal: Int = 0,
    val weeklyPageGoal: Int = 0,
    val weeklyMinutesGoal: Int = 0,
    val shakeResetWindowStart: Int? = null,
    val shakeResetWindowEnd: Int? = null,
    val fadeOutAtChapterEnd: Boolean = false,
    val kindleEmail: String = "",
    val audiobookDeliveryPreference: String = "STREAM_FIRST",
)

@Serializable
data class ScraperConfigBackupDto(
    val id: Long,
    val name: String,
    val description: String = "",
    val version: String = "1.0.0",
    val configJson: String,
    val sourceType: String,
    val sourceUrl: String? = null,
    val isDefault: Boolean = false,
    val isActive: Boolean = true,
    val status: String,
    val lastSyncAt: Long? = null,
    val errorMessage: String? = null,
)

@Serializable
data class PlaybackSpeedOverrideBackupDto(
    val id: Long,
    val libraryItemId: Long,
    val playbackSpeed: Float,
    val updatedAt: Long,
)

@Serializable
data class BookmarkBackupDto(
    val id: Long,
    val libraryItemId: Long,
    val mediaType: String,
    val positionMs: Long = 0L,
    val chapterIndex: Int = 0,
    val pageNumber: Int = 0,
    val scrollFraction: Double = 0.0,
    val label: String = "",
    val note: String = "",
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
)

@Serializable
data class HighlightBackupDto(
    val id: Long,
    val libraryItemId: Long,
    val chapterIndex: Int = 0,
    val pageNumber: Int = 0,
    val selectedText: String,
    val locator: String = "",
    val color: String = "yellow",
    val note: String = "",
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
)

data class BackupImportSummary(
    val importedItems: Int = 0,
    val mergedItems: Int = 0,
    val needingRedownload: Int = 0,
    val listeningSessions: Int = 0,
    val warnings: List<String> = emptyList(),
    // Library item ids that have a TorBox/Real-Debrid provider id but no local file after this
    // restore (either newly inserted, or merged into an existing stub) — these are queued for
    // automatic redownload right after import. Local-only items are never included: they have
    // no remote source to redownload from.
    val redownloadableItemIds: List<Long> = emptyList(),
)
