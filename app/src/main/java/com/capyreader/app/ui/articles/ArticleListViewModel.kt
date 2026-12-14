package com.capyreader.app.ui.articles

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.capyreader.app.notifications.NotificationHelper
import com.capyreader.app.preferences.AfterReadAllBehavior
import com.capyreader.app.preferences.AppPreferences
import com.capyreader.app.preferences.ArticleListVerticalSwipe
import com.capyreader.app.ui.articles.feeds.AngleRefreshState
import com.capyreader.app.ui.components.SearchState
import com.jocmp.capy.Account
import com.jocmp.capy.Article
import com.jocmp.capy.ArticleFilter
import com.jocmp.capy.ArticleStatus
import com.jocmp.capy.Feed
import com.jocmp.capy.Folder
import com.jocmp.capy.MarkRead
import com.jocmp.capy.SavedSearch
import com.jocmp.capy.accounts.Source
import com.jocmp.capy.articles.SidebarItem
import com.jocmp.capy.articles.SortOrder
import com.jocmp.capy.common.launchIO
import com.jocmp.capy.common.withUIContext
import com.jocmp.capy.logging.CapyLog
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import java.time.OffsetDateTime

/**
 * One source's article list, for a [Route.ArticleList][com.capyreader.app.ui.Route.ArticleList]
 * entry. [filter] comes from the route and never changes: another source or status is another
 * entry, which [navigation] asks for.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ArticleListViewModel(
    val filter: ArticleFilter,
    private val account: Account,
    private val appPreferences: AppPreferences,
    application: Application,
    private val notificationHelper: NotificationHelper,
    private val articleCutoff: ArticleSessionCutoff,
    private val refresher: ArticleRefresh,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : AndroidViewModel(application) {
    private val _navigation = Channel<ListNavigation>(Channel.BUFFERED)

    /** Requests to open another list, or to go back to the sources. */
    val navigation: Flow<ListNavigation> = _navigation.receiveAsFlow()

    private val listSession = MutableStateFlow(ListSession(since = OffsetDateTime.now()))

    val listSwipeBottom = appPreferences.articleListOptions.swipeBottom.stateIn(viewModelScope)

    val afterReadAll = appPreferences.articleListOptions.afterReadAllBehavior.stateIn(viewModelScope)

    private val _searchQuery = MutableStateFlow("")

    val searchQuery: Flow<String> = _searchQuery

    private val _searchState = MutableStateFlow(SearchState.INACTIVE)

    val searchState: Flow<SearchState> = _searchState

    var isPullToRefreshing by mutableStateOf(false)
        private set

    val refreshInitialized: StateFlow<Boolean> = refresher.initialized

    val refreshSkipReason: StateFlow<RefreshSkipReason?> = refresher.skipReason

    val showUnauthorizedMessage: Flow<Boolean> =
        refresher.showUnauthorizedMessage.map { it == ArticleRefresh.UnauthorizedMessageState.SHOW }

    private var _scrollHighWaterMark by mutableIntStateOf(-1)

    val scrollHighWaterMark: Int
        get() = _scrollHighWaterMark

    val markReadOnScrollEnabled: Boolean
        get() = appPreferences.articleListOptions.markReadOnScroll.get()

    private val sources = AccountSources(
        account = account,
        status = flowOf(filter.status),
        scope = viewModelScope,
        computeDispatcher = computeDispatcher,
    )

    val allFeeds: Flow<List<Feed>> = sources.allFeeds

    val allFolders: Flow<List<Folder>> = sources.allFolders

    val allSavedSearches: Flow<List<SavedSearch>> = sources.allSavedSearches

    val savedSearches: Flow<List<SavedSearch>> = sources.savedSearches

    val currentFeed: Flow<Feed?> = allFeeds.map { feeds ->
        (filter as? ArticleFilter.Feeds)?.let { selected -> feeds.find { it.id == selected.feedID } }
    }

    val showOnboarding: Flow<Boolean> = allFeeds.map { it.isEmpty() && account.source == Source.LOCAL }

    val unreadCount: Flow<Long> = _searchQuery.flatMapLatest { query ->
        account.countUnread(filter = filter, query = query)
    }

    // This source's last place in the sidebar, tracked from init so "next" still works once its
    // count reaches zero and it drops out.
    private var sidebarItem: SidebarItem? = null

    val nextFilter: Flow<ArticleFilter?> = combine(listSwipeBottom, sources.sidebar) { swipe, sidebar ->
        if (swipe == ArticleListVerticalSwipe.DISABLED) {
            return@combine null
        }

        nextSource(sidebar)?.toFilter(filter.status)
    }.flowOn(computeDispatcher)

    private var articleListScope: CoroutineScope? = null

    private var articleListKey = listPagerKey(listSession.value, sortOrder())

    private val _articleList = MutableStateFlow(buildArticleList(articleListKey))

    val articleList: StateFlow<ArticleListPage> = _articleList

    // Search has its own pager so it can filter freely without disturbing the list above.
    val searchResults: Flow<PagingData<Article>> =
        combine(_searchQuery, listSession.flatMapLatest(::listPagerKeys)) { query, key ->
            key.copy(query = query)
        }.flatMapLatest { key ->
            if (key.query.isNullOrBlank()) flowOf(PagingData.empty()) else pagerFlow(key)
        }.cachedIn(viewModelScope)

    val canSaveArticleExternally = account.canSaveArticleExternally.stateIn(viewModelScope)

    val source = account.source

    init {
        // The reader's neighbors, widgets and the next launch follow the open list.
        if (appPreferences.filter.get() != filter) {
            appPreferences.filter.set(filter)
        }
        startListSession()
        refresher.start()

        viewModelScope.launch {
            listSession.flatMapLatest(::listPagerKeys).collect { key ->
                if (key != articleListKey) {
                    _articleList.value = buildArticleList(key)
                }
            }
        }

        // Something else changed the persisted filter (a folder renamed or removed), so follow it.
        viewModelScope.launch {
            appPreferences.filter.changes().collect { persisted ->
                if (persisted != filter) {
                    _navigation.send(ListNavigation.Open(persisted))
                }
            }
        }

        viewModelScope.launch {
            sources.sidebar.collect { sidebar ->
                sidebar.find { it.isSelected(filter) }?.let { sidebarItem = it }
            }
        }

        viewModelScope.launch {
            refresher.completed.collect {
                isPullToRefreshing = false
                startListSession()
                resetScrollHighWaterMark()
            }
        }
    }

    fun selectStatus(status: ArticleStatus) {
        if (status != filter.status) {
            open(filter.withStatus(status))
        }
    }

    fun requestNextFeed() {
        viewModelScope.launch {
            nextFilter.first()?.let(::open)
        }
    }

    fun refresh() {
        isPullToRefreshing = true
        startListSession()
        refresher.refresh(filter)
    }

    fun clearRefreshSkipReason() {
        refresher.clearSkipReason()
    }

    fun dismissUnauthorizedMessage() {
        refresher.dismissUnauthorizedMessage()
    }

    fun markAllRead(range: MarkRead = MarkRead.All) {
        viewModelScope.launchIO {
            val articleIDs = account.unreadArticleIDs(
                filter = filter,
                range = range,
                sortOrder = sortOrder(),
                query = _searchQuery.value,
                since = listSession.value.since,
            )

            account.markAllRead(articleIDs)

            if (range == MarkRead.All) {
                startListSession()
            }

            launchIO {
                notificationHelper.dismissNotifications(articleIDs)
            }

            if (range != MarkRead.All) {
                return@launchIO
            }

            when (afterReadAll.value) {
                AfterReadAllBehavior.OPEN_SOURCES -> _navigation.send(ListNavigation.Sources)
                AfterReadAllBehavior.OPEN_NEXT_FEED -> openNextFeedOnAllRead()
                AfterReadAllBehavior.NOTHING -> {}
            }
        }
    }

    fun updateScrollHighWaterMark(index: Int) {
        if (index > _scrollHighWaterMark) {
            CapyLog.debug(
                "scroll_high_water_mark:update",
                mapOf("previous" to _scrollHighWaterMark, "new" to index)
            )
            _scrollHighWaterMark = index
        }
    }

    fun clampScrollHighWaterMark(itemCount: Int) {
        val lastIndex = itemCount - 1

        if (_scrollHighWaterMark <= lastIndex) {
            return
        }

        CapyLog.debug(
            "scroll_high_water_mark:clamp",
            mapOf("previous" to _scrollHighWaterMark, "new" to lastIndex)
        )

        _scrollHighWaterMark = lastIndex
    }

    fun markReadOnScroll(articleID: String) {
        if (isPullToRefreshing) {
            CapyLog.debug("mark_read_on_scroll:skip", mapOf("reason" to "pull_to_refresh"))
            return
        }

        if (refresher.allState.value == AngleRefreshState.RUNNING) {
            CapyLog.debug("mark_read_on_scroll:skip", mapOf("reason" to "refresh_all_running"))
            return
        }

        val range = MarkRead.After(articleID)

        CapyLog.debug(
            "mark_read_on_scroll",
            mapOf(
                "articleID" to articleID,
                "range" to range.toString(),
                "sortOrder" to sortOrder().toString(),
                "highWaterMark" to _scrollHighWaterMark,
            )
        )

        viewModelScope.launchIO {
            val articleIDs = account.unreadArticleIDs(
                filter = filter,
                range = range,
                sortOrder = sortOrder(),
                query = _searchQuery.value,
                since = listSession.value.since,
            )

            CapyLog.debug("mark_read_on_scroll:marking", mapOf("count" to articleIDs.size))

            account.markAllRead(articleIDs)

            launchIO {
                notificationHelper.dismissNotifications(articleIDs)
            }
        }
    }

    fun startSearch() {
        _searchState.value = SearchState.ACTIVE
    }

    fun clearSearch() {
        _searchQuery.value = ""
        _searchState.value = SearchState.INACTIVE
    }

    fun updateSearch(query: String) {
        _searchQuery.value = query
    }

    fun addStarAsync(articleID: String) {
        viewModelScope.launchIO { account.addStar(articleID) }
    }

    fun removeStarAsync(articleID: String) {
        viewModelScope.launchIO { account.removeStar(articleID) }
    }

    fun markReadAsync(articleID: String) {
        viewModelScope.launchIO {
            account.markRead(articleID)
            notificationHelper.dismissNotifications(listOf(articleID))
        }
    }

    fun markUnreadAsync(articleID: String) {
        viewModelScope.launchIO { account.markUnread(articleID) }
    }

    fun saveArticleExternallyAsync(articleID: String, onComplete: (Result<Unit>) -> Unit) {
        viewModelScope.launchIO {
            val result = account.saveArticleExternally(articleID)
            withUIContext { onComplete(result) }
        }
    }

    fun saveForLater(url: String, onComplete: (Result<Unit>) -> Unit) {
        viewModelScope.launchIO {
            val result = account.createPage(url)
            withUIContext { onComplete(result) }
        }
    }

    fun getArticleLabels(articleID: String?): Flow<List<String>> {
        articleID ?: return emptyFlow()

        return account.getArticleSavedSearches(articleID)
    }

    fun addLabelAsync(articleID: String, savedSearchID: String) {
        viewModelScope.launchIO { account.addSavedSearch(articleID, savedSearchID) }
    }

    fun removeLabelAsync(articleID: String, savedSearchID: String) {
        viewModelScope.launchIO { account.removeSavedSearch(articleID, savedSearchID) }
    }

    suspend fun createLabel(articleID: String, name: String): Result<String> {
        return account.createSavedSearch(name).fold(
            onSuccess = { labelID ->
                account.addSavedSearch(articleID, labelID).fold(
                    onSuccess = { Result.success(labelID) },
                    onFailure = { Result.failure(it) }
                )
            },
            onFailure = { Result.failure(it) }
        )
    }

    private fun open(target: ArticleFilter) {
        viewModelScope.launch {
            _navigation.send(ListNavigation.Open(target))
        }
    }

    private suspend fun openNextFeedOnAllRead() {
        val next = nextSource(sources.sidebar.first())

        if (next != null) {
            _navigation.send(ListNavigation.Open(next.toFilter(filter.status)))
        } else {
            _navigation.send(ListNavigation.Sources)
        }
    }

    private fun nextSource(sidebar: List<SidebarItem>): SidebarItem? =
        AccountSources.nextAfter(current = filter, sidebar = sidebar, previous = sidebarItem)

    private fun resetScrollHighWaterMark() {
        CapyLog.debug("scroll_high_water_mark:reset", mapOf("previous" to _scrollHighWaterMark))
        _scrollHighWaterMark = -1
    }

    private fun startListSession() {
        val session = ListSession(since = OffsetDateTime.now().plusSeconds(1))
        listSession.value = session
        // Share the list's session cutoff so the reader's neighbor pinning matches the list exactly.
        articleCutoff.set(session.since)
    }

    private fun sortOrder(): SortOrder = appPreferences.articleListOptions.getSortOrder(filter).get()

    private fun listPagerKey(session: ListSession, sort: SortOrder) =
        ArticlePagerKey(filter = filter, query = null, since = session.since, sort = sort)

    private fun listPagerKeys(session: ListSession): Flow<ArticlePagerKey> =
        appPreferences.articleListOptions.getSortOrder(filter).changes().map { sort ->
            listPagerKey(session, sort)
        }

    private fun buildArticleList(key: ArticlePagerKey): ArticleListPage {
        articleListScope?.cancel()

        val parent = viewModelScope.coroutineContext
        val scope = CoroutineScope(parent + SupervisorJob(parent.job))
        articleListScope = scope
        articleListKey = key

        return ArticleListPage(
            filter = key.filter,
            sortOrder = key.sort,
            articles = pagerFlow(key).cachedIn(scope),
        )
    }

    private fun pagerFlow(key: ArticlePagerKey): Flow<PagingData<Article>> =
        account.buildArticlePager(
            filter = key.filter,
            query = key.query,
            sortOrder = key.sort,
            since = key.since,
        ).flow.flowOn(ioDispatcher)
}

sealed interface ListNavigation {
    data class Open(val filter: ArticleFilter) : ListNavigation

    data object Sources : ListNavigation
}

/** Reactive inputs that, when any changes, rebuild an article [PagingData] flow. */
private data class ArticlePagerKey(
    val filter: ArticleFilter,
    val query: String?,
    val since: OffsetDateTime,
    val sort: SortOrder,
)

class ArticleListPage(
    val filter: ArticleFilter,
    val sortOrder: SortOrder,
    val articles: Flow<PagingData<Article>>,
)

private data class ListSession(val since: OffsetDateTime)
