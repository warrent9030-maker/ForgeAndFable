package com.forgeandfable.data.opds

import android.content.Context
import android.content.SharedPreferences
import com.forgeandfable.data.remote.auth.RecoverableEncryptedPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * An OPDS catalogue the user added. The URL can carry a server key (Kavita
 * puts one in the path), so the whole record, not only the password, lives
 * in the encrypted store and is never logged.
 */
@Serializable
data class OpdsCatalogue(
    val id: String,
    val title: String,
    val url: String,
    val username: String? = null,
    val password: String? = null,
) {
    val host: String get() = url.toHttpUrlOrNull()?.host ?: "catalogue"
    val hasCredentials: Boolean get() = !username.isNullOrEmpty()

    /** A home server on plain http://: nothing it sends or receives is encrypted. */
    val isPlainHttp: Boolean get() = url.startsWith("http://", ignoreCase = true)

    override fun toString(): String = "OpdsCatalogue(id=$id, host=$host)"
}

/**
 * The user's OPDS catalogues, kept in a Keystore-encrypted preferences file
 * that is excluded from Android backups and device transfer. The app's own
 * backups only export the database, so these never appear in them either.
 */
@Singleton
class OpdsCatalogueStore internal constructor(
    openPreferences: () -> SharedPreferences,
) {
    @Inject
    constructor(@ApplicationContext context: Context) : this(
        { RecoverableEncryptedPreferences.open(context.applicationContext, PREFS_FILE) },
    )

    private val preferences by lazy(openPreferences)
    private val state = MutableStateFlow<List<OpdsCatalogue>?>(null)
    private val mutex = Mutex()

    fun observe(): Flow<List<OpdsCatalogue>> = state.onStart { load() }.filterNotNull()

    suspend fun get(id: String): OpdsCatalogue? = load().firstOrNull { it.id == id }

    /** Adds a catalogue, or updates the one already saved for [url]. */
    suspend fun save(title: String, url: String, username: String?, password: String?): OpdsCatalogue = update { current ->
        val existing = current.firstOrNull { it.url == url }
        val catalogue = OpdsCatalogue(
            id = existing?.id ?: UUID.randomUUID().toString(),
            title = title,
            url = url,
            username = username?.takeIf(String::isNotEmpty),
            password = password?.takeIf { !username.isNullOrEmpty() },
        )
        (if (existing == null) current + catalogue else current.map { if (it.id == existing.id) catalogue else it }) to catalogue
    }

    suspend fun remove(id: String) {
        update { current -> current.filterNot { it.id == id } to Unit }
    }

    private suspend fun load(): List<OpdsCatalogue> = state.value ?: mutex.withLock {
        state.value ?: withContext(Dispatchers.IO) { read() }.also { state.value = it }
    }

    private suspend fun <T> update(change: (List<OpdsCatalogue>) -> Pair<List<OpdsCatalogue>, T>): T {
        load()
        return mutex.withLock {
            val (next, result) = change(state.value.orEmpty())
            withContext(Dispatchers.IO) {
                preferences.edit().putString(KEY_CATALOGUES, json.encodeToString(next)).commit()
            }
            state.value = next
            result
        }
    }

    private fun read(): List<OpdsCatalogue> =
        preferences.getString(KEY_CATALOGUES, null)
            ?.let { runCatching { json.decodeFromString<List<OpdsCatalogue>>(it) }.getOrNull() }
            .orEmpty()

    private companion object {
        const val PREFS_FILE = "forge_opds_secure"
        const val KEY_CATALOGUES = "catalogues"
        val json = Json { ignoreUnknownKeys = true }
    }
}
