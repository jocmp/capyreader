package com.capyreader.app.ui.articles

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.capyreader.app.notifications.NotificationHelper
import com.capyreader.app.preferences.AppPreferences
import com.capyreader.app.ui.articles.feeds.AngleRefreshState
import com.jocmp.capy.Account
import com.jocmp.capy.ArticleFilter
import com.jocmp.capy.Feed
import com.jocmp.capy.Folder
import com.jocmp.capy.MarkRead
import com.jocmp.capy.SavedSearch
import com.jocmp.capy.common.launchIO
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.time.OffsetDateTime

/**
 * The Sources pane: the account's feeds, folders and saved searches with their counts. Opening a
 * source is navigation, so nothing here knows about the article list beyond [filter], the list last
 * opened, which sets the counts' status and the selected row.
 */
class SourcesViewModel(
    private val account: Account,
    private val appPreferences: AppPreferences,
    application: Application,
    private val notificationHelper: NotificationHelper,
    private val refresher: ArticleRefresh,
    private val articleCutoff: ArticleSessionCutoff,
    computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : AndroidViewModel(application) {
    val filter: StateFlow<ArticleFilter> = appPreferences.filter.stateIn(viewModelScope)

    private val sources = AccountSources(
        account = account,
        status = filter.map { it.status }.distinctUntilChanged(),
        scope = viewModelScope,
        computeDispatcher = computeDispatcher,
    )

    val folders: Flow<List<Folder>> = sources.folders

    val topLevelFeeds: Flow<List<Feed>> = sources.topLevelFeeds

    val readLaterFeed: Flow<Feed?> = sources.readLaterFeed

    val savedSearches: Flow<List<SavedSearch>> = sources.savedSearches

    val statusCount: Flow<Long> = sources.statusCount

    val todayCount: Flow<Long> = sources.todayCount

    val refreshAllState: StateFlow<AngleRefreshState> = refresher.allState

    val source = account.source

    init {
        refresher.start()
    }

    fun refreshAll() {
        refresher.refreshAll()
    }

    /** Marks every unread article in [filter] read, from a source's long-press menu. */
    fun markAllRead(filter: ArticleFilter) {
        viewModelScope.launchIO {
            val articleIDs = account.unreadArticleIDs(
                filter = filter,
                range = MarkRead.All,
                sortOrder = appPreferences.articleListOptions.getSortOrder(filter).get(),
                query = null,
                since = articleCutoff.listSince,
            )

            // Read before the list's session started, so an open list drops these rows too.
            val lastReadAt = (articleCutoff.listSince ?: OffsetDateTime.now()).minusSeconds(2)
            account.markAllRead(articleIDs, lastReadAt = lastReadAt.toZonedDateTime())

            launchIO {
                notificationHelper.dismissNotifications(articleIDs)
            }
        }
    }
}
