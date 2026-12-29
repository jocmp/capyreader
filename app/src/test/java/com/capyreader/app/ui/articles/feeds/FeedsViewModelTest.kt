package com.capyreader.app.ui.articles.feeds

import android.app.Application
import androidx.lifecycle.ViewModelStore
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkQuery
import androidx.work.testing.WorkManagerTestInitHelper
import com.capyreader.app.preferences.AppPreferences
import com.capyreader.app.notifications.NotificationHelper
import com.capyreader.app.ui.articles.ListFollower
import com.capyreader.app.ui.articles.PageRefresher
import com.jocmp.capy.Account
import com.jocmp.capy.ArticleFilter
import com.jocmp.capy.ArticleStatus
import com.jocmp.capy.common.UnauthorizedError
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class FeedsViewModelTest {
    private val application = RuntimeEnvironment.getApplication() as Application

    private val appPreferences = AppPreferences(application)

    private val account = mockk<Account>(relaxed = true) {
        every { feeds } returns flowOf(emptyList())
        every { folders } returns flowOf(emptyList())
        every { savedSearches } returns flowOf(emptyList())
        every { countAll(any()) } returns flowOf(emptyMap())
        every { countAllBySavedSearch(any()) } returns flowOf(emptyMap())
        coEvery { refresh(any()) } returns Result.success(Unit)
    }

    private val notificationHelper = mockk<NotificationHelper>(relaxed = true)

    private val refresher by lazy { PageRefresher(account, appPreferences, application) }

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        appPreferences.clearAll()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        stopKoin()
    }

    @Test
    fun `refresh waits for Wi-Fi when set to`() {
        appPreferences.refreshOnWiFiOnly.set(true)

        buildViewModel().refresh()
        Thread.sleep(500)

        coVerify(exactly = 0) { account.refresh(any()) }
    }

    @Test
    fun `marking a feed as read sends a status backlog`() {
        WorkManagerTestInitHelper.initializeTestWorkManager(application)
        coEvery { account.pendingStatusCount() } returns 101

        buildViewModel().markAllRead(ArticleFilter.default())
        Thread.sleep(500)

        val pending = WorkQuery.fromStates(WorkInfo.State.entries)
        assertTrue(WorkManager.getInstance(application).getWorkInfos(pending).get().isNotEmpty())
    }

    @Test
    fun `marking a feed as read clears its notifications`() {
        every { account.unreadArticleIDs(any(), any(), any(), any(), any()) } returns listOf("1")

        buildViewModel().markAllRead(ArticleFilter.default())

        coVerify(timeout = 5_000) { notificationHelper.dismissNotifications(listOf("1")) }
    }

    @Test
    fun `refresh asks for a password when the account is unauthorized`() {
        coEvery { account.refresh(any()) } returns Result.failure(UnauthorizedError())
        val viewModel = buildViewModel()

        viewModel.refresh()
        Thread.sleep(500)

        assertTrue(viewModel.refreshMessages.isUnauthorized)
    }

    @Test
    fun `refresh works again after another refresh replaces it`() = runBlocking {
        coEvery { account.refresh(ArticleFilter.default()) } coAnswers { awaitCancellation() }
        val viewModel = buildViewModel()
        viewModel.refresh()
        Thread.sleep(300)
        assertEquals(AngleRefreshState.RUNNING, viewModel.refreshState.value)

        refresher.refresh(ArticleFilter.Folders("Tech", folderStatus = ArticleStatus.ALL))
        Thread.sleep(300)

        assertNotEquals(AngleRefreshState.RUNNING, viewModel.refreshState.value)
    }

    @Test
    fun `removing a feed finishes after leaving the page`() {
        val server = CompletableDeferred<Unit>()
        val removed = CompletableDeferred<Unit>()
        coEvery { account.removeFeed("1") } coAnswers {
            server.await()
            removed.complete(Unit)
            Result.success(Unit)
        }
        val viewModel = buildViewModel()
        val store = ViewModelStore().apply { put("feeds", viewModel) }

        viewModel.removeFeed("1") {}
        Thread.sleep(300)
        store.clear()
        server.complete(Unit)
        Thread.sleep(300)

        assertTrue(removed.isCompleted)
    }

    @Test
    fun `removing a folder finishes after leaving the page`() {
        val server = CompletableDeferred<Unit>()
        val removed = CompletableDeferred<Unit>()
        coEvery { account.removeFolder("Tech") } coAnswers {
            server.await()
            removed.complete(Unit)
            Result.success(Unit)
        }
        val viewModel = buildViewModel()
        val store = ViewModelStore().apply { put("feeds", viewModel) }

        viewModel.removeFolder("Tech") {}
        Thread.sleep(300)
        store.clear()
        server.complete(Unit)
        Thread.sleep(300)

        assertTrue(removed.isCompleted)
    }

    private fun buildViewModel() = FeedsViewModel(
        account = account,
        application = application,
        appPreferences = appPreferences,
        listFollower = ListFollower(account),
        refresher = refresher,
        notificationHelper = notificationHelper,
    )
}
