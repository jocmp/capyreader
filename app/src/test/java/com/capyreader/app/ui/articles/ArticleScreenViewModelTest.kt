package com.capyreader.app.ui.articles

import android.app.Application
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import app.cash.turbine.test
import com.capyreader.app.notifications.NotificationHelper
import com.capyreader.app.preferences.AfterReadAllBehavior
import com.capyreader.app.preferences.AppPreferences
import com.capyreader.app.refresher.RefreshInterval
import com.capyreader.app.sync.SendArticleStatusWorker
import com.capyreader.app.ui.articles.feeds.AngleRefreshState
import com.jocmp.capy.Account
import com.jocmp.capy.ArticleFilter
import com.jocmp.capy.ArticleStatus
import com.jocmp.capy.Feed
import com.jocmp.capy.MarkRead
import com.jocmp.capy.accounts.Source
import com.jocmp.capy.articles.SortOrder
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import java.time.ZonedDateTime
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ArticleScreenViewModelTest {
    private val testDispatcher = StandardTestDispatcher()

    private lateinit var account: Account
    private lateinit var appPreferences: AppPreferences
    private lateinit var notificationHelper: NotificationHelper
    private val articleCutoff = ArticleSessionCutoff()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)

        account = mockk(relaxed = true) {
            every { folders } returns flowOf(emptyList())
            every { feeds } returns flowOf(emptyList())
            every { taggedFeeds } returns flowOf(emptyList())
            every { savedSearches } returns flowOf(emptyList())
            every { canSaveArticleExternally } returns mockk(relaxed = true) {
                every { get() } returns false
                every { stateIn(any()) } returns MutableStateFlow(false)
                every { changes() } returns flowOf(false)
            }
            every { countAll(any()) } returns flowOf(emptyMap())
            every { countAllBySavedSearch(any()) } returns flowOf(emptyMap())
            every { source } returns Source.LOCAL
            coEvery { refresh(any()) } returns Result.success(Unit)
            every { preferences } returns mockk(relaxed = true) {
                every { lastRefreshedAt } returns mockk(relaxed = true) {
                    every { get() } returns 0L
                }
            }
        }

        appPreferences = AppPreferences(RuntimeEnvironment.getApplication()).also {
            it.clearAll()
            it.refreshInterval.set(RefreshInterval.EVERY_TWO_HOURS)
        }

        notificationHelper = mockk(relaxed = true)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        stopKoin()
    }

    @Test
    fun `refreshAll triggers initial refresh`() = runTest {
        val viewModel = buildViewModel()

        assertFalse(viewModel.refreshInitialized)

        advanceUntilIdle()

        assertTrue(viewModel.refreshInitialized)
    }

    @Test
    fun `skips initial refresh when account has already synced before`() = runTest {
        every { account.preferences.lastRefreshedAt.get() } returns
            ZonedDateTime.parse("2023-11-14T22:13:20Z").toEpochSecond()

        val viewModel = buildViewModel()

        assertTrue(viewModel.refreshInitialized)
        assertFalse(viewModel.refreshingAll)
    }

    @Test
    fun `shows onboarding for a local account without feeds`() = runTest {
        val viewModel = buildViewModel()

        viewModel.showOnboarding.test {
            assertTrue(awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `skips onboarding for a hosted account without feeds`() = runTest {
        every { account.source } returns Source.FEEDBIN

        val viewModel = buildViewModel()

        viewModel.showOnboarding.test {
            assertFalse(awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `refreshAll transitions from stopped, running, to settling`() = runTest {
        every { account.preferences.lastRefreshedAt.get() } returns
            ZonedDateTime.parse("2023-11-14T22:13:20Z").toEpochSecond()

        val viewModel = buildViewModel()

        viewModel.refreshAllState.test {
            assertEquals(AngleRefreshState.STOPPED, awaitItem())

            viewModel.refreshAll()
            assertEquals(AngleRefreshState.RUNNING, awaitItem())

            advanceUntilIdle()

            assertEquals(AngleRefreshState.SETTLING, awaitItem())
        }
    }

    @Test
    fun `refreshAll guards against double calls while running`() = runTest {
        every { account.preferences.lastRefreshedAt.get() } returns
            ZonedDateTime.parse("2023-11-14T22:13:20Z").toEpochSecond()

        val viewModel = buildViewModel()

        viewModel.refreshAllState.test {
            assertEquals(AngleRefreshState.STOPPED, awaitItem())

            viewModel.refreshAll()
            assertEquals(AngleRefreshState.RUNNING, awaitItem())

            viewModel.refreshAll()

            advanceUntilIdle()

            assertEquals(AngleRefreshState.SETTLING, awaitItem())
        }
    }

    @Test
    fun `nextFilter follows the counts and the unread setting`() = runTest {
        val counts = MutableStateFlow<Map<String, Long>>(mapOf("1" to 3, "2" to 3))
        every { account.feeds } returns flowOf(
            listOf("1", "2", "3").map { Feed(id = it, subscriptionID = it, title = it, feedURL = it) }
        )
        every { account.countAll(any()) } returns counts
        fun feed(id: String, status: ArticleStatus) = ArticleFilter.Feeds(id, folderTitle = null, feedStatus = status)

        val viewModel = buildViewModel(feed("1", ArticleStatus.ALL))

        viewModel.nextFilter.test {
            assertEquals(feed("2", ArticleStatus.ALL), awaitItem())

            viewModel.changeFeedStatus(ArticleStatus.UNREAD)
            viewModel.showFilter(feed("1", ArticleStatus.UNREAD))
            counts.value = mapOf("3" to 1)
            advanceUntilIdle()

            assertEquals(feed("3", ArticleStatus.UNREAD), expectMostRecentItem())
        }
    }

    @Test
    fun `nextFilter from Starred skips a feed that would open empty`() = runTest {
        appPreferences.feedStatus.set(ArticleStatus.UNREAD)
        every { account.feeds } returns flowOf(
            listOf("1", "2").map { Feed(id = it, subscriptionID = it, title = it, feedURL = it) }
        )
        every { account.countAll(any()) } returns flowOf(mapOf("2" to 1))

        buildViewModel(ArticleFilter.Articles(ArticleStatus.STARRED)).nextFilter.test {
            assertEquals(
                ArticleFilter.Feeds("2", folderTitle = null, feedStatus = ArticleStatus.UNREAD),
                awaitItem(),
            )
        }
    }

    @Test
    fun `feedFilter is null once a sync removes the feed`() = runTest {
        coEvery { account.findFeed("1") } returns null
        val viewModel = buildViewModel()

        assertEquals(null, viewModel.feedFilter("1"))
    }

    @Test
    fun `marking all as read stays on the list by default`() = runTest {
        assertEquals(emptyList<ArticleFilter?>(), afterReadAll())
    }

    @Test
    fun `marking all as read opens the rail when set to`() = runTest {
        appPreferences.articleListOptions.afterReadAllBehavior.set(AfterReadAllBehavior.OPEN_DRAWER)

        assertEquals(listOf<ArticleFilter?>(null), afterReadAll())
        assertEquals(emptyList<ArticleFilter?>(), afterReadAll(range = MarkRead.After("article")))
    }

    @Test
    fun `marking all as read opens the next feed when set to`() = runTest {
        appPreferences.articleListOptions.afterReadAllBehavior.set(AfterReadAllBehavior.OPEN_NEXT_FEED)
        every { account.feeds } returns flowOf(
            listOf("1", "2").map { Feed(id = it, subscriptionID = it, title = it, feedURL = it) }
        )
        fun feed(id: String, status: ArticleStatus) = ArticleFilter.Feeds(id, folderTitle = null, feedStatus = status)

        assertEquals(listOf(feed("2", ArticleStatus.ALL)), afterReadAll(feed("1", ArticleStatus.ALL)))
        assertEquals(listOf<ArticleFilter?>(null), afterReadAll(feed("2", ArticleStatus.ALL)))
        assertEquals(
            listOf(ArticleFilter.Articles(ArticleStatus.UNREAD), null),
            afterReadAll(feed("2", ArticleStatus.UNREAD)),
        )
    }

    @Test
    fun `a new list replaces the reader's earlier cutoff`() = runTest {
        every { account.preferences.lastRefreshedAt.get() } returns 1L
        val earlier = java.time.OffsetDateTime.now().minusHours(1)
        articleCutoff.set(earlier)

        buildViewModel()

        assertTrue(articleCutoff.value!!.isAfter(earlier))
    }

    @Test
    fun `refreshing counts again, since Today moves on`() = runTest {
        val today = ArticleFilter.Today(ArticleStatus.ALL)
        val viewModel = buildViewModel(today)
        advanceUntilIdle()

        viewModel.unreadCount.test {
            advanceUntilIdle()
            clearMocks(account, answers = false)

            viewModel.refresh(today)
            advanceUntilIdle()

            verify(atLeast = 1) { account.countUnread(today, any()) }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `showFilter rebuilds the list for a new filter`() = runTest {
        val viewModel = buildViewModel()
        advanceUntilIdle()
        val listBefore = viewModel.articleList.value

        val feed = ArticleFilter.Feeds(
            feedID = "1",
            folderTitle = null,
            feedStatus = ArticleStatus.UNREAD
        )
        viewModel.showFilter(feed)
        assertEquals(feed, viewModel.filter.value)
        advanceUntilIdle()

        assertEquals(feed, viewModel.articleList.value.filter)
        assertNotSame(listBefore, viewModel.articleList.value)
    }

    @Test
    fun `showFilter keeps the list session for the same filter`() = runTest {
        val viewModel = buildViewModel()
        advanceUntilIdle()
        val listBefore = viewModel.articleList.value

        viewModel.showFilter(viewModel.filter.value)
        advanceUntilIdle()

        assertSame(listBefore, viewModel.articleList.value)
    }

    @Test
    fun `mark all read on the shown list starts a new list session`() = runTest {
        val unread = ArticleFilter.Articles(articleStatus = ArticleStatus.UNREAD)
        val viewModel = buildViewModel(unread)
        advanceUntilIdle()
        val listBefore = viewModel.articleList.value
        val cutoffBefore = articleCutoff.value

        viewModel.markAllRead(filter = unread)
        waitFor { articleCutoff.value != cutoffBefore }
        advanceUntilIdle()

        assertNotSame(listBefore, viewModel.articleList.value)
    }

    @Test
    fun `mark above keeps the list session so read rows stay`() = runTest {
        val unread = ArticleFilter.Articles(articleStatus = ArticleStatus.UNREAD)
        val viewModel = buildViewModel(unread)
        advanceUntilIdle()
        val listBefore = viewModel.articleList.value

        val lastReadAt = slot<ZonedDateTime>()

        viewModel.markAllRead(filter = unread, range = MarkRead.After("article"))
        coVerify(timeout = 5_000) { account.markAllRead(any(), capture(lastReadAt), any()) }
        advanceUntilIdle()

        assertSame(listBefore, viewModel.articleList.value)
        val cutoff = articleCutoff.value!!.toEpochSecond()
        assertTrue(lastReadAt.captured.toEpochSecond() >= cutoff - 1)
    }

    @Test
    fun `markAllRead sends a status backlog`() = runTest {
        WorkManagerTestInitHelper.initializeTestWorkManager(RuntimeEnvironment.getApplication())
        coEvery { account.pendingStatusCount() } returns 101

        buildViewModel().markAllRead()

        waitFor { sendStatusWork().isNotEmpty() }
    }

    @Test
    fun `markReadOnScroll sends a status backlog`() = runTest {
        WorkManagerTestInitHelper.initializeTestWorkManager(RuntimeEnvironment.getApplication())
        every { account.preferences.lastRefreshedAt.get() } returns 1L
        coEvery { account.pendingStatusCount() } returns 101

        buildViewModel().markReadOnScroll("article")

        waitFor { sendStatusWork().isNotEmpty() }
    }

    @Test
    fun `markAllRead uses the sort order for the filter status`() = runTest {
        appPreferences.articleListOptions.getSortOrder(ArticleStatus.UNREAD).set(SortOrder.OLDEST_FIRST)
        val unread = ArticleFilter.Articles(articleStatus = ArticleStatus.UNREAD)
        val starred = ArticleFilter.Articles(articleStatus = ArticleStatus.STARRED)

        val viewModel = buildViewModel(unread)

        viewModel.markAllRead(filter = unread)
        viewModel.markAllRead(filter = starred)
        advanceUntilIdle()

        verify {
            account.unreadArticleIDs(
                filter = unread,
                range = any(),
                sortOrder = SortOrder.OLDEST_FIRST,
                query = any(),
                since = any(),
            )
        }
        verify {
            account.unreadArticleIDs(
                filter = starred,
                range = any(),
                sortOrder = SortOrder.NEWEST_FIRST,
                query = any(),
                since = any(),
            )
        }
    }

    /** The lists opened by marking all as read, with null for the rail. */
    private suspend fun TestScope.afterReadAll(
        filter: ArticleFilter = ArticleFilter.Today(ArticleStatus.ALL),
        range: MarkRead = MarkRead.All,
    ): List<ArticleFilter?> {
        val opened = CopyOnWriteArrayList<ArticleFilter?>()
        val viewModel = buildViewModel(filter)
        advanceUntilIdle()

        viewModel.markAllRead(
            onOpenRail = { opened.add(null) },
            onOpenNext = { opened.add(it) },
            range = range,
        )
        withContext(Dispatchers.Default) { delay(300) }
        advanceUntilIdle()
        withContext(Dispatchers.Default) { delay(300) }

        return opened
    }

    // launchIO runs on the real IO dispatcher, outside the test scheduler.
    private fun sendStatusWork() = WorkManager.getInstance(RuntimeEnvironment.getApplication())
        .getWorkInfosForUniqueWork(SendArticleStatusWorker.WORK_NAME)
        .get()

    private suspend fun waitFor(condition: () -> Boolean) {
        withContext(Dispatchers.Default) {
            withTimeout(5_000) {
                while (!condition()) delay(10)
            }
        }
    }

    private fun buildViewModel(
        initialFilter: ArticleFilter = ArticleFilter.default(),
        syncFlushInterval: kotlin.time.Duration? = null,
    ): ArticleScreenViewModel {
        val application = RuntimeEnvironment.getApplication() as Application

        return ArticleScreenViewModel(
            initialFilter = initialFilter,
            account = account,
            appPreferences = appPreferences,
            application = application,
            notificationHelper = notificationHelper,
            ioDispatcher = testDispatcher,
            computeDispatcher = testDispatcher,
            syncFlushInterval = syncFlushInterval,
            articleCutoff = articleCutoff,
            listFollower = ListFollower(account, appPreferences),
            refresher = PageRefresher(account, appPreferences, application, ioDispatcher = testDispatcher),
        )
    }
}
