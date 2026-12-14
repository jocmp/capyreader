package com.capyreader.app.ui

import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.VerticalDragHandle
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirective
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.capyreader.app.preferences.AppPreferences
import com.capyreader.app.ui.accounts.AddAccountScreen
import com.capyreader.app.ui.accounts.LoginScreen
import com.capyreader.app.ui.articles.ArticleDetailScreen
import com.capyreader.app.ui.articles.ArticleListScreen
import com.capyreader.app.ui.articles.LocalArticlePaneExpansion
import com.capyreader.app.ui.articles.SourcesScreen
import com.capyreader.app.ui.articles.detail.CapyPlaceholder
import com.capyreader.app.ui.articles.media.MediaSceneStrategy
import com.capyreader.app.ui.articles.media.MediaScreen
import com.capyreader.app.ui.articles.media.VideoScreen
import com.capyreader.app.ui.articles.rememberArticlePaneExpansion
import com.capyreader.app.ui.shared.materialSharedAxisXIn
import com.capyreader.app.ui.shared.materialSharedAxisXOut
import com.capyreader.app.ui.settings.SettingsScreen
import com.capyreader.app.ui.theme.CapyTheme
import com.capyreader.app.unloadAccountModules
import com.jocmp.capy.ArticleFilter
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun App(
    startBackStack: List<NavKey>,
    appPreferences: AppPreferences,
    deepLink: List<NavKey>? = null,
    onDeepLinkConsumed: () -> Unit = {},
) {
    val backStack = rememberNavBackStack(*startBackStack.toTypedArray())

    // Warm-start deep links (onNewIntent): replace the back stack with the link's synthetic stack.
    LaunchedEffect(deepLink) {
        val target = deepLink ?: return@LaunchedEffect
        onDeepLinkConsumed()
        backStack.clear()
        backStack.addAll(target)
    }

    val windowAdaptiveInfo = currentWindowAdaptiveInfoV2()
    val directive = remember(windowAdaptiveInfo) {
        calculatePaneScaffoldDirective(windowAdaptiveInfo)
    }
    val mediaSceneStrategy = remember { MediaSceneStrategy() }
    val paneExpansion = rememberArticlePaneExpansion(directive = directive)
    val listDetailStrategy = rememberListDetailSceneStrategy<NavKey>(
        directive = directive,
        paneExpansionState = paneExpansion.state,
        paneExpansionDragHandle = { state ->
            val interactionSource = remember { MutableInteractionSource() }
            VerticalDragHandle(
                modifier = Modifier
                    .padding(horizontal = HandleEdgeInset)
                    .paneExpansionDraggable(
                        state,
                        LocalMinimumInteractiveComponentSize.current,
                        interactionSource,
                    ),
                interactionSource = interactionSource,
            )
        },
    )

    // Sources and the list sit side by side from medium widths up, so the list needs no way back.
    val isSourcesBesideList = directive.maxHorizontalPartitions > 1

    // The article last opened in the reader, so the list scrolls to and marks it on return.
    var lastArticleID by rememberSaveable { mutableStateOf<String?>(null) }
    val openArticleID = (backStack.lastOrNull() as? Route.ArticleDetail)?.articleID
    LaunchedEffect(openArticleID) {
        if (openArticleID != null) {
            lastArticleID = openArticleID
        }
    }

    fun openList(filter: ArticleFilter) {
        lastArticleID = null
        paneExpansion.showList()
        backStack.openList(filter)
    }

    CapyTheme(appPreferences) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
          CompositionLocalProvider(
              LocalArticlePaneExpansion provides paneExpansion,
          ) {
            NavDisplay(
                backStack = backStack,
                onBack = { backStack.pop() },
                // Scope a ViewModelStore per NavEntry so each route instance gets its own
                // ViewModel (Login per source, ArticleDetail per article id).
                entryDecorators = listOf(
                    rememberSaveableStateHolderNavEntryDecorator(),
                    rememberViewModelStoreNavEntryDecorator(),
                ),
                sceneStrategies = listOf(mediaSceneStrategy, listDetailStrategy),
                entryProvider = entryProvider {
                    entry<Route.AddAccount> {
                        AddAccountScreen(
                            onAddSuccess = { backStack.resetToArticles(appPreferences) },
                            onNavigateToLogin = { source -> backStack.add(Route.Login(source)) }
                        )
                    }
                    entry<Route.Login> { key ->
                        LoginScreen(
                            viewModel = koinViewModel { parametersOf(key.source) },
                            onNavigateBack = { backStack.pop(key) },
                            onSuccess = { backStack.resetToArticles(appPreferences) },
                        )
                    }
                    entry<Route.Settings> { key ->
                        SettingsScreen(
                            onRemoveAccount = {
                                backStack.resetTo(Route.AddAccount)
                                unloadAccountModules()
                            },
                            onNavigateBack = { backStack.pop(key) }
                        )
                    }
                    entry<Route.Sources>(
                        metadata = ListDetailSceneStrategy.listPane(
                            detailPlaceholder = {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    CapyPlaceholder()
                                }
                            }
                        )
                    ) {
                        SourcesScreen(
                            onOpenList = { filter -> openList(filter) },
                            onNavigateToSettings = { backStack.add(Route.Settings) },
                            selectedFilter = if (isSourcesBesideList) {
                                backStack.filterIsInstance<Route.ArticleList>().lastOrNull()?.filter
                            } else {
                                null
                            },
                        )
                    }
                    entry<Route.ArticleList>(
                        // On phone (single pane) sources <-> list is a scene change; animate it with
                        // shared axis X like the reader. Side by side, both panes share one scene.
                        metadata = ListDetailSceneStrategy.detailPane() + sharedAxisXTransitions(),
                    ) { key ->
                        ArticleListScreen(
                            filter = key.filter,
                            onSelectArticle = { id, searchQuery ->
                                backStack.openArticle(id, searchQuery)
                            },
                            onOpenList = { filter -> openList(filter) },
                            onNavigateBack = if (isSourcesBesideList) {
                                null
                            } else {
                                { backStack.popIf { it is Route.ArticleList } }
                            },
                            selectedArticleID = lastArticleID,
                        )
                    }
                    entry<Route.ArticleDetail>(
                        // Stable contentKey: next/previous swaps the article id without remounting
                        // the reader, so the chrome persists and content transitions animate.
                        clazzContentKey = { ARTICLE_DETAIL_CONTENT_KEY },
                        // A screen of its own at every width, pushed over sources and the list.
                        metadata = sharedAxisXTransitions(),
                    ) { key ->
                        ArticleDetailScreen(
                            articleID = key.articleID,
                            searchQuery = key.searchQuery,
                            onBackPressed = { backStack.popIf { it is Route.ArticleDetail } },
                            onSelectArticle = { id -> backStack.openArticle(id, key.searchQuery) },
                            onSelectMedia = { media -> backStack.add(Route.MediaViewer(media)) },
                            onFullscreenVideo = { uri -> backStack.add(Route.VideoViewer(uri)) },
                        )
                    }
                    entry<Route.MediaViewer>(
                        metadata = MediaSceneStrategy.overlay(),
                    ) { key ->
                        MediaScreen(
                            media = key.media,
                            onDismiss = { backStack.pop(key) },
                        )
                    }
                    entry<Route.VideoViewer> { key ->
                        VideoScreen(
                            uri = key.uri,
                            onDismiss = { backStack.pop(key) },
                        )
                    }
                }
            )
          }
        }
    }
}

private const val ARTICLE_DETAIL_CONTENT_KEY = "article_detail"

/** Matches the pane scaffold's original shared-axis offset (10% of the pane width). */
private const val PANE_OFFSET_FACTOR = 0.10f

private fun sharedAxisXTransitions() =
    NavDisplay.transitionSpec {
        sharedAxisXEnter(forward = true) togetherWith sharedAxisXExit(forward = true)
    } +
        NavDisplay.popTransitionSpec {
            sharedAxisXEnter(forward = false) togetherWith sharedAxisXExit(forward = false)
        } +
        NavDisplay.predictivePopTransitionSpec {
            sharedAxisXEnter(forward = false) togetherWith sharedAxisXExit(forward = false)
        }

private fun sharedAxisXEnter(forward: Boolean) =
    materialSharedAxisXIn(initialOffsetX = { width ->
        val offset = (width * PANE_OFFSET_FACTOR).toInt()
        if (forward) offset else -offset
    })

private fun sharedAxisXExit(forward: Boolean) =
    materialSharedAxisXOut(targetOffsetX = { width ->
        val offset = (width * PANE_OFFSET_FACTOR).toInt()
        if (forward) -offset else offset
    })

private val HandleEdgeInset = 16.dp

/**
 * Opens an article in the reader. If the reader is already on top (next/previous), the top entry is
 * replaced so the back stack stays [sources, list, reader] rather than growing per article.
 */
private fun NavBackStack<NavKey>.openArticle(articleID: String, searchQuery: String? = null) {
    if (lastOrNull() is Route.ArticleDetail) {
        this[lastIndex] = Route.ArticleDetail(articleID, searchQuery)
    } else {
        add(Route.ArticleDetail(articleID, searchQuery))
    }
}

/**
 * Shows [filter]'s list over the sources, replacing whatever list and reader were there, so the
 * back stack stays [sources, list]. A no-op when that list is already open, even under a reader.
 */
private fun NavBackStack<NavKey>.openList(filter: ArticleFilter) {
    if (contains(Route.ArticleList(filter))) {
        return
    }

    removeAll { it is Route.ArticleList || it is Route.ArticleDetail }
    add(Route.ArticleList(filter))
}

/** Replaces the entire back stack with [key] (account add/remove transitions). */
private fun NavBackStack<NavKey>.resetTo(key: NavKey) {
    clear()
    add(key)
}

private fun NavBackStack<NavKey>.resetToArticles(appPreferences: AppPreferences) {
    clear()
    addAll(Route.articles(appPreferences.filter.get()))
}
