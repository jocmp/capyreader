package com.capyreader.app.ui.articles

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FabPosition
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.TopAppBarDefaults.pinnedScrollBehavior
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
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import com.capyreader.app.R
import com.capyreader.app.common.asState
import com.capyreader.app.preferences.AppPreferences
import com.capyreader.app.preferences.ArticleListVerticalSwipe
import com.capyreader.app.ui.LocalBadgeStyle
import com.capyreader.app.ui.LocalConnectivity
import com.capyreader.app.ui.LocalLinkOpener
import com.capyreader.app.ui.LocalMarkAllReadButtonPosition
import com.capyreader.app.ui.LocalTimeFormats
import com.capyreader.app.ui.LocalUnreadCount
import com.capyreader.app.ui.articles.audio.AudioMiniPlayer
import com.capyreader.app.ui.articles.audio.AudioPlayerController
import com.capyreader.app.ui.articles.feeds.LocalFeedActions
import com.capyreader.app.ui.articles.feeds.LocalFolderActions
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

/**
 * One source's articles, for a [Route.ArticleList][com.capyreader.app.ui.Route.ArticleList] entry.
 * Opening another source or status, or going back to the sources, goes through [onOpenList] and
 * [onNavigateBack].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArticleListScreen(
    filter: ArticleFilter,
    onSelectArticle: (articleID: String, searchQuery: String?) -> Unit,
    onOpenList: (filter: ArticleFilter) -> Unit,
    onNavigateBack: (() -> Unit)?,
    selectedArticleID: String? = null,
    viewModel: ArticleListViewModel = koinViewModel { parametersOf(filter) },
    sourceActions: SourceActions = koinInject(),
    appPreferences: AppPreferences = koinInject(),
) {
    val currentFeed by viewModel.currentFeed.collectAsStateWithLifecycle(initialValue = null)
    val allFeeds by viewModel.allFeeds.collectAsStateWithLifecycle(initialValue = emptyList())
    val allFolders by viewModel.allFolders.collectAsStateWithLifecycle(initialValue = emptyList())
    val savedSearches by viewModel.savedSearches.collectAsStateWithLifecycle(initialValue = emptyList())
    val allSavedSearches by viewModel.allSavedSearches.collectAsStateWithLifecycle(initialValue = emptyList())
    val unreadCount by viewModel.unreadCount.collectAsStateWithLifecycle(initialValue = 0L)
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle("")
    val searchState by viewModel.searchState.collectAsStateWithLifecycle(SearchState.INACTIVE)
    val nextFilter by viewModel.nextFilter.collectAsStateWithLifecycle(initialValue = null)
    val swipeBottom by viewModel.listSwipeBottom.collectAsStateWithLifecycle()
    val isRefreshInitialized by viewModel.refreshInitialized.collectAsStateWithLifecycle()
    val refreshSkipReason by viewModel.refreshSkipReason.collectAsStateWithLifecycle()
    val showUnauthorizedMessage by viewModel.showUnauthorizedMessage.collectAsStateWithLifecycle(false)
    val showOnboarding by viewModel.showOnboarding.collectAsState(false)
    val badgeStyle by appPreferences.badgeStyle.collectChangesWithDefault()

    val canSwipeBottom = when (swipeBottom) {
        ArticleListVerticalSwipe.DISABLED -> false
        ArticleListVerticalSwipe.NEXT_FEED -> nextFilter != null
        ArticleListVerticalSwipe.MARK_ALL_READ -> true
    }
    val context = LocalContext.current

    val articleActions = rememberArticleActions(viewModel)
    val labelsActions = rememberLabelsActions(viewModel, allSavedSearches)
    val connectivity = rememberLocalConnectivity()

    val articleList by viewModel.articleList.collectAsStateWithLifecycle()
    val presentedArticles = rememberPresentedArticles(articleList)
    val articles = presentedArticles.items
    val searchResults = viewModel.searchResults.collectAsLazyPagingItems()

    val currentOnOpenList by rememberUpdatedState(onOpenList)
    val currentOnNavigateBack by rememberUpdatedState(onNavigateBack)

    LaunchedEffect(viewModel) {
        viewModel.navigation.collect { request ->
            when (request) {
                is ListNavigation.Open -> currentOnOpenList(request.filter)
                ListNavigation.Sources -> currentOnNavigateBack?.invoke()
            }
        }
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
        LocalFeedActions provides sourceActions.feedActions,
        LocalFolderActions provides sourceActions.folderActions,
        LocalLabelsActions provides labelsActions,
        LocalConnectivity provides connectivity,
        LocalLinkOpener provides provideLinkOpener(context),
        LocalMarkAllReadButtonPosition provides markAllReadButtonPosition,
        LocalBadgeStyle provides badgeStyle,
        LocalUnreadCount provides unreadCount,
        LocalSnackbarHost provides snackbarHostState,
        LocalTimeFormats provides rememberDisplayTimeFormats(),
    ) {
        val (isUpdatePasswordDialogOpen, setUpdatePasswordDialogOpen) = rememberSaveable {
            mutableStateOf(false)
        }
        val coroutineScope = rememberCoroutineScope()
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
            listState = listState,
        )

        val newArticles = rememberNewArticlesIndicator(
            articles = presentedArticles,
            listState = listState,
            enabled = !viewModel.markReadOnScrollEnabled,
        )

        LaunchedEffect(refreshSkipReason) {
            val reason = refreshSkipReason ?: return@LaunchedEffect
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
            scrollHighWaterMark = viewModel.scrollHighWaterMark,
            updateScrollHighWaterMark = viewModel::updateScrollHighWaterMark,
            clampScrollHighWaterMark = viewModel::clampScrollHighWaterMark,
            markReadOnScroll = viewModel::markReadOnScroll,
        )

        fun markAllRead(range: MarkRead) {
            if (range == MarkRead.All && confirmMarkAllReadEnabled) {
                isMarkAllReadDialogOpen = true
            } else {
                viewModel.markAllRead(range)
            }
        }

        fun onSwipeUp() {
            when (swipeBottom) {
                ArticleListVerticalSwipe.NEXT_FEED -> viewModel.requestNextFeed()
                ArticleListVerticalSwipe.MARK_ALL_READ -> markAllRead(MarkRead.All)
                ArticleListVerticalSwipe.DISABLED -> {}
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
                    contentWindowInsets = ScaffoldDefaults.contentWindowInsets.articleListPaneInsets(),
                    modifier = Modifier
                        .nestedScroll(scrollBehavior.nestedScrollConnection)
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
                            onNavigateBack = onNavigateBack,
                            onRemoveFolder = sourceActions.folderActions.removeFolder,
                            scrollBehavior = scrollBehavior,
                            search = search,
                            filter = filter,
                            currentFeed = currentFeed,
                            feeds = allFeeds,
                            savedSearches = savedSearches,
                            folders = allFolders,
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
                                onClick = { onSelectArticle(audio.articleID, null) },
                                onDismiss = { audioController.dismiss() },
                            )
                        }
                    },
                    bottomBar = {
                        ArticleStatusBottomBar(
                            status = filter.status,
                            onSelectStatus = { status ->
                                if (status == filter.status) {
                                    scrollToTop()
                                } else {
                                    viewModel.selectStatus(status)
                                }
                            },
                        )
                    }
                ) { innerPadding ->
                    ArticleListScaffold(
                        padding = innerPadding,
                        showOnboarding = showOnboarding,
                        onboarding = {
                            EmptyOnboardingView {
                                AddFeedButton(
                                    onComplete = { feedID ->
                                        onOpenList(
                                            ArticleFilter.Feeds(
                                                feedID = feedID,
                                                folderTitle = null,
                                                feedStatus = filter.status,
                                            )
                                        )
                                    },
                                )
                            }
                        },
                    ) {
                        PullToRefreshBox(
                            isRefreshing = viewModel.isPullToRefreshing,
                            onRefresh = { viewModel.refresh() },
                            modifier = Modifier.fillMaxSize()
                        ) {
                            SwipeUpActionBox(
                                modifier = Modifier.fillMaxSize(),
                                enabled = canSwipeBottom,
                                onRequestNext = { onSwipeUp() },
                            ) {
                                val listLoaded = rememberInitialLoad(articles)

                                if (isRefreshInitialized && listLoaded && articles.itemCount == 0) {
                                    ArticleListEmptyView()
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
                                        onMarkAllRead = { range -> viewModel.markAllRead(range) },
                                        onSelect = { article -> selectArticle(article) },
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
                    onMarkAllRead = { range -> viewModel.markAllRead(range) },
                    onSelect = { article -> selectArticle(article) },
                )
            }
        }

        if (isMarkAllReadDialogOpen) {
            MarkAllReadDialog(
                onConfirm = {
                    isMarkAllReadDialogOpen = false
                    viewModel.markAllRead(MarkRead.All)
                },
                onDismissRequest = {
                    isMarkAllReadDialogOpen = false
                },
            )
        }

        if (showUnauthorizedMessage) {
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

        ArticleListBackHandler(
            filter = filter,
            onOpenList = onOpenList,
            enabled = !search.isActive,
        )
    }
}

@Composable
private fun rememberArticleActions(viewModel: ArticleListViewModel): ArticleActions {
    return remember(viewModel) {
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
private fun rememberLabelsActions(
    viewModel: ArticleListViewModel,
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

@OptIn(FlowPreview::class)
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

                    if (previousItemCount > 0 && itemCount != previousItemCount) {
                        listState.scrollToItem(0)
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
