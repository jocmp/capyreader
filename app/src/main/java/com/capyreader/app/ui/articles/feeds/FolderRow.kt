package com.capyreader.app.ui.articles.feeds

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.tooling.preview.Preview
import com.capyreader.app.ui.articles.CountBadge
import com.capyreader.app.ui.articles.ListTitle
import com.capyreader.app.ui.articles.list.FolderActionMenu
import com.capyreader.app.ui.fixtures.FolderPreviewFixture
import com.jocmp.capy.Folder
import com.jocmp.capy.accounts.Source

@Composable
fun FolderRow(
    folder: Folder,
    selected: Boolean,
    onSelect: () -> Unit,
    onMarkAllRead: () -> Unit,
    source: Source,
) {
    val actions = LocalFolderActions.current
    val (showMenu, setShowMenu) = remember { mutableStateOf(false) }
    val showFolderBadge = folder.feeds.any { it.showUnreadBadge && it.count > 0 }

    Box {
        DrawerItem(
            selected = selected,
            onClick = onSelect,
            onLongClick = { setShowMenu(true) },
            badge = {
                CountBadge(count = folder.count, showBadge = showFolderBadge)
            },
            icon = {
                IconDropdown(
                    expanded = folder.expanded,
                    onClick = { actions.updateExpanded(folder.title, !folder.expanded) }
                )
            },
            label = {
                ListTitle(folder.title)
            },
        )

        FolderActionMenu(
            expanded = showMenu,
            folderTitle = folder.title,
            onDismissMenuRequest = { setShowMenu(false) },
            onMarkAllRead = onMarkAllRead,
            source = source,
        )
    }
}

@Preview
@Composable
fun FolderRowPreview() {
    MaterialTheme {
        FolderRow(
            folder = FolderPreviewFixture().values.first(),
            selected = true,
            onSelect = {},
            onMarkAllRead = {},
            source = Source.LOCAL,
        )
    }
}
