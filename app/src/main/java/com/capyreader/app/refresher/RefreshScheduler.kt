package com.capyreader.app.refresher

import android.content.Context
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.capyreader.app.preferences.AppPreferences
import com.jocmp.capy.logging.CapyLog

class RefreshScheduler(
    private val context: Context,
    private val appPreferences: AppPreferences,
) {
    val refreshInterval
        get() = appPreferences.refreshInterval.get()

    fun initialize() {
        CapyLog.info("init_refresh", mapOf("interval" to refreshInterval))

        enqueue()
    }

    fun update(interval: RefreshInterval) {
        appPreferences.refreshInterval.set(interval)

        if (!interval.isPeriodic) {
            CapyLog.info("cancel_refresh", mapOf("interval" to interval))
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
            return
        }

        CapyLog.info("enable_refresh", mapOf("interval" to interval))

        enqueue()
    }

    fun updateWiFiOnly(enabled: Boolean) {
        appPreferences.refreshOnWiFiOnly.set(enabled)

        enqueue()
    }

    private fun enqueue() {
        val (repeatInterval, timeUnit) = refreshInterval.toTime ?: return

        val request = PeriodicWorkRequestBuilder<RefreshFeedsWorker>(repeatInterval, timeUnit)
            .setConstraints(constraints)
            .build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    private val constraints: Constraints
        get() {
            val builder = Constraints.Builder()

            if (appPreferences.refreshOnWiFiOnly.get()) {
                builder.setRequiredNetworkRequest(wifiNetworkRequest, NetworkType.CONNECTED)
            } else {
                builder.setRequiredNetworkType(NetworkType.CONNECTED)
            }

            return builder.build()
        }

    /** Matches [com.capyreader.app.common.isOnWifi] */
    private val wifiNetworkRequest
        get() = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
            .build()

    companion object {
        const val WORK_NAME = "refresher"
    }
}
