package com.capyreader.app.ui.articles.list

import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.capyreader.app.R
import com.capyreader.app.ui.articles.feeds.FeedDialog
import com.capyreader.app.ui.articles.feeds.LocalFeedDialogs
import com.jocmp.capy.accounts.Source

@Composable
fun FolderActionMenu(
    onDismissMenuRequest: () -> Unit,
    folderTitle: String,
    onMarkAllRead: () -> Unit = {},
    showMarkAllRead: Boolean = true,
    expanded: Boolean,
    source: Source,
) {
    val dialogs = LocalFeedDialogs.current

    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissMenuRequest,
    ) {
        if (showMarkAllRead) {
            DropdownMenuItem(
                text = {
                    Text(stringResource(R.string.action_mark_all_read))
                },
                onClick = {
                    onMarkAllRead()
                    onDismissMenuRequest()
                }
            )
            HorizontalDivider()
        }
        DropdownMenuItem(
            text = {
                Text(stringResource(R.string.folder_action_edit))
            },
            onClick = {
                onDismissMenuRequest()
                dialogs.open(FeedDialog.EditFolder(folderTitle))
            }
        )
        if (source.supportsTagDeletion) {
            DropdownMenuItem(
                text = {
                    Text(stringResource(R.string.folder_action_delete_title))
                },
                onClick = {
                    onDismissMenuRequest()
                    dialogs.open(FeedDialog.RemoveFolder(folderTitle))
                }
            )
        }
    }
}
