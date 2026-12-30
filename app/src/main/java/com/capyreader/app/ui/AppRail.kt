package com.capyreader.app.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Circle
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalWideNavigationRail
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.WideNavigationRail
import androidx.compose.material3.WideNavigationRailItem
import androidx.compose.material3.WideNavigationRailState
import androidx.compose.material3.WideNavigationRailValue
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.rememberWideNavigationRailState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.capyreader.app.R
import com.capyreader.app.preferences.AppPreferences
import com.capyreader.app.preferences.BadgeStyle
import com.capyreader.app.ui.articles.AddFeedDialog
import com.capyreader.app.ui.articles.feeds.FeedActions
import com.capyreader.app.ui.articles.feeds.FeedDialogHost
import com.capyreader.app.ui.articles.feeds.FeedDialogs
import com.capyreader.app.ui.articles.feeds.FeedSectionState
import com.capyreader.app.ui.articles.feeds.FeedSectionTitle
import com.capyreader.app.ui.articles.feeds.FeedsViewModel
import com.capyreader.app.ui.articles.feeds.FolderActions
import com.capyreader.app.ui.articles.feeds.LocalFeedActions
import com.capyreader.app.ui.articles.feeds.LocalFeedDialogs
import com.capyreader.app.ui.articles.feeds.LocalFolderActions
import com.capyreader.app.ui.articles.feeds.LocalSavedSearchActions
import com.capyreader.app.ui.articles.feeds.SavedSearchActions
import com.capyreader.app.ui.articles.feeds.expandedFeedGroups
import com.capyreader.app.ui.articles.feeds.feedSection
import com.capyreader.app.ui.components.LocalSnackbarHost
import com.jocmp.capy.Account
import com.jocmp.capy.ArticleFilter
import com.jocmp.capy.ArticleStatus
import com.jocmp.capy.Feed
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject

/** The rail beside or over the open page. */
@Immutable
class Rail(val isStanding: Boolean, val open: () -> Unit)

val LocalRail = compositionLocalOf<Rail?> { null }

/** Kept by [App], so the rail is as it was after visiting a page without one. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
class RailState(
    val standing: WideNavigationRailState,
    // Separate, so a rail left expanded on a wide window doesn't open over the page on a narrow one.
    val modal: WideNavigationRailState,
    val feeds: LazyListState,
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun rememberRailState(): RailState {
    val standing = rememberWideNavigationRailState()
    val modal = rememberWideNavigationRailState()
    val feeds = rememberLazyListState()

    return remember(standing, modal, feeds) { RailState(standing = standing, modal = modal, feeds = feeds) }
}

/**
 * Stands beside [content] on wide windows, showing only the main pages until it's expanded. On
 * phones it opens over it, already expanded, from the menu button.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppRail(
    navigator: Navigator,
    railState: RailState,
    account: Account = koinInject(),
    appPreferences: AppPreferences = koinInject(),
    // Kept for as long as the activity, so it can't be shared with the next account.
    viewModel: FeedsViewModel = koinViewModel(key = "rail-${account.id}"),
    content: @Composable () -> Unit,
) {
    val windowSizeClass = currentWindowAdaptiveInfoV2().windowSizeClass
    val isStanding = windowSizeClass.isAtLeastBreakpoint(STANDING_MIN_WIDTH, STANDING_MIN_HEIGHT)
    val modalState = railState.modal
    val state = if (isStanding) railState.standing else modalState
    val scope = rememberCoroutineScope()
    var isAddFeedOpen by rememberSaveable { mutableStateOf(false) }
    val badgeStyle by appPreferences.badgeStyle.collectChangesWithDefault()
    val snackbarHostState = remember { SnackbarHostState() }
    val rail = remember(state, isStanding) {
        Rail(isStanding = isStanding, open = { scope.launch { state.expand() } })
    }

    fun closeModal() {
        if (!isStanding) {
            scope.launch { state.collapse() }
        }
    }

    // A page opened by a link shouldn't be hidden behind the rail.
    LaunchedEffect(navigator) {
        snapshotFlow { navigator.openedLinks }.drop(1).collect { modalState.collapse() }
    }

    val isModalOpen = !isStanding && modalState.targetValue == WideNavigationRailValue.Expanded

    val railContent = @Composable {
        RailContent(
            // A modal rail stays expanded while it slides away.
            isExpanded = !isStanding || state.targetValue == WideNavigationRailValue.Expanded,
            // On a phone in landscape, fixed pages would leave no room for the feeds.
            pagesScroll = !windowSizeClass.isHeightAtLeastBreakpoint(STANDING_MIN_HEIGHT),
            current = navigator.listFilter,
            listState = railState.feeds,
            viewModel = viewModel,
            // An open modal rail covers the page's messages.
            message = { if (isModalOpen) SnackbarHost(hostState = snackbarHostState) },
            onToggle = { scope.launch { state.toggle() } },
            onAddFeed = {
                closeModal()
                isAddFeedOpen = true
            },
            onSelect = { filter ->
                closeModal()
                navigator.openList(filter)
            },
            onOpenSettings = {
                closeModal()
                navigator.navigate(Route.Settings)
            },
        )
    }

    Row(Modifier.fillMaxSize()) {
        if (isStanding) {
            FeedActionsProvider(viewModel, badgeStyle, snackbarHostState) {
                WideNavigationRail(state = state) { railContent() }
            }
        }
        Box(Modifier.weight(1f)) {
            CompositionLocalProvider(LocalRail provides rail) {
                content()
            }
            if (!isModalOpen) {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding(),
                )
            }
        }
    }

    FeedActionsProvider(viewModel, badgeStyle, snackbarHostState) {
        if (!isStanding) {
            ModalWideNavigationRail(state = state, hideOnCollapse = true) { railContent() }
        }

        // Outside the rail, so closing it leaves the dialog open. Following a link closes it too.
        FeedDialogHost(page = navigator.openedLinks)
    }

    if (isAddFeedOpen) {
        AddFeedDialog(
            onCancel = { isAddFeedOpen = false },
            onComplete = { feedID ->
                isAddFeedOpen = false
                navigator.openList(
                    ArticleFilter.Feeds(feedID, folderTitle = null, feedStatus = appPreferences.feedStatus.get())
                )
            },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RailContent(
    isExpanded: Boolean,
    pagesScroll: Boolean,
    current: ArticleFilter?,
    listState: LazyListState,
    viewModel: FeedsViewModel,
    message: @Composable () -> Unit,
    onToggle: () -> Unit,
    onAddFeed: () -> Unit,
    onSelect: (filter: ArticleFilter) -> Unit,
    onOpenSettings: () -> Unit,
    appPreferences: AppPreferences = koinInject(),
) {
    val status by appPreferences.feedStatus.collectChangesWithCurrent()
    val expandedGroups = expandedFeedGroups()
    // Counting unread articles is only worth it while the feeds are on screen.
    val feedList = if (isExpanded) viewModel.feedList.collectAsStateWithLifecycle().value else null
    val pages = railPages(status = status, savedFeed = feedList?.savedFeed)
    val feedSection = FeedSectionState(
        current = current,
        source = viewModel.source,
        onSelect = { onSelect(it.withStatus(status)) },
        onMarkAllRead = viewModel::markAllRead,
        expandedGroups = expandedGroups,
    )

    val pageItem = @Composable { page: RailPage ->
        WideNavigationRailItem(
            selected = page.isSelected(current),
            onClick = { onSelect(page.filter) },
            icon = { Icon(imageVector = page.icon, contentDescription = null) },
            label = { Text(stringResource(page.title)) },
            railExpanded = isExpanded,
        )
    }

    Column(
        Modifier
            .fillMaxHeight()
            .then(if (isExpanded) Modifier.width(ExpandedWidth) else Modifier)
    ) {
        RailHeader(isExpanded = isExpanded, onToggle = onToggle, onAddFeed = onAddFeed)

        if (!pagesScroll) {
            Spacer(Modifier.height(16.dp))
            Column(verticalArrangement = Arrangement.spacedBy(if (isExpanded) 0.dp else CollapsedItemSpacing)) {
                pages.forEach { pageItem(it) }
            }
            if (feedList != null) {
                FeedSectionTitle()
            }
        }

        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = 16.dp),
            modifier = Modifier.weight(1f),
        ) {
            if (pagesScroll) {
                items(pages, key = { it.title }) { pageItem(it) }
                item(key = "feeds") { FeedSectionTitle() }
            }
            if (feedList != null) {
                feedSection(feedList, feedSection)
            }
        }

        message()

        if (isExpanded) {
            WideNavigationRailItem(
                selected = false,
                onClick = onOpenSettings,
                icon = { Icon(imageVector = Icons.Rounded.Settings, contentDescription = null) },
                label = { Text(stringResource(R.string.settings_top_bar_title)) },
                railExpanded = true,
            )
        }
    }
}

@Composable
private fun RailHeader(isExpanded: Boolean, onToggle: () -> Unit, onAddFeed: () -> Unit) {
    IconButton(
        onClick = onToggle,
        modifier = Modifier.padding(start = 24.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Menu,
            contentDescription = stringResource(R.string.nav_toggle_rail),
        )
    }
    ExtendedFloatingActionButton(
        onClick = onAddFeed,
        expanded = isExpanded,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = stringResource(R.string.nav_add_feed),
            )
        },
        text = { Text(stringResource(R.string.nav_add_feed)) },
        modifier = Modifier.padding(start = 20.dp, top = 4.dp),
    )
}

/** What the feeds' menus and dialogs need, which the open page provides separately for its own. */
@Composable
private fun FeedActionsProvider(
    viewModel: FeedsViewModel,
    badgeStyle: BadgeStyle,
    snackbarHostState: SnackbarHostState,
    content: @Composable () -> Unit,
) {
    val feedActions = remember(viewModel) {
        FeedActions(
            updateOpenInBrowser = viewModel::updateOpenInBrowser,
            removeFeed = viewModel::removeFeed,
            toggleUnreadBadge = viewModel::toggleFeedUnreadBadge,
            reloadIcon = viewModel::reloadFavicon,
        )
    }
    val folderActions = remember(viewModel) {
        FolderActions(
            updateExpanded = viewModel::expandFolder,
            removeFolder = viewModel::removeFolder,
            renameFolder = viewModel::renameFolder,
        )
    }
    val savedSearchActions = remember(viewModel) {
        SavedSearchActions(toggleUnreadBadge = viewModel::toggleSavedSearchUnreadBadge)
    }

    CompositionLocalProvider(
        LocalBadgeStyle provides badgeStyle,
        LocalFeedActions provides feedActions,
        LocalFeedDialogs provides viewModel<FeedDialogs>(),
        LocalFolderActions provides folderActions,
        LocalSavedSearchActions provides savedSearchActions,
        LocalSnackbarHost provides snackbarHostState,
        content = content,
    )
}

private data class RailPage(
    @StringRes val title: Int,
    val icon: ImageVector,
    val filter: ArticleFilter,
) {
    fun isSelected(current: ArticleFilter?): Boolean = when (current) {
        is ArticleFilter.Today -> filter is ArticleFilter.Today
        is ArticleFilter.Feeds -> filter is ArticleFilter.Feeds && filter.feedID == current.feedID
        else -> filter == current
    }
}

private fun railPages(status: ArticleStatus, savedFeed: Feed?) = listOfNotNull(
    RailPage(R.string.filter_today, Icons.Rounded.Today, ArticleFilter.Today(status)),
    RailPage(R.string.filter_unread, Icons.Rounded.Circle, ArticleFilter.Articles(ArticleStatus.UNREAD)),
    RailPage(R.string.filter_starred, Icons.Rounded.Star, ArticleFilter.Articles(ArticleStatus.STARRED)),
    savedFeed?.let {
        val filter = ArticleFilter.Feeds(it.id, folderTitle = null, feedStatus = ArticleStatus.ALL)
        RailPage(R.string.nav_saved, Icons.Rounded.Bookmark, filter)
    },
)

private val ExpandedWidth = 300.dp

private val CollapsedItemSpacing = 12.dp

private const val STANDING_MIN_WIDTH = 600

/** Leaves out phones in landscape, where the rail's pages don't fit. */
private const val STANDING_MIN_HEIGHT = 480
