package com.capyreader.app.ui.articles

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.PaneExpansionAnchor
import androidx.compose.material3.adaptive.layout.PaneExpansionState
import androidx.compose.material3.adaptive.layout.PaneScaffoldDirective
import androidx.compose.material3.adaptive.layout.rememberPaneExpansionState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.capyreader.app.preferences.AppPreferences
import com.capyreader.app.ui.isSinglePane
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

/**
 * The split between the sources and the article list, owned by the Scene at the [App] level and
 * dragged with its handle. `null` when there is one pane (compact).
 */
val LocalArticlePaneExpansion = compositionLocalOf<ArticlePaneExpansion?> { null }

private val DetailFullscreenAnchor = PaneExpansionAnchor.Proportion(0f)
private val ListFullscreenAnchor = PaneExpansionAnchor.Proportion(1f)

const val DefaultPaneExpansionIndex = 1

private fun articlePaneAnchors(directive: PaneScaffoldDirective): List<PaneExpansionAnchor> = buildList {
    add(PaneExpansionAnchor.Proportion(0f))
    add(
        PaneExpansionAnchor.Offset.fromStart(
            directive.defaultPanePreferredWidth + directive.horizontalPartitionSpacerSize / 2
        )
    )
    (30..70 step 5).forEach { add(PaneExpansionAnchor.Proportion(it / 100f)) }
    add(PaneExpansionAnchor.Proportion(1f))
}

/**
 * [isDetailHidden]: the sources fill the window, the article list is dragged away.
 * [isListHidden]: the article list fills the window, the sources are dragged away.
 */
@Stable
class ArticlePaneExpansion(
    val state: PaneExpansionState,
    val isDetailHidden: Boolean,
    val isListHidden: Boolean,
    private val defaultAnchor: PaneExpansionAnchor,
    private val scope: CoroutineScope,
) {
    /** Brings the article list back when it was dragged away, so an opened list is seen. */
    fun showList() {
        if (isDetailHidden) {
            scope.launch { state.animateTo(defaultAnchor) }
        }
    }
}

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun rememberArticlePaneExpansion(
    directive: PaneScaffoldDirective,
    appPreferences: AppPreferences = koinInject(),
): ArticlePaneExpansion {
    val anchors = remember(directive) { articlePaneAnchors(directive) }

    // The last anchor hides the article list, so start from the default instead.
    val savedIndex = appPreferences.paneExpansionAnchor.get()
        .takeIf { it in 1 until anchors.lastIndex }
        ?: DefaultPaneExpansionIndex

    val paneExpansionState = rememberPaneExpansionState(
        anchors = anchors,
        initialAnchoredIndex = savedIndex,
    )
    val compact = isSinglePane()

    LaunchedEffect(paneExpansionState.currentAnchor) {
        val anchor = paneExpansionState.currentAnchor ?: return@LaunchedEffect
        val index = anchors.indexOf(anchor)

        if (index in 1..anchors.lastIndex) {
            appPreferences.paneExpansionAnchor.set(index)
        }
    }

    val isDetailHidden = !compact &&
            paneExpansionState.currentAnchor == ListFullscreenAnchor

    val isListHidden = !compact &&
            paneExpansionState.currentAnchor == DetailFullscreenAnchor

    val scope = rememberCoroutineScope()

    return remember(paneExpansionState, isDetailHidden, isListHidden, anchors, scope) {
        ArticlePaneExpansion(
            state = paneExpansionState,
            isDetailHidden = isDetailHidden,
            isListHidden = isListHidden,
            defaultAnchor = anchors[DefaultPaneExpansionIndex],
            scope = scope,
        )
    }
}

/** Insets for the sources, the start pane. The article list beside it takes the end edge. */
@Composable
fun WindowInsets.sourcesPaneInsets(): WindowInsets {
    val paneExpansion = LocalArticlePaneExpansion.current

    if (isSinglePane() || paneExpansion == null || paneExpansion.isDetailHidden) {
        return this
    }

    return only(WindowInsetsSides.Start + WindowInsetsSides.Vertical)
}

/** Insets for the article list, the end pane. The sources beside it take the start edge. */
@Composable
fun WindowInsets.articleListPaneInsets(): WindowInsets {
    val paneExpansion = LocalArticlePaneExpansion.current

    if (isSinglePane() || paneExpansion == null || paneExpansion.isListHidden) {
        return this
    }

    return only(WindowInsetsSides.End + WindowInsetsSides.Vertical)
}
