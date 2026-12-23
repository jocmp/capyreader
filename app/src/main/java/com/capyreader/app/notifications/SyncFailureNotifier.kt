package com.capyreader.app.notifications

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.capyreader.app.MainActivity
import com.capyreader.app.R
import com.capyreader.app.common.hasValidatedNetwork
import com.capyreader.app.common.titleKey
import com.capyreader.app.preferences.AppPreferences
import com.capyreader.app.refresher.RefreshInterval
import com.capyreader.app.refresher.RetryRefreshReceiver
import com.capyreader.app.refresher.toTime
import com.jocmp.capy.Account
import com.jocmp.capy.accounts.Source
import com.jocmp.capy.common.TimeHelpers
import com.jocmp.capy.common.isServerResponse
import com.jocmp.capy.common.isServerUnreachable
import java.util.concurrent.TimeUnit

/** Notifies once per outage when background refreshes can't reach the account's server. */
class SyncFailureNotifier(
    private val account: Account,
    private val appPreferences: AppPreferences,
    private val applicationContext: Context,
) {
    private val preferences = account.preferences

    fun onFailure(error: Throwable, now: Long = TimeHelpers.nowUTC().toEpochSecond()) {
        if (error.isServerResponse) {
            clear()
            return
        }

        if (
            account.source == Source.LOCAL ||
            !error.isServerUnreachable ||
            !applicationContext.hasValidatedNetwork()
        ) {
            return
        }

        val attempts = preferences.unreachableAttempts.get() + 1
        preferences.unreachableAttempts.set(attempts)

        if (attempts == 1) {
            preferences.unreachableSince.set(now)
        }

        if (preferences.unreachableNotified.get()) {
            if (isShowing) {
                show(now = now)
            }
        } else if (isOutage(attempts, now) && notificationManager.areNotificationsEnabled()) {
            show(now = now)
            preferences.unreachableNotified.set(true)
        }
    }

    fun clear() {
        preferences.unreachableSince.delete()
        preferences.unreachableAttempts.delete()
        preferences.unreachableNotified.delete()
        cancel()
    }

    fun cancel() {
        notificationManager.cancel(Notifications.SYNC_FAILURE_NOTIFICATION_ID)
    }

    fun showRetrying(waitingForWiFi: Boolean) {
        val text = if (waitingForWiFi) {
            R.string.sync_failure_waiting_for_wifi
        } else {
            R.string.sync_failure_retrying
        }

        post(
            builder()
                .setContentText(applicationContext.getString(text))
                .setProgress(0, 0, !waitingForWiFi)
                .build()
        )
    }

    /** Puts the failure message back after a retry that didn't end the outage, unless dismissed. */
    fun restore() {
        if (preferences.unreachableNotified.get() && isShowing) {
            show(now = TimeHelpers.nowUTC().toEpochSecond())
        } else {
            cancel()
        }
    }

    /** Attempts matter too, since the elapsed time can include hours spent offline. */
    private fun isOutage(attempts: Int, now: Long): Boolean {
        val interval = appPreferences.refreshInterval.get()
        val threshold = interval.unreachableThresholdSeconds ?: return false
        val minAttempts = if (interval == RefreshInterval.EVERY_DAY) 2 else 3

        return attempts >= minAttempts && now - preferences.unreachableSince.get() >= threshold
    }

    private fun show(now: Long) {
        post(
            builder()
                .setContentText(message(now))
                .addAction(
                    R.drawable.ic_rounded_sync,
                    applicationContext.getString(R.string.sync_failure_retry_action),
                    retryIntent(),
                )
                .build()
        )
    }

    private fun message(now: Long): String {
        val lastRefreshedAt = preferences.lastRefreshedAt.get()

        if (lastRefreshedAt == 0L) {
            return applicationContext.getString(R.string.sync_failure_message_never_synced)
        }

        val hours = TimeUnit.SECONDS.toHours(now - lastRefreshedAt).toInt().coerceAtLeast(1)

        return applicationContext.resources.getQuantityString(
            R.plurals.sync_failure_message,
            hours,
            hours
        )
    }

    private fun title(): String {
        val sourceTitle = applicationContext.getString(account.source.titleKey)

        return applicationContext.getString(R.string.sync_failure_title, sourceTitle)
    }

    private fun builder() =
        NotificationCompat.Builder(applicationContext, Notifications.SYNC_FAILURE.channelID)
            .setContentTitle(title())
            .setSmallIcon(R.drawable.capy_icon_small)
            .setContentIntent(openAppIntent())
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)

    private fun openAppIntent() = PendingIntent.getActivity(
        applicationContext,
        Notifications.SYNC_FAILURE_NOTIFICATION_ID,
        Intent(applicationContext, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE
    )

    private fun retryIntent() = PendingIntent.getBroadcast(
        applicationContext,
        Notifications.SYNC_FAILURE_NOTIFICATION_ID,
        Intent(applicationContext, RetryRefreshReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE
    )

    private fun post(notification: Notification) {
        createChannel()
        notificationManager.tryNotify(Notifications.SYNC_FAILURE_NOTIFICATION_ID, notification)
    }

    private fun createChannel() {
        notificationManager.createNotificationChannel(
            NotificationChannel(
                Notifications.SYNC_FAILURE.channelID,
                applicationContext.getString(R.string.notifications_channel_title_sync_failure),
                NotificationManager.IMPORTANCE_LOW
            )
        )
    }

    private val isShowing
        get() = notificationManager.activeNotifications.any {
            it.id == Notifications.SYNC_FAILURE_NOTIFICATION_ID
        }

    private val notificationManager
        get() = NotificationManagerCompat.from(applicationContext)
}

/**
 * Two intervals, between 2 and 24 hours. Android can run periodic work early or late, so a quarter
 * interval of slack keeps an early run from pushing the notification back a whole interval.
 */
internal val RefreshInterval.unreachableThresholdSeconds: Long?
    get() {
        val (duration, unit) = toTime ?: return null
        val interval = unit.toSeconds(duration)
        val threshold = (interval * 2).coerceIn(
            TimeUnit.HOURS.toSeconds(2),
            TimeUnit.HOURS.toSeconds(24)
        )

        return threshold - interval / 4
    }
