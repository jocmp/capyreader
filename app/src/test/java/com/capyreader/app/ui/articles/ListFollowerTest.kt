package com.capyreader.app.ui.articles

import app.cash.turbine.test
import com.capyreader.app.preferences.AppPreferences
import com.jocmp.capy.Account
import com.jocmp.capy.ArticleFilter
import com.jocmp.capy.ArticleStatus
import com.jocmp.capy.EditFolderFormEntry
import com.jocmp.capy.Feed
import com.jocmp.capy.Folder
import com.jocmp.capy.SavedSearch
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ListFollowerTest {
    private val feed = ArticleFilter.Feeds(feedID = "1", folderTitle = "Tech", feedStatus = ArticleStatus.UNREAD)

    private val folder = ArticleFilter.Folders("Tech", folderStatus = ArticleStatus.UNREAD)

    private val folderTitles = mutableSetOf("Tech")

    private val account = mockk<Account> {
        every { taggedFeeds } returns flowOf(emptyList())
        coEvery { findFeed("1") } returns Feed(id = "1", subscriptionID = "1", title = "Feed", feedURL = "")
        coEvery { findFolder(any()) } answers { Folder(title = firstArg()).takeIf { it.title in folderTitles } }
        coEvery { editFolder(any()) } answers {
            val form = firstArg<EditFolderFormEntry>()
            folderTitles.remove(form.previousTitle)
            folderTitles.add(form.folderTitle)
            Result.success(Folder(title = form.folderTitle))
        }
    }

    private var feedStatus: Flow<ArticleStatus> = flowOf(ArticleStatus.UNREAD)

    private val appPreferences = mockk<AppPreferences> {
        every { feedStatus.changes() } answers { this@ListFollowerTest.feedStatus }
    }

    private val follower = ListFollower(account, appPreferences)

    @Test
    fun `stays while the feed and folder exist, even if the feed list lags behind`() = runTest {
        assertEquals(null, follower.replacement(feed).firstOrNull())
        assertEquals(null, follower.replacement(folder).firstOrNull())
    }

    @Test
    fun `follows a renamed folder`() = runTest {
        follower.renameFolder(EditFolderFormEntry(previousTitle = "Tech", folderTitle = "Technology"))

        assertEquals(folder.copy(folderTitle = "Technology"), follower.replacement(folder).firstOrNull())
        assertEquals(feed.copy(folderTitle = "Technology"), follower.replacement(feed).firstOrNull())
    }

    @Test
    fun `forgets a rename once the old title is used again`() = runTest {
        follower.renameFolder(EditFolderFormEntry(previousTitle = "Tech", folderTitle = "Technology"))
        folderTitles.add("Tech")
        follower.replacement(folder).firstOrNull()
        folderTitles.remove("Tech")

        assertEquals(
            ArticleFilter.Today(todayStatus = ArticleStatus.UNREAD),
            follower.replacement(folder).firstOrNull(),
        )
    }

    @Test
    fun `follows the open feed into its new folder`() = runTest {
        val moved = Feed(id = "1", subscriptionID = "1", title = "Feed", feedURL = "", folderName = "News")
        every { account.taggedFeeds } returns flowOf(listOf(moved))
        folderTitles.remove("Tech")
        folderTitles.add("News")

        val replacement = follower.replacement(feed).firstOrNull()

        assertEquals(feed.copy(folderTitle = "News"), replacement)
        assertTrue(replacement!!.isFeedSelected(moved))
    }

    @Test
    fun `follows a rename back and forth when a running sync restores the old title`() = runTest {
        val renamed = folder.copy(folderTitle = "Technology")
        follower.renameFolder(EditFolderFormEntry(previousTitle = "Tech", folderTitle = "Technology"))
        assertEquals(renamed, follower.replacement(folder).firstOrNull())

        folderTitles.remove("Technology")
        folderTitles.add("Tech")
        assertEquals(folder, follower.replacement(renamed).firstOrNull())
        assertEquals(null, follower.replacement(folder).firstOrNull())

        folderTitles.remove("Tech")
        folderTitles.add("Technology")
        assertEquals(renamed, follower.replacement(folder).firstOrNull())
    }

    @Test
    fun `shows everything in Saved, where the unread-only filter doesn't apply`() = runTest {
        val saved = ArticleFilter.Feeds(feedID = "saved", folderTitle = null, feedStatus = ArticleStatus.UNREAD)
        coEvery { account.findFeed("saved") } returns
            Feed(id = "saved", subscriptionID = "saved", title = "Saved", feedURL = "", isReadLater = true)

        assertEquals(saved.withStatus(ArticleStatus.ALL), follower.replacement(saved).firstOrNull())
        assertEquals(null, follower.replacement(saved.withStatus(ArticleStatus.ALL)).firstOrNull())
    }

    @Test
    fun `follows the unread-only switch on Today and in feeds, but not in Unread or Starred`() = runTest {
        feedStatus = flowOf(ArticleStatus.ALL)

        listOf(feed, folder, ArticleFilter.Today(ArticleStatus.UNREAD)).forEach { filter ->
            assertEquals(filter.withStatus(ArticleStatus.ALL), follower.replacement(filter).firstOrNull())
        }
        listOf(ArticleStatus.UNREAD, ArticleStatus.STARRED).forEach { status ->
            assertEquals(null, follower.replacement(ArticleFilter.Articles(status)).firstOrNull())
        }
    }

    @Test
    fun `goes to Today when the feed or saved search is gone`() = runTest {
        val search = ArticleFilter.SavedSearches("1", savedSearchStatus = ArticleStatus.UNREAD)
        val searches = MutableStateFlow(listOf(SavedSearch(id = "1", name = "Search", query = null)))
        every { account.savedSearches } returns searches
        coEvery { account.findFeed("1") } returns null

        assertEquals(ArticleFilter.Today(ArticleStatus.UNREAD), follower.replacement(feed).firstOrNull())
        follower.replacement(search).test {
            expectNoEvents()
            searches.value = emptyList()
            assertEquals(ArticleFilter.Today(ArticleStatus.UNREAD), awaitItem())
        }
    }

    @Test
    fun `keeps feed sorting off the collecting thread`() = runTest {
        var sortingThread: Thread? = null
        every { account.taggedFeeds } returns flow {
            sortingThread = Thread.currentThread()
            emit(emptyList())
        }

        follower.replacement(ArticleFilter.default()).firstOrNull()
        assertNull("All articles never needs a replacement", sortingThread)

        follower.replacement(folder).firstOrNull()
        assertNotSame(Thread.currentThread(), sortingThread)
    }

    @Test
    fun `keeps an open feed when its folder is removed`() = runTest {
        folderTitles.remove("Tech")

        assertEquals(feed.copy(folderTitle = null), follower.replacement(feed).firstOrNull())
    }
}
