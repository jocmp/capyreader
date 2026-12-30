package com.jocmp.capy

import kotlin.test.Test
import kotlin.test.assertEquals

class FeedListTest {
    private val list = FeedList(
        savedSearches = listOf(SavedSearch(id = "search", name = "Search", query = null, count = 1)),
        folders = listOf(
            Folder(title = "Tech", feeds = listOf(feed("read"), feed("unread", 2)), expanded = true, count = 2),
            Folder(title = "Closed", feeds = listOf(feed("hidden", 1)), expanded = false, count = 1),
            Folder(title = "Done", feeds = listOf(feed("done")), expanded = true, count = 0),
        ),
        feeds = listOf(feed("top-read"), feed("top", 3)),
    )

    @Test
    fun `next follows the rail from top to bottom`() {
        assertEquals(
            listOf(
                search,
                folder("Tech"),
                feedIn("Tech", "read"),
                feedIn("Tech", "unread"),
                folder("Closed"),
                folder("Done"),
                feedIn("Done", "done"),
                feedIn(null, "top-read"),
                feedIn(null, "top"),
            ),
            walk(ArticleFilter.Articles(ArticleStatus.STARRED), ArticleStatus.ALL),
        )
    }

    @Test
    fun `next skips what is completely read when showing unread`() {
        assertEquals(
            listOf(search, folder("Tech"), feedIn("Tech", "unread"), folder("Closed"), feedIn(null, "top")),
            walk(ArticleFilter.Articles(ArticleStatus.STARRED), ArticleStatus.UNREAD),
        )
    }

    @Test
    fun `next works from a list that was just finished`() {
        assertEquals(feedIn("Tech", "unread"), list.next(feedIn("Tech", "read").withStatus(ArticleStatus.UNREAD), ArticleStatus.ALL))
        assertEquals(feedIn(null, "top"), list.next(folder("Done").withStatus(ArticleStatus.UNREAD), ArticleStatus.ALL))
    }

    @Test
    fun `next starts with the rail's own pages, whatever is unread`() {
        val saved = Feed(id = "saved", subscriptionID = "saved", title = "Saved", feedURL = "", isReadLater = true)
        val list = list.copy(savedFeed = saved)
        val pages = listOf(
            ArticleFilter.Articles(ArticleStatus.UNREAD),
            ArticleFilter.Articles(ArticleStatus.STARRED),
            feedIn(null, "saved"),
            search.withStatus(ArticleStatus.UNREAD),
        )

        assertEquals(
            pages,
            generateSequence(list.next(ArticleFilter.Today(ArticleStatus.UNREAD), ArticleStatus.UNREAD)) {
                list.next(it, ArticleStatus.UNREAD)
            }.take(4).toList(),
        )
    }

    @Test
    fun `next finds a feed opened without its folder`() {
        assertEquals(folder("Closed"), list.next(feedIn(null, "unread"), ArticleStatus.ALL))
        assertEquals(folder("Done"), list.next(feedIn(null, "hidden"), ArticleStatus.ALL))
    }

    @Test
    fun `showing unread leaves out what is completely read`() {
        val unread = list.showing(ArticleStatus.UNREAD)

        assertEquals(listOf("Tech", "Closed"), unread.folders.map { it.title })
        assertEquals(listOf("unread"), unread.folders.first().feeds.map { it.id })
        assertEquals(listOf("top"), unread.feeds.map { it.id })
        assertEquals(list, list.showing(ArticleStatus.ALL))
    }

    private val search = ArticleFilter.SavedSearches("search", ArticleStatus.ALL)

    private fun folder(title: String) = ArticleFilter.Folders(title, ArticleStatus.ALL)

    private fun feedIn(folderTitle: String?, id: String) = ArticleFilter.Feeds(id, folderTitle, ArticleStatus.ALL)

    private fun feed(id: String, count: Long = 0) =
        Feed(id = id, subscriptionID = id, title = id, feedURL = id, count = count)

    private fun walk(start: ArticleFilter, status: ArticleStatus) =
        generateSequence(list.next(start, status)) { list.next(it, status) }
            .map { it.withStatus(ArticleStatus.ALL) }
            .toList()
}
