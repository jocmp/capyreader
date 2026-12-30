package com.capyreader.app.ui.articles.feeds

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.capyreader.app.R
import com.capyreader.app.common.FeedGroup
import com.capyreader.app.preferences.AppPreferences
import com.capyreader.app.ui.LocalBadgeStyle
import com.capyreader.app.ui.LocalOpenRail
import com.capyreader.app.ui.Route
import com.capyreader.app.ui.articles.RefreshMessagesHost
import com.capyreader.app.ui.articles.SavedSearchRow
import com.capyreader.app.ui.articles.ArticleListEmptyView
import com.capyreader.app.ui.articles.UnreadOnlyButton
import com.capyreader.app.ui.articles.listPaneInsets
import com.capyreader.app.ui.collectChangesWithDefault
import com.capyreader.app.ui.components.LocalSnackbarHost
import com.capyreader.app.ui.savedSearchNavTitle
import com.jocmp.capy.ArticleFilter
import com.jocmp.capy.ArticleStatus
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeedsScreen(
    onSelect: (filter: ArticleFilter) -> Unit,
    viewModel: FeedsViewModel = koinViewModel(),
    appPreferences: AppPreferences = koinInject(),
) {
    val openList = { filter: ArticleFilter -> onSelect(filter.withStatus(appPreferences.feedStatus.get())) }
    val feedList by viewModel.feedList.collectAsStateWithLifecycle()
    val status by appPreferences.feedStatus.collectChangesWithDefault()
    val refreshState by viewModel.refreshState.collectAsStateWithLifecycle()
    val refreshButton = rememberRefreshButtonState(refreshState)
    val badgeStyle by appPreferences.badgeStyle.collectChangesWithDefault()
    val snackbarHostState = remember { SnackbarHostState() }
    val openRail = LocalOpenRail.current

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
    ) {
        RefreshMessagesHost(viewModel.refreshMessages)

        FeedDialogHost(page = Route.Feeds)

        Scaffold(
            contentWindowInsets = ScaffoldDefaults.contentWindowInsets.listPaneInsets(),
            topBar = {
                TopAppBar(
                    windowInsets = TopAppBarDefaults.windowInsets.listPaneInsets(),
                    title = { Text(stringResource(R.string.feed_nav_drawer_title)) },
                    navigationIcon = {
                        if (openRail != null) {
                            IconButton(onClick = openRail) {
                                Icon(
                                    imageVector = Icons.Rounded.Menu,
                                    contentDescription = stringResource(R.string.feed_nav_drawer_open),
                                )
                            }
                        }
                    },
                    actions = {
                        UnreadOnlyButton(status = status, onChangeStatus = appPreferences.feedStatus::set)
                        IconButton(onClick = viewModel::refresh) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = stringResource(R.string.feed_nav_drawer_refresh_all),
                                modifier = Modifier.graphicsLayer { rotationZ = refreshButton.iconRotation },
                            )
                        }
                    },
                )
            },
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        ) { innerPadding ->
            val (savedSearches, folders, feeds) = feedList ?: return@Scaffold

            if (feedList?.isEmpty == true) {
                ArticleListEmptyView()
            }

            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(innerPadding)
                    .padding(horizontal = 12.dp)
            ) {
                if (savedSearches.isNotEmpty()) {
                    FeedGroupList(
                        type = FeedGroup.SAVED_SEARCHES,
                        title = stringResource(viewModel.source.savedSearchNavTitle),
                    ) {
                        savedSearches.forEach { savedSearch ->
                            key(savedSearch.id) {
                                SavedSearchRow(
                                    onSelect = {
                                        openList(
                                            ArticleFilter.SavedSearches(it.id, savedSearchStatus = ArticleStatus.ALL)
                                        )
                                    },
                                    selected = false,
                                    savedSearch = savedSearch,
                                )
                            }
                        }
                    }
                }
                if (folders.isNotEmpty()) {
                    FeedGroupList(
                        type = FeedGroup.FOLDERS,
                        title = stringResource(R.string.nav_headline_folders),
                    ) {
                        folders.forEach { folder ->
                            key(folder.title) {
                                FolderRow(
                                    folder = folder,
                                    filter = Unselected,
                                    onFolderSelect = {
                                        openList(ArticleFilter.Folders(it.title, folderStatus = ArticleStatus.ALL))
                                    },
                                    onFeedSelect = { openList(feedFilter(it.id, folderTitle = folder.title)) },
                                    onMarkAllRead = viewModel::markAllRead,
                                    source = viewModel.source,
                                )
                            }
                        }
                    }
                }
                if (feeds.isNotEmpty()) {
                    FeedGroupList(
                        type = FeedGroup.FEEDS,
                        title = stringResource(R.string.nav_headline_feeds),
                    ) {
                        feeds.forEach { feed ->
                            key(feed.id) {
                                FeedRow(
                                    feed = feed,
                                    selected = false,
                                    onSelect = { openList(feedFilter(it.id)) },
                                    onMarkAllRead = { viewModel.markAllRead(feedFilter(feed.id)) },
                                    source = viewModel.source,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun feedFilter(feedID: String, folderTitle: String? = null) =
    ArticleFilter.Feeds(feedID, folderTitle = folderTitle, feedStatus = ArticleStatus.ALL)

private val Unselected = ArticleFilter.Articles(ArticleStatus.UNREAD)
