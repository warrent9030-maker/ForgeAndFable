package com.forgeandfable.data.download

object DebridDownloadLocks {
    private val activeItemIds = mutableSetOf<Long>()

    fun tryAcquire(itemId: Long): Boolean {
        if (itemId <= 0L) return true
        return synchronized(activeItemIds) {
            activeItemIds.add(itemId)
        }
    }

    fun release(itemId: Long) {
        if (itemId <= 0L) return
        synchronized(activeItemIds) {
            activeItemIds.remove(itemId)
        }
    }
}
