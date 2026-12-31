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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.capyreader.app.ui.navigationTitle
import com.capyreader.app.ui.theme.CapyTheme
import com.jocmp.capy.ArticleStatus

/**
 * When not [expanded], only the current status shows, without its label. When [dense], the buttons
 * are icons only and sit edge to edge.
 */
@Composable
fun ArticleStatusBar(
    onSelectStatus: (status: ArticleStatus) -> Unit,
    status: ArticleStatus,
    modifier: Modifier = Modifier,
    expanded: Boolean = true,
    dense: Boolean = false,
) {
    val selectedIndex = options.indexOf(status)
    val gap = if (dense) 0.dp else ButtonGap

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
                    showLabel = expanded && !dense,
                    onSelect = { onSelectStatus(buttonStatus) },
                    modifier = Modifier.padding(
                        start = if (isAfter) gap else 0.dp,
                        end = if (isBefore) gap else 0.dp,
                    ),
                )
            }
        }
    }
}

/** Width of the expanded bar with its longest label, which varies by language and font scale. */
@Composable
fun widestArticleStatusBarWidth(): Dp {
    val textMeasurer = rememberTextMeasurer()
    val style = labelStyle
    val density = LocalDensity.current

    return options.maxOf { status ->
        val label = stringResource(status.navigationTitle).uppercase()
        val labelWidth = with(density) { textMeasurer.measure(label, style, maxLines = 1).size.width.toDp() }
        val selectedWidth = ButtonPadding * 2 + iconSize(status) + LabelGap + labelWidth

        selectedWidth + (ButtonMinWidth + ButtonGap) * (options.size - 1)
    }
}

private val labelStyle: TextStyle
    @Composable get() = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.8.sp)

private val ButtonGap = 4.dp

private val ButtonPadding = 14.dp

private val ButtonMinWidth = 48.dp

private val LabelGap = 8.dp

@Composable
private fun StatusButton(
    status: ArticleStatus,
    selected: Boolean,
    expanded: Boolean,
    showLabel: Boolean,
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
                .defaultMinSize(minWidth = ButtonMinWidth, minHeight = 40.dp)
                .padding(horizontal = ButtonPadding),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ArticleStatusIcon(
                status = status,
                modifier = Modifier.size(iconSize(status)),
            )

            AnimatedVisibility(visible = selected && showLabel) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.width(LabelGap))
                    Text(
                        text = label.uppercase(),
                        style = labelStyle,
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
