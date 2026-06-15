package com.forgeandfable.ui.screens.sources

import com.forgeandfable.data.local.entity.ScraperConfigEntity
import com.forgeandfable.domain.model.ScraperSourceType
import com.forgeandfable.domain.model.ScraperStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceHealthStatusMapperTest {

    @Test
    fun activeProviderWithoutTestStateMapsToActiveAndCanTest() {
        val result = SourceHealthStatusMapper.map(
            provider = provider(status = ScraperStatus.ACTIVE),
            testState = null,
        )

        assertEquals(SourceHealthStatus.HEALTHY, result.status)
        assertEquals("Active", result.label)
        assertEquals("Ready to search", result.message)
        assertTrue(result.canTest)
    }

    @Test
    fun testingStateDisablesTestAction() {
        val result = SourceHealthStatusMapper.map(
            provider = provider(),
            testState = SourceTestState.Testing,
        )

        assertEquals(SourceHealthStatus.TESTING, result.status)
        assertEquals("Testing", result.label)
        assertFalse(result.canTest)
    }

    @Test
    fun healthyTestStateReportsReturnedResultCount() {
        val result = SourceHealthStatusMapper.map(
            provider = provider(),
            testState = SourceTestState.Healthy(resultCount = 2),
        )

        assertEquals(SourceHealthStatus.HEALTHY, result.status)
        assertEquals("Healthy", result.label)
        assertEquals("Search test returned 2 results", result.message)
        assertTrue(result.canTest)
    }

    @Test
    fun emptySearchResultMapsToWarning() {
        val result = SourceHealthStatusMapper.map(
            provider = provider(),
            testState = SourceTestState.EmptyResults,
        )

        assertEquals(SourceHealthStatus.WARNING, result.status)
        assertEquals("Warning", result.label)
        assertEquals("Search endpoint responded but returned no results", result.message)
        assertTrue(result.canTest)
    }

    @Test
    fun failedSearchUsesFriendlyErrorMessage() {
        val result = SourceHealthStatusMapper.map(
            provider = provider(),
            testState = SourceTestState.Failed("HTTP 500"),
        )

        assertEquals(SourceHealthStatus.ERROR, result.status)
        assertEquals("Error", result.label)
        assertEquals("Source provider is temporarily unavailable. Try again later.", result.message)
        assertTrue(result.canTest)
    }

    @Test
    fun disabledProviderOverridesTransientTestState() {
        val result = SourceHealthStatusMapper.map(
            provider = provider(status = ScraperStatus.DISABLED, isActive = false),
            testState = SourceTestState.Healthy(resultCount = 1),
        )

        assertEquals(SourceHealthStatus.DISABLED, result.status)
        assertEquals("Disabled", result.label)
        assertEquals("Provider is disabled", result.message)
        assertFalse(result.canTest)
    }

    private fun provider(
        status: ScraperStatus = ScraperStatus.ACTIVE,
        isActive: Boolean = true,
    ): ScraperConfigEntity = ScraperConfigEntity(
        id = 42L,
        name = "Test Source",
        configJson = "{}",
        sourceType = ScraperSourceType.PASTED_JSON,
        isActive = isActive,
        status = status,
        errorMessage = if (status == ScraperStatus.ERROR) "Persisted failure" else null,
    )
}
