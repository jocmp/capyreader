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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FabPosition
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.TopAppBarDefaults.pinnedScrollBehavior
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import com.capyreader.app.R
import com.capyreader.app.common.Saver
import com.capyreader.app.common.asState
import com.capyreader.app.preferences.AppPreferences
import com.capyreader.app.preferences.ArticleListVerticalSwipe
import com.capyreader.app.ui.LocalBadgeStyle
import com.capyreader.app.ui.LocalConnectivity
import com.capyreader.app.ui.LocalLinkOpener
import com.capyreader.app.ui.LocalMarkAllReadButtonPosition
import com.capyreader.app.ui.LocalTimeFormats
import com.capyreader.app.ui.LocalRail
import com.capyreader.app.ui.Route
import com.capyreader.app.ui.LocalUnreadCount
import com.capyreader.app.ui.articles.audio.AudioMiniPlayer
import com.capyreader.app.ui.articles.audio.AudioPlayerController
import com.capyreader.app.ui.articles.feeds.AngleRefreshState
import com.capyreader.app.ui.articles.feeds.FeedActions
import com.capyreader.app.ui.articles.feeds.FeedDialogHost
import com.capyreader.app.ui.articles.feeds.FeedDialogs
import com.capyreader.app.ui.articles.feeds.FolderActions
import com.capyreader.app.ui.articles.feeds.LocalFeedActions
import com.capyreader.app.ui.articles.feeds.LocalFeedDialogs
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
import com.jocmp.capy.MarkRead
import com.jocmp.capy.SavedSearch
import com.jocmp.capy.common.launchUI
import com.jocmp.capy.logging.CapyLog
import kotlinx.coroutines.FlowPreview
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
    viewModel: ArticleScreenViewModel = koinViewModel { parametersOf(routeFilter) },
    appPreferences: AppPreferences = koinInject(),
    selectedArticleID: String? = null,
) {
    LaunchedEffect(viewModel, routeFilter) {
        viewModel.showFilter(routeFilter)
    }

    val currentFeed by viewModel.currentFeed.collectAsStateWithLifecycle(initialValue = null)
    val allFeeds by viewModel.allFeeds.collectAsStateWithLifecycle(initialValue = emptyList())
    val allSavedSearches by viewModel.allSavedSearches.collectAsStateWithLifecycle(initialValue = emptyList())
    val unreadCount by viewModel.unreadCount.collectAsStateWithLifecycle(initialValue = 0L)
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle("")
    val searchState by viewModel.searchState.collectAsStateWithLifecycle(SearchState.INACTIVE)
    val nextFilter by viewModel.nextFilter.collectAsStateWithLifecycle(initialValue = null)
    val swipeBottom by viewModel.listSwipeBottom.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    val canSwipeBottom = when (swipeBottom) {
        ArticleListVerticalSwipe.DISABLED -> false
        ArticleListVerticalSwipe.NEXT_FEED -> nextFilter != null
        ArticleListVerticalSwipe.MARK_ALL_READ -> filter.supportsMarkAllRead
    }
    val context = LocalContext.current

    val articleActions = rememberArticleActions(viewModel)
    val folderActions = rememberFolderActions(viewModel)
    val feedActions = rememberFeedActions(viewModel)
    val savedSearchActions = rememberSavedSearchActions(viewModel)
    val labelsActions = rememberLabelsActions(viewModel, allSavedSearches)
    val connectivity = rememberLocalConnectivity()
    val showOnboarding by viewModel.showOnboarding.collectAsState(false)
    val badgeStyle by appPreferences.badgeStyle.collectChangesWithDefault()

    val articleList by viewModel.articleList.collectAsStateWithLifecycle()
    val presentedArticles = rememberPresentedArticles(articleList)
    val articles = presentedArticles.items
    val searchResults = viewModel.searchResults.collectAsLazyPagingItems()

    val rail = LocalRail.current

    val onMarkAllRead = { range: MarkRead ->
        viewModel.markAllRead(
            onOpenRail = { scope.launchUI { rail?.open?.invoke() } },
            onOpenNext = { next -> scope.launchUI { onSelectFilter(next) } },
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
        LocalFeedDialogs provides viewModel<FeedDialogs>(),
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
        val refreshAllState by viewModel.refreshAllState.collectAsStateWithLifecycle(
            initialValue = AngleRefreshState.STOPPED
        )
        val isRefreshInitialized = viewModel.refreshInitialized

        val coroutineScope = rememberCoroutineScope()
        val isPullToRefreshing = viewModel.isPullToRefreshing
        val addFeedSuccessMessage = stringResource(R.string.add_feed_success)
        val scrollBehavior = pinnedScrollBehavior()
        val audioController: AudioPlayerController = koinInject()
        val audioEnclosure by audioController.currentAudio.collectAsState()
        val audioPlayer by audioController.player.collectAsState()
        val focusManager = LocalFocusManager.current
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

        val presentedFilter = presentedArticles.filter

        if (presentedFilter != scrolledFilter) {
            SideEffect {
                listState.requestScrollToItem(0)
                setScrolledFilter(presentedFilter)
            }
        }

        MarkReadOnScrollEffect(
            listState = listState,
            articles = articles,
            active = !search.isActive,
            scrollHighWaterMark = viewModel.scrollHighWaterMark,
            updateScrollHighWaterMark = viewModel::updateScrollHighWaterMark,
            clampScrollHighWaterMark = viewModel::clampScrollHighWaterMark,
            markReadOnScroll = viewModel::markReadOnScroll,
        )

        fun markAllRead(range: MarkRead) {
            if (range == MarkRead.All && confirmMarkAllReadEnabled) {
                isMarkAllReadDialogOpen = true
                return
            }

            onMarkAllRead(range)
        }

        fun onSwipeUp() {
            when (swipeBottom) {
                ArticleListVerticalSwipe.NEXT_FEED -> {
                    nextFilter?.let(onSelectFilter)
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
                viewModel.feedFilter(feedID)?.let(onSelectFilter)
                showSnackbar(addFeedSuccessMessage)
            }
        }

        val linkOpener = LocalLinkOpener.current

        fun selectArticle(article: Article) {
            if (search.isActive) {
                focusManager.clearFocus()
            }

            // Feeds flagged "open in browser" skip the in-app reader, matching the widget behavior.
            val url = article.url
            if (article.openInBrowser && url != null) {
                viewModel.markReadAsync(article.id)
                linkOpener.open(url.toString().toUri())
            } else {
                val searchQuery = search.query.takeIf { search.isActive && !it.isNullOrBlank() }
                onSelectArticle(article.id, searchQuery)
            }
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
                                onChangeStatus = viewModel::changeFeedStatus,
                                scrollBehavior = scrollBehavior,
                                search = search,
                                filter = filter,
                                currentFeed = currentFeed,
                                feeds = allFeeds,
                                savedSearches = allSavedSearches,
                                source = viewModel.source,
                            )
                        },
                        snackbarHost = {
                            SnackbarHost(hostState = snackbarHostState)
                        },
                        floatingActionButtonPosition = FabPosition.Center,
                        floatingActionButton = {
                            val audio = audioEnclosure
                            val player = audioPlayer
                            if (audio != null && player != null) {
                                AudioMiniPlayer(
                                    player = player,
                                    onClick = {
                                        onSelectArticle(audio.articleID, null)
                                    },
                                    onDismiss = {
                                        audioController.dismiss()
                                    },
                                )
                            }
                        },
                        bottomBar = {
                            if (filter.supportsMarkAllRead) {
                                MarkAllReadBottomBar()
                            }
                        }
                    ) { innerPadding ->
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
                                    onRequestNext = {
                                        onSwipeUp()
                                    },
                                ) {
                                    val listLoaded = rememberInitialLoad(articles)

                                    if (isRefreshInitialized && listLoaded && articles.itemCount == 0) {
                                        if (filter is ArticleFilter.Today) {
                                            TodayEmptyView(
                                                onOpenUnread = { onSelectFilter(Route.ArticleList.Unread.filter) },
                                            )
                                        } else {
                                            ArticleListEmptyView()
                                        }
                                    } else {
                                        ArticleList(
                                            articles = articles,
                                            contentPadding = PaddingValues(bottom = innerPadding.calculateBottomPadding()),
                                            selectedArticleKey = selectedArticleID,
                                            listState = listState,
                                            enableMarkReadOnScroll = viewModel.markReadOnScrollEnabled,
                                            dimReadArticles = presentedArticles.filter.status != ArticleStatus.STARRED,
                                            showNewArticles = newArticles.isVisible,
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

        RefreshMessagesHost(viewModel.refreshMessages)

        FeedDialogHost(page = filter)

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
