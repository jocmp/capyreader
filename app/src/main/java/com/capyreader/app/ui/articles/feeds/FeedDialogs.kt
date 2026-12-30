package com.capyreader.app.ui.articles.feeds

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import com.capyreader.app.R
import com.capyreader.app.ui.articles.EditFolderDialog
import com.capyreader.app.ui.articles.RemoveFeedDialog
import com.capyreader.app.ui.articles.RemoveFolderDialog
import com.capyreader.app.ui.articles.feeds.edit.EditFeedDialog
import com.capyreader.app.ui.components.localSnackbarDisplay
import com.jocmp.capy.Feed

sealed interface FeedDialog {
    data class EditFeed(val feed: Feed) : FeedDialog

    data class RemoveFeed(val feed: Feed) : FeedDialog

    data class EditFolder(val title: String) : FeedDialog

    data class RemoveFolder(val title: String) : FeedDialog
}

/**
 * The dialog opened from a feed or folder's menu. Belongs to the page, since the row it was opened
 * from can leave the list at any time. A view model so it survives rotation without saving the feed,
 * whose icon can be too large for saved state.
 */
class FeedDialogs : ViewModel() {
    var current by mutableStateOf<FeedDialog?>(null)
        private set

    fun open(dialog: FeedDialog) {
        current = dialog
    }

    fun close() {
        current = null
    }
}

val LocalFeedDialogs = compositionLocalOf { FeedDialogs() }

/** Shows the open dialog, and closes it on leaving [page]. Place it once, next to the content. */
@Composable
fun FeedDialogHost(page: Any) {
    val dialogs = LocalFeedDialogs.current
    val activity = LocalActivity.current
    val feedActions = LocalFeedActions.current
    val folderActions = LocalFolderActions.current
    val showSnackbar = localSnackbarDisplay()
    val removeFeedError = stringResource(R.string.feed_action_unsubscribe_error)
    val editFolderSuccess = stringResource(R.string.folder_action_edit_success)
    val editFolderError = stringResource(R.string.folder_action_edit_error)
    val removeFolderError = stringResource(R.string.delete_folder_error)

    DisposableEffect(dialogs, page) {
        onDispose {
            if (activity?.isChangingConfigurations != true) {
                dialogs.close()
            }
        }
    }

    when (val dialog = dialogs.current) {
        is FeedDialog.EditFeed -> EditFeedDialog(
            feed = dialog.feed,
            onDismiss = dialogs::close,
        )

        is FeedDialog.RemoveFeed -> RemoveFeedDialog(
            feed = dialog.feed,
            onConfirm = {
                dialogs.close()
                feedActions.removeFeed(dialog.feed.id) { result ->
                    if (result.isFailure) {
                        showSnackbar(removeFeedError)
                    }
                }
            },
            onDismissRequest = dialogs::close,
        )

        is FeedDialog.EditFolder -> EditFolderDialog(
            folderTitle = dialog.title,
            onDismiss = dialogs::close,
            onSubmit = { form ->
                folderActions.renameFolder(form) { result ->
                    showSnackbar(if (result.isSuccess) editFolderSuccess else editFolderError)
                }
            },
        )

        is FeedDialog.RemoveFolder -> RemoveFolderDialog(
            folderTitle = dialog.title,
            onConfirm = {
                dialogs.close()
                folderActions.removeFolder(dialog.title) { result ->
                    if (result.isFailure) {
                        showSnackbar(removeFolderError)
                    }
                }
            },
            onDismissRequest = dialogs::close,
        )

        null -> Unit
    }
}
