package com.forgeandfable.data.download

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

object DebridDownloadLocks {
    private val activeItemIds = MutableStateFlow<Set<Long>>(emptySet())

    /**
     * The items currently held. Screens that depend on a lock, such as the
     * detail page's "Remove download", watch this to update once a transfer
     * lets go; the last row write happens before the release (WAR-53).
     */
    val held: StateFlow<Set<Long>> = activeItemIds.asStateFlow()

    fun tryAcquire(itemId: Long): Boolean {
        if (itemId <= 0L) return true
        var acquired = false
        activeItemIds.update { current ->
            acquired = itemId !in current
            if (acquired) current + itemId else current
        }
        return acquired
    }

    fun release(itemId: Long) {
        if (itemId <= 0L) return
        activeItemIds.update { it - itemId }
    }

    fun isLocked(itemId: Long): Boolean {
        if (itemId <= 0L) return false
        return itemId in activeItemIds.value
    }

    fun clear() {
        activeItemIds.value = emptySet()
    }
}
