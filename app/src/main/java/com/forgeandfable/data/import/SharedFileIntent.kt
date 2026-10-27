package com.forgeandfable.data.localimport

import com.forgeandfable.domain.model.MediaFormat

/**
 * What an incoming "Open with" (VIEW) or "Share" (SEND, SEND_MULTIPLE) intent
 * asks the app to import. Kept free of Android types so it can be unit-tested.
 */
sealed interface SharedFileRequest {
    data class Import(val uris: List<String>) : SharedFileRequest
    data class Rejected(val message: String) : SharedFileRequest
    /** Not a file intent at all (the launcher, a notification): nothing to do. */
    data object None : SharedFileRequest
}

object SharedFileIntent {
    const val ACTION_VIEW = "android.intent.action.VIEW"
    const val ACTION_SEND = "android.intent.action.SEND"
    const val ACTION_SEND_MULTIPLE = "android.intent.action.SEND_MULTIPLE"
    const val MAX_FILES = 200

    /**
     * @param dataUri the intent's data (VIEW)
     * @param streamUris EXTRA_STREAM values and ClipData items (SEND, SEND_MULTIPLE)
     */
    fun parse(action: String?, dataUri: String?, streamUris: List<String>): SharedFileRequest {
        val candidates = when (action) {
            ACTION_VIEW -> listOfNotNull(dataUri)
            ACTION_SEND, ACTION_SEND_MULTIPLE -> streamUris
            else -> return SharedFileRequest.None
        }.map(String::trim).filter(String::isNotEmpty).distinct()
        if (candidates.isEmpty()) {
            return SharedFileRequest.Rejected("Nothing to import: the other app didn't share a file.")
        }
        val files = candidates.filter(::isFileUri)
        if (files.isEmpty()) {
            return SharedFileRequest.Rejected(
                if (candidates.any { it.startsWith("http", ignoreCase = true) }) {
                    "That's a web link, not a file. Download it first, then open it with Forge & Fable."
                } else {
                    "Forge & Fable can only import files."
                },
            )
        }
        if (files.size > MAX_FILES) {
            return SharedFileRequest.Rejected("Too many files at once. Share at most $MAX_FILES.")
        }
        return SharedFileRequest.Import(files)
    }

    /** Only local documents: content:// from a provider, or a file:// path. Never http(s). */
    fun isFileUri(uri: String): Boolean =
        uri.startsWith("content://", ignoreCase = true) || uri.startsWith("file://", ignoreCase = true)

    /**
     * A file:// URI must not point into the app's own data: another app could
     * otherwise have us copy our private files (databases, credentials) into the library.
     */
    fun isAllowedFilePath(canonicalPath: String, appDataDir: String): Boolean {
        val dataDir = appDataDir.trimEnd('/')
        return canonicalPath != dataDir && !canonicalPath.startsWith("$dataDir/")
    }

    /** The format a shared file imports as, or null when it is not a supported book. */
    fun formatFor(displayName: String, mimeType: String?): MediaFormat? =
        LocalFileImportMetadata.inferFormat(displayName, mimeType)

    fun unsupportedMessage(displayName: String): String =
        "$displayName isn't a supported book. Forge & Fable imports EPUB, PDF, MOBI, AZW3 and audiobook files " +
            "(MP3, M4B, M4A, OGG, AAC, FLAC)."
}
