package com.capyreader.app.refresher

import androidx.work.ListenableWorker.Result
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import com.capyreader.app.notifications.NotificationHelper
import com.capyreader.app.notifications.SyncFailureNotifier
import com.capyreader.app.preferences.AppPreferences
import com.capyreader.app.ui.widget.WidgetUpdater
import com.jocmp.capy.Account
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.net.ConnectException

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class RefreshFeedsWorkerTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val account = mockk<Account>()
    private val notifier = mockk<SyncFailureNotifier>(relaxed = true)
    private val error = ConnectException()

    @Before
    fun setUp() {
        mockkObject(WidgetUpdater)
        coEvery { WidgetUpdater.update(any()) } returns Unit
        val refresher = FeedRefresher(
            account = account,
            appContext = context,
            notificationHelper = mockk<NotificationHelper>(relaxed = true),
            appPreferences = AppPreferences(context),
            syncFailureNotifier = notifier,
        )
        startKoin { modules(module { single { refresher } }) }
    }

    @After
    fun tearDown() {
        stopKoin()
        unmockkObject(WidgetUpdater)
    }

    @Test
    fun doWork_success_clearsFailure() = runTest {
        coEvery { account.refresh(any()) } returns kotlin.Result.success(Unit)

        assertEquals(Result.success(), worker().doWork())
        verify { notifier.clear() }
    }

    @Test
    fun doWork_failure_reportsError() = runTest {
        coEvery { account.refresh(any()) } returns kotlin.Result.failure(error)

        assertEquals(Result.failure(), worker().doWork())
        verify { notifier.onFailure(error, any()) }
        verify(exactly = 0) { notifier.restore() }
        coVerify { WidgetUpdater.update(any()) }
    }

    @Test
    fun doWork_failedRetry_restoresNotification() = runTest {
        coEvery { account.refresh(any()) } returns kotlin.Result.failure(error)

        assertEquals(Result.failure(), worker(isRetry = true).doWork())
        verify { notifier.restore() }
    }

    @Test
    fun doWork_canceledRetry_keepsRetrying() = runTest {
        coEvery { account.refresh(any()) } returns
            kotlin.Result.failure(CancellationException())

        worker(isRetry = true).doWork()

        verify(exactly = 0) { notifier.restore() }
    }

    private fun worker(isRetry: Boolean = false) =
        TestListenableWorkerBuilder<RefreshFeedsWorker>(context)
            .setInputData(workDataOf(RefreshFeedsWorker.IS_RETRY to isRetry))
            .build()
}
