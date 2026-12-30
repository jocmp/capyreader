package com.capyreader.app.ui

import android.net.Uri
import com.jocmp.capy.ArticleFilter
import com.jocmp.capy.ArticleStatus
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DeepLinkTest {
    @After
    fun tearDown() {
        stopKoin()
    }

    @Test
    fun `parse returns null for a non-capy scheme`() {
        val result = DeepLink.parse(Uri.parse("https://example.com/article/123"))

        assertNull(result)
    }

    @Test
    fun `parse returns null for uri without data`() {
        assertNull(DeepLink.parse(null))
    }

    @Test
    fun `parse builds list and detail entries for an article link`() {
        val uri = DeepLink.articleUri(articleID = "https://example.com/post")

        val result = DeepLink.parse(uri)

        assertEquals(
            listOf(
                Route.ArticleList.Unread,
                Route.ArticleDetail("https://example.com/post"),
            ),
            result,
        )
    }

    @Test
    fun `parse scopes an article link with feedID to that feed`() {
        val uri = DeepLink.articleUri(articleID = "article-1", feedID = "feed-1")

        val result = DeepLink.parse(uri, feedStatus = ArticleStatus.UNREAD)

        assertEquals(
            listOf(
                Route.ArticleList(
                    ArticleFilter.Feeds(
                        feedID = "feed-1",
                        folderTitle = null,
                        feedStatus = ArticleStatus.UNREAD,
                    )
                ),
                Route.ArticleDetail("article-1"),
            ),
            result,
        )
    }

    @Test
    fun `parse opens Unread by its current and older names`() {
        listOf("capy://unread", "capy://articles", "capy://articles/unread").forEach { uri ->
            assertEquals(listOf(Route.ArticleList.Unread), DeepLink.parse(Uri.parse(uri)))
        }
        assertEquals(listOf(Route.ArticleList.Unread), DeepLink.parse(DeepLink.unreadUri()))
    }

    @Test
    fun `parse opens the other rail pages`() {
        assertEquals(
            listOf(Route.ArticleList(ArticleFilter.Articles(ArticleStatus.STARRED))),
            DeepLink.parse(Uri.parse("capy://starred")),
        )
        assertEquals(
            listOf(Route.ArticleList(ArticleFilter.Today(ArticleStatus.UNREAD))),
            DeepLink.parse(Uri.parse("capy://today"), feedStatus = ArticleStatus.UNREAD),
        )
        assertNull(DeepLink.parse(Uri.parse("capy://feeds")))
    }

    @Test
    fun `parse opens feeds, folders and saved searches`() {
        val feedID = "https://example.com/feed?a=b"
        val lists = mapOf(
            DeepLink.feedUri(feedID) to ArticleFilter.Feeds(feedID, folderTitle = null, feedStatus = ArticleStatus.ALL),
            DeepLink.folderUri("News / Tech") to ArticleFilter.Folders("News / Tech", folderStatus = ArticleStatus.ALL),
            Uri.parse("capy://saved-search/1") to ArticleFilter.SavedSearches("1", savedSearchStatus = ArticleStatus.ALL),
        )

        lists.forEach { (uri, filter) ->
            assertEquals(listOf(Route.ArticleList(filter)), DeepLink.parse(uri))
        }
        assertNull(DeepLink.parse(Uri.parse("capy://feed")))
    }
}
