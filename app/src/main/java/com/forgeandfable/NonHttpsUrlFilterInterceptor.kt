package com.forgeandfable

import coil.ImageLoader
import coil.disk.DiskCache
import coil.intercept.Interceptor
import coil.memory.MemoryCache
import coil.request.ImageResult
import okhttp3.OkHttpClient

/**
 * Audit fix L2: Coil interceptor that drops any image request whose
 * URL starts with `http://`. Defense in depth on top of the platform's
 * default cleartext-deny — if a future network-security-config ever
 * allows cleartext, cover URLs would otherwise be MITM-able.
 *
 * Registered globally via [ForgeAndFableApp.newImageLoader]. Coil's
 * ImageLoaderFactory contract is invoked exactly once per process; every
 * AsyncImage / SubcomposeAsyncImage in the app shares this instance.
 */
class NonHttpsUrlFilterInterceptor : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val request = chain.request
        val urlString = request.data?.toString().orEmpty()
        val scheme = urlString.substringBefore("://", "").lowercase()
        if (scheme == "http") {
            // Audit fix L2: OkHttp layer (see nonHttpsOkHttpClient) is the
            // primary guard — Coil's interceptor is a courtesy early-reject
            // so we don't even queue the network call. Returning the
            // request's chain.proceed() with an OkHttp-injected error
            // would need a drawable; the simplest behavior is to NOT
            // proceed and let Coil handle the missing drawable via its
            // own placeholder machinery. AsyncImage callers will see the
            // error slot and fall back to their own placeholder.
            return chain.proceed(
                request.newBuilder().data(null).build()
            )
        }
        return chain.proceed(request)
    }
}

/**
 * Audit fix L2 (network layer companion): OkHttpClient that refuses
 * any URL starting with `http://`. Used by the global Coil ImageLoader.
 * Belt-and-braces — Coil's interceptor also blocks, but Coil calls into
 * OkHttp for the actual network request, so this is the second line.
 */
fun nonHttpsOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
    .addInterceptor { chain ->
        val original = chain.request()
        val scheme = original.url.scheme.lowercase()
        require(scheme != "http") {
            "Cleartext http:// blocked by ForgeAndFable policy"
        }
        chain.proceed(original)
    }
    .build()