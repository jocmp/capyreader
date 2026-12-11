package com.capyreader.app.ui.shortcuts

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.ui.window.Dialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.capyreader.app.R
import com.capyreader.app.ui.theme.CapyTheme

@Composable
fun KeyboardShortcutsOverlay() {
    val shortcuts = LocalKeyboardShortcuts.current

    if (shortcuts.isHelpVisible) {
        KeyboardShortcutsDialog(onDismissRequest = { shortcuts.isHelpVisible = false })
    }
}

@Composable
fun KeyboardShortcutsDialog(onDismissRequest: () -> Unit) {
    val focusRequester = remember { FocusRequester() }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = AlertDialogDefaults.shape,
            color = AlertDialogDefaults.containerColor,
            tonalElevation = AlertDialogDefaults.TonalElevation,
            modifier = Modifier
                .padding(24.dp)
                .widthIn(max = GroupWidth * 2 + ColumnSpacing + DialogPadding * 2)
                .focusRequester(focusRequester)
                .focusable()
                .onKeyEvent { event ->
                    // The dialog has its own window, so "?" closes it here rather than in the activity.
                    val isHelpKey = event.utf16CodePoint == '?'.code

                    if (isHelpKey && event.type == KeyEventType.KeyDown) {
                        onDismissRequest()
                    }

                    isHelpKey
                },
        ) {
            Column(Modifier.padding(DialogPadding)) {
                Text(
                    text = stringResource(R.string.keyboard_shortcuts_title),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(bottom = 16.dp),
                )

                Box(
                    Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                ) {
                    ShortcutGroups()
                }

                TextButton(
                    onClick = onDismissRequest,
                    modifier = Modifier
                        .align(Alignment.End)
                        .padding(top = 16.dp),
                ) {
                    Text(stringResource(android.R.string.ok))
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }
}

@Composable
private fun ShortcutGroups() {
    BoxWithConstraints {
        if (maxWidth >= GroupWidth * 2 + ColumnSpacing) {
            val (left, right) = shortcutCatalog.chunked((shortcutCatalog.size + 1) / 2)

            Row(horizontalArrangement = Arrangement.spacedBy(ColumnSpacing)) {
                GroupColumn(left, Modifier.width(GroupWidth))
                GroupColumn(right, Modifier.width(GroupWidth))
            }
        } else {
            GroupColumn(shortcutCatalog, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun GroupColumn(groups: List<ShortcutGroup>, modifier: Modifier) {
    Column(
        verticalArrangement = Arrangement.spacedBy(24.dp),
        modifier = modifier,
    ) {
        groups.forEach { group ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(group.title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )

                group.entries.forEach { entry ->
                    ShortcutRow(entry)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShortcutRow(entry: ShortcutEntry) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = stringResource(entry.description),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            entry.keys.forEach { key ->
                KeyCap(key.label)
            }
        }
    }
}

@Composable
private fun KeyCap(label: String) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
        Text(
            text = label,
            fontFamily = FontFamily.Monospace,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

private val GroupWidth = 340.dp

private val ColumnSpacing = 40.dp

private val DialogPadding = 24.dp

@Preview(widthDp = 900, heightDp = 700)
@Composable
private fun KeyboardShortcutsDialogPreview() {
    CapyTheme {
        KeyboardShortcutsDialog(onDismissRequest = {})
    }
}
