package com.capyreader.app.ui.articles.list

import androidx.compose.material3.DropdownMenu
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import com.capyreader.app.ui.articles.FeedActionMenuItems
import com.capyreader.app.ui.articles.feeds.FeedDialog
import com.capyreader.app.ui.articles.feeds.LocalFeedActions
import com.capyreader.app.ui.articles.feeds.LocalFeedDialogs
import com.jocmp.capy.Feed
import com.jocmp.capy.accounts.Source
import com.jocmp.capy.common.launchUI

@Composable
fun FeedActionMenu(
    onDismissMenuRequest: () -> Unit,
    feed: Feed,
    expanded: Boolean,
    onMarkAllRead: () -> Unit = {},
    showMarkAllRead: Boolean = true,
    source: Source = Source.LOCAL,
) {
    val actions = LocalFeedActions.current
    val scope = rememberCoroutineScope()
    val dialogs = LocalFeedDialogs.current

    fun onToggleOpenInBrowser() {
        onDismissMenuRequest()
        scope.launchUI {
            actions.updateOpenInBrowser(feed.id, !feed.openArticlesInBrowser)
        }
    }

    fun onToggleUnreadBadge() {
        onDismissMenuRequest()
        scope.launchUI {
            actions.toggleUnreadBadge(feed.id, !feed.showUnreadBadge)
        }
    }

    fun onReloadIcon() {
        onDismissMenuRequest()
        scope.launchUI {
            actions.reloadIcon(feed.id)
        }
    }

    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissMenuRequest,
    ) {
        FeedActionMenuItems(
            feed = feed,
            onEdit = { dialogs.open(FeedDialog.EditFeed(feed)) },
            onReloadIcon = { onReloadIcon() },
            onRemoveRequest = { dialogs.open(FeedDialog.RemoveFeed(feed)) },
            onMenuClose = onDismissMenuRequest,
            onToggleOpenInBrowser = {
                onToggleOpenInBrowser()
            },
            onToggleUnreadBadge = {
                onToggleUnreadBadge()
            },
            onMarkAllRead = onMarkAllRead,
            showMarkAllRead = showMarkAllRead,
            showReloadIcon = source == Source.LOCAL,
        )
    }
}
