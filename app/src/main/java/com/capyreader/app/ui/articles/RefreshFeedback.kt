package com.capyreader.app.ui.articles

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.capyreader.app.R
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

/** A skipped refresh's snackbar and the expired login dialogs, for a pane without the list beside it. */
@Composable
fun RefreshFeedback(
    snackbarHostState: SnackbarHostState,
    refresher: ArticleRefresh = koinInject(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val skipReason by refresher.skipReason.collectAsStateWithLifecycle()
    val unauthorized by refresher.showUnauthorizedMessage.collectAsStateWithLifecycle()
    val (isUpdateAuthOpen, setUpdateAuthOpen) = rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(skipReason) {
        val reason = skipReason ?: return@LaunchedEffect
        val message = when (reason) {
            RefreshSkipReason.Mobile -> context.getString(R.string.refresh_skipped_mobile)
        }
        snackbarHostState.showSnackbar(
            message = message,
            withDismissAction = true,
            duration = SnackbarDuration.Short,
        )
        refresher.clearSkipReason()
    }

    if (unauthorized == ArticleRefresh.UnauthorizedMessageState.SHOW) {
        UnauthorizedAlertDialog(
            onConfirm = {
                refresher.dismissUnauthorizedMessage()
                setUpdateAuthOpen(true)
            },
            onDismissRequest = refresher::dismissUnauthorizedMessage,
        )
    }

    if (isUpdateAuthOpen) {
        UpdateAuthDialog(
            onSuccess = { message ->
                setUpdateAuthOpen(false)
                scope.launch {
                    snackbarHostState.showSnackbar(message = message, withDismissAction = true)
                }
            },
            onDismissRequest = { setUpdateAuthOpen(false) },
        )
    }
}
