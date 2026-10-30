package com.forgeandfable.ui.screens.opds

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.opds.OpdsCatalogue
import com.forgeandfable.data.opds.OpdsCatalogueStore
import com.forgeandfable.data.opds.OpdsClient
import com.forgeandfable.data.opds.OpdsException
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import javax.inject.Inject

data class OpdsCataloguesUiState(
    val catalogues: List<OpdsCatalogue> = emptyList(),
    val isAddDialogOpen: Boolean = false,
    val isChecking: Boolean = false,
    val addError: String? = null,
    val message: String? = null,
    /** A home server on plain http:// that answered; saved only once the user accepts the warning. */
    val pendingPlainHttp: PendingCatalogue? = null,
)

/** A checked catalogue waiting for the user's go-ahead. */
data class PendingCatalogue(val title: String, val url: String, val username: String?, val password: String?) {
    val host: String get() = url.toHttpUrlOrNull()?.host ?: "this server"
    val hasPassword: Boolean get() = !password.isNullOrEmpty()

    override fun toString(): String = "PendingCatalogue($host)"
}

/** The OPDS catalogues on the Sources screen: list, add (after checking the address answers), remove. */
@HiltViewModel
class OpdsCataloguesViewModel @Inject constructor(
    private val store: OpdsCatalogueStore,
    private val client: OpdsClient,
) : ViewModel() {
    private val _uiState = MutableStateFlow(OpdsCataloguesUiState())
    val uiState: StateFlow<OpdsCataloguesUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            store.observe().collect { catalogues -> _uiState.update { it.copy(catalogues = catalogues) } }
        }
    }

    fun openAddDialog() = _uiState.update { it.copy(isAddDialogOpen = true, addError = null) }

    fun dismissAddDialog() = _uiState.update { it.copy(isAddDialogOpen = false, isChecking = false, addError = null) }

    fun clearAddError() = _uiState.update { it.copy(addError = null) }

    fun clearMessage() = _uiState.update { it.copy(message = null) }

    /** Opens the catalogue's first page before saving it, so a typo or a wrong password shows up now. */
    fun add(address: String, username: String, password: String) {
        if (_uiState.value.isChecking) return
        val parsed = runCatching { OpdsClient.parseAddress(address) }
            .getOrElse { error -> return _uiState.update { it.copy(addError = error.message) } }
        val user = username.trim().ifEmpty { parsed.username }
        val secret = password.ifEmpty { parsed.password }
        _uiState.update { it.copy(isChecking = true, addError = null) }
        viewModelScope.launch {
            val candidate = OpdsCatalogue(id = "", title = "", url = parsed.url, username = user, password = secret)
            runCatching { client.fetchFeed(candidate, parsed.url) }.fold(
                onSuccess = { feed ->
                    val title = feed.title.take(MAX_TITLE_CHARS).ifBlank { candidate.host }
                    if (parsed.isPlainHttp) {
                        _uiState.update {
                            it.copy(isChecking = false, pendingPlainHttp = PendingCatalogue(title, parsed.url, user, secret))
                        }
                    } else {
                        store.save(title = title, url = parsed.url, username = user, password = secret)
                        _uiState.update { it.copy(isAddDialogOpen = false, isChecking = false, message = "Added $title") }
                    }
                },
                onFailure = { error ->
                    val message = (error as? OpdsException)?.message ?: "Couldn't open that catalogue. Try again."
                    _uiState.update { it.copy(isChecking = false, addError = message) }
                },
            )
        }
    }

    /** The user accepted the unencrypted-connection warning. */
    fun confirmPlainHttp() {
        val pending = _uiState.value.pendingPlainHttp ?: return
        viewModelScope.launch {
            store.save(title = pending.title, url = pending.url, username = pending.username, password = pending.password)
            _uiState.update { it.copy(pendingPlainHttp = null, isAddDialogOpen = false, message = "Added ${pending.title}") }
        }
    }

    fun cancelPlainHttp() = _uiState.update { it.copy(pendingPlainHttp = null) }

    fun remove(catalogue: OpdsCatalogue) {
        viewModelScope.launch {
            store.remove(catalogue.id)
            _uiState.update { it.copy(message = "Removed ${catalogue.title}") }
        }
    }

    private companion object {
        const val MAX_TITLE_CHARS = 80
    }
}
