package com.forgeandfable.domain.metadata

/**
 * Where a piece of candidate artwork came from, so the picker can label it and
 * so a locally imported file can be told apart from a remote one.
 */
enum class ArtworkOrigin {
    /** The cover currently saved on the library item. */
    CURRENT,

    /** Offered by a catalogue or source provider for this title. */
    PROVIDER,

    /** A URL the user typed in. */
    CUSTOM_URL,

    /** An image the user picked from the device, copied into managed storage. */
    LOCAL_FILE,
}

data class ArtworkCandidate(
    /** Passed straight to the image loader; a `file://` URI for [ArtworkOrigin.LOCAL_FILE]. */
    val url: String,
    val origin: ArtworkOrigin,
    /** Provider name for [ArtworkOrigin.PROVIDER] candidates, else null. */
    val label: String? = null,
)

object ArtworkCandidates {

    /**
     * Builds the ordered, de-duplicated list the artwork picker shows.
     *
     * The item's current cover leads so the user can see what they are replacing,
     * followed by whatever the providers offered in the order the detail screen
     * already ranked them. De-duplication is by URL, keeping the earliest entry,
     * because the same image commonly arrives from several providers at once and
     * a grid of identical thumbnails is worse than useless.
     */
    fun build(
        currentUrl: String?,
        providerUrls: List<Pair<String, String?>> = emptyList(),
    ): List<ArtworkCandidate> {
        val candidates = mutableListOf<ArtworkCandidate>()

        currentUrl?.takeIf { it.isNotBlank() }?.let { url ->
            candidates += ArtworkCandidate(
                url = url,
                origin = if (isLocal(url)) ArtworkOrigin.LOCAL_FILE else ArtworkOrigin.CURRENT,
            )
        }

        providerUrls.forEach { (url, provider) ->
            if (url.isNotBlank()) {
                candidates += ArtworkCandidate(url, ArtworkOrigin.PROVIDER, provider)
            }
        }

        return candidates.distinctBy { it.url }
    }

    /** True when [url] points at a file this app copied into its own storage. */
    fun isLocal(url: String?): Boolean = url?.startsWith("file://") == true
}
