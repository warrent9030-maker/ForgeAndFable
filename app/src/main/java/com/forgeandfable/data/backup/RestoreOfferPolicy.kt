package com.forgeandfable.data.backup

/**
 * Whether the empty shelf should offer to restore, and why not when it should
 * not. Kept apart from the view model so the rule is testable on its own.
 */
enum class RestoreOffer {
    OFFER,
    LIBRARY_NOT_EMPTY,
    NO_SNAPSHOT,
    DISMISSED,
}

object RestoreOfferPolicy {
    fun decide(
        libraryItemCount: Int,
        snapshot: SnapshotSummary?,
        dismissed: Boolean,
    ): RestoreOffer = when {
        libraryItemCount > 0 -> RestoreOffer.LIBRARY_NOT_EMPTY
        snapshot == null || snapshot.libraryItemCount <= 0 -> RestoreOffer.NO_SNAPSHOT
        dismissed -> RestoreOffer.DISMISSED
        else -> RestoreOffer.OFFER
    }

    fun shouldOffer(
        libraryItemCount: Int,
        snapshot: SnapshotSummary?,
        dismissed: Boolean,
    ): Boolean = decide(libraryItemCount, snapshot, dismissed) == RestoreOffer.OFFER
}
