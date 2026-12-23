package com.capyreader.app.common

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

fun Context.isOnWifi(): Boolean {
    val capabilities = activeNetworkCapabilities ?: return false
    return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
        capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
}

fun Context.hasValidatedNetwork(): Boolean =
    activeNetworkCapabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true

private val Context.activeNetworkCapabilities: NetworkCapabilities?
    get() {
        val manager = getSystemService(ConnectivityManager::class.java) ?: return null

        return manager.getNetworkCapabilities(manager.activeNetwork)
    }
