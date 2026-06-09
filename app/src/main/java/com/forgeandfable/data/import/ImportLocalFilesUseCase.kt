package com.forgeandfable.data.localimport

import android.net.Uri
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.data.repository.TorBoxAudioParts
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.DownloadStatus
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

data class LocalImportSummary(
    val importedCount: Int,
    val duplicateCount: Int,
    val failures: List<String>,
) {
    val hasWork: Boolean = importedCount > 0 || duplicateCount > 0 || failures.isNotEmpty()
}

@Singleton
class ImportLocalFilesUseCase @Inject constructor(
    private val localFileImporter: LocalFileImporter,
    private val libraryRepository: LibraryRepository,
) {
    suspend operator fun invoke(uris: List<Uri>, onProgress: (Float) -> Unit = {}): LocalImportSummary {
        val result = localFileImporter.importFiles(uris)
        var importedCount = 0
        var duplicateCount = 0
        val failures = result.failures.toMutableList()

        result.items.forEachIndexed { index, imported ->
            onProgress(if (result.items.isEmpty()) 1f else index.toFloat() / result.items.size)
            val existing = libraryRepository.findBySource(ContentSource.LOCAL.name, imported.sourceId)
            if (existing != null) {
                duplicateCount++
                imported.copiedPaths.forEach { path -> File(path).delete() }
                return@forEachIndexed
            }

            runCatching {
                libraryRepository.insert(imported.toEntity())
            }.fold(
                onSuccess = { importedCount++ },
                onFailure = { error ->
                    imported.copiedPaths.forEach { path -> File(path).delete() }
                    failures += "${imported.title}: ${error.message ?: "could not be added to library"}"
                },
            )
            onProgress(((index + 1).toFloat() / result.items.size).coerceIn(0f, 1f))
        }

        return LocalImportSummary(
            importedCount = importedCount,
            duplicateCount = duplicateCount,
            failures = failures,
        )
    }

    private fun ImportedLibraryItem.toEntity(): LibraryItemEntity =
        LibraryItemEntity(
            title = title,
            author = author,
            description = warnings.joinToString("\n"),
            mediaType = mediaType,
            format = format,
            source = ContentSource.LOCAL,
            sourceId = sourceId,
            fileSize = sizeBytes,
            localFilePath = copiedPaths.firstOrNull(),
            localPartPaths = copiedPaths.takeIf { it.size > 1 }?.let(TorBoxAudioParts::encodeLocalPaths),
            downloadStatus = DownloadStatus.DOWNLOADED,
        )
}
