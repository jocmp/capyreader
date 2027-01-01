package com.capyreader.app.ui.articles

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import androidx.paging.compose.LazyPagingItems
import com.capyreader.app.R
import com.capyreader.app.ui.fixtures.ArticleSample
import com.capyreader.app.ui.fixtures.PreviewKoinApplication
import com.capyreader.app.ui.theme.CapyTheme
import com.jocmp.capy.Article

/**
 * Adds the feed's header above its first row and "Show more" below its last. They share the list
 * item of the row they belong to, so that list indexes still match article indexes.
 */
@Composable
fun CuratedFeedGroup(
    articles: LazyPagingItems<Article>,
    index: Int,
    article: Article,
    showIcon: Boolean,
    hasMore: Boolean,
    onOpenFeed: (feedID: String) -> Unit,
    row: @Composable () -> Unit,
) {
    // A null neighbor hasn't loaded, so where the group ends isn't known yet.
    val isFirst = index == 0 || articles.peek(index - 1).startsNewGroup(article)
    val isLast = index == articles.itemCount - 1 || articles.peek(index + 1).startsNewGroup(article)

    Column {
        if (isFirst) {
            CuratedFeedHeader(
                article = article,
                showIcon = showIcon,
                onClick = { onOpenFeed(article.feedID) },
            )
        }

        row()

        if (isLast && hasMore) {
            ShowMoreButton(
                showIcon = showIcon,
                onClick = { onOpenFeed(article.feedID) },
            )
        }
    }
}

private fun Article?.startsNewGroup(article: Article) = this != null && feedID != article.feedID

@Composable
private fun CuratedFeedHeader(
    article: Article,
    showIcon: Boolean,
    onClick: () -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(start = 16.dp, end = 20.dp, top = 12.dp, bottom = 4.dp)
            .semantics { heading() },
    ) {
        if (showIcon) {
            FaviconBadge(article.faviconURL, size = 14.dp)
        }
        Text(
            text = article.displayFeedName(LocalContext.current),
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ShowMoreButton(
    showIcon: Boolean,
    onClick: () -> Unit,
) {
    // Lines the label up with the titles, less the button's own padding.
    TextButton(
        onClick = onClick,
        modifier = Modifier.padding(start = if (showIcon) 36.dp else 4.dp),
    ) {
        Text(stringResource(R.string.article_list_show_more))
    }
}

@Preview
@Composable
private fun CuratedFeedGroupPreview(@PreviewParameter(ArticleSample::class) article: Article) {
    PreviewKoinApplication {
        CapyTheme {
            Surface {
                Column {
                    CuratedFeedHeader(article = article, showIcon = true, onClick = {})
                    ShowMoreButton(showIcon = true, onClick = {})
                }
            }
        }
    }
}
