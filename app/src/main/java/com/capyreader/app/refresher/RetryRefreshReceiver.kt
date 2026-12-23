package com.capyreader.app.refresher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.capyreader.app.common.isOnWifi
import com.capyreader.app.notifications.SyncFailureNotifier
import com.capyreader.app.preferences.AppPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

class RetryRefreshReceiver : BroadcastReceiver(), KoinComponent {
    private val appPreferences by inject<AppPreferences>()
    private val notifier by inject<SyncFailureNotifier>()
    private val scheduler by inject<RefreshScheduler>()

    override fun onReceive(context: Context, intent: Intent) {
        if (!appPreferences.isLoggedIn) {
            return
        }

        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                notifier.showRetrying(
                    waitingForWiFi = appPreferences.refreshOnWiFiOnly.get() && !context.isOnWifi()
                )
                scheduler.retry()
            } finally {
                pendingResult.finish()
            }
        }
    }
}
