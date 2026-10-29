package com.forgeandfable.data.localimport

import android.net.Uri
import androidx.room.withTransaction
import com.forgeandfable.data.local.AppDatabase
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.repository.ChapterRepository
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.data.repository.TorBoxAudioParts
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaType
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

data class LocalImportSummary(
    val importedCount: Int,
    val duplicateCount: Int,
    val failures: List<String>,
    /** Library ids of the books imported, repaired or already present, in import order. */
    val itemIds: List<Long> = emptyList(),
) {
    val hasWork: Boolean = importedCount > 0 || duplicateCount > 0 || failures.isNotEmpty()
}

@Singleton
class ImportLocalFilesUseCase @Inject constructor(
    private val db: AppDatabase,
    private val localFileImporter: LocalFileImporter,
    private val libraryRepository: LibraryRepository,
    private val chapterRepository: ChapterRepository,
) {
    suspend operator fun invoke(uris: List<Uri>, onProgress: (Float) -> Unit = {}): LocalImportSummary {
        val result = localFileImporter.importFiles(uris)
        var importedCount = 0
        var duplicateCount = 0
        val failures = result.failures.toMutableList()
        val itemIds = mutableListOf<Long>()

        result.items.forEachIndexed { index, imported ->
            onProgress(if (result.items.isEmpty()) 1f else index.toFloat() / result.items.size)
            val existing = libraryRepository.findBySource(ContentSource.LOCAL.name, imported.sourceId)
            if (existing != null) {
                if (existing.localFilePath == null) {
                    // Same content hash as an item already in the library, but that item has no
                    // file on disk — most likely a stub left behind by a backup restore (backups
                    // never include local files). Repair it in place instead of silently
                    // discarding the file the user just re-imported.
                    val repaired = repairLibraryItem(existing, imported)
                    runCatching {
                        db.withTransaction {
                            libraryRepository.update(repaired)
                            persistChapters(existing.id, imported)
                        }
                    }.fold(
                        onSuccess = {
                            importedCount++
                            itemIds += existing.id
                            // The stub kept a cover of its own.
                            if (repaired.coverUrl != imported.coverUrl) localFileImporter.discardCover(imported.coverUrl)
                        },
                        onFailure = { error ->
                            discardFiles(imported)
                            failures += "${imported.title}: ${error.message ?: "could not repair existing entry"}"
                        },
                    )
                } else {
                    duplicateCount++
                    itemIds += existing.id
                    discardFiles(imported)
                }
                return@forEachIndexed
            }

            val entity = imported.toEntity()
            runCatching {
                db.withTransaction {
                    val duplicate = libraryRepository.findBySource(ContentSource.LOCAL.name, imported.sourceId)
                    if (duplicate != null) return@withTransaction -duplicate.id
                    val newId = libraryRepository.insert(entity)
                    persistChapters(newId, imported)
                    newId
                }
            }.fold(
                onSuccess = { id ->
                    // A negative id is the duplicate that won a race with this insert.
                    itemIds += kotlin.math.abs(id)
                    if (id > 0) {
                        importedCount++
                    } else {
                        duplicateCount++
                        discardFiles(imported)
                    }
                },
                onFailure = { error ->
                    discardFiles(imported)
                    failures += "${imported.title}: ${error.message ?: "could not be added to library"}"
                },
            )
            onProgress(((index + 1).toFloat() / result.items.size).coerceIn(0f, 1f))
        }

        return LocalImportSummary(
            importedCount = importedCount,
            duplicateCount = duplicateCount,
            failures = failures,
            itemIds = itemIds,
        )
    }

    private fun discardFiles(imported: ImportedLibraryItem) {
        imported.copiedPaths.forEach { path -> File(path).delete() }
        localFileImporter.discardCover(imported.coverUrl)
    }

    private suspend fun persistChapters(itemId: Long, imported: ImportedLibraryItem) {
        if (imported.mediaType != MediaType.AUDIOBOOK) return
        if (imported.perFileMetadata.isEmpty()) return

        val partTitles = imported.copiedPaths.map { path ->
            File(path).nameWithoutExtension
        }
        val bookChapters = chapterRepository.buildBookChapters(
            perFile = imported.perFileMetadata,
            partTitles = partTitles,
        )
        if (bookChapters.isNotEmpty()) {
            chapterRepository.save(itemId, bookChapters)
        }
    }

    private fun ImportedLibraryItem.toEntity(): LibraryItemEntity =
        LibraryItemEntity(
            title = title,
            author = author,
            description = warnings.joinToString("\n"),
            mediaType = mediaType,
            format = format,
            coverUrl = coverUrl,
            source = ContentSource.LOCAL,
            sourceId = sourceId,
            fileSize = sizeBytes,
            durationMs = totalDurationMs.takeIf { it > 0L } ?: 0L,
            localFilePath = copiedPaths.firstOrNull(),
            localPartPaths = encodeLocalPartPaths(),
            localPartDurationsMs = encodeLocalPartDurationsMs(),
            downloadStatus = DownloadStatus.DOWNLOADED,
        )
}

// Shared by ImportLocalFilesUseCase.toEntity() (fresh insert) and repairLibraryItem() (repairing
// a fileless stub) so both call sites produce the same on-disk representation for the same
// input — the two paths are supposed to be indistinguishable, so the encoding rules live in one
// place instead of two copies that could silently drift apart.
internal fun ImportedLibraryItem.encodeLocalPartPaths(): String? =
    copiedPaths.takeIf { it.size > 1 }?.let(TorBoxAudioParts::encodeLocalPaths)

internal fun ImportedLibraryItem.encodeLocalPartDurationsMs(): String? =
    perFileMetadata.takeIf { it.size > 1 }
        ?.map { meta -> meta.durationMs.coerceAtLeast(0L) }
        ?.let(TorBoxAudioParts::encodeLocalDurations)

/** Re-attaches freshly copied file(s) to a fileless stub, keeping the stub's id/history intact. */
internal fun repairLibraryItem(existing: LibraryItemEntity, imported: ImportedLibraryItem): LibraryItemEntity =
    existing.copy(
        fileSize = imported.sizeBytes,
        durationMs = imported.totalDurationMs.takeIf { it > 0L } ?: existing.durationMs,
        localFilePath = imported.copiedPaths.firstOrNull(),
        localPartPaths = imported.encodeLocalPartPaths(),
        localPartDurationsMs = imported.encodeLocalPartDurationsMs(),
        downloadStatus = DownloadStatus.DOWNLOADED,
        downloadError = null,
        // A restored stub has no local cover (backups drop them); take the file's own.
        coverUrl = existing.coverUrl ?: imported.coverUrl,
    )
