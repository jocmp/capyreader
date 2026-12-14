package com.capyreader.app.ui.articles.detail

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.capyreader.app.common.AudioEnclosure
import com.capyreader.app.common.Media
import com.capyreader.app.preferences.AppPreferences
import com.capyreader.app.preferences.ArticleVerticalSwipe
import com.capyreader.app.preferences.ArticleVerticalSwipe.DISABLED
import com.capyreader.app.preferences.ArticleVerticalSwipe.LOAD_FULL_CONTENT
import com.capyreader.app.preferences.ArticleVerticalSwipe.NEXT_ARTICLE
import com.capyreader.app.preferences.ArticleVerticalSwipe.OPEN_ARTICLE_IN_BROWSER
import com.capyreader.app.preferences.ArticleVerticalSwipe.PREVIOUS_ARTICLE
import com.capyreader.app.ui.LocalLinkOpener
import com.capyreader.app.ui.articles.LocalFullContent
import com.capyreader.app.ui.articles.reader.PageDirection
import com.capyreader.app.ui.collectChangesWithDefault
import com.capyreader.app.ui.components.pullrefresh.SwipeRefresh
import com.capyreader.app.ui.components.LocalSnackbarHost
import com.capyreader.app.ui.shortcuts.KeyboardShortcutHandler
import com.capyreader.app.ui.shortcuts.ShortcutAction
import com.capyreader.app.ui.shortcuts.ShortcutScope
import com.jocmp.capy.Article
import com.jocmp.mallet.LinearArticle
import org.koin.compose.koinInject

@Composable
fun ArticleView(
    article: Article,
    previousArticleID: String? = null,
    nextArticleID: String? = null,
    onBackPressed: () -> Unit,
    onToggleRead: () -> Unit,
    onToggleStar: () -> Unit,
    canSaveExternally: Boolean = false,
    onDeletePage: () -> Unit = {},
    onSelectArticle: (id: String) -> Unit,
    contentRevision: Int = 0,
    flattened: LinearArticle? = null,
    onSelectMedia: (media: Media) -> Unit,
    onFullscreenVideo: (uri: String) -> Unit,
    onSelectAudio: (audio: AudioEnclosure) -> Unit = {},
    onPauseAudio: () -> Unit = {},
    currentAudioUrl: String? = null,
    isAudioPlaying: Boolean = false,
    isAudioBuffering: Boolean = false,
    isFullscreen: Boolean = false,
    onToggleFullscreen: () -> Unit = {},
    appPreferences: AppPreferences = koinInject()
) {
    val enableHorizontalPager by appPreferences.readerOptions.enableHorizontaPagination.collectChangesWithDefault()
    val fullContent = LocalFullContent.current
    val openLink = articleOpenLink(article)

    val onToggleFullContent = {
        when (article.fullContent) {
            Article.FullContentState.LOADED,
            Article.FullContentState.ERROR -> fullContent.reset()
            Article.FullContentState.NONE -> fullContent.fetch()
            Article.FullContentState.LOADING -> Unit
        }
    }

    val hasPrevious = previousArticleID != null
    val hasNext = nextArticleID != null

    val articleScrollStates = rememberArticleScrollStates()


    var openAtEnd by remember { mutableStateOf<String?>(null) }

    var pendingDirection by remember { mutableStateOf<Pair<String, Int>?>(null) }

    fun selectPrevious() {
        previousArticleID?.let { id ->
            pendingDirection = id to ArticleDirection.DOWNWARD
            onSelectArticle(id)
        }
    }

    fun selectNext() {
        nextArticleID?.let { id ->
            pendingDirection = id to ArticleDirection.UPWARD
            onSelectArticle(id)
        }
    }

    val onSwipe = { swipe: ArticleVerticalSwipe ->
        when (swipe) {
            LOAD_FULL_CONTENT -> onToggleFullContent()
            OPEN_ARTICLE_IN_BROWSER -> openLink()
            PREVIOUS_ARTICLE -> selectPrevious()
            NEXT_ARTICLE -> selectNext()
            DISABLED -> {}
        }
    }

    val pinToolbars by appPreferences.readerOptions.pinToolbars.collectChangesWithDefault()
    val scrollState = rememberArticleScrollState()
    val showToolBar = pinToolbars || !scrollState.isScrollingDown

    val enableTapPaging by appPreferences.readerOptions.enablePagingTapGesture.collectChangesWithDefault()
    val keepScreenOn by appPreferences.readerOptions.keepScreenOn.collectChangesWithDefault()

    SideEffect {
        scrollState.keepToolbarsHidden = enableTapPaging
    }

    LaunchedEffect(article.id) {
        scrollState.reset()
    }

    val snackbarHostState = remember { SnackbarHostState() }

    KeyboardShortcutHandler(ShortcutScope.READER) { action ->
        when (action) {
            ShortcutAction.NEXT_ARTICLE -> selectNext()
            ShortcutAction.PREVIOUS_ARTICLE -> selectPrevious()
            ShortcutAction.CLOSE_ARTICLE -> onBackPressed()
            ShortcutAction.OPEN_IN_BROWSER -> openLink()
            ShortcutAction.TOGGLE_STAR -> onToggleStar()
            ShortcutAction.TOGGLE_READ -> onToggleRead()
            ShortcutAction.TOGGLE_FULL_CONTENT -> onToggleFullContent()
            else -> return@KeyboardShortcutHandler false
        }
        true
    }

    HideNavigationBarWhilePagingEffect(hide = !showToolBar)

    val contentPadding = rememberContentPadding(pinToolbars)

    CompositionLocalProvider(
        LocalSnackbarHost provides snackbarHostState,
    ) {
        BoxWithConstraints(Modifier
            .fillMaxSize()
            .then(if (keepScreenOn) Modifier.keepScreenOn() else Modifier)
            .nestedScroll(scrollState.connection)) {
          if (maxWidth > 0.dp) {
            Box(
                modifier = Modifier
                    .padding(contentPadding)
                    .fillMaxSize()
            ) {
                ArticlePullRefresh(
                    onSwipe = onSwipe,
                    hasPreviousArticle = hasPrevious,
                    pinToolbars = pinToolbars,
                    hasNextArticle = hasNext,
                ) {
                    HorizontalReaderPager(
                        enabled = enableHorizontalPager,
                        enablePrevious = hasPrevious,
                        enableNext = hasNext,
                        onSelectPrevious = { selectPrevious() },
                        onSelectNext = { selectNext() },
                    ) {
                        ArticleTransition(
                            article = article,
                            enableHorizontalPager = enableHorizontalPager,
                            previousArticleId = previousArticleID,
                            nextArticleId = nextArticleID,
                            contentRevision = contentRevision,
                            flattened = flattened,
                            pendingDirection = pendingDirection,
                        ) { targetArticle, targetFlattened ->
                            ArticleReader(
                                article = targetArticle,
                                flattened = targetFlattened,
                                scrollState = articleScrollStates.scrollState(targetArticle.id),
                                pinToolbars = pinToolbars,
                                showToolbars = showToolBar,
                                onHideToolbars = { scrollState.hideToolbars() },
                                onToggleToolbars = { scrollState.toggleToolbars() },
                                onTurnPastArticle = { direction ->
                                    if (direction == PageDirection.FORWARD) {
                                        selectNext()
                                    } else {
                                        openAtEnd = previousArticleID
                                        selectPrevious()
                                    }
                                },
                                openAtEnd = targetArticle.id == openAtEnd,
                                onOpenedAtEnd = { openAtEnd = null },
                                onSelectMedia = onSelectMedia,
                                onFullscreenVideo = onFullscreenVideo,
                                onSelectAudio = onSelectAudio,
                                onPauseAudio = onPauseAudio,
                                currentAudioUrl = currentAudioUrl,
                                isAudioPlaying = isAudioPlaying,
                                isAudioBuffering = isAudioBuffering,
                            )
                        }
                    }
                }
            }

            ArticleTopBar(
                show = showToolBar,
                isScrolled = scrollState.showTopDivider,
                articleId = article.id,
                canDeletePage = article.isReadLater,
                canSaveExternally = canSaveExternally,
                onDeletePage = onDeletePage,
                isFullscreen = isFullscreen,
                onToggleFullscreen = onToggleFullscreen,
                onClose = onBackPressed,
            )

            ArticleBottomBar(
                show = showToolBar,
                article = article,
                hasNextArticle = hasNext,
                onToggleExtractContent = onToggleFullContent,
                onToggleRead = onToggleRead,
                onToggleStar = onToggleStar,
                onSelectNext = { selectNext() },
            )

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 80.dp)
            )
          }
        }
    }
}

@Composable
fun ArticlePullRefresh(
    hasNextArticle: Boolean,
    hasPreviousArticle: Boolean,
    pinToolbars: Boolean,
    onSwipe: (swipe: ArticleVerticalSwipe) -> Unit,
    content: @Composable () -> Unit,
) {
    val (topSwipe, bottomSwipe) = rememberSwipePreferences()
    val haptics = LocalHapticFeedback.current

    val triggerThreshold = {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    val enableTopSwipe = topSwipe.enabled &&
            (topSwipe != PREVIOUS_ARTICLE || (topSwipe.openArticle && hasPreviousArticle))

    val enableBottomSwipe = bottomSwipe.enabled &&
            (bottomSwipe != NEXT_ARTICLE || (bottomSwipe.openArticle && hasNextArticle))

    SwipeRefresh(
        onRefresh = { onSwipe(topSwipe) },
        swipeEnabled = enableTopSwipe,
        indicatorPadding = if (!pinToolbars) PaddingValues(top = 100.dp) else PaddingValues(),
        icon = swipeIcon(
            topSwipe,
            relatedArticleIcon = Icons.Rounded.KeyboardArrowUp
        ),
        onTriggerThreshold = { triggerThreshold() }
    ) {
        SwipeRefresh(
            onRefresh = { onSwipe(bottomSwipe) },
            swipeEnabled = enableBottomSwipe,
            icon = swipeIcon(
                bottomSwipe,
                relatedArticleIcon = Icons.Rounded.KeyboardArrowDown
            ),
            onTriggerThreshold = { triggerThreshold() },
            indicatorAlignment = Alignment.BottomCenter,
        ) {
            content()
        }
    }
}

fun swipeIcon(
    swipe: ArticleVerticalSwipe,
    relatedArticleIcon: ImageVector
): ImageVector {
    return when (swipe) {
        LOAD_FULL_CONTENT -> Icons.AutoMirrored.Rounded.Article
        OPEN_ARTICLE_IN_BROWSER -> Icons.AutoMirrored.Rounded.OpenInNew
        else -> relatedArticleIcon
    }
}

@Composable
fun articleOpenLink(
    article: Article,
): () -> Unit {
    val linkOpener = LocalLinkOpener.current

    fun open() {
        val link = article.url?.toString() ?: return

        linkOpener.open(link.toUri())
    }

    return ::open
}

@Composable
private fun rememberSwipePreferences(appPreferences: AppPreferences = koinInject()): SwipePreferences {
    val topSwipe by appPreferences.readerOptions.topSwipeGesture.collectChangesWithDefault()
    val bottomSwipe by appPreferences.readerOptions.bottomSwipeGesture.collectChangesWithDefault()

    return SwipePreferences(topSwipe, bottomSwipe)
}

@Stable
private data class SwipePreferences(
    val topSwipe: ArticleVerticalSwipe,
    val bottomSwipe: ArticleVerticalSwipe,
)

@Composable
private fun rememberContentPadding(pinToolbars: Boolean): PaddingValues {
    return if (pinToolbars) {
        PaddingValues(
            top = ArticleBarDefaults.topBarOffset,
            bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
        )
    } else {
        PaddingValues()
    }
}

