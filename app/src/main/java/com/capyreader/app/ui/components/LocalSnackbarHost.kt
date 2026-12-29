package com.capyreader.app.ui.components

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.jocmp.capy.common.launchUI

val LocalSnackbarHost = compositionLocalOf { SnackbarHostState() }

@Composable
fun localSnackbarDisplay(): (message: String) -> Unit {
    val snackbar = LocalSnackbarHost.current
    // The page's, since the row or menu that asks can be gone by the time there's a result.
    val scope = LocalLifecycleOwner.current.lifecycleScope

    return { message: String ->
        scope.launchUI {
            snackbar.showSnackbar(message)
        }
    }
}
