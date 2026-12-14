package com.capyreader.app.ui.articles

import android.app.Application
import com.capyreader.app.preferences.AppPreferences
import com.capyreader.app.ui.articles.feeds.FeedActions
import com.capyreader.app.ui.articles.feeds.FolderActions
import com.capyreader.app.ui.articles.feeds.SavedSearchActions
import com.capyreader.app.ui.widget.WidgetUpdater
import com.jocmp.capy.Account
import com.jocmp.capy.ArticleFilter
import com.jocmp.capy.common.launchIO
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * Edits to feeds, folders and saved searches, shared by the Sources pane's rows and the article
 * list's top bar menu. Removing a source resets the persisted filter, and an open list follows it.
 */
class SourceActions(
    private val account: Account,
    private val appPreferences: AppPreferences,
    private val application: Application,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)

    val feedActions = FeedActions(
        updateOpenInBrowser = { feedID, enabled ->
            scope.launchIO {
                account.updateOpenInBrowser(feedID, enabled = enabled)
                WidgetUpdater.update(context = application.applicationContext)
            }
        },
        removeFeed = { feedID, completion ->
            scope.launchIO {
                completion(account.removeFeed(feedID = feedID).onSuccess { resetToDefaultFilter() })
            }
        },
        toggleUnreadBadge = { feedID, show ->
            scope.launchIO { account.toggleFeedUnreadBadge(feedID, show) }
        },
        reloadIcon = { feedID ->
            scope.launchIO { account.reloadFavicon(feedID) }
        },
    )

    val folderActions = FolderActions(
        updateExpanded = { folderTitle, expanded ->
            scope.launchIO { account.expandFolder(folderTitle, expanded = expanded) }
        },
        removeFolder = { folderTitle, completion ->
            scope.launchIO {
                completion(account.removeFolder(folderTitle).onSuccess { resetToDefaultFilter() })
            }
        },
    )

    val savedSearchActions = SavedSearchActions(
        toggleUnreadBadge = { id, show ->
            scope.launchIO { account.toggleSavedSearchUnreadBadge(id, show) }
        },
    )

    fun close() {
        scope.cancel()
    }

    private fun resetToDefaultFilter() {
        appPreferences.filter.set(ArticleFilter.default())
    }
}
