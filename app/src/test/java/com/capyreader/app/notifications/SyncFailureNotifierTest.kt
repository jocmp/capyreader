package com.capyreader.app.notifications

import android.app.Notification
import android.app.NotificationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.capyreader.app.common.SharedPreferenceStoreProvider
import com.capyreader.app.preferences.AppPreferences
import com.capyreader.app.refresher.RefreshInterval
import com.jocmp.capy.Account
import com.jocmp.capy.accounts.Source
import com.jocmp.capy.common.UnauthorizedError
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities
import java.net.ConnectException
import javax.net.ssl.SSLHandshakeException

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class SyncFailureNotifierTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val notificationManager get() = context.getSystemService(NotificationManager::class.java)
    private val accountPreferences by lazy { SharedPreferenceStoreProvider(context).build("1") }
    private val appPreferences by lazy { AppPreferences(context) }
    private val start = 1_800_000_000L
    private val hour = 3_600L

    @Before
    fun setUp() {
        appPreferences.refreshInterval.set(RefreshInterval.EVERY_TWO_HOURS)
        accountPreferences.lastRefreshedAt.set(start - 2 * hour)
        setValidatedNetwork(true)
    }

    @Test
    fun onFailure_notifiesAfterTwoIntervals() {
        val notifier = notifier()

        notifier.onFailure(ConnectException(), now = start)
        notifier.onFailure(ConnectException(), now = start + 2 * hour)
        assertNull(notification())

        notifier.onFailure(ConnectException(), now = start + 4 * hour)

        val extras = notification()!!.extras
        assertEquals("Can't reach Miniflux", extras.getString(Notification.EXTRA_TITLE))
        assertEquals(
            "Last synced 6 hours ago",
            extras.getString(Notification.EXTRA_TEXT)
        )
        assertEquals("Retry", notification()!!.actions.single().title)
    }

    @Test
    fun onFailure_notifiesOncePerOutage() {
        val notifier = notifier()
        failUntilNotified(notifier)

        notifier.cancel()
        notifier.onFailure(ConnectException(), now = start + 8 * hour)

        assertNull(notification())
    }

    @Test
    fun onFailure_updatesVisibleNotification() {
        val notifier = notifier()
        failUntilNotified(notifier)
        notifier.showRetrying(waitingForWiFi = true)

        notifier.onFailure(ConnectException(), now = start + 8 * hour)

        assertEquals(
            "Last synced 10 hours ago",
            notification()!!.extras.getString(Notification.EXTRA_TEXT)
        )
        assertEquals("Retry", notification()!!.actions.single().title)
    }

    @Test
    fun onFailure_ignoresTwoFailuresAroundOfflineGap() {
        val notifier = notifier()

        notifier.onFailure(ConnectException(), now = start)
        notifier.onFailure(ConnectException(), now = start + 9 * hour)

        assertNull(notification())
    }

    @Test
    fun onFailure_notifiesAgainAfterRecovery() {
        val notifier = notifier()
        failUntilNotified(notifier)

        notifier.clear()
        assertNull(notification())

        failUntilNotified(notifier)
    }

    @Test
    fun onFailure_withoutPermission_notifiesOnceGranted() {
        val notifier = notifier()
        shadowOf(notificationManager).setNotificationsEnabled(false)
        listOf(0, 2, 4).forEach { notifier.onFailure(ConnectException(), now = start + it * hour) }
        assertNull(notification())
        assertTrue(accountPreferences.serverUnreachable.get())

        shadowOf(notificationManager).setNotificationsEnabled(true)
        notifier.onFailure(ConnectException(), now = start + 6 * hour)

        assertNotNull(notification())
    }

    @Test
    fun onFailure_ignoresUnvalidatedNetwork() {
        setValidatedNetwork(false)

        notifier().onFailure(ConnectException(), now = start)

        assertEquals(0L, accountPreferences.unreachableSince.get())
    }

    @Test
    fun onFailure_ignoresLocalAccounts() {
        notifier(source = Source.LOCAL).onFailure(ConnectException(), now = start)

        assertEquals(0L, accountPreferences.unreachableSince.get())
    }

    @Test
    fun onFailure_unauthorized_endsOutage() {
        val notifier = notifier()
        failUntilNotified(notifier)

        notifier.onFailure(UnauthorizedError())

        assertNull(notification())
        assertEquals(0L, accountPreferences.unreachableSince.get())
        assertFalse(accountPreferences.serverUnreachable.get())
    }

    @Test
    fun onForegroundFailure_showsInAppUntilRestart() = runTest {
        val notifier = notifier()

        notifier.onForegroundFailure(ConnectException())

        assertTrue(notifier.serverUnreachable.first())
        assertEquals(0, accountPreferences.unreachableAttempts.get())
        assertNull(notification())
        assertFalse(notifier().serverUnreachable.first())
    }

    @Test
    fun onForegroundFailure_recovers() = runTest {
        val notifier = notifier()
        notifier.onForegroundFailure(ConnectException())

        notifier.onForegroundFailure(CancellationException())
        assertTrue(notifier.serverUnreachable.first())

        notifier.clear()
        assertFalse(notifier.serverUnreachable.first())
    }

    @Test
    fun onForegroundFailure_offline_stopsBlamingServer() = runTest {
        val notifier = notifier()
        notifier.onForegroundFailure(ConnectException())
        setValidatedNetwork(false)

        notifier.onForegroundFailure(ConnectException())

        assertFalse(notifier.serverUnreachable.first())
    }

    @Test
    fun backgroundOutage_showsInAppAfterRestart() = runTest {
        failUntilNotified(notifier())

        assertTrue(notifier().serverUnreachable.first())
    }

    @Test
    fun backgroundOutage_offlinePull_stopsBlamingServer() = runTest {
        val notifier = notifier()
        failUntilNotified(notifier)
        setValidatedNetwork(false)

        notifier.onForegroundFailure(ConnectException())
        assertFalse(notifier.serverUnreachable.first())

        setValidatedNetwork(true)
        notifier.onFailure(ConnectException(), now = start + 6 * hour)
        assertTrue(notifier.serverUnreachable.first())
    }

    @Test
    fun backgroundOutage_unrecognizedPullError_keepsBlamingServer() = runTest {
        val notifier = notifier()
        failUntilNotified(notifier)

        notifier.onForegroundFailure(SSLHandshakeException("closed"))

        assertTrue(notifier.serverUnreachable.first())
    }

    @Test
    fun outageNotifiedBeforeUpdate_showsInApp() = runTest {
        accountPreferences.unreachableSince.set(start)
        accountPreferences.unreachableAttempts.set(3)
        accountPreferences.unreachableNotified.set(true)
        val notifier = notifier()

        notifier.onFailure(ConnectException(), now = start + 6 * hour)

        assertTrue(notifier.serverUnreachable.first())
    }

    @Test
    fun onFailure_firstBackgroundFailure_isNotShownInApp() {
        notifier().onFailure(ConnectException(), now = start)

        assertFalse(accountPreferences.serverUnreachable.get())
    }

    @Test
    fun restore_replacesRetrying() {
        val notifier = notifier()
        failUntilNotified(notifier)

        notifier.showRetrying(waitingForWiFi = false)
        assertEquals("Retrying…", notification()!!.extras.getString(Notification.EXTRA_TEXT))
        assertNull(notification()!!.actions)

        notifier.restore()
        assertEquals("Retry", notification()!!.actions.single().title)
    }

    @Test
    fun restore_afterDismissal_staysDismissed() {
        val notifier = notifier()
        failUntilNotified(notifier)
        notifier.showRetrying(waitingForWiFi = true)

        notifier.cancel()
        notifier.restore()

        assertNull(notification())
    }

    @Test
    fun restore_afterRecovery_dismisses() {
        val notifier = notifier()
        notifier.showRetrying(waitingForWiFi = true)

        notifier.restore()

        assertNull(notification())
    }

    @Test
    fun threshold_scalesWithInterval() {
        val hours = RefreshInterval.entries.associateWith {
            it.unreachableThresholdSeconds?.let { seconds -> seconds / 3600.0 }
        }

        assertEquals(
            mapOf(
                RefreshInterval.MANUALLY_ONLY to null,
                RefreshInterval.EVERY_FIFTEEN_MINUTES to 1.9375,
                RefreshInterval.EVERY_THIRTY_MINUTES to 1.875,
                RefreshInterval.EVERY_HOUR to 1.75,
                RefreshInterval.EVERY_TWO_HOURS to 3.5,
                RefreshInterval.EVERY_12_HOURS to 21.0,
                RefreshInterval.EVERY_DAY to 18.0,
            ),
            hours
        )
    }

    private fun failUntilNotified(notifier: SyncFailureNotifier) {
        listOf(0, 2, 4).forEach { notifier.onFailure(ConnectException(), now = start + it * hour) }
        assertNotNull(notification())
    }

    private fun notifier(source: Source = Source.MINIFLUX) = SyncFailureNotifier(
        account = mockk<Account> {
            every { preferences } returns accountPreferences
            every { this@mockk.source } returns source
        },
        appPreferences = appPreferences,
        applicationContext = context,
    )

    private fun notification(): Notification? =
        shadowOf(notificationManager).getNotification(Notifications.SYNC_FAILURE_NOTIFICATION_ID)

    private fun setValidatedNetwork(validated: Boolean) {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val capabilities = ShadowNetworkCapabilities.newInstance()
        if (validated) {
            shadowOf(capabilities).addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }
        shadowOf(manager).setNetworkCapabilities(manager.activeNetwork, capabilities)
    }
}
