package com.forgeandfable.domain.player

data class AutoPlaybackSelection(
    val urls: List<String>,
    val startIndex: Int,
    val startPositionMs: Long,
)

object AutoPlaybackResolver {
    fun resolve(
        urls: List<String>,
        partDurationsMs: List<Long>,
        bookPositionMs: Long,
    ): AutoPlaybackSelection? {
        val playable = urls.filter { it.isNotBlank() }
        if (playable.isEmpty()) return null
        val position = bookPositionMs.coerceAtLeast(0L)
        if (playable.size == 1) {
            return AutoPlaybackSelection(playable, 0, position)
        }
        if (partDurationsMs.size != playable.size || partDurationsMs.any { it <= 0L }) {
            return AutoPlaybackSelection(playable, 0, 0L)
        }
        val total = partDurationsMs.sum()
        val bounded = position.coerceAtMost(total)
        var offset = 0L
        partDurationsMs.forEachIndexed { index, duration ->
            val end = offset + duration
            if (bounded < end || index == partDurationsMs.lastIndex) {
                return AutoPlaybackSelection(
                    urls = playable,
                    startIndex = index,
                    startPositionMs = (bounded - offset).coerceIn(0L, duration),
                )
            }
            offset = end
        }
        return AutoPlaybackSelection(playable, 0, 0L)
    }

    fun partMediaId(libraryItemId: Long, index: Int): String = "$libraryItemId:part:$index"

    fun libraryItemId(mediaId: String): Long? = mediaId.substringBefore(":part:").toLongOrNull()
}
