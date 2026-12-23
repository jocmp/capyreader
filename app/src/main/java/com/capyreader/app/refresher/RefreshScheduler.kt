package com.capyreader.app.refresher

import android.content.Context
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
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

    /**
     * Only waits for a network when limited to Wi-Fi. Offline, it fails right away so the
     * notification doesn't stay on "Retrying".
     */
    fun retry() {
        val request = OneTimeWorkRequestBuilder<RefreshFeedsWorker>()
            .setInputData(workDataOf(RefreshFeedsWorker.IS_RETRY to true))
            .apply {
                if (appPreferences.refreshOnWiFiOnly.get()) {
                    setConstraints(constraints)
                }
            }
            .build()

        WorkManager.getInstance(context)
            .enqueueUniqueWork(RETRY_WORK_NAME, ExistingWorkPolicy.REPLACE, request)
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

    /**
     * Matches [com.capyreader.app.common.isOnWifi]. Requests exclude VPNs by default, which would
     * block refreshes while one is connected over Wi-Fi.
     */
    private val wifiNetworkRequest
        get() = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
            .build()

    companion object {
        const val WORK_NAME = "refresher"
        const val RETRY_WORK_NAME = "refresher_retry"
    }
}
