package com.capyreader.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberNavBackStack
import com.jocmp.capy.ArticleFilter

@Composable
fun rememberNavigator(start: List<NavKey>): Navigator {
    val backStack = rememberNavBackStack(*start.toTypedArray())

    return remember(backStack) { Navigator(backStack) }
}

/** Every change to the back stack. Screens get callbacks from [App] rather than the navigator. */
@Stable
class Navigator(val backStack: NavBackStack<NavKey>) {
    /** The filter of the topmost article list, which is also the list the reader pages through. */
    val listFilter: ArticleFilter?
        get() = topList?.filter

    /** Counts up with every link, for closing what was open over the pages. */
    var openedLinks by mutableIntStateOf(0)
        private set

    fun navigate(route: Route) {
        backStack.add(route)
    }

    fun goBack() {
        backStack.pop()
    }

    /** Goes back only while [route] is on top, see [pop]. */
    fun goBack(route: Route) {
        backStack.pop(route)
    }

    /** Opens a list in place of everything else. */
    fun openList(filter: ArticleFilter) = resetTo(Route.ArticleList(filter))

    /** Changes the topmost list in place, leaving any entries above it alone. */
    fun showList(filter: ArticleFilter) {
        val list = topList ?: return

        backStack[backStack.lastIndexOf(list)] = list.copy(filter = filter)
    }

    /**
     * Opens an article in the detail pane. If a detail is already on top (reader next/previous), the
     * top entry is replaced so the back stack stays [list, detail] rather than growing per article.
     */
    fun openArticle(articleID: String, searchQuery: String? = null) {
        val route = Route.ArticleDetail(articleID, searchQuery)

        if (backStack.lastOrNull() is Route.ArticleDetail) {
            backStack[backStack.lastIndex] = route
        } else {
            backStack.add(route)
        }
    }

    /** Goes back from the reader, whose key is swapped in place by next/previous. */
    fun leaveArticle() {
        backStack.popIf { it is Route.ArticleDetail }
    }

    /** Removes the reader wherever it is, for when the list beside it changes. */
    fun closeArticle() {
        backStack.removeAll { it is Route.ArticleDetail }
    }

    /** Replaces the stack with a deep link's. An open list keeps its entry, and so its ViewModel. */
    fun openDeepLink(target: List<NavKey>) {
        openedLinks += 1
        val entryID = topList?.entryID

        backStack.clear()
        backStack.addAll(
            target.map { key ->
                if (key is Route.ArticleList && entryID != null) key.copy(entryID = entryID) else key
            }
        )
    }

    /** Replaces the entire back stack (account add/remove transitions). */
    fun resetTo(route: Route) {
        backStack.clear()
        backStack.add(route)
    }

    private val topList: Route.ArticleList?
        get() = backStack.filterIsInstance<Route.ArticleList>().lastOrNull()
}
