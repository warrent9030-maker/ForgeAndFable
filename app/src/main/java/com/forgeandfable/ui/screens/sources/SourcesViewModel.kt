package com.forgeandfable.ui.screens.sources

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.local.dao.UserSettingsDao
import com.forgeandfable.data.local.entity.ScraperConfigEntity
import com.forgeandfable.data.local.entity.UserSettingsEntity
import com.forgeandfable.data.repository.ScraperConfigRepository
import com.forgeandfable.di.PublicApiClient
import com.forgeandfable.domain.model.ScraperStatus
import com.forgeandfable.domain.scraper.JsonScraperParser
import com.forgeandfable.domain.scraper.ScraperConfigImporter
import com.forgeandfable.domain.scraper.ScraperEngine
import com.forgeandfable.domain.scraper.ScraperRequestPolicy
import com.forgeandfable.domain.sync.SyncWorker
import com.forgeandfable.security.SensitiveDataRedactor
import dagger.hilt.android.qualifiers.ApplicationContext
import com.forgeandfable.ui.screens.detail.SourceErrorPresenter
import com.forgeandfable.ui.screens.settings.DebridDownloadProviderSelection
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject

data class SourcesUiState(
    val isLoading: Boolean = true,
    val providers: List<ScraperConfigEntity> = emptyList(),
    val isTorBoxEnabled: Boolean = false,
    val isRealDebridEnabled: Boolean = false,
    val error: String? = null,
    val inputError: String? = null,
    val successMessage: String? = null,
    val deletedProviderMessage: String? = null,
    val isAddingProvider: Boolean = false,
    val pendingProviderPreview: SourceImportPreview? = null,
    val isRefreshing: Boolean = false,
    val providerTestStates: Map<Long, SourceTestState> = emptyMap(),
)

@HiltViewModel
class SourcesViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val scraperConfigRepository: ScraperConfigRepository,
    private val userSettingsDao: UserSettingsDao,
    @PublicApiClient private val okHttpClient: OkHttpClient,
    private val scraperEngine: ScraperEngine,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SourcesUiState())
    val uiState: StateFlow<SourcesUiState> = _uiState.asStateFlow()
    private val autoRetestedProviderIds = mutableSetOf<Long>()
    private var autoRetestStarted = false

    init {
        // Load persisted settings
        viewModelScope.launch {
            val settings = userSettingsDao.get() ?: UserSettingsEntity()
            _uiState.value = _uiState.value.copy(
                isTorBoxEnabled = settings.torBoxEnabled,
                isRealDebridEnabled = settings.realDebridEnabled,
            )
        }
        // Observe scrapers
        viewModelScope.launch {
            scraperConfigRepository.observeAll().collect { providers ->
                _uiState.value = _uiState.value.copy(
                    providers = providers,
                    isLoading = false,
                )
                maybeAutoRetestErrorProviders(providers)
            }
        }
    }

    fun toggleTorBox(enabled: Boolean) {
        val (torBox, realDebrid) = DebridDownloadProviderSelection.toggleTorBox(
            enabled = enabled,
            currentRealDebridEnabled = _uiState.value.isRealDebridEnabled,
        )
        _uiState.value = _uiState.value.copy(
            isTorBoxEnabled = torBox,
            isRealDebridEnabled = realDebrid,
            error = null,
            successMessage = if (torBox) "TorBox enabled" else "TorBox disabled",
        )
        viewModelScope.launch {
            val existing = userSettingsDao.get() ?: UserSettingsEntity()
            userSettingsDao.upsert(existing.copy(torBoxEnabled = torBox, realDebridEnabled = realDebrid))
        }
    }

    fun toggleRealDebrid(enabled: Boolean) {
        val (torBox, realDebrid) = DebridDownloadProviderSelection.toggleRealDebrid(
            enabled = enabled,
            currentTorBoxEnabled = _uiState.value.isTorBoxEnabled,
        )
        _uiState.value = _uiState.value.copy(
            isTorBoxEnabled = torBox,
            isRealDebridEnabled = realDebrid,
            error = null,
            successMessage = if (realDebrid) "Real-Debrid enabled" else "Real-Debrid disabled",
        )
        viewModelScope.launch {
            val existing = userSettingsDao.get() ?: UserSettingsEntity()
            userSettingsDao.upsert(existing.copy(torBoxEnabled = torBox, realDebridEnabled = realDebrid))
        }
    }

    fun addProvider(input: String) {
        val raw = input.trim()
        if (raw.isBlank()) {
            _uiState.value = _uiState.value.copy(
                inputError = "Paste a scraper JSON config or JSON URL first",
                error = null,
                successMessage = null,
                deletedProviderMessage = null,
            )
            return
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
                            "Failed to fetch provider JSON: ${SensitiveDataRedactor.redactMessage(error.message) ?: "unknown error"}",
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
                    _uiState.value = _uiState.value.copy(
                        inputError = null,
                        error = null,
                        successMessage = null,
                        deletedProviderMessage = null,
                        isAddingProvider = false,
                        pendingProviderPreview = SourceImportPreview(result.config),
                    )
                }
            }
        }
    }

    fun confirmProviderPreview() {
        val preview = _uiState.value.pendingProviderPreview ?: return
        val config = preview.config
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isAddingProvider = true)
            try {
                scraperConfigRepository.add(config)
                _uiState.value = _uiState.value.copy(
                    inputError = null,
                    error = null,
                    successMessage = "Added ${config.name}",
                    deletedProviderMessage = null,
                    isAddingProvider = false,
                    pendingProviderPreview = null,
                )
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    error = "Failed to add provider: ${e.message ?: "unknown error"}",
                    successMessage = null,
                    deletedProviderMessage = null,
                    isAddingProvider = false,
                )
            }
        }
    }

    fun dismissProviderPreview() {
        _uiState.value = _uiState.value.copy(
            pendingProviderPreview = null,
            isAddingProvider = false,
            successMessage = null,
            error = null,
        )
    }

    private suspend fun fetchRemoteConfig(url: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            when (val validation = ScraperRequestPolicy.validateHttpUrl(url)) {
                is ScraperRequestPolicy.ValidationResult.Invalid -> throw IllegalArgumentException(validation.reason)
                ScraperRequestPolicy.ValidationResult.Valid -> Unit
            }
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .build()
            val response = okHttpClient.newBuilder()
                .followRedirects(false)
                .followSslRedirects(false)
                .callTimeout(REMOTE_IMPORT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .build()
                .newCall(request)
                .execute()
            response.use {
                if (it.isRedirect) {
                    throw IllegalStateException("Provider JSON redirects are not allowed")
                }
                if (!it.isSuccessful) {
                    throw IllegalStateException("HTTP ${it.code}")
                }
                val body = it.body
                    ?.stringWithLimit(ScraperRequestPolicy.MAX_RESPONSE_BYTES)
                    .orEmpty()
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

    private fun okhttp3.ResponseBody.stringWithLimit(maxBytes: Long): String {
        if (contentLength() > maxBytes) {
            throw IOException("Provider JSON is too large")
        }

        val bytes = byteStream().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            val output = ByteArrayOutputStream()
            var total = 0L
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                total += read
                if (total > maxBytes) throw IOException("Provider JSON is too large")
                output.write(buffer, 0, read)
            }
            output.toByteArray()
        }
        return bytes.toString(contentType()?.charset(Charsets.UTF_8) ?: Charsets.UTF_8)
    }

    fun deleteProvider(providerId: Long) {
        viewModelScope.launch {
            try {
                val provider = scraperConfigRepository.getById(providerId)
                scraperConfigRepository.delete(providerId)
                val providerName = provider?.name ?: "Provider"
                _uiState.value = _uiState.value.copy(
                    providerTestStates = _uiState.value.providerTestStates - providerId,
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
                    providerTestStates = _uiState.value.providerTestStates - providerId,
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

    private fun maybeAutoRetestErrorProviders(providers: List<ScraperConfigEntity>) {
        if (autoRetestStarted) return
        val errorProviders = providers.filter { it.status == ScraperStatus.ERROR }
        if (errorProviders.isEmpty()) return

        autoRetestStarted = true
        viewModelScope.launch {
            errorProviders.forEach { provider ->
                if (autoRetestedProviderIds.add(provider.id)) {
                    testProvider(provider.id)
                }
            }
        }
    }

    fun refresh() {
        if (_uiState.value.isRefreshing) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isRefreshing = true)
            _uiState.value.providers
                .filter { it.status == ScraperStatus.ERROR }
                .forEach {
                    autoRetestedProviderIds.add(it.id)
                    testProvider(it.id)
                }
            kotlinx.coroutines.delay(400)
            _uiState.value = _uiState.value.copy(isRefreshing = false)
        }
    }

    fun syncNow() {
        SyncWorker.enqueueOneShot(appContext)
        _uiState.value = _uiState.value.copy(
            error = null,
            successMessage = "Sync started",
            deletedProviderMessage = null,
        )
    }

    fun testProvider(providerId: Long) {
        val provider = _uiState.value.providers.firstOrNull { it.id == providerId }
        if (provider == null) {
            _uiState.value = _uiState.value.copy(
                error = "Provider not found",
                successMessage = null,
                deletedProviderMessage = null,
            )
            return
        }

        if (!provider.isActive || provider.status == ScraperStatus.DISABLED) {
            _uiState.value = _uiState.value.copy(
                providerTestStates = _uiState.value.providerTestStates + (providerId to SourceTestState.Failed("Provider is disabled")),
                error = null,
                successMessage = null,
                deletedProviderMessage = null,
            )
            return
        }

        viewModelScope.launch {
            setProviderTestState(providerId, SourceTestState.Testing)

            val validation = JsonScraperParser.validate(provider.configJson)
            if (validation is JsonScraperParser.ValidationResult.Invalid) {
                setProviderTestState(providerId, SourceTestState.Failed(validation.reason))
                runCatching {
                    scraperConfigRepository.setStatus(providerId, ScraperStatus.ERROR, validation.reason)
                }
                return@launch
            }

            val result = scraperEngine.search(provider, SOURCE_TEST_QUERY)
            result.fold(
                onSuccess = { items ->
                    if (items.isEmpty()) {
                        setProviderTestState(providerId, SourceTestState.EmptyResults)
                    } else {
                        setProviderTestState(providerId, SourceTestState.Healthy(items.size))
                    }
                    scraperConfigRepository.setStatus(providerId, ScraperStatus.ACTIVE)
                },
                onFailure = { throwable ->
                    val message = readableError(throwable)
                    setProviderTestState(providerId, SourceTestState.Failed(message))
                    scraperConfigRepository.setStatus(providerId, ScraperStatus.ERROR, message)
                },
            )
        }
    }

    private fun setProviderTestState(providerId: Long, state: SourceTestState) {
        _uiState.value = _uiState.value.copy(
            providerTestStates = _uiState.value.providerTestStates + (providerId to state),
            error = null,
            successMessage = null,
            deletedProviderMessage = null,
        )
    }

    private fun readableError(throwable: Throwable): String =
        SourceErrorPresenter.safePrimaryMessage(throwable.message)

    fun clearMessages() {
        _uiState.value = _uiState.value.copy(
            error = null,
            inputError = null,
            successMessage = null,
            deletedProviderMessage = null,
        )
    }

    private companion object {
        const val SOURCE_TEST_QUERY = "test"
        const val REMOTE_IMPORT_TIMEOUT_SECONDS = 15L
    }
}
