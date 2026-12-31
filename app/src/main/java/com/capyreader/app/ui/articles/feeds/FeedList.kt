package com.capyreader.app.ui.articles.feeds

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material3.DrawerDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.capyreader.app.R
import com.capyreader.app.common.FeedGroup
import com.capyreader.app.ui.articles.AddFeedButton
import com.capyreader.app.ui.articles.ArticleStatusIcon
import com.capyreader.app.ui.articles.CountBadge
import com.capyreader.app.ui.articles.ListTitle
import com.capyreader.app.ui.articles.SavedSearchRow
import com.capyreader.app.ui.articles.list.MarkAllReadMenu
import com.capyreader.app.ui.fixtures.PreviewKoinApplication
import com.capyreader.app.ui.isAtLeastMediumHeight
import com.capyreader.app.ui.navigationTitle
import com.capyreader.app.ui.savedSearchNavTitle
import com.capyreader.app.ui.theme.CapyTheme
import com.capyreader.app.ui.theme.LocalAppTheme
import com.jocmp.capy.ArticleFilter
import com.jocmp.capy.Feed
import com.jocmp.capy.Folder
import com.jocmp.capy.SavedSearch
import com.jocmp.capy.accounts.Source

/** Material 3 elevation level 2, used for surfaces with content scrolled under them. */
private val ScrolledUnderElevation = 3.dp

private val FadeHeight = 16.dp

@Composable
fun FeedList(
    source: Source,
    filter: ArticleFilter,
    statusCount: Long,
    todayCount: Long,
    folders: List<Folder> = emptyList(),
    feeds: List<Feed> = emptyList(),
    readLaterFeed: Feed? = null,
    savedSearches: List<SavedSearch> = emptyList(),
    onFilterSelect: () -> Unit,
    onSelectToday: () -> Unit,
    onSelectSavedSearch: (search: SavedSearch) -> Unit,
    refreshState: AngleRefreshState,
    onRefresh: () -> Unit,
    onSelectFolder: (folder: Folder) -> Unit,
    onSelectFeed: (feed: Feed, folderTitle: String?) -> Unit,
    onMarkAllRead: (filter: ArticleFilter) -> Unit,
    onFeedAdded: (feedID: String) -> Unit,
    onBeforeFeedAdd: () -> Unit = {},
    onNavigateToSettings: () -> Unit,
) {
    val scrollState = rememberScrollState()
    val buttonState = rememberRefreshButtonState(refreshState)

    // Short windows, like a phone in landscape, scroll as a whole to leave room for the list
    val isHeaderSticky = isAtLeastMediumHeight()

    Column(
        Modifier
            .fillMaxSize()
            .then(if (isHeaderSticky) Modifier else Modifier.verticalScroll(scrollState))
    ) {
        FeedListHeader(isScrolledUnder = isHeaderSticky && scrollState.canScrollBackward) {
            Row(
                modifier = Modifier
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CapyIcon()
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { onNavigateToSettings() }) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = stringResource(R.string.settings)
                        )
                    }
                    IconButton(onClick = { onRefresh() }) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.feed_nav_drawer_refresh_all),
                            modifier = Modifier.graphicsLayer {
                                rotationZ = buttonState.iconRotation
                            }
                        )
                    }
                    AddFeedButton(
                        iconOnly = true,
                        onComplete = { onFeedAdded(it) },
                        onBeforeAdd = onBeforeFeedAdd,
                    )
                }
            }

            Box {
                val (showArticlesMenu, setShowArticlesMenu) = remember { mutableStateOf(false) }

                DrawerItem(
                    icon = { ArticleStatusIcon(status = filter.status) },
                    label = {
                        ListTitle(
                            stringResource(filter.status.navigationTitle),
                        )
                    },
                    badge = { CountBadge(count = statusCount) },
                    selected = filter.hasArticlesSelected(),
                    onClick = { onFilterSelect() },
                    onLongClick = { setShowArticlesMenu(true) },
                )

                MarkAllReadMenu(
                    expanded = showArticlesMenu,
                    onDismiss = { setShowArticlesMenu(false) },
                    onMarkAllRead = {
                        onMarkAllRead(ArticleFilter.Articles(articleStatus = filter.status))
                    },
                )
            }

            Box {
                val (showTodayMenu, setShowTodayMenu) = remember { mutableStateOf(false) }

                DrawerItem(
                    icon = {
                        Icon(
                            Icons.Rounded.Today,
                            contentDescription = null
                        )
                    },
                    label = {
                        ListTitle(
                            stringResource(R.string.filter_today),
                        )
                    },
                    badge = { CountBadge(count = todayCount) },
                    selected = filter.hasTodaySelected(),
                    onClick = { onSelectToday() },
                    onLongClick = { setShowTodayMenu(true) },
                )

                MarkAllReadMenu(
                    expanded = showTodayMenu,
                    onDismiss = { setShowTodayMenu(false) },
                    onMarkAllRead = {
                        onMarkAllRead(ArticleFilter.Today(filter.status))
                    },
                )
            }

            if (readLaterFeed != null) {
                Box {
                    val (showReadLaterMenu, setShowReadLaterMenu) = remember { mutableStateOf(false) }

                    DrawerItem(
                        icon = {
                            Icon(
                                Icons.Rounded.Bookmark,
                                contentDescription = null
                            )
                        },
                        label = {
                            ListTitle(
                                stringResource(R.string.filter_read_later),
                            )
                        },
                        badge = { CountBadge(count = readLaterFeed.count) },
                        selected = filter.isFeedSelected(readLaterFeed),
                        onClick = { onSelectFeed(readLaterFeed, null) },
                        onLongClick = { setShowReadLaterMenu(true) },
                    )

                    MarkAllReadMenu(
                        expanded = showReadLaterMenu,
                        onDismiss = { setShowReadLaterMenu(false) },
                        onMarkAllRead = {
                            onMarkAllRead(
                                ArticleFilter.Feeds(
                                    feedID = readLaterFeed.id,
                                    folderTitle = null,
                                    feedStatus = filter.status,
                                )
                            )
                        },
                    )
                }
            }
        }

        Column(
            Modifier
                .then(
                    if (isHeaderSticky) {
                        Modifier
                            .weight(1f)
                            .verticalScroll(scrollState)
                    } else {
                        Modifier
                    }
                )
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
        ) {
            if (savedSearches.isNotEmpty()) {
                FeedGroupList(
                    type = FeedGroup.SAVED_SEARCHES,
                    title = stringResource(source.savedSearchNavTitle),
                ) {
                    savedSearches.forEach {
                        SavedSearchRow(
                            onSelect = onSelectSavedSearch,
                            selected = filter.isSavedSearchSelected(it),
                            savedSearch = it,
                        )
                    }
                }
            }

            if (folders.isNotEmpty()) {
                if (savedSearches.isNotEmpty()) {
                    FeedListDivider()
                }
                FeedGroupList(
                    type = FeedGroup.FOLDERS,
                    title = stringResource(R.string.nav_headline_folders)
                ) {
                    folders.forEach { folder ->
                        FolderRow(
                            folder = folder,
                            onFolderSelect = onSelectFolder,
                            onFeedSelect = { feed ->
                                onSelectFeed(feed, folder.title)
                            },
                            onMarkAllRead = onMarkAllRead,
                            filter = filter,
                            source = source,
                        )
                    }
                }
            }

            if (feeds.isNotEmpty()) {
                if (savedSearches.isNotEmpty() || folders.isNotEmpty()) {
                    FeedListDivider()
                }
                FeedGroupList(
                    type = FeedGroup.FEEDS,
                    title = stringResource(R.string.nav_headline_feeds),
                ) {
                    feeds.forEach { feed ->
                        FeedRow(
                            feed = feed,
                            onSelect = {
                                onSelectFeed(it, null)
                            },
                            onMarkAllRead = {
                                onMarkAllRead(
                                    ArticleFilter.Feeds(
                                        feedID = feed.id,
                                        folderTitle = null,
                                        feedStatus = filter.status,
                                    )
                                )
                            },
                            selected = filter.isFeedSelected(feed),
                            source = source,
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun FeedListHeader(
    isScrolledUnder: Boolean,
    content: @Composable ColumnScope.() -> Unit,
) {
    val isDark = LocalAppTheme.current.isDark
    val containerColor = DrawerDefaults.modalContainerColor
    val scrolledUnder by animateFloatAsState(
        targetValue = if (isScrolledUnder) 1f else 0f,
        label = "FeedListHeaderScrolledUnder",
    )

    Surface(
        color = containerColor,
        shadowElevation = if (isDark) 0.dp else ScrolledUnderElevation * scrolledUnder,
        modifier = Modifier
            // Draws the shadow or fade over the list, which is placed after the header
            .zIndex(1f)
            .drawWithContent {
                // Keeps the shadow off the top edge, below the status bar
                clipRect(bottom = size.height * 2) {
                    this@drawWithContent.drawContent()
                }

                // A shadow doesn't show on a dark surface, so the list fades out instead
                if (isDark && scrolledUnder > 0f) {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(containerColor, containerColor.copy(alpha = 0f)),
                            startY = size.height,
                            endY = size.height + FadeHeight.toPx(),
                        ),
                        topLeft = Offset(x = 0f, y = size.height),
                        size = Size(width = size.width, height = FadeHeight.toPx()),
                        alpha = scrolledUnder,
                    )
                }
            },
    ) {
        Column(
            modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
            content = content,
        )
    }
}

@Composable
private fun FeedListDivider() {
    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
}

@Preview
@Composable
fun FeedListPreview() {
    PreviewKoinApplication {
        CapyTheme {
            FeedList(
                source = Source.LOCAL,
                onSelectFolder = {},
                onSelectFeed = { _, _ -> },
                onNavigateToSettings = {},
                onRefresh = {},
                onFilterSelect = {},
                onSelectToday = {},
                filter = ArticleFilter.default(),
                statusCount = 10,
                todayCount = 5,
                onMarkAllRead = {},
                onFeedAdded = {},
                onSelectSavedSearch = {},
                refreshState = AngleRefreshState.STOPPED,
            )
        }
    }
}
