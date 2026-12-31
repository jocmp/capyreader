package com.capyreader.app.ui.articles

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme.motionScheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.itemKey
import com.capyreader.app.R
import com.capyreader.app.common.asState
import com.capyreader.app.preferences.AppPreferences
import com.capyreader.app.ui.isSinglePane
import com.jocmp.capy.Article
import com.jocmp.capy.MarkRead
import com.jocmp.capy.articles.SortOrder
import kotlinx.coroutines.delay
import org.koin.compose.koinInject
import java.time.LocalDateTime

@Composable
fun ArticleList(
    articles: LazyPagingItems<Article>,
    onSelect: (article: Article) -> Unit,
    selectedArticleKey: String?,
    listState: LazyListState,
    onMarkAllRead: (range: MarkRead) -> Unit = {},
    enableMarkReadOnScroll: Boolean = false,
    dimReadArticles: Boolean = true,
    showNewArticles: Boolean = false,
    scrollToTop: () -> Unit = {},
    contentPadding: PaddingValues = PaddingValues(),
    grouped: Boolean = false,
    feedsWithMore: Set<String> = emptySet(),
    onOpenFeed: (feedID: String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val articleOptions = rememberArticleOptions().copy(
        dim = dimReadArticles,
        grouped = grouped,
    )
    val currentTime = rememberCurrentTime()
    val localDensity = LocalDensity.current
    var listHeight by remember { mutableStateOf(0.dp) }

    Box(modifier.fillMaxSize()) {
        key(listState) {
            ArticleListScrollbar(listState = listState) {
                LazyColumn(
                    state = listState,
                    contentPadding = contentPadding,
                    modifier = Modifier
                        .fillMaxSize()
                        .onGloballyPositioned { coordinates ->
                            listHeight = with(localDensity) { coordinates.size.height.toDp() }
                        }
                ) {
                    items(count = articles.itemCount, key = articles.itemKey { it.id }) { index ->
                        val item = articles[index]

                        Box(Modifier.animateItem()) {
                            if (item == null) {
                                PlaceholderArticleRow(articleOptions.imagePreview)
                            } else {
                                val row = @Composable {
                                    ArticleRow(
                                        article = item,
                                        index = index,
                                        selected = selectedArticleKey == item.id,
                                        onSelect = {
                                            onSelect(item)
                                        },
                                        onMarkAllRead = onMarkAllRead,
                                        currentTime = currentTime,
                                        options = articleOptions
                                    )
                                }

                                if (grouped) {
                                    CuratedFeedGroup(
                                        articles = articles,
                                        index = index,
                                        article = item,
                                        showIcon = articleOptions.showIcon,
                                        hasMore = item.feedID in feedsWithMore,
                                        onOpenFeed = onOpenFeed,
                                        row = row,
                                    )
                                } else {
                                    row()
                                }
                            }
                        }
                    }

                    if (enableMarkReadOnScroll && articles.itemCount > 0) {
                        item {
                            FeedOverScrollBox(height = listHeight)
                        }
                    } else {
                        item {
                            Spacer(Modifier.height(120.dp))
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = showNewArticles,
            enter = slideInVertically(animationSpec = motionScheme.defaultSpatialSpec()) { -it } +
                fadeIn(animationSpec = motionScheme.defaultEffectsSpec()),
            exit = slideOutVertically(animationSpec = motionScheme.fastSpatialSpec()) { -it } +
                fadeOut(animationSpec = motionScheme.fastEffectsSpec()),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 8.dp),
        ) {
            NewArticlesButton(onClick = scrollToTop)
        }
    }
}

/**
 * In a two-pane layout the list stays beside the reader, so keep the selected article in view
 * (e.g. when stepping next/previous) by scrolling to it when it isn't already visible.
 */
/**
 * Keeps the list on the open article. A new sort order leaves the list at the top, and it follows
 * the article again once its row is in view.
 */
@Composable
fun ScrollToSelectedArticleEffect(
    selectedArticleKey: String?,
    articles: LazyPagingItems<Article>,
    listState: LazyListState,
    sortOrder: SortOrder = SortOrder.default,
) {
    var followedSortOrder by remember { mutableStateOf(sortOrder) }
    val isSinglePane = isSinglePane()

    LaunchedEffect(selectedArticleKey, isSinglePane, articles.itemCount, sortOrder) {
        if (isSinglePane || selectedArticleKey == null) {
            followedSortOrder = sortOrder
            return@LaunchedEffect
        }
        // The list may not have laid out the new order yet.
        withFrameNanos {}

        val index = articles.itemSnapshotList.indexOfFirst { it?.id == selectedArticleKey }

        if (listState.layoutInfo.visibleItemsInfo.any { it.index == index }) {
            followedSortOrder = sortOrder
        } else if (index > -1 && followedSortOrder == sortOrder) {
            listState.animateScrollToItem(index)
        }
    }
}

@Composable
fun FeedOverScrollBox(height: Dp) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(height)
    ) {
        Text(
            stringResource(R.string.end_of_feed_text),
            fontStyle = FontStyle.Italic,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 32.dp)
        )
    }
}

@Composable
fun rememberCurrentTime(): LocalDateTime {
    var currentTime by remember { mutableStateOf(LocalDateTime.now()) }

    LaunchedEffect(Unit) {
        while (true) {
            currentTime = LocalDateTime.now()
            delay(30 * 60 * 1_000)
        }
    }

    return currentTime
}

@Composable
fun rememberArticleOptions(appPreferences: AppPreferences = koinInject()): ArticleRowOptions {
    val options = appPreferences.articleListOptions
    val showSummary by options.showSummary.asState()
    val showIcon by options.showFeedIcons.asState()
    val showFeedName by options.showFeedName.asState()
    val imagePreview by options.imagePreview.asState()
    val fontScale by options.fontScale.asState()
    val shortenTitles by options.shortenTitles.asState()
    val accentColors by appPreferences.accentColors.asState()

    return ArticleRowOptions(
        showSummary = showSummary,
        showIcon = showIcon,
        showFeedName = showFeedName,
        imagePreview = imagePreview,
        fontScale = fontScale,
        shortenTitles = shortenTitles,
        accentColors = accentColors,
    )
}
