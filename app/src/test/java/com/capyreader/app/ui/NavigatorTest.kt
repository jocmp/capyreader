package com.capyreader.app.ui

import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import com.jocmp.capy.ArticleFilter
import com.jocmp.capy.ArticleStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class NavigatorTest {
    private val unread = ArticleFilter.Articles(ArticleStatus.UNREAD)
    private val feed = ArticleFilter.Feeds("1", folderTitle = "Tech", feedStatus = ArticleStatus.UNREAD)
    private val detail = Route.ArticleDetail("article-1")

    @Test
    fun `showList swaps the list in place and keeps its entry`() {
        val navigator = buildNavigator(Route.ArticleList(unread, entryID = "list"), detail)

        navigator.showList(feed)

        assertEquals(listOf(Route.ArticleList(feed, entryID = "list"), detail), navigator.backStack.toList())
        assertEquals(feed, navigator.listFilter)
    }

    @Test
    fun `listFilter reads the topmost list`() {
        val navigator = buildNavigator(Route.ArticleList(unread), Route.ArticleList(feed), detail)

        assertEquals(feed, navigator.listFilter)
    }

    @Test
    fun `openArticle replaces an open article`() {
        val navigator = buildNavigator(Route.ArticleList(unread), detail)

        navigator.openArticle("article-2")

        assertEquals(
            listOf(Route.ArticleList(unread), Route.ArticleDetail("article-2")),
            navigator.backStack.toList(),
        )
    }

    @Test
    fun `openDeepLink replaces the stack and keeps the open list's entry`() {
        val navigator = buildNavigator(Route.ArticleList(unread, entryID = "list"), Route.Settings)

        navigator.openDeepLink(listOf(Route.ArticleList(feed), detail))

        assertEquals(listOf(Route.ArticleList(feed, entryID = "list"), detail), navigator.backStack.toList())
    }

    @Test
    fun `parentPage walks from a feed to Feeds to Unread`() {
        val unread = Route.ArticleList.Unread
        val starred = Route.ArticleList(ArticleFilter.Articles(ArticleStatus.STARRED))
        val article = Route.ArticleDetail("1")

        assertEquals(Route.Feeds, buildNavigator(Route.Feeds, Route.ArticleList(feed)).parentPage)
        assertEquals(Route.Feeds, buildNavigator(Route.Feeds, Route.ArticleList(feed), article).parentPage)
        assertEquals(unread, buildNavigator(Route.Feeds).parentPage)
        assertEquals(unread, buildNavigator(starred, article).parentPage)
        assertEquals(null, buildNavigator(unread, article).parentPage)
        assertEquals(null, buildNavigator(unread, Route.Settings).parentPage)
        assertEquals(null, buildNavigator(Route.AddAccount).parentPage)
    }

    @Test
    fun `leaveList keeps what is open above the list`() {
        val article = Route.ArticleDetail("1")

        listOf(
            buildNavigator(Route.Feeds, Route.ArticleList(feed), article),
            buildNavigator(Route.ArticleList(feed), article),
        ).forEach { navigator ->
            navigator.leaveList()

            assertEquals(listOf(Route.Feeds, article), navigator.backStack.toList())
        }
    }

    @Test
    fun `openFromFeeds puts the list above Feeds`() {
        val navigator = buildNavigator(Route.ArticleList.Unread)

        navigator.openFromFeeds(feed)

        assertEquals(listOf(Route.Feeds, Route.ArticleList(feed)), navigator.backStack.toList())
    }

    private fun buildNavigator(vararg start: NavKey) = Navigator(NavBackStack(*start))
}
