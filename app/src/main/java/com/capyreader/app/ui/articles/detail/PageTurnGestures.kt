package com.capyreader.app.ui.articles.detail

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.capyreader.app.preferences.AppPreferences
import com.capyreader.app.ui.articles.reader.PageDirection
import com.capyreader.app.ui.articles.reader.PageInsets
import com.capyreader.app.ui.collectChangesWithCurrent
import com.capyreader.app.ui.shortcuts.KeyboardShortcutHandler
import com.capyreader.app.ui.shortcuts.ShortcutAction
import com.capyreader.app.ui.shortcuts.ShortcutScope
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

@Composable
fun PageTurnGestures(
    scrollState: ScrollState,
    pinToolbars: Boolean,
    showToolbars: Boolean,
    onHideToolbars: () -> Unit,
    onToggleToolbars: () -> Unit,
    onTurnPastArticle: (PageDirection) -> Unit,
    appPreferences: AppPreferences = koinInject(),
    content: @Composable () -> Unit,
) {
    val enableTaps by appPreferences.readerOptions.enablePagingTapGesture.collectChangesWithCurrent()
    val enableKeys by appPreferences.readerOptions.enablePageTurnKeys.collectChangesWithCurrent()
    val showTapZoneHint by appPreferences.readerOptions.showTapZoneHint.collectChangesWithCurrent()
    val visibleInsets by rememberUpdatedState(pageInsets(pinToolbars, showToolbars))
    val hiddenInsets by rememberUpdatedState(pageInsets(pinToolbars, showToolbars = false))
    val currentOnHideToolbars by rememberUpdatedState(onHideToolbars)
    val currentEnableTaps by rememberUpdatedState(enableTaps)
    val currentOnTurnPastArticle by rememberUpdatedState(onTurnPastArticle)
    val scope = rememberCoroutineScope()
    val keys = LocalPageTurnKeys.current

    val scrollPage = remember(scrollState) {
        suspend { direction: PageDirection, animate: Boolean ->
            val current = scrollState.value
            val viewport = scrollState.viewportSize.toFloat()

            val step = if (direction == PageDirection.FORWARD) {
                pageStep(
                    viewport = viewport,
                    leading = visibleInsets.bottom,
                    trailing = hiddenInsets.top,
                )
            } else {
                -pageStep(
                    viewport = viewport,
                    leading = visibleInsets.top,
                    trailing = visibleInsets.bottom,
                )
            }

            if (animate) {
                scrollState.animateScrollBy(step)
            } else {
                scrollState.scrollBy(step)
            }

            val moved = scrollState.value != current

            val hideToolbars = currentEnableTaps || direction == PageDirection.FORWARD

            if (moved && hideToolbars) {
                currentOnHideToolbars()
            }

            moved
        }
    }

    val turn = remember(scope, scrollPage) {
        { direction: PageDirection ->
            scope.launch {
                val moved = scrollPage(direction, false)

                if (!moved) {
                    currentOnTurnPastArticle(direction)
                }
            }
            Unit
        }
    }

    val lineStep = with(LocalDensity.current) { KEYBOARD_SCROLL_STEP.toPx() }

    KeyboardShortcutHandler(ShortcutScope.READER) { action ->
        when (action) {
            ShortcutAction.PAGE_DOWN -> scope.launch {
                if (!scrollPage(PageDirection.FORWARD, true)) {
                    currentOnTurnPastArticle(PageDirection.FORWARD)
                }
            }

            ShortcutAction.PAGE_UP -> scope.launch { scrollPage(PageDirection.BACK, true) }
            ShortcutAction.SCROLL_DOWN -> scope.launch { scrollState.animateScrollBy(lineStep) }
            ShortcutAction.SCROLL_UP -> scope.launch { scrollState.animateScrollBy(-lineStep) }
            ShortcutAction.SCROLL_TO_TOP -> scope.launch { scrollState.animateScrollTo(0) }
            ShortcutAction.SCROLL_TO_BOTTOM -> scope.launch {
                scrollState.animateScrollTo(scrollState.maxValue)
            }

            else -> return@KeyboardShortcutHandler false
        }
        true
    }

    DisposableEffect(keys, enableKeys, turn) {
        if (!enableKeys) {
            return@DisposableEffect onDispose {}
        }

        val unregister = keys.register(turn)

        onDispose { unregister() }
    }

    Box(
        modifier = Modifier.pageTapZones(
            enabled = enableTaps,
            onTurn = turn,
            onCenterTap = onToggleToolbars,
        )
    ) {
        content()

        if (enableTaps && showTapZoneHint) {
            TapZoneOverlay(
                edgeFraction = EDGE_ZONE,
                onDismiss = { appPreferences.readerOptions.showTapZoneHint.set(false) },
            )
        }
    }
}

fun pageStep(viewport: Float, leading: Float, trailing: Float): Float {
    val visible = (viewport - leading - trailing).coerceAtLeast(0f)

    return visible * PAGE_PROPORTION
}

private fun Modifier.pageTapZones(
    enabled: Boolean,
    onTurn: (PageDirection) -> Unit,
    onCenterTap: () -> Unit,
): Modifier {
    if (!enabled) {
        return this
    }

    return pointerInput(onTurn, onCenterTap) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val direction = edgeDirection(down.position.x / size.width)

            if (direction != null) {
                val up = awaitEdgeTap(down) ?: return@awaitEachGesture

                up.consume()
                onTurn(direction)
            } else if (awaitUnhandledTap(down)) {
                onCenterTap()
            }
        }
    }
}

private suspend fun AwaitPointerEventScope.awaitEdgeTap(down: PointerInputChange): PointerInputChange? {
    return awaitTap(down, PointerEventPass.Initial)
}

private suspend fun AwaitPointerEventScope.awaitUnhandledTap(down: PointerInputChange): Boolean {
    val up = awaitTap(down, PointerEventPass.Final) ?: return false

    return !up.isConsumed
}

private suspend fun AwaitPointerEventScope.awaitTap(
    down: PointerInputChange,
    pass: PointerEventPass,
): PointerInputChange? {
    while (true) {
        val event = awaitPointerEvent(pass)
        val change = event.changes.firstOrNull { it.id == down.id } ?: return null
        val distance = (change.position - down.position).getDistance()

        if (distance > viewConfiguration.touchSlop || isLongPress(down, change)) {
            return null
        }

        if (change.changedToUp()) {
            return change
        }
    }
}

private fun AwaitPointerEventScope.isLongPress(down: PointerInputChange, change: PointerInputChange): Boolean {
    return change.uptimeMillis - down.uptimeMillis > viewConfiguration.longPressTimeoutMillis
}

private fun edgeDirection(zone: Float): PageDirection? {
    if (zone < EDGE_ZONE) {
        return PageDirection.BACK
    }

    if (zone > 1f - EDGE_ZONE) {
        return PageDirection.FORWARD
    }

    return null
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun pageInsets(pinToolbars: Boolean, showToolbars: Boolean): PageInsets {
    if (pinToolbars) {
        return PageInsets(top = 0f, bottom = 0f)
    }

    val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    var top: Dp = statusBar
    var bottom: Dp = 0.dp

    if (showToolbars) {
        val navigationBar = WindowInsets.navigationBarsIgnoringVisibility
            .asPaddingValues()
            .calculateBottomPadding()

        top = ArticleBarDefaults.topBarOffset
        bottom = ArticleBarDefaults.BottomBarHeight + navigationBar
    }

    return with(LocalDensity.current) {
        PageInsets(top = top.toPx(), bottom = bottom.toPx())
    }
}

private const val EDGE_ZONE = 1f / 4f

private val KEYBOARD_SCROLL_STEP = 80.dp

private const val PAGE_PROPORTION = 0.96f
