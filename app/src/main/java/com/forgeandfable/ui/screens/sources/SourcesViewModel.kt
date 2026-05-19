package com.forgeandfable.ui.screens.sources

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.local.dao.UserSettingsDao
import com.forgeandfable.data.local.entity.ScraperConfigEntity
import com.forgeandfable.data.local.entity.UserSettingsEntity
import com.forgeandfable.data.repository.ScraperConfigRepository
import com.forgeandfable.di.PublicApiClient
import com.forgeandfable.domain.model.ScraperStatus
import com.forgeandfable.domain.scraper.ScraperConfigImporter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject

data class SourcesUiState(
    val isLoading: Boolean = true,
    val providers: List<ScraperConfigEntity> = emptyList(),
    val isTorBoxEnabled: Boolean = false,
    val error: String? = null,
    val inputError: String? = null,
    val successMessage: String? = null,
    val deletedProviderMessage: String? = null,
    val isAddingProvider: Boolean = false,
)

@HiltViewModel
class SourcesViewModel @Inject constructor(
    private val scraperConfigRepository: ScraperConfigRepository,
    private val userSettingsDao: UserSettingsDao,
    @PublicApiClient private val okHttpClient: OkHttpClient,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SourcesUiState())
    val uiState: StateFlow<SourcesUiState> = _uiState.asStateFlow()

    init {
        // Load persisted settings
        viewModelScope.launch {
            val settings = userSettingsDao.get() ?: UserSettingsEntity()
            _uiState.value = _uiState.value.copy(
                isTorBoxEnabled = settings.torBoxEnabled,
            )
        }
        // Observe scrapers
        viewModelScope.launch {
            scraperConfigRepository.observeAll().collect { providers ->
                _uiState.value = _uiState.value.copy(
                    providers = providers,
                    isLoading = false,
                )
            }
        }
    }

    fun toggleTorBox(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(
            isTorBoxEnabled = enabled,
            error = null,
            successMessage = if (enabled) "TorBox enabled" else "TorBox disabled",
        )
        viewModelScope.launch {
            val existing = userSettingsDao.get() ?: UserSettingsEntity()
            userSettingsDao.upsert(existing.copy(torBoxEnabled = enabled))
        }
    }

    fun addProvider(input: String): Boolean {
        val raw = input.trim()
        if (raw.isBlank()) {
            _uiState.value = _uiState.value.copy(
                inputError = "Paste a scraper JSON config or JSON URL first",
                error = null,
                successMessage = null,
                deletedProviderMessage = null,
            )
            return false
        }

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isAddingProvider = true,
                inputError = null,
                error = null,
                successMessage = null,
                deletedProviderMessage = null,
            )

            val result = if (raw.isHttpUrl()) {
                fetchRemoteConfig(raw).fold(
                    onSuccess = { downloadedJson ->
                        ScraperConfigImporter.buildConfig(downloadedJson, sourceUrl = raw)
                    },
                    onFailure = { error ->
                        ScraperConfigImporter.ImportResult.Invalid(
                            "Failed to fetch provider JSON: ${error.message ?: "unknown error"}",
                        )
                    },
                )
            } else {
                ScraperConfigImporter.buildConfig(raw)
            }

            when (result) {
                is ScraperConfigImporter.ImportResult.Invalid -> {
                    _uiState.value = _uiState.value.copy(
                        inputError = result.reason,
                        error = null,
                        successMessage = null,
                        deletedProviderMessage = null,
                        isAddingProvider = false,
                    )
                }
                is ScraperConfigImporter.ImportResult.Valid -> {
                    try {
                        scraperConfigRepository.add(result.config)
                        _uiState.value = _uiState.value.copy(
                            inputError = null,
                            error = null,
                            successMessage = "Added ${result.config.name}",
                            deletedProviderMessage = null,
                            isAddingProvider = false,
                        )
                    } catch (e: Exception) {
                        _uiState.value = _uiState.value.copy(
                            inputError = null,
                            error = "Failed to add provider: ${e.message ?: "unknown error"}",
                            successMessage = null,
                            deletedProviderMessage = null,
                            isAddingProvider = false,
                        )
                    }
                }
            }
        }
        return true
    }

    private suspend fun fetchRemoteConfig(url: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .build()
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("HTTP ${response.code}")
                }
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) {
                    throw IllegalStateException("empty response")
                }
                body
            }
        }
    }

    private fun String.isHttpUrl(): Boolean =
        startsWith("http://", ignoreCase = true) ||
            startsWith("https://", ignoreCase = true)

    fun deleteProvider(providerId: Long) {
        viewModelScope.launch {
            try {
                val provider = scraperConfigRepository.getById(providerId)
                scraperConfigRepository.delete(providerId)
                val providerName = provider?.name ?: "Provider"
                _uiState.value = _uiState.value.copy(
                    error = null,
                    successMessage = null,
                    deletedProviderMessage = "$providerName deleted",
                )
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    error = "Failed to delete provider",
                    successMessage = null,
                    deletedProviderMessage = null,
                )
            }
        }
    }

    fun retryProvider(providerId: Long) {
        viewModelScope.launch {
            try {
                scraperConfigRepository.setStatus(providerId, ScraperStatus.ACTIVE)
                _uiState.value = _uiState.value.copy(
                    error = null,
                    successMessage = "Provider marked active",
                    deletedProviderMessage = null,
                )
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    error = "Failed to retry provider",
                    successMessage = null,
                    deletedProviderMessage = null,
                )
            }
        }
    }

    fun clearMessages() {
        _uiState.value = _uiState.value.copy(
            error = null,
            inputError = null,
            successMessage = null,
            deletedProviderMessage = null,
        )
    }
}
