package com.capyreader.app.ui.articles

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.capyreader.app.ui.navigationTitle
import com.capyreader.app.ui.theme.CapyTheme
import com.jocmp.capy.ArticleStatus

/** When not [expanded], only the current status shows, without its label. */
@Composable
fun ArticleStatusBar(
    onSelectStatus: (status: ArticleStatus) -> Unit,
    status: ArticleStatus,
    modifier: Modifier = Modifier,
    expanded: Boolean = true,
) {
    val selectedIndex = options.indexOf(status)

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEachIndexed { index, buttonStatus ->
            val isBefore = index < selectedIndex
            val isAfter = index > selectedIndex
            val anchor = if (isBefore) Alignment.End else Alignment.Start

            AnimatedVisibility(
                visible = expanded || index == selectedIndex,
                enter = fadeIn() + expandHorizontally(expandFrom = anchor),
                exit = fadeOut() + shrinkHorizontally(shrinkTowards = anchor),
            ) {
                StatusButton(
                    status = buttonStatus,
                    selected = index == selectedIndex,
                    expanded = expanded,
                    onSelect = { onSelectStatus(buttonStatus) },
                    modifier = Modifier.padding(
                        start = if (isAfter) ButtonGap else 0.dp,
                        end = if (isBefore) ButtonGap else 0.dp,
                    ),
                )
            }
        }
    }
}

private val ButtonGap = 4.dp

@Composable
private fun StatusButton(
    status: ArticleStatus,
    selected: Boolean,
    expanded: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(status.navigationTitle)
    val colors = MaterialTheme.colorScheme

    val containerColor by animateColorAsState(
        targetValue = when {
            selected && expanded -> colors.surfaceContainerHighest
            else -> colors.surfaceContainerHighest.copy(alpha = 0f)
        },
        label = "statusContainer",
    )
    val contentColor by animateColorAsState(
        targetValue = when {
            selected -> colors.onSurface
            else -> colors.onSurfaceVariant
        },
        label = "statusContent",
    )

    Surface(
        onClick = onSelect,
        selected = selected,
        shape = CircleShape,
        color = containerColor,
        contentColor = contentColor,
        modifier = modifier.semantics { contentDescription = label },
    ) {
        Row(
            modifier = Modifier
                .defaultMinSize(minWidth = 48.dp, minHeight = 40.dp)
                .padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ArticleStatusIcon(
                status = status,
                modifier = Modifier.size(iconSize(status)),
            )

            AnimatedVisibility(visible = selected && expanded) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = label.uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        letterSpacing = 0.8.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

internal fun iconSize(status: ArticleStatus) = when (status) {
    ArticleStatus.UNREAD -> 12.dp
    else -> 20.dp
}

val options = listOf(
    ArticleStatus.STARRED,
    ArticleStatus.UNREAD,
    ArticleStatus.ALL,
)

@Preview
@Composable
private fun ArticleStatusBarPreview() {
    CapyTheme {
        ArticleStatusBar(
            onSelectStatus = {},
            status = ArticleStatus.UNREAD,
        )
    }
}
