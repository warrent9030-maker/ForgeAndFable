package com.forgeandfable.data.localimport

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.forgeandfable.data.metadata.AudioFileMetadata
import com.forgeandfable.data.metadata.AudioMetadataReader
import com.forgeandfable.data.storage.ManagedStorageRoots
import com.forgeandfable.domain.epub.EpubBookInfo
import com.forgeandfable.domain.epub.EpubLibParser
import com.forgeandfable.domain.mobi.KindleBookInfo
import com.forgeandfable.domain.pdf.PdfDocumentInfo
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LocalFileImporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val epubParser: EpubLibParser,
) {
    suspend fun importFiles(uris: List<Uri>): LocalFileImportResult = withContext(Dispatchers.IO) {
        val copiedFiles = mutableListOf<CopiedLocalFile>()
        val failures = mutableListOf<String>()

        uris.distinct().forEach { uri ->
            // A shared file's read grant can be withdrawn at any moment; that fails
            // this one file, not the whole import.
            val displayName = runCatching { displayNameFor(uri) }.getOrElse {
                failures += "${uri.lastPathSegment ?: "file"}: could not be read"
                return@forEach
            }
            val mimeType = runCatching { context.contentResolver.getType(uri) }.getOrNull()
            val format = LocalFileImportMetadata.inferFormat(displayName, mimeType)
            if (format == null) {
                failures += "$displayName: unsupported file type"
                return@forEach
            }

            runCatching {
                copyUri(uri, displayName, format)
            }.fold(
                onSuccess = { copied ->
                    // Enrich audiobooks with tag-derived metadata + embedded chapters.
                    // Failures are non-fatal: import proceeds with whatever we could read.
                    val enriched = when {
                        copied.mediaType == MediaType.AUDIOBOOK -> {
                            val audioMeta = runCatching {
                                AudioMetadataReader.read(File(copied.copiedPath), copied.format)
                            }.getOrNull() ?: copied.metadata
                            copied.copy(metadata = audioMeta)
                        }
                        // Ebooks carry their own title, author and cover; without this a
                        // Gutenberg file was named after "pg1342-images.epub" (WAR-50) and
                        // AZW3 and PDF imports still were (lens ux-2026-10-27-1).
                        else -> copied.copy(
                            metadata = ebookMetadata(File(copied.copiedPath), copied.format, epubParser)
                                ?: copied.metadata,
                        )
                    }
                    copiedFiles += enriched
                },
                onFailure = { error ->
                    failures += "$displayName: ${error.message ?: "could not be imported"}"
                },
            )
        }

        LocalFileImportResult(
            items = groupImportedFiles(copiedFiles),
            failures = failures,
        )
    }

    /** Deletes a cover saved by this import when its book isn't kept. */
    fun discardCover(coverUrl: String?) = deleteImportedCover(coverUrl, artworkDir())

    fun cleanUpIncompleteImports(): Int =
        LocalImportFilePolicy.cleanUpStalePartials(ManagedStorageRoots.imports(context.filesDir))

    private fun copyUri(uri: Uri, displayName: String, format: MediaFormat): CopiedLocalFile {
        val importsDir = ManagedStorageRoots.imports(context.filesDir).apply { mkdirs() }
        val safeName = LocalFileImportMetadata.safeFileName(displayName)
        val partial = LocalImportFilePolicy.newPartialFile(importsDir, safeName)
        var committed: File? = null
        val digest = MessageDigest.getInstance("SHA-256")
        var size = 0L

        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                partial.outputStream().buffered().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        size += read
                    }
                    output.flush()
                }
            } ?: error("Unable to open selected file")

            if (size <= 0L || !partial.isFile || partial.length() <= 0L) {
                error("Selected file is empty")
            }
            val committedFile = LocalImportFilePolicy.commitAtomically(partial, importsDir, safeName)
            committed = committedFile

            return CopiedLocalFile(
                displayName = displayName,
                copiedPath = committedFile.absolutePath,
                sizeBytes = size,
                sha256 = digest.digest().joinToString("") { "%02x".format(it) },
                mediaType = LocalFileImportMetadata.mediaTypeFor(format),
                format = format,
            )
        } catch (error: Throwable) {
            partial.delete()
            committed?.delete()
            throw error
        }
    }

    private fun groupImportedFiles(files: List<CopiedLocalFile>): List<ImportedLibraryItem> {
        val audioGroups = files
            .filter { it.mediaType == MediaType.AUDIOBOOK }
            .groupBy { LocalFileImportMetadata.groupKeyForAudio(it.displayName) ?: it.sha256 }

        val groupedAudio = audioGroups.values.map { group ->
            val sorted = group.sortedWith(compareBy<CopiedLocalFile> { naturalSortKey(it.displayName) })
            if (sorted.size == 1) {
                sorted.first().toImportedItem()
            } else {
                val (title, author) = resolveTitleAndAuthor(sorted)
                ImportedLibraryItem(
                    title = title,
                    author = author,
                    mediaType = MediaType.AUDIOBOOK,
                    format = sorted.map { it.format }.distinct().singleOrNull() ?: MediaFormat.UNKNOWN,
                    copiedPaths = sorted.map { it.copiedPath },
                    sizeBytes = sorted.sumOf { it.sizeBytes },
                    sourceId = LocalFileImportMetadata.sourceIdForHashes(sorted.map { it.sha256 }),
                    warnings = listOf("Grouped ${sorted.size} audio parts"),
                    perFileMetadata = sorted.map { it.metadata ?: defaultMetadata(it.format) },
                    tagTitle = sorted.firstNotNullOfOrNull { it.metadata?.title },
                    tagAuthor = sorted.firstNotNullOfOrNull { it.metadata?.author },
                    coverUrl = saveImportedCover(sorted.firstNotNullOfOrNull { it.metadata?.art }, artworkDir()),
                )
            }
        }

        val ebooks = files
            .filter { it.mediaType == MediaType.EBOOK }
            .map { it.toImportedItem() }

        return (ebooks + groupedAudio).sortedBy { it.title.lowercase(Locale.US) }
    }

    /**
     * Prefer non-blank tag metadata (title/author) over filename parsing when
     * the filename would yield "Unknown Author" or a generic stem; otherwise
     * keep filename-derived values as the final fallback.
     */
    private fun resolveTitleAndAuthor(sorted: List<CopiedLocalFile>): Pair<String, String> {
        val (fileTitle, fileAuthor) = LocalFileImportMetadata.parseTitleAndAuthor(sorted.first().displayName)
        val tagTitle = sorted.firstNotNullOfOrNull { it.metadata?.title }?.takeIf { it.isNotBlank() }
        val tagAuthor = sorted.firstNotNullOfOrNull { it.metadata?.author }?.takeIf { it.isNotBlank() }
        val title = tagTitle ?: fileTitle
        val author = tagAuthor ?: fileAuthor
        return title to author
    }

    private fun CopiedLocalFile.toImportedItem(): ImportedLibraryItem {
        val (fileTitle, fileAuthor) = LocalFileImportMetadata.parseTitleAndAuthor(displayName)
        val tagTitle = metadata?.title?.takeIf { it.isNotBlank() }
        val tagAuthor = metadata?.author?.takeIf { it.isNotBlank() }
        val title = tagTitle ?: fileTitle
        val author = tagAuthor ?: fileAuthor
        return ImportedLibraryItem(
            title = title,
            author = author,
            mediaType = mediaType,
            format = format,
            copiedPaths = listOf(copiedPath),
            sizeBytes = sizeBytes,
            sourceId = LocalFileImportMetadata.sourceIdForHash(sha256),
            warnings = warnings,
            perFileMetadata = listOfNotNull(metadata),
            tagTitle = tagTitle,
            tagAuthor = tagAuthor,
            coverUrl = saveImportedCover(metadata?.art, artworkDir()),
        )
    }

    private fun artworkDir(): File = ManagedStorageRoots.artwork(context.filesDir)

    private fun defaultMetadata(format: MediaFormat) =
        com.forgeandfable.data.metadata.AudioFileMetadata(format = format)

    private fun displayNameFor(uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index >= 0) {
                        cursor.getString(index)?.takeIf { it.isNotBlank() }?.let { return it }
                    }
                }
            }
        return uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "selected-file"
    }

    private fun naturalSortKey(value: String): String =
        value.lowercase().replace(Regex("""\d+""")) { match ->
            match.value.padStart(8, '0')
        }
}

/**
 * Title, author and cover from an ebook's own metadata (EPUB OPF, MOBI/AZW3
 * EXTH, PDF document info), or null so the filename is used instead.
 */
internal fun ebookMetadata(file: File, format: MediaFormat, epubParser: EpubLibParser): AudioFileMetadata? {
    val info: EpubBookInfo? = when (format) {
        MediaFormat.EPUB -> epubParser.readBookInfo(file)
        MediaFormat.MOBI, MediaFormat.AZW3 -> KindleBookInfo.read(file)
        MediaFormat.PDF -> PdfDocumentInfo.read(file)
        else -> null
    }
    return info
        ?.takeIf { it.title != null || it.author != null || it.cover != null }
        ?.let { AudioFileMetadata(title = it.title, author = it.author, art = it.cover, format = format) }
}

/**
 * Writes embedded cover art into the managed artwork folder, next to covers the
 * user picks, and returns its `file://` URL. Null when there is no usable image.
 * The use case deletes the file again if the book isn't kept.
 */
internal fun saveImportedCover(art: ByteArray?, artworkDir: File): String? {
    if (art == null || art.isEmpty() || art.size > MAX_IMPORTED_COVER_BYTES) return null
    val extension = imageExtension(art) ?: return null
    return runCatching {
        artworkDir.mkdirs()
        val file = File(artworkDir, "import-${UUID.randomUUID()}.$extension")
        file.writeBytes(art)
        "file://${file.absolutePath}"
    }.getOrNull()
}

/** Deletes a cover written by [saveImportedCover]; anything else is left alone. */
internal fun deleteImportedCover(coverUrl: String?, artworkDir: File) {
    val path = coverUrl?.removePrefix("file://")?.takeIf { it != coverUrl } ?: return
    val file = File(path)
    if (file.parentFile?.canonicalFile == artworkDir.canonicalFile && file.name.startsWith("import-")) file.delete()
}

private fun imageExtension(bytes: ByteArray): String? = when {
    bytes.size >= 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() -> "jpg"
    bytes.size >= 8 && bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte() -> "png"
    bytes.size >= 4 && bytes[0] == 'G'.code.toByte() && bytes[1] == 'I'.code.toByte() -> "gif"
    bytes.size >= 12 && String(bytes, 8, 4, Charsets.US_ASCII) == "WEBP" -> "webp"
    else -> null
}

private const val MAX_IMPORTED_COVER_BYTES = 8 * 1024 * 1024
