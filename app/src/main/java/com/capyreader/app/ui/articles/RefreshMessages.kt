package com.capyreader.app.ui.articles

import androidx.compose.material3.SnackbarDuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.capyreader.app.R
import com.capyreader.app.ui.components.LocalSnackbarHost
import kotlinx.coroutines.launch

/** What a page has to tell the user about its last refresh. */
@Stable
class RefreshMessages {
    var isSkippedOnMobile by mutableStateOf(false)
        private set

    var isUnauthorized by mutableStateOf(false)
        private set

    private var isUnauthorizedDismissed = false

    fun report(outcome: RefreshOutcome) {
        when (outcome) {
            RefreshOutcome.FINISHED -> Unit
            RefreshOutcome.SKIPPED_ON_MOBILE -> isSkippedOnMobile = true
            RefreshOutcome.UNAUTHORIZED -> isUnauthorized = !isUnauthorizedDismissed
        }
    }

    fun clearSkipped() {
        isSkippedOnMobile = false
    }

    /** Asks for a password once per page, rather than after every failed refresh. */
    fun dismissUnauthorized() {
        isUnauthorizedDismissed = true
        isUnauthorized = false
    }
}

@Composable
fun RefreshMessagesHost(messages: RefreshMessages) {
    val snackbarHost = LocalSnackbarHost.current
    val scope = rememberCoroutineScope()
    val skippedMessage = stringResource(R.string.refresh_skipped_mobile)
    var isUpdatePasswordOpen by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(messages.isSkippedOnMobile) {
        if (messages.isSkippedOnMobile) {
            snackbarHost.showSnackbar(
                message = skippedMessage,
                withDismissAction = true,
                duration = SnackbarDuration.Short,
            )
            messages.clearSkipped()
        }
    }

    if (messages.isUnauthorized) {
        UnauthorizedAlertDialog(
            onConfirm = {
                messages.dismissUnauthorized()
                isUpdatePasswordOpen = true
            },
            onDismissRequest = messages::dismissUnauthorized,
        )
    }

    if (isUpdatePasswordOpen) {
        UpdateAuthDialog(
            onSuccess = { message ->
                isUpdatePasswordOpen = false
                scope.launch {
                    snackbarHost.showSnackbar(
                        message = message,
                        withDismissAction = true,
                        duration = SnackbarDuration.Short,
                    )
                }
            },
            onDismissRequest = { isUpdatePasswordOpen = false },
        )
    }
}
