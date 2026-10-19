package com.forgeandfable.domain.download

/** Process-wide summary state; mutations and delivery stay ordered across worker threads. */
internal class DownloadSummaryState(
    private val nowMillis: () -> Long = { System.nanoTime() / 1_000_000L },
    private val intervalMillis: Long = 1_000L,
    private val deliver: (List<DownloadProgressState>) -> Unit,
) {
    private val states = linkedMapOf<Long, DownloadProgressState>()
    private val retired = mutableSetOf<Long>()
    private var lastDelivery: Long? = null

    @Synchronized fun update(state: DownloadProgressState, force: Boolean = false) {
        if (force) retired.remove(state.itemId)
        if (state.itemId in retired) return
        val started = states.put(state.itemId, state) == null
        val now = nowMillis()
        if (force || started || lastDelivery == null || now - lastDelivery!! >= intervalMillis) {
            lastDelivery = now
            deliver(states.values.toList())
        }
    }

    @Synchronized fun remove(itemId: Long) {
        retired.add(itemId)
        if (states.remove(itemId) != null) {
            lastDelivery = if (states.isEmpty()) null else nowMillis()
            deliver(states.values.toList())
        }
    }

    @Synchronized fun snapshot(): List<DownloadProgressState> = states.values.toList()
}
