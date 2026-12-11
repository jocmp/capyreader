package com.capyreader.app.ui.shortcuts

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState

/**
 * Handles keyboard shortcuts while in composition. Return true from [onAction] to consume the
 * action, or false to let a handler in an earlier [ShortcutScope] take it.
 */
@Composable
fun KeyboardShortcutHandler(
    scope: ShortcutScope,
    enabled: Boolean = true,
    onAction: (ShortcutAction) -> Boolean,
) {
    val shortcuts = LocalKeyboardShortcuts.current
    val currentOnAction by rememberUpdatedState(onAction)

    DisposableEffect(shortcuts, scope, enabled) {
        if (!enabled) {
            return@DisposableEffect onDispose {}
        }

        val unregister = shortcuts.register(scope) { currentOnAction(it) }

        onDispose { unregister() }
    }
}
