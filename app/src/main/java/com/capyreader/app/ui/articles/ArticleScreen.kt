package com.capyreader.app.ui.articles

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.TopAppBarDefaults.pinnedScrollBehavior
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import com.capyreader.app.R
import com.capyreader.app.common.Saver
import com.capyreader.app.common.asState
import com.capyreader.app.preferences.AfterReadAllBehavior
import com.capyreader.app.preferences.AppPreferences
import com.capyreader.app.preferences.ArticleListVerticalSwipe
import com.capyreader.app.ui.LocalAppDrawer
import com.capyreader.app.ui.LocalBadgeStyle
import com.capyreader.app.ui.LocalConnectivity
import com.capyreader.app.ui.LocalLinkOpener
import com.capyreader.app.ui.LocalMarkAllReadButtonPosition
import com.capyreader.app.ui.LocalTimeFormats
import com.capyreader.app.ui.LocalUnreadCount
import com.capyreader.app.ui.articles.audio.AudioMiniPlayer
import com.capyreader.app.ui.articles.audio.AudioPlayerController
import com.capyreader.app.ui.articles.feeds.AngleRefreshState
import com.capyreader.app.ui.articles.feeds.FeedActions
import com.capyreader.app.ui.articles.feeds.FeedList
import com.capyreader.app.ui.articles.feeds.FolderActions
import com.capyreader.app.ui.articles.feeds.LocalFeedActions
import com.capyreader.app.ui.articles.feeds.LocalFolderActions
import com.capyreader.app.ui.articles.feeds.LocalSavedSearchActions
import com.capyreader.app.ui.articles.feeds.SavedSearchActions
import com.capyreader.app.ui.articles.list.ArticleListTopBar
import com.capyreader.app.ui.articles.list.EmptyOnboardingView
import com.capyreader.app.ui.articles.list.LabelBottomSheet
import com.capyreader.app.ui.articles.list.LocalMarkAllRead
import com.capyreader.app.ui.articles.list.MarkAllReadDialog
import com.capyreader.app.ui.articles.list.ResetScrollBehaviorEffect
import com.capyreader.app.ui.articles.list.SearchView
import com.capyreader.app.ui.articles.list.SwipeUpActionBox
import com.capyreader.app.ui.collectChangesWithCurrent
import com.capyreader.app.ui.collectChangesWithDefault
import com.capyreader.app.ui.components.ArticleSearch
import com.capyreader.app.ui.components.LocalSnackbarHost
import com.capyreader.app.ui.components.SearchState
import com.capyreader.app.ui.provideLinkOpener
import com.capyreader.app.ui.rememberDisplayTimeFormats
import com.capyreader.app.ui.rememberLazyListState
import com.capyreader.app.ui.rememberLocalConnectivity
import com.jocmp.capy.Article
import com.jocmp.capy.ArticleFilter
import com.jocmp.capy.ArticleStatus
import com.jocmp.capy.Feed
import com.jocmp.capy.Folder
import com.jocmp.capy.MarkRead
import com.jocmp.capy.SavedSearch
import com.jocmp.capy.articles.SortOrder
import com.jocmp.capy.common.launchUI
import com.jocmp.capy.logging.CapyLog
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import org.koin.core.parameter.parametersOf

@OptIn(ExperimentalMaterial3AdaptiveApi::class, ExperimentalMaterial3Api::class, FlowPreview::class)
@Composable
fun ArticleScreen(
    routeFilter: ArticleFilter,
    onSelectFilter: (filter: ArticleFilter) -> Unit,
    onSelectArticle: (articleID: String, searchQuery: String?) -> Unit,
    onNavigateToSettings: () -> Unit,
    onCloseArticle: () -> Unit = {},
    viewModel: ArticleScreenViewModel = koinViewModel { parametersOf(routeFilter) },
    appPreferences: AppPreferences = koinInject(),
    selectedArticleID: String? = null,
) {
    LaunchedEffect(viewModel, routeFilter) {
        viewModel.showFilter(routeFilter)
    }

    val currentFeed by viewModel.currentFeed.collectAsStateWithLifecycle(initialValue = null)
    val feeds by viewModel.topLevelFeeds.collectAsStateWithLifecycle(initialValue = emptyList())
    val readLaterFeed by viewModel.readLaterFeed.collectAsStateWithLifecycle(initialValue = null)
    val allFeeds by viewModel.allFeeds.collectAsStateWithLifecycle(initialValue = emptyList())
    val folders by viewModel.folders.collectAsStateWithLifecycle(initialValue = emptyList())
    val savedSearches by viewModel.savedSearches.collectAsStateWithLifecycle(initialValue = emptyList())
    val allSavedSearches by viewModel.allSavedSearches.collectAsStateWithLifecycle(initialValue = emptyList())
    val statusCount by viewModel.statusCount.collectAsStateWithLifecycle(initialValue = 0)
    val todayCount by viewModel.todayCount.collectAsStateWithLifecycle(initialValue = 0)
    val unreadCount by viewModel.unreadCount.collectAsStateWithLifecycle(initialValue = 0L)
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle("")
    val searchState by viewModel.searchState.collectAsStateWithLifecycle(SearchState.INACTIVE)
    val nextFilter by viewModel.nextFilter.collectAsStateWithLifecycle(initialValue = null)
    val swipeBottom by viewModel.listSwipeBottom.collectAsStateWithLifecycle()
    val afterReadAll by viewModel.afterReadAll.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    val canSwipeBottom = when (swipeBottom) {
        ArticleListVerticalSwipe.DISABLED -> false
        ArticleListVerticalSwipe.NEXT_FEED -> nextFilter != null
        ArticleListVerticalSwipe.MARK_ALL_READ -> true
    }
    val context = LocalContext.current

    val articleActions = rememberArticleActions(viewModel)
    val folderActions = rememberFolderActions(viewModel)
    val feedActions = rememberFeedActions(viewModel)
    val savedSearchActions = rememberSavedSearchActions(viewModel)
    val labelsActions = rememberLabelsActions(viewModel, allSavedSearches)
    val connectivity = rememberLocalConnectivity()
    // The drawer is hosted at the window level (see App / LocalAppDrawer) so its scrim covers both
    // panes; this entry only publishes its content and drives open/close. Fall back to a local
    // state when there's no host (previews).
    val appDrawer = LocalAppDrawer.current
    val drawerState = appDrawer?.state ?: rememberDrawerState(DrawerValue.Closed)
    val showOnboarding by viewModel.showOnboarding.collectAsState(false)
    val badgeStyle by appPreferences.badgeStyle.collectChangesWithDefault()

    val articleList by viewModel.articleList.collectAsStateWithLifecycle()
    val presentedArticles = rememberPresentedArticles(articleList)
    val articles = presentedArticles.items
    val feedsWithMore by articleList.feedsWithMore.collectAsStateWithLifecycle()
    val searchResults = viewModel.searchResults.collectAsLazyPagingItems()

    val onMarkAllRead = { range: MarkRead ->
        viewModel.markAllRead(
            onArticlesCleared = {
                scope.launchUI {
                    drawerState.open()
                }
            },
            onOpenNext = onSelectFilter,
            range = range,
        )
    }

    val search = ArticleSearch(
        query = searchQuery,
        start = { viewModel.startSearch() },
        clear = { viewModel.clearSearch() },
        update = viewModel::updateSearch,
        state = searchState,
    )

    val snackbarHostState = remember { SnackbarHostState() }

    val confirmMarkAllReadEnabled by appPreferences.articleListOptions.confirmMarkAllRead.asState()
    val markAllReadButtonPosition by appPreferences.articleListOptions.markReadButtonPosition.asState()
    var isMarkAllReadDialogOpen by remember { mutableStateOf(false) }

    CompositionLocalProvider(
        LocalArticleActions provides articleActions,
        LocalFolderActions provides folderActions,
        LocalFeedActions provides feedActions,
        LocalSavedSearchActions provides savedSearchActions,
        LocalLabelsActions provides labelsActions,
        LocalConnectivity provides connectivity,
        LocalLinkOpener provides provideLinkOpener(context),
        LocalMarkAllReadButtonPosition provides markAllReadButtonPosition,
        LocalBadgeStyle provides badgeStyle,
        LocalUnreadCount provides unreadCount,
        LocalSnackbarHost provides snackbarHostState,
        LocalTimeFormats provides rememberDisplayTimeFormats(),
    ) {
        val openNextFeedOnReadAll = afterReadAll == AfterReadAllBehavior.OPEN_NEXT_FEED

        val refreshAllState by viewModel.refreshAllState.collectAsStateWithLifecycle(
            initialValue = AngleRefreshState.STOPPED
        )
        val isRefreshInitialized = viewModel.refreshInitialized

        val (isUpdatePasswordDialogOpen, setUpdatePasswordDialogOpen) = rememberSaveable {
            mutableStateOf(false)
        }
        val coroutineScope = rememberCoroutineScope()
        val isPullToRefreshing = viewModel.isPullToRefreshing
        val addFeedSuccessMessage = stringResource(R.string.add_feed_success)
        val scrollBehavior = pinnedScrollBehavior()
        val audioController: AudioPlayerController = koinInject()
        val audioEnclosure by audioController.currentAudio.collectAsState()
        val audioPlayer by audioController.player.collectAsState()
        val focusManager = LocalFocusManager.current
        val openUpdatePasswordDialog = {
            viewModel.dismissUnauthorizedMessage()
            setUpdatePasswordDialogOpen(true)
        }
        val listState = articles.rememberLazyListState()

        ResetScrollBehaviorEffect(
            listState = listState,
            scrollBehavior = scrollBehavior
        )

        val scrollToTop = {
            coroutineScope.launch {
                listState.scrollToItem(0)
            }
        }

        ScrollToSelectedArticleEffect(
            selectedArticleKey = selectedArticleID,
            articles = articles,
            sortOrder = presentedArticles.sortOrder,
            listState = listState,
        )

        val newArticles = rememberNewArticlesIndicator(
            articles = presentedArticles,
            listState = listState,
            enabled = !viewModel.markReadOnScrollEnabled,
        )

        val (scrolledFilter, setScrolledFilter) = rememberSaveable(
            saver = ArticleFilter.Saver
        ) { mutableStateOf(null) }

        val (scrolledSortOrder, setScrolledSortOrder) = rememberSaveable {
            mutableStateOf<SortOrder?>(null)
        }

        val presentedFilter = presentedArticles.filter
        val presentedSortOrder = presentedArticles.sortOrder

        if (presentedFilter != scrolledFilter || presentedSortOrder != scrolledSortOrder) {
            SideEffect {
                listState.requestScrollToItem(0)
                viewModel.resetScrollHighWaterMark()
                setScrolledFilter(presentedFilter)
                setScrolledSortOrder(presentedSortOrder)
            }
        }

        LaunchedEffect(viewModel.refreshSkipReason) {
            val reason = viewModel.refreshSkipReason ?: return@LaunchedEffect
            val message = when (reason) {
                RefreshSkipReason.Mobile -> context.getString(R.string.refresh_skipped_mobile)
            }
            snackbarHostState.showSnackbar(
                message = message,
                withDismissAction = true,
                duration = SnackbarDuration.Short,
            )
            viewModel.clearRefreshSkipReason()
        }

        MarkReadOnScrollEffect(
            listState = listState,
            articles = articles,
            active = !search.isActive,
            reorders = presentedSortOrder == SortOrder.CURATED,
            scrollHighWaterMark = viewModel.scrollHighWaterMark,
            updateScrollHighWaterMark = viewModel::updateScrollHighWaterMark,
            clampScrollHighWaterMark = viewModel::clampScrollHighWaterMark,
            markReadOnScroll = viewModel::markReadOnScroll,
        )

        suspend fun openNextStatus(action: suspend () -> Unit) {
            scope.launchUI { action() }
        }

        fun markAllRead(range: MarkRead) {
            if (range == MarkRead.All && confirmMarkAllReadEnabled) {
                isMarkAllReadDialogOpen = true
                return
            }

            val animateMarkRead = openNextFeedOnReadAll &&
                    nextFilter != null &&
                    canOpenNextFeed(filter, range)

            if (animateMarkRead) {
                coroutineScope.launchUI {
                    openNextStatus {
                        onMarkAllRead(range)
                    }
                }
            } else {
                onMarkAllRead(range)
            }
        }

        fun onSwipeUp() {
            when (swipeBottom) {
                ArticleListVerticalSwipe.NEXT_FEED -> {
                    coroutineScope.launchUI {
                        openNextStatus {
                            nextFilter?.let { onSelectFilter(it.toFilter(filter.status)) }
                        }
                    }
                }

                ArticleListVerticalSwipe.MARK_ALL_READ -> {
                    markAllRead(MarkRead.All)
                }

                ArticleListVerticalSwipe.DISABLED -> {}
            }
        }

        fun refreshAll() {
            viewModel.refreshAll()
        }

        fun refreshFeeds() {
            viewModel.refresh(filter)
        }

        fun openNextList(action: suspend () -> Unit) {
            coroutineScope.launchUI {
                drawerState.close()
                openNextStatus(action)
            }
        }

        val toggleDrawer = {
            coroutineScope.launch {
                if (drawerState.isOpen) {
                    drawerState.close()
                } else {
                    drawerState.open()
                }
            }
        }

        fun closeDrawer() {
            coroutineScope.launchUI {
                drawerState.close()
            }
        }

        fun openDrawer() {
            coroutineScope.launchUI {
                drawerState.open()
            }
        }

        val showSnackbar = { message: String ->
            coroutineScope.launch {
                snackbarHostState.showSnackbar(
                    message,
                    withDismissAction = true,
                    duration = SnackbarDuration.Short
                )
            }
        }

        val onFeedAdded = { feedID: String ->
            coroutineScope.launch {
                openNextList {
                    viewModel.feedFilter(feedID)?.let(onSelectFilter)
                }

                showSnackbar(addFeedSuccessMessage)
            }
        }

        fun openDrawerSelection(action: suspend () -> Unit) {
            onCloseArticle()
            openNextList(action)
        }

        val linkOpener = LocalLinkOpener.current

        fun selectArticle(article: Article) {
            if (search.isActive) {
                focusManager.clearFocus()
            }

            // The scrim only intercepts taps once the drawer settles open, so a tap mid-animation
            // reaches the list and must close the drawer itself.
            closeDrawer()

            // Feeds flagged "open in browser" skip the in-app reader, matching the widget behavior.
            val url = article.url
            if (article.openInBrowser && url != null) {
                viewModel.markReadAsync(article.id)
                linkOpener.open(url.toString().toUri())
            } else {
                viewModel.shareCuratedSession()

                val searchQuery = search.query.takeIf { search.isActive && !it.isNullOrBlank() }
                onSelectArticle(article.id, searchQuery)
            }
        }

        val selectFilter = {
            if (!filter.hasArticlesSelected()) {
                openDrawerSelection {
                    onSelectFilter(ArticleFilter.Articles(articleStatus = filter.status))
                }
            } else {
                closeDrawer()
            }
        }

        val selectStatus = { status: ArticleStatus ->
            if (status == filter.status) {
                scrollToTop()
            } else {
                onSelectFilter(filter.withStatus(status))
            }
        }

        val selectFeedID = { feedID: String ->
            openDrawerSelection { viewModel.feedFilter(feedID)?.let(onSelectFilter) }
        }

        val selectFeed = { feed: Feed, folderTitle: String? ->
            if (!filter.isFeedSelected(feed)) {
                openDrawerSelection {
                    viewModel.feedFilter(feed.id, folderTitle)?.let(onSelectFilter)
                }
            } else {
                closeDrawer()
            }
        }

        val selectFolder = { folder: Folder ->
            if (!filter.isFolderSelected(folder)) {
                openDrawerSelection { onSelectFilter(viewModel.folderFilter(folder.title)) }
            } else {
                closeDrawer()
            }
        }

        val selectSavedSearch = { savedSearch: SavedSearch ->
            if (!filter.isSavedSearchSelected(savedSearch)) {
                openDrawerSelection {
                    viewModel.savedSearchFilter(savedSearch.id)?.let(onSelectFilter)
                }
            } else {
                closeDrawer()
            }
        }

        val selectToday = {
            if (!filter.hasTodaySelected()) {
                openDrawerSelection { onSelectFilter(ArticleFilter.Today(todayStatus = filter.status)) }
            } else {
                closeDrawer()
            }
        }

        // Publish the drawer pane up to the window-level host. Keyed on the data so the lambda is
        // recreated (and the drawer recomposes) only when its contents change; the callbacks it
        // captures are behaviorally stable.
        val drawerContent: @Composable () -> Unit = remember(
            folders, feeds, readLaterFeed, savedSearches, filter,
            statusCount, todayCount, refreshAllState,
            badgeStyle, feedActions, folderActions, savedSearchActions,
        ) {
            {
                CompositionLocalProvider(
                    LocalBadgeStyle provides badgeStyle,
                    LocalFeedActions provides feedActions,
                    LocalFolderActions provides folderActions,
                    LocalSavedSearchActions provides savedSearchActions,
                ) {
                    FeedList(
                        source = viewModel.source,
                        folders = folders,
                        feeds = feeds,
                        readLaterFeed = readLaterFeed,
                        onSelectFolder = selectFolder,
                        onSelectFeed = selectFeed,
                        onMarkAllRead = { viewModel.markAllRead(onOpenNext = onSelectFilter, filter = it) },
                        onFeedAdded = { onFeedAdded(it) },
                        savedSearches = savedSearches,
                        onSelectSavedSearch = selectSavedSearch,
                        onNavigateToSettings = {
                            onNavigateToSettings()
                            coroutineScope.launchUI {
                                drawerState.close()
                            }
                        },
                        onFilterSelect = selectFilter,
                        onSelectToday = { selectToday() },
                        refreshState = refreshAllState,
                        onRefresh = {
                            refreshAll()
                        },
                        filter = filter,
                        statusCount = statusCount,
                        todayCount = todayCount,
                    )
                }
            }
        }

        LaunchedEffect(appDrawer, drawerContent) {
            appDrawer?.setContent(drawerContent)
        }
        DisposableEffect(appDrawer) {
            onDispose { appDrawer?.setContent(null) }
        }

        Box(modifier = Modifier.fillMaxSize()) {
                val keyboardManager = LocalSoftwareKeyboardController.current

                CompositionLocalProvider(
                    LocalMarkAllRead provides { markAllRead(MarkRead.All) },
                ) {
                    Scaffold(
                        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.listPaneInsets(),
                        modifier = Modifier
                            .nestedScroll(object : NestedScrollConnection {
                                override fun onPostScroll(
                                    consumed: Offset,
                                    available: Offset,
                                    source: NestedScrollSource
                                ): Offset {
                                    if (search.isActive) {
                                        keyboardManager?.hide()
                                    }

                                    return Offset.Zero
                                }
                            }),
                        topBar = {
                            ArticleListTopBar(
                                onRequestJumpToTop = { scrollToTop() },
                                onNavigateToDrawer = { openDrawer() },
                                onRemoveFolder = folderActions.removeFolder,
                                scrollBehavior = scrollBehavior,
                                search = search,
                                filter = filter,
                                currentFeed = currentFeed,
                                feeds = allFeeds,
                                savedSearches = savedSearches,
                                source = viewModel.source,
                                sortOrder = articleList.sortOrder,
                                onSelectSortOrder = viewModel::updateSortOrder,
                            )
                        },
                        snackbarHost = {
                            SnackbarHost(hostState = snackbarHostState)
                        },
                        bottomBar = {
                            val audio = audioEnclosure
                            val player = audioPlayer

                            ArticleStatusBottomBar(
                                status = filter.status,
                                onSelectStatus = { selectStatus(it) },
                                listState = listState,
                                audioPlayer = if (audio != null && player != null) {
                                    { compact, showArtwork, onExpand ->
                                        AudioMiniPlayer(
                                            audio = audio,
                                            player = player,
                                            compact = compact,
                                            showArtwork = showArtwork,
                                            onExpand = onExpand,
                                            onClick = {
                                                closeDrawer()
                                                viewModel.shareCuratedSession()
                                                onSelectArticle(audio.articleID, null)
                                            },
                                            onDismiss = {
                                                audioController.dismiss()
                                            },
                                        )
                                    }
                                } else {
                                    null
                                },
                            )
                        }
                    ) { innerPadding ->
                        val bottomPadding = PaddingValues(bottom = innerPadding.calculateBottomPadding())

                        ArticleListScaffold(
                            padding = innerPadding,
                            showOnboarding = showOnboarding,
                            onboarding = {
                                EmptyOnboardingView {
                                    AddFeedButton(
                                        onComplete = {
                                            onFeedAdded(it)
                                        },
                                    )
                                }
                            },
                        ) {
                            PullToRefreshBox(
                                isRefreshing = isPullToRefreshing,
                                onRefresh = {
                                    refreshFeeds()
                                },
                                modifier = Modifier.fillMaxSize()
                            ) {
                                SwipeUpActionBox(
                                    modifier = Modifier.fillMaxSize(),
                                    enabled = canSwipeBottom,
                                    indicatorPadding = bottomPadding,
                                    onRequestNext = {
                                        onSwipeUp()
                                    },
                                ) {
                                    val listLoaded = rememberInitialLoad(articles)

                                    if (isRefreshInitialized && listLoaded && articles.itemCount == 0) {
                                        ArticleListEmptyView()
                                    } else {
                                        ArticleList(
                                            articles = articles,
                                            contentPadding = bottomPadding,
                                            selectedArticleKey = selectedArticleID,
                                            listState = listState,
                                            enableMarkReadOnScroll = viewModel.markReadOnScrollEnabled,
                                            dimReadArticles = presentedArticles.filter.status != ArticleStatus.STARRED,
                                            showNewArticles = newArticles.isVisible,
                                            grouped = presentedArticles.sortOrder == SortOrder.CURATED,
                                            feedsWithMore = feedsWithMore,
                                            onOpenFeed = { selectFeedID(it) },
                                            scrollToTop = { scrollToTop() },
                                            onMarkAllRead = { range ->
                                                onMarkAllRead(range)
                                            },
                                            onSelect = { article ->
                                                selectArticle(article)
                                            },
                                            // Inside the refresh boxes so their pull isn't counted as content scroll
                                            modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

            AnimatedVisibility(
                visible = search.isActive,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                val searchListState = androidx.compose.foundation.lazy.rememberLazyListState()
                val searchHighWaterMark = rememberSaveable { mutableIntStateOf(-1) }
                val (scrolledQuery, setScrolledQuery) = rememberSaveable { mutableStateOf<String?>(null) }

                if (searchQuery != scrolledQuery) {
                    SideEffect {
                        searchListState.requestScrollToItem(0)
                        searchHighWaterMark.intValue = -1
                        setScrolledQuery(searchQuery)
                    }
                }

                MarkReadOnScrollEffect(
                    listState = searchListState,
                    articles = searchResults,
                    active = true,
                    scrollHighWaterMark = searchHighWaterMark.intValue,
                    updateScrollHighWaterMark = { index ->
                        searchHighWaterMark.intValue = maxOf(searchHighWaterMark.intValue, index)
                    },
                    clampScrollHighWaterMark = { itemCount ->
                        searchHighWaterMark.intValue = minOf(searchHighWaterMark.intValue, itemCount - 1)
                    },
                    markReadOnScroll = viewModel::markReadOnScroll,
                )

                SearchView(
                    search = search,
                    results = searchResults,
                    listState = searchListState,
                    selectedArticleID = selectedArticleID,
                    dimReadArticles = filter.status != ArticleStatus.STARRED,
                    enableMarkReadOnScroll = viewModel.markReadOnScrollEnabled,
                    onMarkAllRead = onMarkAllRead,
                    onSelect = { article -> selectArticle(article) },
                )
            }
        }

        if (isMarkAllReadDialogOpen) {
            MarkAllReadDialog(
                onConfirm = {
                    isMarkAllReadDialogOpen = false
                    onMarkAllRead(MarkRead.All)
                },
                onDismissRequest = {
                    isMarkAllReadDialogOpen = false
                },
            )
        }

        if (viewModel.showUnauthorizedMessage) {
            UnauthorizedAlertDialog(
                onConfirm = openUpdatePasswordDialog,
                onDismissRequest = viewModel::dismissUnauthorizedMessage,
            )
        }

        if (isUpdatePasswordDialogOpen) {
            UpdateAuthDialog(
                onSuccess = { message ->
                    setUpdatePasswordDialogOpen(false)
                    showSnackbar(message)
                },
                onDismissRequest = {
                    setUpdatePasswordDialogOpen(false)
                }
            )
        }

        labelsActions.selectedArticleID?.let { articleID ->
            LabelBottomSheet(
                articleID = articleID,
                savedSearches = labelsActions.savedSearches,
                articleLabels = labelsActions.articleLabels,
                onAddLabel = { savedSearchID ->
                    labelsActions.addLabel(articleID, savedSearchID)
                },
                onRemoveLabel = { savedSearchID ->
                    labelsActions.removeLabel(articleID, savedSearchID)
                },
                onCreateLabel = labelsActions.createLabel,
                onDismissRequest = labelsActions.closeSheet
            )
        }

        BackHandler(search.isActive) {
            search.clear()
        }

        // When a detail is open the list yields back to NavDisplay so it can pop the detail entry.
        ArticleListBackHandler(
            filter,
            onRequestFilter = selectFilter,
            onRequestFolder = selectFolder,
            enabled = selectedArticleID == null && !search.isActive,
            isDrawerOpen = drawerState.isOpen || drawerState.targetValue == DrawerValue.Open,
            toggleDrawer = {
                toggleDrawer()
            },
            closeDrawer = {
                closeDrawer()
            }
        )
    }
}

@Composable
fun rememberArticleActions(viewModel: ArticleScreenViewModel): ArticleActions {
    return remember {
        ArticleActions(
            markRead = viewModel::markReadAsync,
            markUnread = viewModel::markUnreadAsync,
            star = viewModel::addStarAsync,
            unstar = viewModel::removeStarAsync,
            saveExternally = viewModel::saveArticleExternallyAsync,
            saveForLater = viewModel::saveForLater,

            showSaveForLater = viewModel.source.supportsReadLater,
        )
    }
}

@Composable
fun rememberFolderActions(viewModel: ArticleScreenViewModel): FolderActions {
    return remember {
        FolderActions(
            updateExpanded = viewModel::expandFolder,
            removeFolder = viewModel::removeFolder,
            renameFolder = viewModel::renameFolder,
        )
    }
}

@Composable
fun rememberFeedActions(viewModel: ArticleScreenViewModel): FeedActions {
    return remember {
        FeedActions(
            updateOpenInBrowser = { feedID, openInBrowser ->
                viewModel.updateOpenInBrowser(feedID, openInBrowser)
            },
            removeFeed = { feedID, completion ->
                viewModel.removeFeed(feedID, completion)
            },
            toggleUnreadBadge = { feedID, show ->
                viewModel.toggleFeedUnreadBadge(feedID, show)
            },
            reloadIcon = { feedID ->
                viewModel.reloadFavicon(feedID)
            }
        )
    }
}

@Composable
fun rememberLabelsActions(
    viewModel: ArticleScreenViewModel,
    savedSearches: List<SavedSearch>,
): LabelsActions {
    var selectedArticleID by remember { mutableStateOf<String?>(null) }

    val articleLabels by remember(selectedArticleID) { viewModel.getArticleLabels(selectedArticleID) }
        .collectAsState(initial = emptyList())

    return remember(savedSearches, selectedArticleID, articleLabels) {
        LabelsActions(
            source = viewModel.source,
            showLabels = viewModel.source.supportsLabels,
            savedSearches = savedSearches,
            selectedArticleID = selectedArticleID,
            articleLabels = articleLabels,
            openSheet = { selectedArticleID = it },
            closeSheet = { selectedArticleID = null },
            addLabel = viewModel::addLabelAsync,
            removeLabel = viewModel::removeLabelAsync,
            createLabel = viewModel::createLabel,
        )
    }
}

@Composable
fun rememberSavedSearchActions(viewModel: ArticleScreenViewModel): SavedSearchActions {
    return remember {
        SavedSearchActions(
            toggleUnreadBadge = { id, show ->
                viewModel.toggleSavedSearchUnreadBadge(id, show)
            },
        )
    }
}

fun canOpenNextFeed(
    filter: ArticleFilter,
    range: MarkRead,
): Boolean {
    return range is MarkRead.All && filter !is ArticleFilter.Articles
}

@OptIn(FlowPreview::class)
@Composable
private fun rememberInitialLoad(items: LazyPagingItems<*>): Boolean {
    var loaded by remember(items) {
        mutableStateOf(items.loadState.refresh is LoadState.NotLoading)
    }

    LaunchedEffect(items) {
        snapshotFlow { items.loadState.refresh }.first { it is LoadState.NotLoading }
        loaded = true
    }

    return loaded
}

@Composable
private fun MarkReadOnScrollEffect(
    listState: LazyListState,
    articles: LazyPagingItems<Article>,
    active: Boolean,
    reorders: Boolean = false,
    scrollHighWaterMark: Int,
    updateScrollHighWaterMark: (Int) -> Unit,
    clampScrollHighWaterMark: (Int) -> Unit,
    markReadOnScroll: (String) -> Unit,
) {
    val appPreferences = koinInject<AppPreferences>()

    val enabled by appPreferences
        .articleListOptions
        .markReadOnScroll
        .collectChangesWithCurrent()

    val currentArticles by rememberUpdatedState(articles)
    val currentHighWaterMark by rememberUpdatedState(scrollHighWaterMark)
    val currentActive by rememberUpdatedState(active)
    val currentReorders by rememberUpdatedState(reorders)
    var lastItemCount by remember { mutableIntStateOf(0) }

    if (enabled) {
        LaunchedEffect(listState) {
            snapshotFlow { currentArticles.itemCount }
                .filter { it > 0 }
                .distinctUntilChanged()
                .collect { itemCount ->
                    val previousItemCount = lastItemCount
                    lastItemCount = itemCount

                    val changed = previousItemCount > 0 && itemCount != previousItemCount

                    if (changed && !listState.isScrollInProgress) {
                        // scrollToItem throws during a drag, which would end this effect for good
                        listState.requestScrollToItem(0)
                    }
                }
        }

        LaunchedEffect(listState) {
            snapshotFlow { currentArticles.itemCount }
                .distinctUntilChanged()
                .collect(clampScrollHighWaterMark)
        }

        // A sync can reorder a curated list without changing its count. The list stays on the same
        // row, which would put the rows moved above it in the scrolled past range. This can't wait
        // for a drag to end, as they'd be marked read by then.
        LaunchedEffect(listState) {
            var previous = listState.layoutInfo.visibleItemsInfo.firstOrNull()

            snapshotFlow { listState.layoutInfo.visibleItemsInfo.firstOrNull() }
                .collect { first ->
                    val pushedDown = first != null &&
                        first.key == previous?.key &&
                        first.index > (previous?.index ?: first.index)
                    previous = first

                    if (currentReorders && pushedDown) {
                        listState.requestScrollToItem(0)
                    }
                }
        }

        LaunchedEffect(listState) {
            snapshotFlow {
                listState.firstVisibleItemIndex - 1
            }
                .distinctUntilChanged()
                .debounce(500)
                .collect { scrolledPastIndex ->
                    CapyLog.debug(
                        "mark_read_on_scroll:collect", mapOf(
                            "scrolledPastIndex" to scrolledPastIndex,
                            "highWaterMark" to currentHighWaterMark,
                            "itemCount" to currentArticles.itemCount,
                        )
                    )
                    if (scrolledPastIndex > currentHighWaterMark && scrolledPastIndex < currentArticles.itemCount) {
                        updateScrollHighWaterMark(scrolledPastIndex)
                        val boundaryArticle = currentArticles[scrolledPastIndex]
                        if (boundaryArticle != null && currentActive) {
                            CapyLog.debug(
                                "mark_read_on_scroll:boundary", mapOf(
                                    "articleID" to boundaryArticle.id,
                                    "index" to scrolledPastIndex,
                                )
                            )
                            markReadOnScroll(boundaryArticle.id)
                        }
                    }
                }
        }
    }
}
