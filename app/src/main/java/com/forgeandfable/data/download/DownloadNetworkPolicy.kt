package com.forgeandfable.data.download

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DownloadNetworkPolicy @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    fun isWifiConnected(): Boolean {
        val connectivityManager = context.getSystemService(ConnectivityManager::class.java)
        val network = connectivityManager.activeNetwork ?: return false
        val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    fun hasInternetConnection(): Boolean {
        val connectivityManager = context.getSystemService(ConnectivityManager::class.java)
        val network = connectivityManager.activeNetwork ?: return false
        val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return false
        return DownloadNetworkCapabilityPolicy.hasValidatedInternet(
            hasInternetCapability = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
            isValidated = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
        )
    }
}

/** Keeps automatic downloads off captive portals and merely-connected transports. */
object DownloadNetworkCapabilityPolicy {
    fun hasValidatedInternet(hasInternetCapability: Boolean, isValidated: Boolean): Boolean =
        hasInternetCapability && isValidated
}
