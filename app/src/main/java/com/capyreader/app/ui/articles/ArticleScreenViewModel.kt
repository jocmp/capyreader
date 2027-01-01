package com.capyreader.app.ui.articles

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import kotlinx.coroutines.flow.flowOf
import com.capyreader.app.R
import com.capyreader.app.common.isOnWifi
import com.capyreader.app.common.toast
import com.capyreader.app.notifications.NotificationHelper
import com.capyreader.app.notifications.SyncFailureNotifier
import com.capyreader.app.preferences.AfterReadAllBehavior
import com.capyreader.app.preferences.AppPreferences
import com.capyreader.app.preferences.ArticleListVerticalSwipe
import com.capyreader.app.sync.SendArticleStatusWorker
import com.capyreader.app.ui.articles.feeds.AngleRefreshState
import com.capyreader.app.ui.components.SearchState
import com.capyreader.app.ui.widget.WidgetUpdater
import com.jocmp.capy.Account
import com.jocmp.capy.Article
import com.jocmp.capy.ArticleFilter
import com.jocmp.capy.accounts.Source
import com.jocmp.capy.articles.SortOrder
import com.jocmp.capy.ArticleStatus
import com.jocmp.capy.ArticleStatus.UNREAD
import com.jocmp.capy.Feed
import com.jocmp.capy.EditFolderFormEntry
import com.jocmp.capy.Folder
import com.jocmp.capy.MarkRead
import com.jocmp.capy.SavedSearch
import com.jocmp.capy.articles.ArticleContent
import com.jocmp.capy.articles.SidebarItem
import com.jocmp.capy.common.UnauthorizedError
import com.jocmp.capy.common.launchIO
import com.jocmp.capy.common.launchUI
import com.jocmp.capy.common.withIOContext
import com.jocmp.capy.common.withUIContext
import com.jocmp.capy.countToday
import com.jocmp.capy.logging.CapyLog
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import java.time.OffsetDateTime
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

@OptIn(ExperimentalCoroutinesApi::class)
class ArticleScreenViewModel(
    initialFilter: ArticleFilter,
    private val account: Account,
    private val appPreferences: AppPreferences,
    private val application: Application,
    private val notificationHelper: NotificationHelper,
    private val syncFailureNotifier: SyncFailureNotifier,
    private val articleCutoff: ArticleSessionCutoff,
    private val listFollower: ListFollower,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val syncFlushInterval: Duration? = SYNC_FLUSH_INTERVAL,
) : AndroidViewModel(application) {
    private var refreshJob: Job? = null

    var refreshSkipReason by mutableStateOf<RefreshSkipReason?>(null)
        private set

    fun clearRefreshSkipReason() {
        refreshSkipReason = null
    }

    private val listSession = MutableStateFlow(
        ListSession(filter = initialFilter, since = OffsetDateTime.now())
    )

    private val _filter = MutableStateFlow(listSession.value.filter)

    val filter: StateFlow<ArticleFilter> = _filter

    val listSwipeBottom =
        appPreferences.articleListOptions.swipeBottom.stateIn(viewModelScope)

    private val _searchQuery = MutableStateFlow("")

    private val _searchState = MutableStateFlow(SearchState.INACTIVE)

    private val _refreshAllState = MutableStateFlow(AngleRefreshState.STOPPED)

    val refreshAllState: Flow<AngleRefreshState>
        get() = _refreshAllState

    var refreshingAll by mutableStateOf(false)
        private set

    var isPullToRefreshing by mutableStateOf(false)
        private set

    var refreshInitialized by mutableStateOf(false)
        private set

    private var _scrollHighWaterMark by mutableIntStateOf(-1)

    val scrollHighWaterMark: Int
        get() = _scrollHighWaterMark

    val markReadOnScrollEnabled: Boolean
        get() = appPreferences.articleListOptions.markReadOnScroll.get()

    private var _showUnauthorizedMessage by mutableStateOf(UnauthorizedMessageState.HIDE)

    val afterReadAll =
        appPreferences.articleListOptions.afterReadAllBehavior.stateIn(viewModelScope)

    private val _counts = filter.flatMapLatest { latestFilter ->
        account.countAll(latestFilter.status)
    }.shareInViewModel()

    private val _savedSearchCounts = filter.flatMapLatest { latestFilter ->
        account.countAllBySavedSearch(latestFilter.status)
    }.shareInViewModel()

    private val taggedFeeds = account.taggedFeeds.shareInViewModel()

    private val accountFeeds = account.feeds.shareInViewModel()

    private val accountFolders = account.folders.shareInViewModel()

    private val accountSavedSearches = account.savedSearches.shareInViewModel()

    // The list pager is filter-only: it must stay in lockstep with the reader's neighbor query
    // (which keys off the route's filter), so search no longer participates here.
    private var articleListScope: CoroutineScope? = null

    private var articleListKey = listPagerKey(listSession.value, sortOrder(listSession.value.filter))

    private val _articleList = MutableStateFlow(buildArticleList(articleListKey))

    val articleList: StateFlow<ArticleListPage> = _articleList

    // Search has its own pager so it can filter freely without disturbing the list above.
    val searchResults: Flow<PagingData<Article>> =
        combine(_searchQuery, listSession.flatMapLatest(::listPagerKeys)) { query, key ->
            key.copy(query = query)
        }.flatMapLatest { key ->
            if (key.query.isNullOrBlank()) flowOf(PagingData.empty()) else pagerFlow(key)
        }.cachedIn(viewModelScope)

    private fun listPagerKey(session: ListSession, sort: SortOrder) =
        ArticlePagerKey(filter = session.filter, query = null, since = session.since, sort = sort)

    private fun listPagerKeys(session: ListSession): Flow<ArticlePagerKey> =
        appPreferences.articleListOptions.sortOrderChanges(session.filter).map { sort ->
            listPagerKey(session, sort)
        }

    private fun sortOrder(filter: ArticleFilter) =
        appPreferences.articleListOptions.getSortOrder(filter).get()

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
            feedsWithMore = feedsWithMore(key, scope),
        )
    }

    private fun feedsWithMore(key: ArticlePagerKey, scope: CoroutineScope): StateFlow<Set<String>> {
        if (key.sort != SortOrder.CURATED || !key.filter.canCurate) {
            return MutableStateFlow(emptySet())
        }

        return account.curatedFeedsWithMore(filter = key.filter, since = key.since)
            .flowOn(ioDispatcher)
            .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptySet())
    }

    private fun pagerFlow(key: ArticlePagerKey): Flow<PagingData<Article>> =
        account.buildArticlePager(
            filter = key.filter,
            query = key.query,
            sortOrder = key.sort,
            since = key.since,
        ).flow.flowOn(ioDispatcher)

    val folders: Flow<List<Folder>> = combine(
        accountFolders,
        _counts,
        filter,
    ) { folders, latestCounts, filter ->
        folders.map { copyFolderCounts(it, latestCounts, filter) }
            .withPositiveCount(filter.status)
    }.shareInViewModel()

    val savedSearches: Flow<List<SavedSearch>> = combine(
        accountSavedSearches,
        _savedSearchCounts,
        filter,
    ) { searches, latestCounts, filter ->
        searches.map { copySavedSearchCounts(it, latestCounts) }
            .withPositiveCount(filter.status)
    }.shareInViewModel()

    val allFeeds: Flow<List<Feed>> = taggedFeeds

    val showOnboarding = allFeeds.map { it.isEmpty() && account.source == Source.LOCAL }

    val allSavedSearches: Flow<List<SavedSearch>> = accountSavedSearches

    val topLevelFeeds = combine(
        accountFeeds,
        _counts,
        filter,
    ) { feeds, latestCounts, filter ->
        feeds.filter { !it.isReadLater }
            .map { copyFeedCounts(it, latestCounts) }
            .withPositiveCount(filter.status)
    }.shareInViewModel()

    val readLaterFeed: Flow<Feed?> = combine(
        accountFeeds,
        _counts,
    ) { feeds, latestCounts ->
        feeds.find { it.isReadLater }
            ?.let { copyFeedCounts(it, latestCounts) }
    }.shareInViewModel()

    val currentFeed: Flow<Feed?> = combine(allFeeds, filter) { feeds, filter ->
        if (filter is ArticleFilter.Feeds) {
            feeds.find { it.id == filter.feedID }
        } else {
            null
        }
    }

    private val sidebar: Flow<List<SidebarItem>> = combine(
        readLaterFeed,
        savedSearches,
        folders,
        topLevelFeeds,
        filter,
    ) { readLater, searches, folders, feeds, filter ->
        SidebarItem.buildList(
            status = filter.status,
            readLaterFeed = readLater,
            savedSearches = searches,
            folders = folders,
            feeds = feeds,
        )
    }.flowOn(computeDispatcher)

    private val _sidebarItem = MutableStateFlow<SidebarItem?>(null)

    private val sidebarListener: Flow<SidebarItem?> =
        combine(
            listSwipeBottom,
            sidebar,
            filter,
        ) { swipeBottom, sidebar, filter ->
            if (swipeBottom == ArticleListVerticalSwipe.DISABLED) {
                return@combine null
            }

            val found = sidebar.find { it.isSelected(filter) }
            if (found != null) return@combine found

            val stale = _sidebarItem.value?.takeIf { it.isSelected(filter) }
                ?: return@combine null

            SidebarItem(
                toFilter = stale.toFilter,
                isSelected = stale.isSelected,
                next = findFreshItem(stale, sidebar, filter.status),
            )
        }

    private fun findFreshItem(
        stale: SidebarItem,
        sidebar: List<SidebarItem>,
        status: ArticleStatus,
    ): SidebarItem? {
        var search: SidebarItem? = stale.next

        while (search != null) {
            val searchFilter = search.toFilter(status)
            val match = sidebar.find { it.isSelected(searchFilter) }
            if (match != null) {
                return match
            }
            search = search.next
        }

        return null
    }

    val statusCount: Flow<Long> = filter.flatMapLatest { latestFilter ->
        account.countAllByStatus(countableStatus(latestFilter))
    }

    val todayCount: Flow<Long> = _counts.combine(filter) { _, filter ->
        account.countToday(countableStatus(filter))
    }

    val unreadCount: Flow<Long> = combine(
        filter,
        _searchQuery,
    ) { filter, query ->
        account.countUnread(filter = filter, query = query)
    }.flatMapLatest {
        it
    }


    val showUnauthorizedMessage: Boolean
        get() = _showUnauthorizedMessage == UnauthorizedMessageState.SHOW

    val searchQuery: Flow<String>
        get() = _searchQuery

    val searchState: Flow<SearchState>
        get() = _searchState

    val nextFilter: Flow<SidebarItem?> = _sidebarItem.map { it?.next }

    init {
        viewModelScope.launch {
            listSession.flatMapLatest(::listPagerKeys).collect { key ->
                if (key != articleListKey) {
                    _articleList.value = buildArticleList(key)
                }
            }
        }

        viewModelScope.launch {
            sidebarListener.collect {
                _sidebarItem.value = it
            }
        }

        if (syncFlushInterval != null) {
            viewModelScope.launch {
                while (true) {
                    delay(syncFlushInterval)
                    withIOContext { account.sendArticleStatus() }
                }
            }
        }

        val skipInitialRefresh = account.preferences.lastRefreshedAt.get() > 0

        if (skipInitialRefresh) {
            refreshInitialized = true
        } else {
            refreshAll()
        }
    }

    /** Follows the route, which owns the filter. */
    fun showFilter(filter: ArticleFilter) {
        if (filter != latestFilter) {
            clearSearch()
            applyFilter(filter)
        }
    }

    fun updateSortOrder(sortOrder: SortOrder) {
        // Ahead of the change, which has an open reader look up its neighbors again.
        if (sortOrder == SortOrder.CURATED) {
            articleCutoff.set(listSession.value.since)
        }

        appPreferences.articleListOptions.getSortOrder(latestFilter).set(sortOrder)
    }

    /**
     * Pages the reader through the curated list as it stands. Closing the reader ends its session,
     * and a new one would move a feed's next posts up in place of the ones already read.
     */
    fun shareCuratedSession() {
        val session = listSession.value

        if (session.filter.canCurate && sortOrder(session.filter) == SortOrder.CURATED) {
            articleCutoff.set(session.since)
        }
    }

    /** The filter for a feed, in its folder if it has one, or null when a sync has removed it. */
    suspend fun feedFilter(
        feedID: String,
        folderTitle: String? = null,
    ): ArticleFilter? = withIOContext {
        account.findFeed(feedID)?.let { feed ->
            ArticleFilter.Feeds(
                feedID = feed.id,
                folderTitle = folderTitle ?: findFolderTitle(feed.id),
                feedStatus = currentStatus,
            )
        }
    }

    private suspend fun findFolderTitle(feedID: String): String? {
        return account.taggedFeeds.first()
            .find { it.id == feedID && it.folderName.isNotBlank() }
            ?.folderName
    }

    /** The filter for a saved search, or null when a sync has removed it. */
    suspend fun savedSearchFilter(savedSearchID: String): ArticleFilter? = withIOContext {
        account.findSavedSearch(savedSearchID)?.let { savedSearch ->
            ArticleFilter.SavedSearches(savedSearch.id, savedSearchStatus = currentStatus)
        }
    }

    /** The filter for a folder, or for all articles when a sync has removed it. */
    suspend fun folderFilter(title: String): ArticleFilter = withIOContext {
        if (account.findFolder(title) == null) {
            ArticleFilter.Articles(articleStatus = currentStatus)
        } else {
            ArticleFilter.Folders(folderTitle = title, folderStatus = currentStatus)
        }
    }

    fun markAllRead(
        onArticlesCleared: () -> Unit = {},
        onOpenNext: (filter: ArticleFilter) -> Unit = {},
        range: MarkRead = MarkRead.All,
        filter: ArticleFilter = latestFilter,
        query: String? = _searchQuery.value,
    ) {
        viewModelScope.launchIO {
            val articleIDs = account.unreadArticleIDs(
                filter = filter,
                range = range,
                sortOrder = sortOrder(filter),
                query = query,
                since = listSession.value.since,
            )

            val clearsList = range == MarkRead.All && filter == latestFilter

            if (clearsList || range != MarkRead.All) {
                account.markAllRead(articleIDs)
            } else {
                account.markAllRead(
                    articleIDs,
                    lastReadAt = listSession.value.hiddenReadAt.toZonedDateTime(),
                )
            }

            sendStatusBacklog()

            if (clearsList) {
                startListSession(latestFilter)
            }

            launchIO {
                notificationHelper.dismissNotifications(articleIDs)
            }

            if (range != MarkRead.All) {
                return@launchIO
            }

            if (afterReadAll.value == AfterReadAllBehavior.OPEN_DRAWER) {
                onArticlesCleared()
            } else if (afterReadAll.value == AfterReadAllBehavior.OPEN_NEXT_FEED) {
                openNextFeedOnAllRead(onArticlesCleared, onOpenNext)
            }
        }
    }

    val canSaveArticleExternally = account.canSaveArticleExternally.stateIn(viewModelScope)

    fun saveArticleExternallyAsync(articleID: String, onComplete: (Result<Unit>) -> Unit) {
        viewModelScope.launchIO {
            val result = account.saveArticleExternally(articleID)
            withUIContext { onComplete(result) }
        }
    }

    fun deletePage(articleID: String) {
        viewModelScope.launchIO {
            account.deletePage(articleID)
        }
    }

    fun saveForLater(url: String, onComplete: (Result<Unit>) -> Unit) {
        viewModelScope.launchIO {
            val result = account.createPage(url)
            withUIContext { onComplete(result) }
        }
    }

    fun removeFeed(
        feedID: String,
        completion: (result: Result<Unit>) -> Unit,
    ) {
        viewModelScope.launchIO {
            val result = account.removeFeed(feedID = feedID)
            withUIContext { completion(result) }
        }
    }

    fun renameFolder(
        form: EditFolderFormEntry,
        completion: (result: Result<Folder>) -> Unit,
    ) {
        viewModelScope.launchIO {
            val result = listFollower.renameFolder(form)
            withUIContext { completion(result) }
        }
    }

    fun removeFolder(
        folderTitle: String,
        completion: (result: Result<Unit>) -> Unit
    ) {
        viewModelScope.launchIO {
            val result = account.removeFolder(folderTitle)
            withUIContext { completion(result) }
        }
    }

    private fun refreshFilter(
        filter: ArticleFilter,
        onComplete: () -> Unit,
    ) {
        refreshJob?.cancel()

        refreshJob = viewModelScope.launch(ioDispatcher) {
            if (appPreferences.refreshOnWiFiOnly.get() && !application.isOnWifi()) {
                CapyLog.info("refresh_skipped_mobile", mapOf("type" to "foreground"))
                refreshSkipReason = RefreshSkipReason.Mobile
                onComplete()
                return@launch
            }

            account.refresh(filter).onSuccess {
                syncFailureNotifier.clear()
            }.onFailure { throwable ->
                if (throwable is UnauthorizedError && _showUnauthorizedMessage == UnauthorizedMessageState.HIDE) {
                    _showUnauthorizedMessage = UnauthorizedMessageState.SHOW
                }
            }

            launchIO {
                WidgetUpdater.update(context)
            }

            onComplete()
        }
    }

    fun refresh(filter: ArticleFilter, onComplete: () -> Unit = {}) {
        isPullToRefreshing = true
        updateArticlesSince()

        refreshFilter(filter) {
            updateArticlesSince()
            isPullToRefreshing = false
            resetScrollHighWaterMark()
            onComplete()
        }
    }

    fun refreshAll(onComplete: () -> Unit = {}) {
        if (_refreshAllState.value == AngleRefreshState.RUNNING) {
            return
        }

        _refreshAllState.value = AngleRefreshState.RUNNING
        refreshingAll = true

        refresh(ArticleFilter.default()) {
            _refreshAllState.value = AngleRefreshState.SETTLING
            refreshInitialized = true
            resetScrollHighWaterMark()
            onComplete()

            refreshJob?.invokeOnCompletion {
                refreshingAll = false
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

    fun resetScrollHighWaterMark() {
        CapyLog.debug(
            "scroll_high_water_mark:reset",
            mapOf("previous" to _scrollHighWaterMark)
        )
        _scrollHighWaterMark = -1
    }

    fun markReadOnScroll(articleID: String) {
        if (isPullToRefreshing) {
            CapyLog.debug("mark_read_on_scroll:skip", mapOf("reason" to "pull_to_refresh"))
            return
        }

        if (_refreshAllState.value == AngleRefreshState.RUNNING) {
            CapyLog.debug("mark_read_on_scroll:skip", mapOf("reason" to "refresh_all_running"))
            return
        }

        val range = MarkRead.After(articleID)

        CapyLog.debug(
            "mark_read_on_scroll",
            mapOf(
                "articleID" to articleID,
                "range" to range.toString(),
                "sortOrder" to sortOrder(latestFilter).toString(),
                "highWaterMark" to _scrollHighWaterMark,
            )
        )

        viewModelScope.launchIO {
            val articleIDs = account.unreadArticleIDs(
                filter = latestFilter,
                range = range,
                sortOrder = sortOrder(latestFilter),
                query = _searchQuery.value,
                since = listSession.value.since,
            )

            CapyLog.debug(
                "mark_read_on_scroll:marking",
                mapOf("count" to articleIDs.size)
            )

            account.markAllRead(articleIDs)

            sendStatusBacklog()

            launchIO {
                notificationHelper.dismissNotifications(articleIDs)
            }
        }
    }

    fun dismissUnauthorizedMessage() {
        _showUnauthorizedMessage = UnauthorizedMessageState.LATER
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
        addStar(articleID)
    }

    fun removeStarAsync(articleID: String) = viewModelScope.launchIO {
        removeStar(articleID)
    }

    fun markReadAsync(articleID: String) = viewModelScope.launchIO {
        markRead(articleID)
    }

    fun markUnreadAsync(articleID: String) = viewModelScope.launchIO {
        markUnread(articleID)
    }

    private suspend fun sendStatusBacklog() {
        if (account.pendingStatusCount() > STATUS_BACKLOG_LIMIT) {
            SendArticleStatusWorker.enqueue(application)
        }
    }

    private fun addStar(articleID: String) {
        viewModelScope.launchIO {
            account.addStar(articleID)
        }
    }

    private suspend fun removeStar(articleID: String) {
        account.removeStar(articleID)
    }

    private suspend fun markRead(articleID: String) {
        account.markRead(articleID)
        notificationHelper.dismissNotifications(listOf(articleID))
    }

    private suspend fun markUnread(articleID: String) {
        account.markUnread(articleID)
    }

    private fun applyFilter(filter: ArticleFilter) {
        _filter.value = filter

        resetScrollHighWaterMark()

        startListSession(filter)
    }

    private fun updateArticlesSince() {
        startListSession(latestFilter)
    }

    private fun startListSession(filter: ArticleFilter) {
        val session = ListSession(filter = filter, since = OffsetDateTime.now().plusSeconds(1))
        listSession.value = session
        // Share the list's session cutoff so the reader's neighbor pinning matches the list exactly.
        articleCutoff.set(session.since)
    }

    private fun copyFolderCounts(
        folder: Folder,
        counts: Map<String, Long>,
        filter: ArticleFilter
    ): Folder {
        val folderFeeds = folder.feeds.map { copyFeedCounts(it, counts) }

        return folder.copy(
            feeds = folderFeeds.withPositiveCount(filter.status).toMutableList(),
            count = folderFeeds.sumOf { it.count }
        )
    }

    private fun <T> Flow<T>.shareInViewModel(): Flow<T> =
        flowOn(computeDispatcher).shareIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000, replayExpirationMillis = 0),
            replay = 1,
        )

    private fun copyFeedCounts(feed: Feed, counts: Map<String, Long>): Feed {
        return feed.copy(count = counts.getOrDefault(feed.id, 0))
    }

    private fun copySavedSearchCounts(
        savedSearch: SavedSearch,
        counts: Map<String, Long>
    ): SavedSearch {
        return savedSearch.copy(count = counts.getOrDefault(savedSearch.id, 0))
    }

    private suspend fun openNextFeedOnAllRead(
        onArticlesCleared: () -> Unit,
        onOpenNext: (filter: ArticleFilter) -> Unit,
    ) {
        val current = _sidebarItem.value
        val next = sidebar.first()

        val nextItem = current?.let { stale ->
            val matched = next.find { it.isSelected(stale.toFilter(latestFilter.status)) }
            matched?.next ?: findFreshItem(stale, next, latestFilter.status)
        }

        if (nextItem != null) {
            withUIContext { onOpenNext(nextItem.toFilter(currentStatus)) }
        } else {
            if (latestFilter.status == UNREAD) {
                withUIContext { onOpenNext(ArticleFilter.Articles(articleStatus = UNREAD)) }
            }
            onArticlesCleared()
        }
    }

    fun expandFolder(folderName: String, expanded: Boolean) {
        viewModelScope.launchIO {
            account.expandFolder(folderName, expanded = expanded)
        }
    }

    fun updateOpenInBrowser(feedID: String, enabled: Boolean) {
        viewModelScope.launchIO {
            account.updateOpenInBrowser(feedID, enabled = enabled)
            WidgetUpdater.update(context = application.applicationContext)
        }
    }

    fun toggleFeedUnreadBadge(feedID: String, enabled: Boolean) {
        viewModelScope.launchIO {
            account.toggleFeedUnreadBadge(feedID, enabled)
        }
    }

    fun toggleSavedSearchUnreadBadge(id: String, enabled: Boolean) {
        viewModelScope.launchIO {
            account.toggleSavedSearchUnreadBadge(id, enabled)
        }
    }

    fun reloadFavicon(feedID: String) {
        viewModelScope.launchIO {
            account.reloadFavicon(feedID)
        }
    }

    private val latestFilter: ArticleFilter get() = filter.value
    private val currentStatus: ArticleStatus
        get() = latestFilter.status

    private val context: Context
        get() = application.applicationContext

    val source = account.source

    fun getArticleLabels(articleID: String?): Flow<List<String>> {
        articleID ?: return emptyFlow()

        return account.getArticleSavedSearches(articleID)
    }

    fun addLabelAsync(articleID: String, savedSearchID: String) {
        viewModelScope.launchIO {
            account.addSavedSearch(articleID, savedSearchID)
        }
    }

    fun removeLabelAsync(articleID: String, savedSearchID: String) {
        viewModelScope.launchIO {
            account.removeSavedSearch(articleID, savedSearchID)
        }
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

    enum class UnauthorizedMessageState {
        HIDE,
        SHOW,
        LATER,
    }

    companion object {
        val SYNC_FLUSH_INTERVAL = 2.minutes

        const val STATUS_BACKLOG_LIMIT = 100
    }
}

fun Context.showFullContentErrorToast(throwable: Throwable) {
    val message = when (throwable) {
        is ArticleContent.HttpError if throwable.code == 403 ->
            R.string.full_content_error_forbidden

        is ArticleContent.MissingBodyError -> R.string.full_content_error_missing_response
        else -> R.string.full_content_error_generic
    }

    toast(message)
}

fun countableStatus(filter: ArticleFilter): ArticleStatus {
    return when (filter.status) {
        ArticleStatus.STARRED -> ArticleStatus.STARRED
        else -> UNREAD
    }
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
    /** Feeds with unread posts that a curated list leaves out. */
    val feedsWithMore: StateFlow<Set<String>>,
)

private data class ListSession(
    val filter: ArticleFilter,
    val since: OffsetDateTime,
) {
    // [since] is a second ahead of the session's start; two seconds back also clears the
    // reader's cutoff.
    val hiddenReadAt: OffsetDateTime
        get() = since.minusSeconds(2)
}
