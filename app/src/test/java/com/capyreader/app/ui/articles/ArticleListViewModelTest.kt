package com.capyreader.app.ui.articles

import android.app.Application
import app.cash.turbine.test
import com.capyreader.app.notifications.NotificationHelper
import com.capyreader.app.preferences.AfterReadAllBehavior
import com.capyreader.app.preferences.AppPreferences
import com.capyreader.app.preferences.ArticleListVerticalSwipe
import com.capyreader.app.refresher.RefreshInterval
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
import java.time.ZonedDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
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

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ArticleListViewModelTest {
    private val testDispatcher = StandardTestDispatcher()

    private lateinit var account: Account
    private lateinit var appPreferences: AppPreferences
    private lateinit var notificationHelper: NotificationHelper
    private lateinit var refresher: ArticleRefresh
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
                    every { get() } returns ZonedDateTime.parse("2023-11-14T22:13:20Z").toEpochSecond()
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
        refresher.close()
        Dispatchers.resetMain()
        stopKoin()
    }

    @Test
    fun `copies its filter into the persisted filter`() = runTest {
        val feed = ArticleFilter.Feeds(feedID = "1", folderTitle = null, feedStatus = ArticleStatus.UNREAD)

        buildViewModel(filter = feed)

        assertEquals(feed, appPreferences.filter.get())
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
    fun `requestNextFeed opens next feed after current feed's unread count drops to zero`() = runTest {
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

        val viewModel = buildViewModel(filter = initialFilter)
        advanceUntilIdle()

        counts.value = mapOf("1" to 0, "2" to 3)
        advanceUntilIdle()

        viewModel.navigation.test {
            viewModel.requestNextFeed()
            advanceUntilIdle()

            val expectedNext = ArticleFilter.Feeds(
                feedID = "2",
                folderTitle = null,
                feedStatus = ArticleStatus.UNREAD
            )
            assertEquals(ListNavigation.Open(expectedNext), awaitItem())
        }
    }

    @Test
    fun `requestNextFeed skips empty children when current folder is marked read`() = runTest {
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

        val viewModel = buildViewModel(filter = initialFilter)
        advanceUntilIdle()

        counts.value = mapOf("x1" to 0L, "x2" to 0L, "y1" to 3L)
        advanceUntilIdle()

        viewModel.navigation.test {
            viewModel.requestNextFeed()
            advanceUntilIdle()

            assertEquals(
                ListNavigation.Open(ArticleFilter.Folders(folderTitle = "Y", folderStatus = ArticleStatus.UNREAD)),
                awaitItem()
            )
        }
    }

    @Test
    fun `after read all opens the next feed even with the swipe gesture off`() = runTest {
        val initialFilter = ArticleFilter.Feeds(
            feedID = "1",
            folderTitle = null,
            feedStatus = ArticleStatus.UNREAD
        )
        appPreferences.articleListOptions.swipeBottom.set(ArticleListVerticalSwipe.DISABLED)
        appPreferences.articleListOptions.afterReadAllBehavior.set(AfterReadAllBehavior.OPEN_NEXT_FEED)

        val feedA = Feed(id = "1", subscriptionID = "1", title = "A", feedURL = "a", count = 3)
        val feedB = Feed(id = "2", subscriptionID = "2", title = "B", feedURL = "b", count = 3)
        val counts = MutableStateFlow<Map<String, Long>>(mapOf("1" to 3, "2" to 3))

        every { account.feeds } returns MutableStateFlow(listOf(feedA, feedB))
        every { account.countAll(any()) } returns counts
        coEvery { account.markAllRead(any(), any(), any()) } coAnswers {
            counts.value = mapOf("1" to 0, "2" to 3)
            Result.success(Unit)
        }

        val viewModel = buildViewModel(filter = initialFilter)
        advanceUntilIdle()

        viewModel.navigation.test {
            viewModel.markAllRead()

            assertEquals(
                ListNavigation.Open(initialFilter.copy(feedID = "2")),
                awaitItem()
            )
        }
    }

    @Test
    fun `after read all goes back to the sources`() = runTest {
        appPreferences.articleListOptions.afterReadAllBehavior.set(AfterReadAllBehavior.OPEN_SOURCES)

        val viewModel = buildViewModel()
        advanceUntilIdle()

        viewModel.navigation.test {
            viewModel.markAllRead()

            assertEquals(ListNavigation.Sources, awaitItem())
        }
    }

    @Test
    fun `selectStatus opens the list for that status`() = runTest {
        val viewModel = buildViewModel(filter = ArticleFilter.Articles(articleStatus = ArticleStatus.STARRED))
        advanceUntilIdle()

        viewModel.navigation.test {
            viewModel.selectStatus(ArticleStatus.UNREAD)
            advanceUntilIdle()

            assertEquals(
                ListNavigation.Open(ArticleFilter.Articles(articleStatus = ArticleStatus.UNREAD)),
                awaitItem()
            )
        }
    }

    @Test
    fun `follows filters persisted outside the view model`() = runTest {
        val viewModel = buildViewModel()
        advanceUntilIdle()

        val renamed = ArticleFilter.Folders(folderTitle = "Renamed", folderStatus = ArticleStatus.UNREAD)

        viewModel.navigation.test {
            appPreferences.filter.set(renamed)
            advanceUntilIdle()

            assertEquals(ListNavigation.Open(renamed), awaitItem())
        }
    }

    @Test
    fun `a refresh from another pane starts a new list session`() = runTest {
        val viewModel = buildViewModel()
        advanceUntilIdle()
        val listBefore = viewModel.articleList.value

        refresher.refreshAll()
        advanceUntilIdle()

        assertNotSame(listBefore, viewModel.articleList.value)
    }

    @Test
    fun `mark all read starts a new list session`() = runTest {
        val viewModel = buildViewModel(filter = ArticleFilter.Articles(articleStatus = ArticleStatus.UNREAD))
        advanceUntilIdle()
        val listBefore = viewModel.articleList.value
        val cutoffBefore = articleCutoff.value

        viewModel.markAllRead()
        waitFor { articleCutoff.value != cutoffBefore }
        advanceUntilIdle()

        assertNotSame(listBefore, viewModel.articleList.value)
    }

    @Test
    fun `mark above keeps the list session so read rows stay`() = runTest {
        val viewModel = buildViewModel(filter = ArticleFilter.Articles(articleStatus = ArticleStatus.UNREAD))
        advanceUntilIdle()
        val listBefore = viewModel.articleList.value

        val lastReadAt = slot<ZonedDateTime>()

        viewModel.markAllRead(range = MarkRead.After("article"))
        coVerify(timeout = 5_000) { account.markAllRead(any(), capture(lastReadAt), any()) }
        advanceUntilIdle()

        assertSame(listBefore, viewModel.articleList.value)
        val cutoff = articleCutoff.value!!.toEpochSecond()
        assertTrue(lastReadAt.captured.toEpochSecond() >= cutoff - 1)
    }

    @Test
    fun `markAllRead uses the sort order for the filter status`() = runTest {
        appPreferences.articleListOptions.getSortOrder(ArticleStatus.UNREAD).set(SortOrder.OLDEST_FIRST)
        val unread = ArticleFilter.Articles(articleStatus = ArticleStatus.UNREAD)

        val viewModel = buildViewModel(filter = unread)

        viewModel.markAllRead()
        advanceUntilIdle()

        verify(timeout = 5_000) {
            account.unreadArticleIDs(
                filter = unread,
                range = any(),
                sortOrder = SortOrder.OLDEST_FIRST,
                query = any(),
                since = any(),
            )
        }
    }

    // launchIO runs on the real IO dispatcher, outside the test scheduler.
    private suspend fun waitFor(condition: () -> Boolean) {
        withContext(Dispatchers.Default) {
            withTimeout(5_000) {
                while (!condition()) delay(10)
            }
        }
    }

    private fun buildViewModel(filter: ArticleFilter = ArticleFilter.default()): ArticleListViewModel {
        val application = RuntimeEnvironment.getApplication() as Application

        refresher = ArticleRefresh(
            account = account,
            appPreferences = appPreferences,
            application = application,
            ioDispatcher = testDispatcher,
        )
        refresher.start(syncFlushInterval = null)

        return ArticleListViewModel(
            filter = filter,
            account = account,
            appPreferences = appPreferences,
            application = application,
            notificationHelper = notificationHelper,
            articleCutoff = articleCutoff,
            refresher = refresher,
            ioDispatcher = testDispatcher,
            computeDispatcher = testDispatcher,
        )
    }
}
