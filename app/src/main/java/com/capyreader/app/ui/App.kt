package com.capyreader.app.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.ui.NavDisplay
import com.capyreader.app.preferences.AppPreferences
import com.capyreader.app.ui.accounts.AddAccountScreen
import com.capyreader.app.ui.accounts.LoginScreen
import com.capyreader.app.ui.articles.ArticleDetailScreen
import com.capyreader.app.ui.articles.ArticlePaneExpansion
import com.capyreader.app.ui.articles.ArticleScreen
import com.capyreader.app.ui.articles.LocalArticlePaneExpansion
import com.capyreader.app.ui.articles.detail.CapyPlaceholder
import com.capyreader.app.ui.articles.feeds.FeedsScreen
import com.capyreader.app.ui.articles.media.MediaSceneStrategy
import com.capyreader.app.ui.articles.media.MediaScreen
import com.capyreader.app.ui.articles.media.VideoScreen
import com.capyreader.app.ui.articles.rememberArticlePaneExpansion
import com.capyreader.app.ui.shared.materialSharedAxisXIn
import com.capyreader.app.ui.shared.materialSharedAxisXOut
import com.capyreader.app.ui.settings.SettingsScreen
import com.capyreader.app.ui.theme.CapyTheme
import com.capyreader.app.unloadAccountModules
import com.capyreader.app.ui.articles.ListFollower
import com.jocmp.capy.ArticleFilter
import kotlinx.coroutines.flow.collectLatest
import org.koin.core.context.GlobalContext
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
    val navigator = rememberNavigator(startBackStack)

    // Warm-start deep links (onNewIntent): replace the back stack with the link's synthetic stack.
    LaunchedEffect(deepLink) {
        val target = deepLink ?: return@LaunchedEffect
        onDeepLinkConsumed()
        navigator.openDeepLink(target)
    }

    // Moves the open list on if its feed or folder goes away.
    LaunchedEffect(navigator) {
        snapshotFlow { navigator.listFilter }.collectLatest { filter ->
            filter ?: return@collectLatest

            GlobalContext.get().get<ListFollower>().replacement(filter).collect { replacement ->
                when {
                    navigator.listFilter != filter -> Unit
                    replacement is ArticleFilter.Articles -> navigator.leaveList()
                    else -> navigator.showList(replacement)
                }
            }
        }
    }

    fun openArticles() {
        navigator.resetTo(Route.ArticleList.Unread)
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

    // NavDisplay goes first. It leaves Back to us when popping wouldn't change the visible panes,
    // which on wide windows includes a feed on top of Feeds.
    BackHandler(navigator.parentPage != null) {
        navigator.parentPage?.let(navigator::resetTo)
    }

    val showRail = when (navigator.backStack.lastOrNull()) {
        is Route.ArticleList, is Route.ArticleDetail, Route.Feeds -> true
        else -> false
    }

    CapyTheme(appPreferences) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
          // Movable so the pages survive the rail coming and going. Changing panes are passed in,
          // since a new movable content would rebuild every page.
          val display = remember(navigator) { movableContentOf<SceneStrategy<NavKey>, ArticlePaneExpansion> { listDetail, expansion ->
          CompositionLocalProvider(LocalArticlePaneExpansion provides expansion) {
            NavDisplay(
                backStack = navigator.backStack,
                onBack = navigator::goBack,
                // Scope a ViewModelStore per NavEntry so each route instance gets its own
                // ViewModel (Login per source, ArticleDetail per article id).
                entryDecorators = listOf(
                    rememberSaveableStateHolderNavEntryDecorator(),
                    rememberViewModelStoreNavEntryDecorator(),
                ),
                sceneStrategies = listOf(mediaSceneStrategy, listDetail),
                entryProvider = entryProvider {
                    entry<Route.AddAccount> {
                        AddAccountScreen(
                            onAddSuccess = { openArticles() },
                            onNavigateToLogin = { source -> navigator.navigate(Route.Login(source)) }
                        )
                    }
                    entry<Route.Login> { key ->
                        LoginScreen(
                            viewModel = koinViewModel { parametersOf(key.source) },
                            onNavigateBack = { navigator.goBack(key) },
                            onSuccess = { openArticles() },
                        )
                    }
                    entry<Route.Settings> { key ->
                        SettingsScreen(
                            onRemoveAccount = {
                                navigator.resetTo(Route.AddAccount)
                                unloadAccountModules()
                            },
                            onNavigateBack = { navigator.goBack(key) }
                        )
                    }
                    entry<Route.Feeds>(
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
                        FeedsScreen(onSelect = navigator::openFromFeeds)
                    }
                    entry<Route.ArticleList>(
                        clazzContentKey = { key -> key.entryID },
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
                    ) { key ->
                        ArticleScreen(
                            routeFilter = key.filter,
                            onSelectFilter = navigator::showList,
                            onSelectArticle = navigator::openArticle,
                            onNavigateBack = if (navigator.isInFeeds) ({ navigator.resetTo(Route.Feeds) }) else null,
                            onNavigateToFeeds = { navigator.resetTo(Route.Feeds) },
                            selectedArticleID = (navigator.backStack.lastOrNull() as? Route.ArticleDetail)?.articleID,
                        )
                    }
                    entry<Route.ArticleDetail>(
                        // Stable contentKey: next/previous swaps the article id without remounting
                        // the reader, so the chrome persists and content transitions animate.
                        clazzContentKey = { ARTICLE_DETAIL_CONTENT_KEY },
                        // On phone (single pane) the list <-> detail navigation is a scene change;
                        // animate it with the shared-axis-X motion the pane scaffold used originally
                        // instead of the default cross-fade. On tablet both panes share one scene,
                        // so this never fires there.
                        metadata = ListDetailSceneStrategy.detailPane() +
                            NavDisplay.transitionSpec {
                                sharedAxisXEnter(forward = true) togetherWith
                                    sharedAxisXExit(forward = true)
                            } +
                            NavDisplay.popTransitionSpec {
                                sharedAxisXEnter(forward = false) togetherWith
                                    sharedAxisXExit(forward = false)
                            } +
                            NavDisplay.predictivePopTransitionSpec {
                                sharedAxisXEnter(forward = false) togetherWith
                                    sharedAxisXExit(forward = false)
                            },
                    ) { key ->
                        ArticleDetailScreen(
                            articleID = key.articleID,
                            filter = navigator.listFilter ?: ArticleFilter.default(),
                            searchQuery = key.searchQuery,
                            onBackPressed = navigator::leaveArticle,
                            onSelectArticle = { id -> navigator.openArticle(id, key.searchQuery) },
                            onSelectMedia = { media -> navigator.navigate(Route.MediaViewer(media)) },
                            onFullscreenVideo = { uri -> navigator.navigate(Route.VideoViewer(uri)) },
                        )
                    }
                    entry<Route.MediaViewer>(
                        metadata = MediaSceneStrategy.overlay(),
                    ) { key ->
                        MediaScreen(
                            media = key.media,
                            onDismiss = { navigator.goBack(key) },
                        )
                    }
                    entry<Route.VideoViewer> { key ->
                        VideoScreen(
                            uri = key.uri,
                            onDismiss = { navigator.goBack(key) },
                        )
                    }
                }
            )
          }
          } }

          if (showRail) {
              AppRail(navigator = navigator) { display(listDetailStrategy, paneExpansion) }
          } else {
              display(listDetailStrategy, paneExpansion)
          }
        }
    }
}

private const val ARTICLE_DETAIL_CONTENT_KEY = "article_detail"

/** Matches the pane scaffold's original shared-axis offset (10% of the pane width). */
private const val PANE_OFFSET_FACTOR = 0.10f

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
