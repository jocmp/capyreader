package com.capyreader.app.ui.articles

import androidx.compose.runtime.Composable
import androidx.compose.ui.window.Dialog
import com.capyreader.app.ui.components.DialogCard
import com.jocmp.capy.EditFolderFormEntry

@Composable
fun EditFolderDialog(
    folderTitle: String,
    isOpen: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (form: EditFolderFormEntry) -> Unit,
) {
    if (isOpen) {
        Dialog(onDismissRequest = onDismiss) {
            DialogCard {
                EditFolderView(
                    folderTitle = folderTitle,
                    onSubmit = {
                        onDismiss()
                        onSubmit(it)
                    },
                    onCancel = onDismiss
                )
            }
        }
    }
}
