package com.forgeandfable.domain.download

import java.util.concurrent.ConcurrentHashMap

object DownloadCancellations {
    private val cancelled = ConcurrentHashMap<Long, Boolean>()

    fun cancel(itemId: Long) {
        cancelled[itemId] = true
    }

    fun clear(itemId: Long) {
        cancelled.remove(itemId)
    }

    fun isCancelled(itemId: Long): Boolean = cancelled[itemId] == true
}
