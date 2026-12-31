package com.capyreader.app.ui.articles

import android.app.Application
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import app.cash.turbine.test
import com.capyreader.app.notifications.NotificationHelper
import com.capyreader.app.preferences.AfterReadAllBehavior
import com.capyreader.app.preferences.AppPreferences
import com.capyreader.app.preferences.ArticleListVerticalSwipe
import com.capyreader.app.refresher.RefreshInterval
import com.capyreader.app.sync.SendArticleStatusWorker
import com.capyreader.app.ui.articles.feeds.AngleRefreshState
import com.jocmp.capy.Account
import com.jocmp.capy.ArticleFilter
import com.jocmp.capy.ArticleStatus
import com.jocmp.capy.Feed
import com.jocmp.capy.Folder
import com.jocmp.capy.MarkRead
import com.jocmp.capy.accounts.Source
import com.jocmp.capy.articles.SortOrder
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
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
import java.time.ZonedDateTime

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
    fun `nextFilter is the next feed after current feed's unread count drops to zero`() = runTest {
        val initialFilter = ArticleFilter.Feeds(
            feedID = "1",
            folderTitle = null,
            feedStatus = ArticleStatus.UNREAD
        )
        appPreferences.articleListOptions.swipeBottom.set(ArticleListVerticalSwipe.NEXT_FEED)

        val feedA = Feed(id = "1", subscriptionID = "1", title = "A", feedURL = "a", count = 3)
        val feedB = Feed(id = "2", subscriptionID = "2", title = "B", feedURL = "b", count = 3)

        val feeds = MutableStateFlow(listOf(feedA, feedB))
        val counts = MutableStateFlow<Map<String, Long>>(mapOf("1" to 3, "2" to 3))

        every { account.feeds } returns feeds
        every { account.countAll(any()) } returns counts

        val viewModel = buildViewModel(initialFilter)
        advanceUntilIdle()

        counts.value = mapOf("1" to 0, "2" to 3)
        advanceUntilIdle()

        val nextFilter = viewModel.nextFilter.first()?.toFilter(ArticleStatus.UNREAD)

        val expectedNext = ArticleFilter.Feeds(
            feedID = "2",
            folderTitle = null,
            feedStatus = ArticleStatus.UNREAD
        )
        assertEquals(expectedNext, nextFilter)
    }

    @Test
    fun `nextFilter skips empty children when current folder is marked read`() = runTest {
        val initialFilter = ArticleFilter.Folders(
            folderTitle = "X",
            folderStatus = ArticleStatus.UNREAD,
        )
        appPreferences.articleListOptions.swipeBottom.set(ArticleListVerticalSwipe.NEXT_FEED)

        val x1 = Feed(id = "x1", subscriptionID = "x1", title = "X1", feedURL = "x1", folderName = "X")
        val x2 = Feed(id = "x2", subscriptionID = "x2", title = "X2", feedURL = "x2", folderName = "X")
        val y1 = Feed(id = "y1", subscriptionID = "y1", title = "Y1", feedURL = "y1", folderName = "Y")

        val folderX = Folder(title = "X", feeds = listOf(x1, x2), expanded = true)
        val folderY = Folder(title = "Y", feeds = listOf(y1), expanded = true)

        val folders = MutableStateFlow(listOf(folderX, folderY))
        val counts = MutableStateFlow<Map<String, Long>>(
            mapOf("x1" to 2L, "x2" to 2L, "y1" to 3L)
        )

        every { account.folders } returns folders
        every { account.feeds } returns flowOf(emptyList())
        every { account.countAll(any()) } returns counts

        val viewModel = buildViewModel(initialFilter)
        advanceUntilIdle()

        counts.value = mapOf("x1" to 0L, "x2" to 0L, "y1" to 3L)
        advanceUntilIdle()

        val nextFilter = viewModel.nextFilter.first()?.toFilter(ArticleStatus.UNREAD)

        assertEquals(
            ArticleFilter.Folders(folderTitle = "Y", folderStatus = ArticleStatus.UNREAD),
            nextFilter
        )
    }

    @Test
    fun `folderFilter falls back to all articles when the folder is gone`() = runTest {
        coEvery { account.findFolder("Tech") } returns null
        val viewModel = buildViewModel(
            ArticleFilter.Feeds(feedID = "1", folderTitle = "Tech", feedStatus = ArticleStatus.UNREAD)
        )

        assertEquals(
            ArticleFilter.Articles(articleStatus = ArticleStatus.UNREAD),
            viewModel.folderFilter("Tech"),
        )
    }

    @Test
    fun `feedFilter and savedSearchFilter are null once a sync removes them`() = runTest {
        coEvery { account.findFeed("1") } returns null
        coEvery { account.findSavedSearch("1") } returns null
        val viewModel = buildViewModel()

        assertEquals(null, viewModel.feedFilter("1"))
        assertEquals(null, viewModel.savedSearchFilter("1"))
    }

    @Test
    fun `mark all read opens the next feed`() = runTest {
        appPreferences.articleListOptions.swipeBottom.set(ArticleListVerticalSwipe.NEXT_FEED)
        appPreferences.articleListOptions.afterReadAllBehavior.set(AfterReadAllBehavior.OPEN_NEXT_FEED)
        every { account.feeds } returns flowOf(
            listOf("1", "2").map { Feed(id = it, subscriptionID = it, title = it, feedURL = it) }
        )
        every { account.countAll(any()) } returns flowOf(mapOf("1" to 3L, "2" to 3L))
        val viewModel = buildViewModel(
            ArticleFilter.Feeds(feedID = "1", folderTitle = null, feedStatus = ArticleStatus.UNREAD)
        )
        advanceUntilIdle()

        var opened: ArticleFilter? = null
        viewModel.markAllRead(onOpenNext = { opened = it })
        waitFor {
            testDispatcher.scheduler.advanceUntilIdle()
            opened != null
        }

        assertEquals(
            ArticleFilter.Feeds(feedID = "2", folderTitle = null, feedStatus = ArticleStatus.UNREAD),
            opened,
        )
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

    @Test
    fun `choosing a sort order rebuilds the list`() = runTest {
        val unread = ArticleFilter.Articles(articleStatus = ArticleStatus.UNREAD)
        val viewModel = buildViewModel(unread)
        advanceUntilIdle()

        viewModel.updateSortOrder(SortOrder.CURATED)
        advanceUntilIdle()

        assertEquals(SortOrder.CURATED, viewModel.articleList.value.sortOrder)
    }

    @Test
    fun `changing the unread sort order in settings rebuilds a list without its own`() = runTest {
        val viewModel = buildViewModel(ArticleFilter.Articles(articleStatus = ArticleStatus.UNREAD))
        advanceUntilIdle()

        appPreferences.articleListOptions.getSortOrder(ArticleStatus.UNREAD).set(SortOrder.OLDEST_FIRST)
        advanceUntilIdle()

        assertEquals(SortOrder.OLDEST_FIRST, viewModel.articleList.value.sortOrder)
    }

    @Test
    fun `the reader pages through the curated list's session again after it closes`() = runTest {
        val unread = ArticleFilter.Articles(articleStatus = ArticleStatus.UNREAD)
        appPreferences.articleListOptions.getSortOrder(unread).set(SortOrder.CURATED)
        val viewModel = buildViewModel(unread)
        advanceUntilIdle()
        viewModel.shareCuratedSession()
        val since = articleCutoff.value
        articleCutoff.reset()

        viewModel.shareCuratedSession()

        assertTrue(since != null)
        assertEquals(since, articleCutoff.value)
    }

    @Test
    fun `feedFilter finds the feed's folder`() = runTest {
        val feed = Feed(id = "1", subscriptionID = "1", title = "Feed", feedURL = "https://example.com", folderName = "News")
        coEvery { account.findFeed("1") } returns feed
        every { account.taggedFeeds } returns flowOf(listOf(feed))

        val filter = buildViewModel().feedFilter("1") as ArticleFilter.Feeds

        assertEquals("News", filter.folderTitle)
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
            syncFailureNotifier = mockk(relaxed = true),
            ioDispatcher = testDispatcher,
            computeDispatcher = testDispatcher,
            syncFlushInterval = syncFlushInterval,
            articleCutoff = articleCutoff,
            listFollower = ListFollower(account),
        )
    }
}
