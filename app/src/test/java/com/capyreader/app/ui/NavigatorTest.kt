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
    fun `renameFolder updates every list in the folder`() {
        val folder = ArticleFilter.Folders("Tech", folderStatus = ArticleStatus.ALL)
        val navigator = buildNavigator(Route.ArticleList(folder), Route.ArticleList(feed), detail)

        navigator.renameFolder(previousTitle = "Tech", title = "Technology")

        assertEquals(
            listOf(
                Route.ArticleList(folder.copy(folderTitle = "Technology")),
                Route.ArticleList(feed.copy(folderTitle = "Technology")),
                detail,
            ),
            navigator.backStack.toList(),
        )
    }

    @Test
    fun `openDeepLink replaces the stack and keeps the open list's entry`() {
        val navigator = buildNavigator(Route.ArticleList(unread, entryID = "list"), Route.Settings)

        navigator.openDeepLink(listOf(Route.ArticleList(feed), detail))

        assertEquals(listOf(Route.ArticleList(feed, entryID = "list"), detail), navigator.backStack.toList())
    }

    private fun buildNavigator(vararg start: NavKey) = Navigator(NavBackStack(*start))
}
