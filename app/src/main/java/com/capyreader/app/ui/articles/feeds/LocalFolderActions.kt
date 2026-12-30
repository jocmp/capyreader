package com.capyreader.app.ui.articles.feeds

import androidx.compose.runtime.compositionLocalOf
import com.jocmp.capy.EditFolderFormEntry
import com.jocmp.capy.Folder

val LocalFolderActions = compositionLocalOf { FolderActions() }

data class FolderActions(
    val updateExpanded: (folderName: String, expanded: Boolean) -> Unit = { _, _ -> },
    val removeFolder: (folderTitle: String, completion: (Result<Unit>) -> Unit) -> Unit = { _, _ -> },
    val renameFolder: (form: EditFolderFormEntry, completion: (Result<Folder>) -> Unit) -> Unit = { _, _ -> },
)
