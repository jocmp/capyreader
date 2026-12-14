package com.capyreader.app.ui.articles

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.capyreader.app.R
import com.capyreader.app.preferences.AppPreferences
import com.capyreader.app.ui.LocalBadgeStyle
import com.capyreader.app.ui.articles.feeds.FeedList
import com.capyreader.app.ui.isSinglePane
import com.capyreader.app.ui.articles.feeds.LocalFeedActions
import com.capyreader.app.ui.articles.feeds.LocalFolderActions
import com.capyreader.app.ui.articles.feeds.LocalSavedSearchActions
import com.capyreader.app.ui.collectChangesWithDefault
import com.capyreader.app.ui.components.LocalSnackbarHost
import com.jocmp.capy.ArticleFilter
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject

/**
 * The account's feeds, folders and saved searches, for the
 * [Route.Sources][com.capyreader.app.ui.Route.Sources] entry: the list pane beside the article list
 * on wide windows, and the screen behind it on phones. Choosing a source calls [onOpenList].
 *
 * [selectedFilter] is the list showing beside this pane, if any, so its row is highlighted.
 */
@Composable
fun SourcesScreen(
    onOpenList: (filter: ArticleFilter) -> Unit,
    onNavigateToSettings: () -> Unit,
    selectedFilter: ArticleFilter?,
    viewModel: SourcesViewModel = koinViewModel(),
    sourceActions: SourceActions = koinInject(),
    appPreferences: AppPreferences = koinInject(),
) {
    val folders by viewModel.folders.collectAsStateWithLifecycle(initialValue = emptyList())
    val feeds by viewModel.topLevelFeeds.collectAsStateWithLifecycle(initialValue = emptyList())
    val readLaterFeed by viewModel.readLaterFeed.collectAsStateWithLifecycle(initialValue = null)
    val savedSearches by viewModel.savedSearches.collectAsStateWithLifecycle(initialValue = emptyList())
    val statusCount by viewModel.statusCount.collectAsStateWithLifecycle(initialValue = 0)
    val todayCount by viewModel.todayCount.collectAsStateWithLifecycle(initialValue = 0)
    val refreshAllState by viewModel.refreshAllState.collectAsStateWithLifecycle()
    val lastFilter by viewModel.filter.collectAsStateWithLifecycle()
    val badgeStyle by appPreferences.badgeStyle.collectChangesWithDefault()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val addFeedSuccessMessage = stringResource(R.string.add_feed_success)

    // FeedList highlights the row matching its filter: the list beside it, or on phones the list
    // last opened, so coming back shows where you were.
    val filter = selectedFilter ?: lastFilter
    val status = filter.status

    CompositionLocalProvider(
        LocalBadgeStyle provides badgeStyle,
        LocalFeedActions provides sourceActions.feedActions,
        LocalFolderActions provides sourceActions.folderActions,
        LocalSavedSearchActions provides sourceActions.savedSearchActions,
        LocalSnackbarHost provides snackbarHostState,
    ) {
        Scaffold(
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            contentWindowInsets = ScaffoldDefaults.contentWindowInsets.sourcesPaneInsets(),
        ) { padding ->
            FeedList(
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize(),
                source = viewModel.source,
                filter = filter,
                statusCount = statusCount,
                todayCount = todayCount,
                folders = folders,
                feeds = feeds,
                readLaterFeed = readLaterFeed,
                savedSearches = savedSearches,
                onFilterSelect = { onOpenList(ArticleFilter.Articles(articleStatus = status)) },
                onSelectToday = { onOpenList(ArticleFilter.Today(todayStatus = status)) },
                onSelectSavedSearch = { savedSearch ->
                    onOpenList(
                        ArticleFilter.SavedSearches(
                            savedSearchID = savedSearch.id,
                            savedSearchStatus = status,
                        )
                    )
                },
                onSelectFolder = { folder ->
                    onOpenList(ArticleFilter.Folders(folderTitle = folder.title, folderStatus = status))
                },
                onSelectFeed = { feed, folderTitle ->
                    onOpenList(
                        ArticleFilter.Feeds(
                            feedID = feed.id,
                            folderTitle = folderTitle,
                            feedStatus = status,
                        )
                    )
                },
                onMarkAllRead = { viewModel.markAllRead(it) },
                onFeedAdded = { feedID ->
                    onOpenList(ArticleFilter.Feeds(feedID = feedID, folderTitle = null, feedStatus = status))
                    scope.launch {
                        snackbarHostState.showSnackbar(
                            addFeedSuccessMessage,
                            withDismissAction = true,
                            duration = SnackbarDuration.Short,
                        )
                    }
                },
                refreshState = refreshAllState,
                onRefresh = { viewModel.refreshAll() },
                onNavigateToSettings = onNavigateToSettings,
            )
        }

        if (isSinglePane()) {
            RefreshFeedback(snackbarHostState = snackbarHostState)
        }
    }
}
