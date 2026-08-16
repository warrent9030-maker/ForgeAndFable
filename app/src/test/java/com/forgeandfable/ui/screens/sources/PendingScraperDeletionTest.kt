package com.forgeandfable.ui.screens.sources

import com.forgeandfable.data.local.entity.ScraperConfigEntity
import com.forgeandfable.domain.model.ScraperSourceType
import com.forgeandfable.domain.model.ScraperStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class PendingScraperDeletionTest {

    @Test
    fun nullPendingIdReturnsAllProvidersUnchanged() {
        val providers = listOf(provider(id = 1L), provider(id = 2L))

        val visible = PendingScraperDeletion.visibleProviders(providers, pendingDeleteId = null)

        assertEquals(providers, visible)
    }

    @Test
    fun pendingIdHidesOnlyThatProvider() {
        val providers = listOf(provider(id = 1L), provider(id = 2L), provider(id = 3L))

        val visible = PendingScraperDeletion.visibleProviders(providers, pendingDeleteId = 2L)

        assertEquals(listOf(provider(id = 1L), provider(id = 3L)), visible)
    }

    @Test
    fun pendingIdNotInListLeavesAllProvidersVisible() {
        val providers = listOf(provider(id = 1L), provider(id = 2L))

        val visible = PendingScraperDeletion.visibleProviders(providers, pendingDeleteId = 999L)

        assertEquals(providers, visible)
    }

    private fun provider(id: Long): ScraperConfigEntity = ScraperConfigEntity(
        id = id,
        name = "Test Source $id",
        configJson = "{}",
        sourceType = ScraperSourceType.PASTED_JSON,
        isActive = true,
        status = ScraperStatus.ACTIVE,
    )
}
