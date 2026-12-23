package com.capyreader.app.refresher

import android.net.NetworkCapabilities
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import com.capyreader.app.preferences.AppPreferences
import com.jocmp.capy.preferences.Preference
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class RefreshSchedulerTest {
    private val context get() = RuntimeEnvironment.getApplication()

    private var interval = RefreshInterval.EVERY_HOUR
    private var wifiOnly = false

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
    }

    @Test
    fun initialize_periodicInterval_enqueuesWork() {
        val scheduler = RefreshScheduler(context, appPreferences())

        scheduler.initialize()

        val infos = workInfos()

        assertEquals(1, infos.size)
        assertEquals(WorkInfo.State.ENQUEUED, infos.first().state)
    }

    @Test
    fun initialize_manualOnly_doesNotEnqueueWork() {
        interval = RefreshInterval.MANUALLY_ONLY
        val scheduler = RefreshScheduler(context, appPreferences())

        scheduler.initialize()

        assertTrue(workInfos().isEmpty())
    }

    @Test
    fun initialize_keepsExistingWork() {
        val scheduler = RefreshScheduler(context, appPreferences())

        scheduler.initialize()
        val firstId = workInfo().id

        scheduler.initialize()
        val secondId = workInfo().id

        assertEquals(firstId, secondId)
    }

    @Test
    fun initialize_updatesStaleInterval() {
        interval = RefreshInterval.EVERY_FIFTEEN_MINUTES
        val scheduler = RefreshScheduler(context, appPreferences())
        scheduler.initialize()

        interval = RefreshInterval.EVERY_TWO_HOURS
        scheduler.initialize()

        assertEquals(
            TimeUnit.HOURS.toMillis(2),
            workInfo().periodicityInfo!!.repeatIntervalMillis,
        )
    }

    @Test
    fun update_currentInterval_enqueuesMissingWork() {
        interval = RefreshInterval.EVERY_THIRTY_MINUTES
        val scheduler = RefreshScheduler(context, appPreferences())

        scheduler.update(RefreshInterval.EVERY_THIRTY_MINUTES)

        assertEquals(1, workInfos().size)
    }

    @Test
    fun initialize_wifiOnly_requiresWiFiNetwork() {
        wifiOnly = true
        val scheduler = RefreshScheduler(context, appPreferences())

        scheduler.initialize()

        assertRequiresWiFi(workInfo())
    }

    @Test
    fun updateWiFiOnly_updatesNetworkConstraint() {
        val scheduler = RefreshScheduler(context, appPreferences())
        scheduler.initialize()
        assertEquals(NetworkType.CONNECTED, workInfo().constraints.requiredNetworkType)

        scheduler.updateWiFiOnly(true)

        assertTrue(wifiOnly)
        assertRequiresWiFi(workInfo())
    }

    @Test
    fun updateWiFiOnly_manualOnly_doesNotEnqueueWork() {
        interval = RefreshInterval.MANUALLY_ONLY
        val scheduler = RefreshScheduler(context, appPreferences())

        scheduler.updateWiFiOnly(true)

        assertTrue(workInfos().isEmpty())
    }

    @Test
    fun retry_runsWithoutNetworkConstraint() {
        RefreshScheduler(context, appPreferences()).retry()

        assertEquals(
            NetworkType.NOT_REQUIRED,
            workInfos(RefreshScheduler.RETRY_WORK_NAME).single().constraints.requiredNetworkType
        )
    }

    @Test
    fun retry_wifiOnly_waitsForWiFi() {
        wifiOnly = true

        RefreshScheduler(context, appPreferences()).retry()

        assertRequiresWiFi(workInfos(RefreshScheduler.RETRY_WORK_NAME).single())
    }

    @Test
    fun retry_replacesRetryWaitingForWiFi() {
        wifiOnly = true
        val scheduler = RefreshScheduler(context, appPreferences())
        scheduler.retry()

        wifiOnly = false
        scheduler.retry()

        assertEquals(
            NetworkType.NOT_REQUIRED,
            workInfos(RefreshScheduler.RETRY_WORK_NAME).single().constraints.requiredNetworkType
        )
    }

    private fun assertRequiresWiFi(info: WorkInfo) {
        val request = info.constraints.requiredNetworkRequest!!

        assertTrue(request.hasTransport(NetworkCapabilities.TRANSPORT_WIFI))
        assertTrue(request.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
        assertFalse(request.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR))
        assertFalse(request.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN))
    }

    private fun workInfo(): WorkInfo = workInfos().single()

    private fun workInfos(name: String = RefreshScheduler.WORK_NAME): List<WorkInfo> =
        WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(name)
            .get()

    private fun appPreferences(): AppPreferences {
        val intervalPreference = mockk<Preference<RefreshInterval>> {
            every { get() } answers { interval }
            every { set(any()) } answers { interval = firstArg() }
        }
        val wifiOnlyPreference = mockk<Preference<Boolean>> {
            every { get() } answers { wifiOnly }
            every { set(any()) } answers { wifiOnly = firstArg() }
        }
        return mockk {
            every { refreshInterval } returns intervalPreference
            every { refreshOnWiFiOnly } returns wifiOnlyPreference
        }
    }
}
