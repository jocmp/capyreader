package com.capyreader.app.ui.articles.detail

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.capyreader.app.ui.theme.CapyTheme

/** Closes the reader, which is full screen at every width. */
@Composable
fun ArticleNavigationIcon(onClose: () -> Unit) {
    IconButton(onClick = onClose) {
        Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = null
        )
    }
}

@Preview
@Composable
private fun ArticleNavigationIconPreview() {
    CapyTheme {
        ArticleNavigationIcon(onClose = {})
    }
}
