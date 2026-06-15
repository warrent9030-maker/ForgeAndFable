package com.forgeandfable.data.download

import java.util.concurrent.ConcurrentHashMap

object DebridDownloadLocks {
    private val activeItemIds = ConcurrentHashMap.newKeySet<Long>()

    fun tryAcquire(itemId: Long): Boolean {
        if (itemId <= 0L) return true
        return activeItemIds.add(itemId)
    }

    fun release(itemId: Long) {
        if (itemId <= 0L) return
        activeItemIds.remove(itemId)
    }

    fun isLocked(itemId: Long): Boolean {
        if (itemId <= 0L) return false
        return activeItemIds.contains(itemId)
    }

    fun clear() {
        activeItemIds.clear()
    }
}
