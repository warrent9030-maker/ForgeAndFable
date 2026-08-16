package com.forgeandfable.ui.screens.detail

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaType

/**
 * When the book-detail screen may pick up an interrupted debrid transfer, and
 * when it must not. Stream prepare used to leave audiobooks as READY; auto-
 * resuming that status starts a full device download the user never requested.
 * Explicit Add & Download still resumes READY via [shouldResumeDownload].
 */
internal object BookDetailDownloadResumePolicy {
    fun shouldSkipAutoResume(item: LibraryItemEntity, manual: Boolean): Boolean =
        !manual &&
            item.mediaType == MediaType.AUDIOBOOK &&
            item.downloadStatus == DownloadStatus.READY

    fun shouldResumeDownload(item: LibraryItemEntity): Boolean =
        item.localFilePath.isNullOrBlank() &&
            item.downloadStatus in resumableDownloadStatuses &&
            (
                DownloadSourcePolicy.canStartTorBoxDownload(item) ||
                    DownloadSourcePolicy.canStartRealDebridDownload(item)
            )

    fun shouldAttemptAutoResume(item: LibraryItemEntity, manual: Boolean): Boolean =
        !shouldSkipAutoResume(item, manual) &&
            shouldResumeDownload(item) &&
            item.id > 0L
}
