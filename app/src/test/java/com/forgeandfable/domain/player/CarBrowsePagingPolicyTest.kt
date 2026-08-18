package com.forgeandfable.domain.player

import org.junit.Assert.assertEquals
import org.junit.Test

class CarBrowsePagingPolicyTest {

    private val items = (1..10).map { "item$it" }

    @Test
    fun `first page returns the leading window`() {
        assertEquals(listOf("item1", "item2", "item3"), CarBrowsePagingPolicy.page(items, page = 0, pageSize = 3))
    }

    @Test
    fun `later page returns a distinct window`() {
        assertEquals(listOf("item4", "item5", "item6"), CarBrowsePagingPolicy.page(items, page = 1, pageSize = 3))
    }

    @Test
    fun `pages do not repeat items as a host walks through them`() {
        val walked = (0..3).flatMap { CarBrowsePagingPolicy.page(items, page = it, pageSize = 3) }
        assertEquals(items, walked)
        assertEquals(items.size, walked.toSet().size)
    }

    @Test
    fun `final partial page is truncated to the remaining items`() {
        assertEquals(listOf("item10"), CarBrowsePagingPolicy.page(items, page = 3, pageSize = 3))
    }

    @Test
    fun `page beyond the end is empty rather than an error`() {
        assertEquals(emptyList<String>(), CarBrowsePagingPolicy.page(items, page = 99, pageSize = 3))
    }

    @Test
    fun `max int page size does not overflow`() {
        assertEquals(items, CarBrowsePagingPolicy.page(items, page = 0, pageSize = Int.MAX_VALUE))
        assertEquals(emptyList<String>(), CarBrowsePagingPolicy.page(items, page = 1, pageSize = Int.MAX_VALUE))
    }

    @Test
    fun `degenerate paging falls back to the full list`() {
        assertEquals(items, CarBrowsePagingPolicy.page(items, page = 0, pageSize = 0))
        assertEquals(items, CarBrowsePagingPolicy.page(items, page = -1, pageSize = 3))
    }

    @Test
    fun `empty source stays empty`() {
        assertEquals(emptyList<String>(), CarBrowsePagingPolicy.page(emptyList<String>(), page = 0, pageSize = 3))
    }
}
