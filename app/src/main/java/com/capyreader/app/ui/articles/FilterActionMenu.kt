package com.capyreader.app.ui.articles

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import com.capyreader.app.R
import com.capyreader.app.ui.LocalMarkAllReadButtonPosition
import com.capyreader.app.ui.articles.list.FeedActionMenu
import com.capyreader.app.ui.articles.list.FolderActionMenu
import com.capyreader.app.ui.articles.list.MarkAllReadButton
import com.capyreader.app.ui.fixtures.FeedSample
import com.capyreader.app.ui.fixtures.PreviewKoinApplication
import com.jocmp.capy.ArticleFilter
import com.jocmp.capy.ArticleStatus
import com.jocmp.capy.Feed
import com.jocmp.capy.accounts.Source

@Composable
fun FilterActionMenu(
    filter: ArticleFilter,
    currentFeed: Feed?,
    onRemoveFolder: (folderTitle: String, completion: (result: Result<Unit>) -> Unit) -> Unit,
    onChangeStatus: (status: ArticleStatus) -> Unit,
    onRequestSearch: () -> Unit,
    hideSearchIcon: Boolean,
    source: Source,
) {
    val markReadPosition = LocalMarkAllReadButtonPosition.current
    val (expanded, setMenuExpanded) = remember(filter) { mutableStateOf(false) }

    val closeMenu = {
        setMenuExpanded(false)
    }

    Row {
        Spacer(Modifier.width(48.dp))
        if (!hideSearchIcon) {
            IconButton(onClick = onRequestSearch) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = stringResource(R.string.filter_action_menu_search_articles)
                )
            }
        }

        if (filter.supportsUnreadOnly(currentFeed)) {
            UnreadOnlyButton(status = filter.status, onChangeStatus = onChangeStatus)
        }

        if (markReadPosition == MarkReadPosition.TOOLBAR && filter.supportsMarkAllRead) {
            MarkAllReadButton()
        }

        Box {
            if ((currentFeed != null && !currentFeed.isReadLater) || filter is ArticleFilter.Folders) {
                IconButton(onClick = { setMenuExpanded(true) }) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = stringResource(R.string.filter_action_menu_description)
                    )
                }
            }

            if (currentFeed != null && !currentFeed.isReadLater) {
                FeedActionMenu(
                    expanded = expanded,
                    feed = currentFeed,
                    onDismissMenuRequest = { closeMenu() },
                    showMarkAllRead = false,
                    source = source,
                )
            }

            if (filter is ArticleFilter.Folders) {
                FolderActionMenu(
                    expanded = expanded,
                    folderTitle = filter.folderTitle,
                    onDismissMenuRequest = { closeMenu() },
                    onRemoveRequest = onRemoveFolder,
                    showMarkAllRead = false,
                    source = source,
                )
            }
        }
    }
}

/** Unread spans every feed, where clearing it all at once is too easy to do by accident. */
val ArticleFilter.supportsMarkAllRead: Boolean
    get() = this != ArticleFilter.Articles(ArticleStatus.UNREAD)

private fun ArticleFilter.supportsUnreadOnly(currentFeed: Feed?): Boolean = when (this) {
    is ArticleFilter.Feeds -> currentFeed?.isReadLater != true
    is ArticleFilter.Folders, is ArticleFilter.SavedSearches -> true
    is ArticleFilter.Articles -> false
}

@Preview
@Composable
fun FeedActionsPreview(@PreviewParameter(FeedSample::class) feed: Feed) {
    PreviewKoinApplication {
        FilterActionMenu(
            onRemoveFolder = { _, _ -> },
            onChangeStatus = {},
            onRequestSearch = {},
            currentFeed = feed,
            filter = ArticleFilter.Feeds(
                feedID = feed.id,
                folderTitle = null,
                feedStatus = ArticleStatus.ALL
            ),
            hideSearchIcon = false,
            source = Source.LOCAL,
        )
    }
}
