package com.forgeandfable.domain.player

object ShakeWindowPolicy {

    /**
     * Returns true if the current hour falls inside the optional shake window.
     *
     * - If either bound is null, or start == end, shake is always active.
     * - A normal range (e.g. 7..22) matches hours from start up to, but not
     *   including, end.
     * - A wrap-around range (e.g. 22..7) matches evening hours >= start or
     *   early hours < end.
     */
    fun isActive(
        startHour: Int?,
        endHour: Int?,
        currentHour: Int,
    ): Boolean {
        val start = startHour
        val end = endHour
        if (start == null || end == null) return true
        if (start == end) return true
        return if (start <= end) {
            currentHour in start until end
        } else {
            currentHour >= start || currentHour < end
        }
    }
}
