package com.capyreader.app.ui.articles.feeds

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.capyreader.app.R
import com.capyreader.app.common.FeedGroup
import com.capyreader.app.preferences.AppPreferences
import com.capyreader.app.ui.articles.ListHeadline
import com.capyreader.app.ui.articles.SavedSearchRow
import com.capyreader.app.ui.articles.UnreadOnlyButton
import com.capyreader.app.ui.collectChangesWithCurrent
import com.capyreader.app.ui.savedSearchNavTitle
import com.jocmp.capy.ArticleFilter
import com.jocmp.capy.ArticleStatus
import com.jocmp.capy.Feed
import com.jocmp.capy.FeedList
import com.jocmp.capy.accounts.Source
import org.koin.compose.koinInject

/** What the rows of [feedSection] need besides the feeds. */
@Stable
class FeedSectionState(
    val current: ArticleFilter?,
    val source: Source,
    val onSelect: (filter: ArticleFilter) -> Unit,
    val onMarkAllRead: (filter: ArticleFilter) -> Unit,
    private val expandedGroups: Set<FeedGroup>,
) {
    fun isExpanded(group: FeedGroup) = group in expandedGroups
}

@Composable
fun expandedFeedGroups(appPreferences: AppPreferences = koinInject()): Set<FeedGroup> =
    FeedGroup.entries.filter {
        val expanded by appPreferences.pinFeedGroup(it).collectChangesWithCurrent()
        expanded
    }.toSet()

/** Placed above [feedSection], so its unread-only switch stays put while the feeds scroll. */
@Composable
fun FeedSectionTitle(appPreferences: AppPreferences = koinInject()) {
    val status by appPreferences.feedStatus.collectChangesWithCurrent()

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 28.dp, end = 16.dp, top = 16.dp)
    ) {
        Text(
            text = stringResource(R.string.feed_nav_drawer_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f),
        )
        UnreadOnlyButton(status = status, onChangeStatus = appPreferences.feedStatus::set)
    }
}

/** Every saved search, folder and feed as its own item, so that hundreds of them scroll well. */
fun LazyListScope.feedSection(feedList: FeedList, state: FeedSectionState) {
    if (feedList.isEmpty) {
        item(key = "empty") {
            Text(
                text = stringResource(R.string.article_list_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 28.dp, vertical = 8.dp),
            )
        }
    }

    feedGroup(FeedGroup.SAVED_SEARCHES, state.source.savedSearchNavTitle, feedList.savedSearches.isNotEmpty(), state) {
        items(feedList.savedSearches, key = { "search/${it.id}" }, contentType = { "search" }) { savedSearch ->
            SectionRow {
                SavedSearchRow(
                    savedSearch = savedSearch,
                    selected = state.current?.isSavedSearchSelected(savedSearch) == true,
                    onSelect = {
                        state.onSelect(ArticleFilter.SavedSearches(it.id, savedSearchStatus = ArticleStatus.ALL))
                    },
                )
            }
        }
    }

    feedGroup(FeedGroup.FOLDERS, R.string.nav_headline_folders, feedList.folders.isNotEmpty(), state) {
        feedList.folders.forEach { folder ->
            val filter = ArticleFilter.Folders(folder.title, folderStatus = ArticleStatus.ALL)

            item(key = "folder/${folder.title}", contentType = "folder") {
                SectionRow {
                    FolderRow(
                        folder = folder,
                        selected = state.current?.isFolderSelected(folder) == true,
                        onSelect = { state.onSelect(filter) },
                        onMarkAllRead = { state.onMarkAllRead(filter) },
                        source = state.source,
                    )
                }
            }
            if (folder.expanded) {
                feeds(folder.feeds, folderTitle = folder.title, state = state)
            }
        }
    }

    // Without other groups, the section's own title is enough.
    if (feedList.savedSearches.isEmpty() && feedList.folders.isEmpty()) {
        feeds(feedList.feeds, state = state)
    } else {
        feedGroup(FeedGroup.FEEDS, R.string.nav_headline_feeds, feedList.feeds.isNotEmpty(), state) {
            feeds(feedList.feeds, state = state)
        }
    }
}

private fun LazyListScope.feedGroup(
    group: FeedGroup,
    @StringRes title: Int,
    isShown: Boolean,
    state: FeedSectionState,
    content: LazyListScope.() -> Unit,
) {
    if (!isShown) {
        return
    }

    item(key = group, contentType = "group") {
        FeedGroupTitle(group = group, title = stringResource(title), expanded = state.isExpanded(group))
    }
    if (state.isExpanded(group)) {
        content()
    }
}

private fun LazyListScope.feeds(feeds: List<Feed>, state: FeedSectionState, folderTitle: String? = null) {
    items(feeds, key = { "feed/${folderTitle.orEmpty()}/${it.id}" }, contentType = { "feed" }) { feed ->
        val filter = ArticleFilter.Feeds(feed.id, folderTitle = folderTitle, feedStatus = ArticleStatus.ALL)

        SectionRow(indent = if (folderTitle == null) 0.dp else 16.dp) {
            FeedRow(
                feed = feed,
                selected = state.current?.isFeedSelected(feed) == true,
                onSelect = { state.onSelect(filter) },
                onMarkAllRead = { state.onMarkAllRead(filter) },
                source = state.source,
            )
        }
    }
}

@Composable
private fun LazyItemScope.SectionRow(indent: Dp = 0.dp, content: @Composable () -> Unit) {
    Box(
        Modifier
            .animateItem()
            .padding(start = 12.dp + indent, end = 12.dp)
    ) {
        content()
    }
}

@Composable
private fun FeedGroupTitle(
    group: FeedGroup,
    title: String,
    expanded: Boolean,
    appPreferences: AppPreferences = koinInject(),
) {
    val toggle = { appPreferences.pinFeedGroup(group).set(!expanded) }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 28.dp)
    ) {
        Box(
            Modifier
                .weight(1f)
                .clickable(
                    onClick = toggle,
                    role = Role.Button,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                )
        ) {
            ListHeadline(text = title)
        }
        IconDropdown(expanded = expanded, onClick = toggle)
    }
}
