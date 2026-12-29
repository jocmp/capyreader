package com.capyreader.app.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Circle
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.RssFeed
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalWideNavigationRail
import androidx.compose.material3.Text
import androidx.compose.material3.WideNavigationRail
import androidx.compose.material3.WideNavigationRailItem
import androidx.compose.material3.WideNavigationRailValue
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.rememberWideNavigationRailState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.capyreader.app.R
import com.capyreader.app.ui.articles.AddFeedDialog
import com.capyreader.app.preferences.AppPreferences
import com.jocmp.capy.Account
import com.jocmp.capy.ArticleFilter
import com.jocmp.capy.ArticleStatus
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

/** Opens the rail from a page's menu button, or null when the rail is always on screen. */
val LocalOpenRail = compositionLocalOf<(() -> Unit)?> { null }

/** Stands beside [content] on wide windows. On phones it opens over it from the menu button. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppRail(
    navigator: Navigator,
    account: Account = koinInject(),
    appPreferences: AppPreferences = koinInject(),
    content: @Composable () -> Unit,
) {
    val isStanding = currentWindowAdaptiveInfoV2().windowSizeClass
        .isAtLeastBreakpoint(STANDING_MIN_WIDTH, STANDING_MIN_HEIGHT)
    // Separate, so a rail left expanded on a wide window doesn't open over the page on a narrow one.
    val standingState = rememberWideNavigationRailState()
    val modalState = rememberWideNavigationRailState()
    val state = if (isStanding) standingState else modalState
    val scope = rememberCoroutineScope()
    val isExpanded = state.targetValue == WideNavigationRailValue.Expanded
    var isAddFeedOpen by rememberSaveable { mutableStateOf(false) }

    val savedFeed by remember(account) {
        account.allFeeds.map { feeds -> feeds.find { it.isReadLater } }
    }.collectAsState(initial = null)

    val destinations = buildList {
        add(RailDestination(R.string.filter_unread, Icons.Rounded.Circle, listRoute(ArticleStatus.UNREAD)))
        add(RailDestination(R.string.feed_nav_drawer_title, Icons.Rounded.RssFeed, Route.Feeds))
        add(RailDestination(R.string.filter_starred, Icons.Rounded.Star, listRoute(ArticleStatus.STARRED)))
        savedFeed?.let { feed ->
            val filter = ArticleFilter.Feeds(feed.id, folderTitle = null, feedStatus = ArticleStatus.ALL)
            add(RailDestination(R.string.nav_saved, Icons.Rounded.Bookmark, Route.ArticleList(filter)))
        }
    }
    val selected = destinations.find { it.isSelected(navigator) }

    fun closeModal() {
        if (!isStanding) {
            scope.launch { state.collapse() }
        }
    }

    val header = @Composable {
        Column {
            IconButton(
                onClick = { scope.launch { state.toggle() } },
                modifier = Modifier.padding(start = 24.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Menu,
                    contentDescription = stringResource(R.string.nav_toggle_rail),
                )
            }
            ExtendedFloatingActionButton(
                onClick = {
                    closeModal()
                    isAddFeedOpen = true
                },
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
    }

    // The rail's own header slot doesn't scroll, which cuts pages off on short windows.
    val railContent = @Composable {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                header()
                Spacer(Modifier.height(40.dp))
                destinations.forEach { destination ->
                    WideNavigationRailItem(
                        selected = destination == selected,
                        onClick = {
                            closeModal()
                            navigator.resetTo(destination.route)
                        },
                        icon = { Icon(imageVector = destination.icon, contentDescription = null) },
                        label = { Text(stringResource(destination.title)) },
                        railExpanded = isExpanded,
                    )
                }
            }
            WideNavigationRailItem(
                selected = false,
                onClick = {
                    closeModal()
                    navigator.navigate(Route.Settings)
                },
                icon = { Icon(imageVector = Icons.Rounded.Settings, contentDescription = null) },
                label = { Text(stringResource(R.string.settings_top_bar_title)) },
                railExpanded = isExpanded,
            )
        }
    }

    CompositionLocalProvider(
        LocalOpenRail provides if (isStanding) null else ({ scope.launch { state.expand() } }),
    ) {
        Row(Modifier.fillMaxSize()) {
            if (isStanding) {
                WideNavigationRail(state = state) { railContent() }
            }
            Box(Modifier.weight(1f)) {
                content()
            }
        }
        if (!isStanding) {
            ModalWideNavigationRail(state = state, hideOnCollapse = true) { railContent() }
        }
    }

    if (isAddFeedOpen) {
        AddFeedDialog(
            onCancel = { isAddFeedOpen = false },
            onComplete = { feedID ->
                isAddFeedOpen = false
                navigator.openFromFeeds(
                    ArticleFilter.Feeds(feedID, folderTitle = null, feedStatus = appPreferences.feedStatus.get())
                )
            },
        )
    }
}

private data class RailDestination(
    @StringRes val title: Int,
    val icon: ImageVector,
    val route: Route,
) {
    fun isSelected(navigator: Navigator): Boolean {
        val filter = navigator.listFilter

        return when {
            navigator.isInFeeds || filter == null -> route == Route.Feeds
            route !is Route.ArticleList -> false
            filter is ArticleFilter.Articles && route.filter is ArticleFilter.Articles ->
                (filter.status == ArticleStatus.STARRED) == (route.filter.status == ArticleStatus.STARRED)

            filter is ArticleFilter.Feeds && route.filter is ArticleFilter.Feeds ->
                filter.feedID == route.filter.feedID

            else -> false
        }
    }
}

private fun listRoute(status: ArticleStatus) = Route.ArticleList(ArticleFilter.Articles(status))

private const val STANDING_MIN_WIDTH = 600

/** Leaves out phones in landscape, where the rail's pages don't fit. */
private const val STANDING_MIN_HEIGHT = 480
