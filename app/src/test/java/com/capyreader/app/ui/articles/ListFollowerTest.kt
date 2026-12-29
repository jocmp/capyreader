package com.capyreader.app.ui.articles

import com.jocmp.capy.Account
import com.jocmp.capy.ArticleFilter
import com.jocmp.capy.ArticleStatus
import com.jocmp.capy.EditFolderFormEntry
import com.jocmp.capy.Feed
import com.jocmp.capy.Folder
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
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

    private val follower = ListFollower(account)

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
            ArticleFilter.Articles(articleStatus = ArticleStatus.UNREAD),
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
