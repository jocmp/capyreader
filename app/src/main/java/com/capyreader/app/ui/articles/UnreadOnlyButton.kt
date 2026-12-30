package com.capyreader.app.ui.articles

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.outlined.FilterAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.capyreader.app.R
import com.jocmp.capy.ArticleStatus

/** Switches the rail's feeds, the lists opened from them and Today between everything and unread only. */
@Composable
fun UnreadOnlyButton(
    status: ArticleStatus,
    onChangeStatus: (status: ArticleStatus) -> Unit,
) {
    val isUnreadOnly = status == ArticleStatus.UNREAD

    IconToggleButton(
        checked = isUnreadOnly,
        onCheckedChange = { onChangeStatus(if (it) ArticleStatus.UNREAD else ArticleStatus.ALL) },
        // The filled icon shows it's on, so keep the same color as the other actions.
        colors = IconButtonDefaults.iconToggleButtonColors(checkedContentColor = LocalContentColor.current),
    ) {
        Icon(
            imageVector = if (isUnreadOnly) Icons.Filled.FilterAlt else Icons.Outlined.FilterAlt,
            contentDescription = stringResource(R.string.filter_unread_only)
        )
    }
}
