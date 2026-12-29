package com.capyreader.app.ui.articles.feeds

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.capyreader.app.notifications.NotificationHelper
import com.capyreader.app.preferences.AppPreferences
import com.capyreader.app.ui.articles.ListFollower
import com.capyreader.app.ui.articles.PageRefresher
import com.capyreader.app.ui.articles.RefreshMessages
import com.capyreader.app.ui.articles.sendStatusBacklog
import com.capyreader.app.ui.widget.WidgetUpdater
import com.jocmp.capy.Account
import com.jocmp.capy.ArticleFilter
import com.jocmp.capy.EditFolderFormEntry
import com.jocmp.capy.FeedList
import com.jocmp.capy.Folder
import com.jocmp.capy.MarkRead
import com.jocmp.capy.articles.SortOrder
import com.jocmp.capy.common.launchIO
import com.jocmp.capy.common.withUIContext
import com.jocmp.capy.feedList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import java.time.OffsetDateTime

class FeedsViewModel(
    private val account: Account,
    private val application: Application,
    private val appPreferences: AppPreferences,
    private val listFollower: ListFollower,
    private val refresher: PageRefresher,
    private val notificationHelper: NotificationHelper,
) : AndroidViewModel(application) {
    val source = account.source

    /** Null until loaded. */
    val feedList: StateFlow<FeedList?> =
        combine(account.feedList, appPreferences.feedStatus.changes()) { feedList, status ->
            feedList.showing(status)
        }.flowOn(Dispatchers.Default).stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = null,
        )

    private val _refreshState = MutableStateFlow(AngleRefreshState.STOPPED)

    val refreshState: StateFlow<AngleRefreshState> = _refreshState

    val refreshMessages = RefreshMessages()

    fun refresh() {
        if (_refreshState.value == AngleRefreshState.RUNNING) {
            return
        }
        _refreshState.value = AngleRefreshState.RUNNING

        viewModelScope.launchIO {
            // Pulling to refresh a feed replaces this refresh, which cancels it.
            try {
                refreshMessages.report(refresher.refresh(ArticleFilter.default()))
            } finally {
                _refreshState.value = AngleRefreshState.SETTLING
            }
        }
    }

    fun markAllRead(filter: ArticleFilter) {
        viewModelScope.launchIO {
            val articleIDs = account.unreadArticleIDs(
                filter = filter,
                range = MarkRead.All,
                sortOrder = SortOrder.NEWEST_FIRST,
                query = null,
                since = OffsetDateTime.now(),
            )

            account.markAllRead(articleIDs)
            account.sendStatusBacklog(application)
            notificationHelper.dismissNotifications(articleIDs)
        }
    }

    fun expandFolder(title: String, expanded: Boolean) {
        viewModelScope.launchIO { account.expandFolder(title, expanded = expanded) }
    }

    fun renameFolder(form: EditFolderFormEntry, completion: (result: Result<Folder>) -> Unit) {
        viewModelScope.launchIO {
            val result = listFollower.renameFolder(form)
            withUIContext { completion(result) }
        }
    }

    fun removeFolder(title: String, completion: (result: Result<Unit>) -> Unit) {
        viewModelScope.launchIO {
            val result = withContext(NonCancellable) { account.removeFolder(title) }
            withUIContext { completion(result) }
        }
    }

    fun removeFeed(feedID: String, completion: (result: Result<Unit>) -> Unit) {
        viewModelScope.launchIO {
            val result = withContext(NonCancellable) { account.removeFeed(feedID) }
            withUIContext { completion(result) }
        }
    }

    fun updateOpenInBrowser(feedID: String, enabled: Boolean) {
        viewModelScope.launchIO {
            account.updateOpenInBrowser(feedID, enabled = enabled)
            WidgetUpdater.update(context = application.applicationContext)
        }
    }

    fun toggleFeedUnreadBadge(feedID: String, enabled: Boolean) {
        viewModelScope.launchIO { account.toggleFeedUnreadBadge(feedID, enabled) }
    }

    fun toggleSavedSearchUnreadBadge(id: String, enabled: Boolean) {
        viewModelScope.launchIO { account.toggleSavedSearchUnreadBadge(id, enabled) }
    }

    fun reloadFavicon(feedID: String) {
        viewModelScope.launchIO { account.reloadFavicon(feedID) }
    }
}
