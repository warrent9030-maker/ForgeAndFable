package com.forgeandfable.ui.screens.opds

import android.content.SharedPreferences
import com.forgeandfable.data.opds.OpdsCatalogueStore
import com.forgeandfable.data.opds.OpdsClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.lang.reflect.Proxy
import java.net.InetAddress

/** A home server on plain http:// is saved only after the user accepts the unencrypted-connection warning. */
@OptIn(ExperimentalCoroutinesApi::class)
class OpdsPlainHttpWarningTest {
    private lateinit var server: MockWebServer
    private val store = OpdsCatalogueStore { InMemorySharedPreferences().instance }
    private val client = OpdsClient(OkHttpClient(), requireHttps = true) { listOf(InetAddress.getByName("127.0.0.1")) }

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        server = MockWebServer().apply { start(InetAddress.getByName("127.0.0.1"), 0) }
        server.enqueue(MockResponse().setHeader("Content-Type", "application/atom+xml").setBody("""<feed xmlns="http://www.w3.org/2005/Atom"><title>Home Calibre</title></feed>"""))
    }

    @After
    fun tearDown() {
        server.shutdown()
        Dispatchers.resetMain()
    }

    private fun homeAddress() = server.url("/opds").newBuilder().host("calibre").build().toString()

    private fun OpdsCataloguesViewModel.awaitCheck(): OpdsCataloguesUiState {
        val deadline = System.currentTimeMillis() + 5_000
        while (uiState.value.isChecking && System.currentTimeMillis() < deadline) Thread.sleep(20)
        return uiState.value
    }

    @Test
    fun `nothing is saved until the warning is accepted`() = runBlocking {
        val viewModel = OpdsCataloguesViewModel(store, client)
        viewModel.add(homeAddress(), "reader", "s3cret")

        val pending = viewModel.awaitCheck().pendingPlainHttp
        assertNotNull(pending)
        assertTrue(pending!!.hasPassword)
        assertEquals("calibre", pending.host)
        assertTrue(store.observe().first().isEmpty())

        viewModel.confirmPlainHttp()
        val deadline = System.currentTimeMillis() + 5_000
        while (viewModel.uiState.value.pendingPlainHttp != null && System.currentTimeMillis() < deadline) Thread.sleep(20)

        val saved = store.observe().first().single()
        assertEquals("Home Calibre", saved.title)
        assertEquals("s3cret", saved.password)
        assertNull(viewModel.uiState.value.pendingPlainHttp)
    }

    @Test
    fun `cancelling the warning saves nothing`() = runBlocking {
        val viewModel = OpdsCataloguesViewModel(store, client)
        viewModel.add(homeAddress(), "", "")
        viewModel.awaitCheck()

        viewModel.cancelPlainHttp()

        assertNull(viewModel.uiState.value.pendingPlainHttp)
        assertTrue(store.observe().first().isEmpty())
    }

    @Test
    fun `a public http address gets the https error, not the warning`() {
        val viewModel = OpdsCataloguesViewModel(store, client)
        viewModel.add("http://books.example.com/opds", "", "")

        val state = viewModel.awaitCheck()
        assertNull(state.pendingPlainHttp)
        assertTrue(state.addError.orEmpty(), state.addError.orEmpty().contains("https://"))
    }

    private class InMemorySharedPreferences {
        val values = linkedMapOf<String, Any?>()
        val instance: SharedPreferences = Proxy.newProxyInstance(
            SharedPreferences::class.java.classLoader,
            arrayOf(SharedPreferences::class.java),
        ) { _, method, args ->
            when (method.name) {
                "getString" -> values[args!![0]] as? String ?: args[1]
                "edit" -> editor()
                else -> null
            }
        } as SharedPreferences

        private fun editor(): SharedPreferences.Editor {
            val pending = linkedMapOf<String, Any?>()
            lateinit var editor: SharedPreferences.Editor
            editor = Proxy.newProxyInstance(
                SharedPreferences.Editor::class.java.classLoader,
                arrayOf(SharedPreferences.Editor::class.java),
            ) { _, method, args ->
                when (method.name) {
                    "putString" -> editor.also { pending[args!![0] as String] = args[1] }
                    "commit" -> true.also { values.putAll(pending) }
                    "apply" -> Unit.also { values.putAll(pending) }
                    else -> editor
                }
            } as SharedPreferences.Editor
            return editor
        }
    }
}
