package com.capyreader.app.ui.articles

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.MaterialTheme.motionScheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.capyreader.app.ui.LocalMarkAllReadButtonPosition
import com.capyreader.app.ui.LocalUnreadCount
import com.capyreader.app.ui.articles.detail.ArticleBarDefaults
import com.capyreader.app.ui.articles.list.MarkAllReadFloatingActionButton
import com.capyreader.app.ui.theme.CapyTheme
import com.jocmp.capy.ArticleStatus
import kotlin.math.roundToInt

/**
 * While audio is loaded the filters and [audioPlayer] trade width: the filters shrink to the current
 * status beside the full player, or open up and squeeze the player down to its artwork. When
 * they don't fit, the filter label, the full player's artwork and mark all as read give way.
 */
@Composable
fun ArticleStatusBottomBar(
    status: ArticleStatus,
    onSelectStatus: (status: ArticleStatus) -> Unit,
    modifier: Modifier = Modifier,
    listState: ScrollableState? = null,
    audioPlayer: (@Composable (compact: Boolean, showArtwork: Boolean, onExpand: () -> Unit) -> Unit)? = null,
) {
    val hasAudio = audioPlayer != null
    var isPickingStatus by remember(hasAudio) { mutableStateOf(false) }
    val showFilters = !hasAudio || isPickingStatus

    LaunchedEffect(listState?.isScrollInProgress) {
        if (listState?.isScrollInProgress == true) {
            isPickingStatus = false
        }
    }

    val hasMarkAllRead =
        LocalMarkAllReadButtonPosition.current == MarkReadPosition.FLOATING_ACTION_BUTTON &&
            LocalUnreadCount.current > 0

    val labeledFiltersWidth = widestArticleStatusBarWidth() + ToolbarPadding * 2

    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars.listPaneInsets())
            .padding(bottom = ArticleBarDefaults.FloatingToolbarBottomGap),
    ) {
        val fabWidth = if (hasMarkAllRead) ToolbarToFabGap + FabSize else 0.dp
        val circleWidth = ToolbarToFabGap + ArticleBarDefaults.FloatingToolbarHeight
        val companionWidth = if (hasAudio) circleWidth else fabWidth
        val dense = maxWidth < labeledFiltersWidth + companionWidth + RowPadding * 2
        val rowPadding = if (dense) DenseRowPadding else RowPadding

        val playerWidth = maxWidth - rowPadding * 2 - circleWidth
        val fitsMarkAllRead = playerWidth - fabWidth >= PlayerMinWidth
        val fullPlayerWidth = if (fitsMarkAllRead) playerWidth - fabWidth else playerWidth

        SharedRow(
            showFilters = showFilters,
            toolbar = {
                StatusToolbar(
                    status = status,
                    expanded = showFilters,
                    dense = dense,
                    onSelectStatus = {
                        if (showFilters) {
                            isPickingStatus = false
                            onSelectStatus(it)
                        } else {
                            isPickingStatus = true
                        }
                    },
                )
            },
            audioPlayer = audioPlayer?.let { player ->
                { player(showFilters, fullPlayerWidth >= PlayerWithArtworkMinWidth) { isPickingStatus = false } }
            },
            floatingActionButton = {
                MarkAllRead(visible = hasMarkAllRead && (!hasAudio || (fitsMarkAllRead && !isPickingStatus)))
            },
            modifier = Modifier.padding(horizontal = rowPadding),
        )
    }
}

@Composable
private fun SharedRow(
    showFilters: Boolean,
    toolbar: @Composable () -> Unit,
    audioPlayer: (@Composable () -> Unit)?,
    floatingActionButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val compactFraction = animateFloatAsState(
        targetValue = if (showFilters) 1f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "playerCompact",
    )
    val presence = animateFloatAsState(
        targetValue = if (audioPlayer != null) 1f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "playerPresence",
    )
    val isGone by remember { derivedStateOf { presence.value == 0f } }
    var lastAudioPlayer by remember { mutableStateOf(audioPlayer) }

    if (audioPlayer != null) {
        SideEffect { lastAudioPlayer = audioPlayer }
    }

    Layout(
        content = {
            Box { toolbar() }
            Box { floatingActionButton() }
            Box(propagateMinConstraints = true) {
                if (audioPlayer != null || !isGone) {
                    (audioPlayer ?: lastAudioPlayer)?.invoke()
                }
            }
        },
        modifier = modifier
            .widthIn(max = SharedRowMaxWidth)
            .fillMaxWidth(),
    ) { (toolbarMeasurable, fabMeasurable, playerMeasurable), constraints ->
        val height = ArticleBarDefaults.FloatingToolbarHeight.roundToPx()
        val gap = (ToolbarToFabGap.toPx() * presence.value).roundToInt()
        val loose = constraints.copy(minWidth = 0, minHeight = 0)

        val fab = fabMeasurable.measure(loose)
        val compactWidth = (height * presence.value).roundToInt()
        val toolbarMaxWidth = (constraints.maxWidth - fab.width - gap - compactWidth).coerceAtLeast(0)
        val bar = toolbarMeasurable.measure(loose.copy(maxWidth = toolbarMaxWidth))

        val fullWidth = (constraints.maxWidth - fab.width - gap - bar.width).coerceAtLeast(height)
        val playerWidth = lerp(fullWidth, height, compactFraction.value)
        val player = playerMeasurable.measure(Constraints.fixed(playerWidth, height))
        val playerSpace = (playerWidth * presence.value).roundToInt()

        val start = (constraints.maxWidth - bar.width - gap - playerSpace - fab.width) / 2

        layout(constraints.maxWidth, height) {
            bar.placeRelative(x = start, y = (height - bar.height) / 2)
            player.placeRelativeWithLayer(x = start + bar.width + gap, y = 0) {
                alpha = presence.value
                scaleX = presence.value
                scaleY = presence.value
            }
            fab.placeRelative(
                x = start + bar.width + gap + playerSpace,
                y = (height - fab.height) / 2,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StatusToolbar(
    status: ArticleStatus,
    expanded: Boolean,
    dense: Boolean,
    onSelectStatus: (status: ArticleStatus) -> Unit,
) {
    val markReadPosition = LocalMarkAllReadButtonPosition.current

    val colors = FloatingToolbarDefaults.standardFloatingToolbarColors()

    // HorizontalFloatingToolbar sizes itself to the final content width, so it jumps instead of
    // following the buttons as they expand.
    Surface(
        shape = FloatingToolbarDefaults.ContainerShape,
        color = colors.toolbarContainerColor,
        contentColor = colors.toolbarContentColor,
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .height(ArticleBarDefaults.FloatingToolbarHeight)
                .padding(ToolbarPadding),
        ) {
            if (markReadPosition == MarkReadPosition.FLOATING_ACTION_BUTTON) {
                FixedWidthStatusBar(
                    status = status,
                    expanded = expanded,
                    dense = dense,
                    onSelectStatus = onSelectStatus,
                )
            } else {
                ArticleStatusBar(
                    status = status,
                    expanded = expanded,
                    dense = dense,
                    onSelectStatus = onSelectStatus,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MarkAllRead(visible: Boolean) {
    AnimatedVisibility(
        visible = visible,
        enter = expandHorizontally(
            animationSpec = motionScheme.fastSpatialSpec(),
            expandFrom = Alignment.Start,
            clip = false,
        ) + scaleIn(
            animationSpec = motionScheme.fastSpatialSpec(),
            initialScale = FabHiddenScale,
        ) + fadeIn(animationSpec = motionScheme.fastEffectsSpec()),
        exit = shrinkHorizontally(
            animationSpec = motionScheme.fastSpatialSpec(),
            shrinkTowards = Alignment.Start,
            clip = false,
        ) + scaleOut(
            animationSpec = motionScheme.fastSpatialSpec(),
            targetScale = FabHiddenScale,
        ) + fadeOut(animationSpec = motionScheme.fastEffectsSpec()),
    ) {
        Row {
            Spacer(Modifier.width(ToolbarToFabGap))
            MarkAllReadFloatingActionButton(modifier = Modifier.size(FabSize))
        }
    }
}

private val RowPadding = 16.dp

private val DenseRowPadding = 8.dp

private val ToolbarPadding = 8.dp

private val PlayerMinWidth = 148.dp

private val PlayerWithArtworkMinWidth = 233.dp

private const val FabHiddenScale = 0.2f

private val ToolbarToFabGap = 8.dp

private val FabSize = 56.dp

private val SharedRowMaxWidth = 480.dp

@Composable
private fun FixedWidthStatusBar(
    status: ArticleStatus,
    expanded: Boolean,
    dense: Boolean,
    onSelectStatus: (status: ArticleStatus) -> Unit,
) {
    Layout(
        content = {
            options.forEach { option ->
                ArticleStatusBar(
                    status = option,
                    expanded = expanded,
                    dense = dense,
                    onSelectStatus = {},
                    modifier = Modifier.clearAndSetSemantics {},
                )
            }
            ArticleStatusBar(
                status = status,
                expanded = expanded,
                dense = dense,
                onSelectStatus = onSelectStatus,
            )
        },
        measurePolicy = WidestVariantMeasurePolicy,
    )
}

private object WidestVariantMeasurePolicy : MeasurePolicy {
    override fun MeasureScope.measure(
        measurables: List<Measurable>,
        constraints: Constraints,
    ): MeasureResult {
        val width = measurables.dropLast(1).maxOf { it.measure(constraints).width }
        val bar = measurables.last().measure(constraints)

        return layout(width, bar.height) {
            bar.place(x = (width - bar.width) / 2, y = 0)
        }
    }

    override fun IntrinsicMeasureScope.minIntrinsicWidth(
        measurables: List<IntrinsicMeasurable>,
        height: Int,
    ) = widestVariant(measurables, height)

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(
        measurables: List<IntrinsicMeasurable>,
        height: Int,
    ) = widestVariant(measurables, height)

    override fun IntrinsicMeasureScope.minIntrinsicHeight(
        measurables: List<IntrinsicMeasurable>,
        width: Int,
    ) = measurables.last().minIntrinsicHeight(width)

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(
        measurables: List<IntrinsicMeasurable>,
        width: Int,
    ) = measurables.last().maxIntrinsicHeight(width)

    private fun widestVariant(measurables: List<IntrinsicMeasurable>, height: Int): Int {
        return measurables.dropLast(1).maxOf { it.maxIntrinsicWidth(height) }
    }
}

@Preview
@Composable
private fun ArticleStatusBottomBarPreview() {
    CapyTheme {
        ArticleStatusBottomBar(
            status = ArticleStatus.UNREAD,
            onSelectStatus = {},
        )
    }
}

@Preview
@Composable
private fun ArticleStatusBottomBarFloatingActionButtonPreview() {
    CapyTheme {
        CompositionLocalProvider(
            LocalMarkAllReadButtonPosition provides MarkReadPosition.FLOATING_ACTION_BUTTON,
            LocalUnreadCount provides 3L,
        ) {
            ArticleStatusBottomBar(
                status = ArticleStatus.UNREAD,
                onSelectStatus = {},
            )
        }
    }
}
