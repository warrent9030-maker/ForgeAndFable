package com.forgeandfable.ui.screens.sources

import com.forgeandfable.data.local.entity.ScraperConfigEntity
import com.forgeandfable.domain.model.ScraperStatus
import com.forgeandfable.ui.screens.detail.SourceErrorPresenter

enum class SourceHealthStatus {
    TESTING,
    HEALTHY,
    WARNING,
    ERROR,
    DISABLED,
}

sealed interface SourceTestState {
    data object Testing : SourceTestState
    data class Healthy(val resultCount: Int) : SourceTestState
    data object EmptyResults : SourceTestState
    data class Failed(val message: String) : SourceTestState
}

data class SourceHealthUi(
    val status: SourceHealthStatus,
    val label: String,
    val message: String,
    val canTest: Boolean,
)

object SourceHealthStatusMapper {

    fun map(
        provider: ScraperConfigEntity,
        testState: SourceTestState?,
    ): SourceHealthUi {
        if (!provider.isActive || provider.status == ScraperStatus.DISABLED) {
            return SourceHealthUi(
                status = SourceHealthStatus.DISABLED,
                label = "Disabled",
                message = "Provider is disabled",
                canTest = false,
            )
        }

        return when (testState) {
            SourceTestState.Testing -> SourceHealthUi(
                status = SourceHealthStatus.TESTING,
                label = "Testing",
                message = "Checking search endpoint...",
                canTest = false,
            )
            is SourceTestState.Healthy -> SourceHealthUi(
                status = SourceHealthStatus.HEALTHY,
                label = "Healthy",
                message = "Search test returned ${testState.resultCount} result${if (testState.resultCount == 1) "" else "s"}",
                canTest = true,
            )
            SourceTestState.EmptyResults -> SourceHealthUi(
                status = SourceHealthStatus.WARNING,
                label = "Warning",
                message = "Search endpoint responded but returned no results",
                canTest = true,
            )
            is SourceTestState.Failed -> SourceHealthUi(
                status = SourceHealthStatus.ERROR,
                label = "Error",
                message = SourceErrorPresenter.safePrimaryMessage(testState.message),
                canTest = true,
            )
            null -> mapPersistedStatus(provider)
        }
    }

    private fun mapPersistedStatus(provider: ScraperConfigEntity): SourceHealthUi {
        return when (provider.status) {
            ScraperStatus.ACTIVE -> SourceHealthUi(
                status = SourceHealthStatus.HEALTHY,
                label = "Active",
                message = "Ready to search",
                canTest = true,
            )
            ScraperStatus.ERROR -> SourceHealthUi(
                status = SourceHealthStatus.ERROR,
                label = "Error",
                message = SourceErrorPresenter.safePrimaryMessage(
                    raw = provider.errorMessage,
                    fallback = "Connection failed",
                ),
                canTest = true,
            )
            ScraperStatus.DISABLED -> SourceHealthUi(
                status = SourceHealthStatus.DISABLED,
                label = "Disabled",
                message = "Provider is disabled",
                canTest = false,
            )
        }
    }
}
