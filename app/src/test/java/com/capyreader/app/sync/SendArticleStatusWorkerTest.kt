package com.capyreader.app.sync

import androidx.work.ListenableWorker.Result
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import com.jocmp.capy.Account
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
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

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class SendArticleStatusWorkerTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val account = mockk<Account>()

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        startKoin { modules(module { single { account } }) }
    }

    @After
    fun tearDown() {
        stopKoin()
    }

    @Test
    fun doWork_sendsUntilNothingIsPending() = runTest {
        coEvery { account.sendArticleStatus() } returns kotlin.Result.success(Unit)
        coEvery { account.pendingStatusCount() } returnsMany listOf(1, 0)

        assertEquals(Result.success(), worker().doWork())
        coVerify(exactly = 2) { account.sendArticleStatus() }
    }

    @Test
    fun doWork_failure_retriesWithBackoff() = runTest {
        coEvery { account.sendArticleStatus() } returns kotlin.Result.failure(Throwable())

        assertEquals(Result.retry(), worker().doWork())
    }

    @Test
    fun enqueue_keepsExistingJob() {
        SendArticleStatusWorker.enqueue(context)
        val first = workInfo()

        SendArticleStatusWorker.enqueue(context)

        assertEquals(NetworkType.CONNECTED, first.constraints.requiredNetworkType)
        assertEquals(first.id, workInfo().id)
    }

    private fun worker() = TestListenableWorkerBuilder<SendArticleStatusWorker>(context).build()

    private fun workInfo(): WorkInfo = WorkManager.getInstance(context)
        .getWorkInfosForUniqueWork(SendArticleStatusWorker.WORK_NAME)
        .get()
        .single()
}
