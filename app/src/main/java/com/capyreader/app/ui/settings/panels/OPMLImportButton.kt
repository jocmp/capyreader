package com.capyreader.app.ui.settings.panels

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.tooling.preview.Preview
import com.capyreader.app.R
import com.capyreader.app.notifications.Notifications
import com.capyreader.app.ui.theme.CapyTheme

@Composable
fun OPMLImportButton(
    onClick: () -> Unit,
    isImporting: Boolean = false
) {
    val permissions = rememberLauncherForActivityResult(RequestPermission()) { _ ->
        onClick()
    }

    Button(
        enabled = !isImporting,
        onClick = {
            if (Notifications.askForPermission) {
                permissions.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                onClick()
            }
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        ButtonText(isImporting = isImporting)
    }
}

@Composable
private fun ButtonText(isImporting: Boolean) {
    if (isImporting) {
        Text(
            text = stringResource(R.string.settings_import_progress_placeholder),
            fontStyle = FontStyle.Italic
        )
    } else {
        Text(stringResource(R.string.opml_import_button_text))
    }
}

@Preview
@Composable
private fun OPMLImportButtonPreview() {
    CapyTheme {
        Column {
            OPMLImportButton(
                onClick = {},
                isImporting = false
            )
            OPMLImportButton(
                onClick = {},
                isImporting = true
            )
        }
    }
}
