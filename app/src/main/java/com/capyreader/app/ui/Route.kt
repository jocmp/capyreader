package com.capyreader.app.ui

import androidx.navigation3.runtime.NavKey
import com.capyreader.app.common.Media
import com.jocmp.capy.ArticleFilter
import com.jocmp.capy.ArticleStatus
import com.jocmp.capy.accounts.Source
import kotlinx.serialization.Serializable

sealed class Route : NavKey {
    @Serializable
    data object AddAccount : Route()

    @Serializable
    data class Login(val source: Source) : Route()

    @Serializable
    data object Settings : Route()

    /** Saved searches, folders and feeds. */
    @Serializable
    data object Feeds : Route()

    /**
     * The article list. [filter] is the source of truth for what the list shows and what the
     * reader above it pages through.
     *
     * [entryID] identifies the list on the back stack: it stays the same when the filter changes,
     * which keeps the list's ViewModel.
     */
    @Serializable
    data class ArticleList(
        val filter: ArticleFilter,
        val entryID: String = "article_list",
    ) : Route() {
        companion object {
            val Unread = ArticleList(ArticleFilter.Articles(ArticleStatus.UNREAD))
        }
    }

    /**
     * A single article opened in the reader. Resolved from [articleID] by the detail ViewModel.
     * [searchQuery] is set when the article was opened from search results, so the reader's
     * next/previous neighbors walk the search results rather than the underlying list.
     */
    @Serializable
    data class ArticleDetail(val articleID: String, val searchQuery: String? = null) : Route()

    /**
     * Full-screen image viewer, rendered as an overlay above the list/detail panes (see
     * [com.capyreader.app.ui.articles.media.MediaSceneStrategy]). [Media] is already
     * `@Serializable`, so it persists with the back stack across process death.
     */
    @Serializable
    data class MediaViewer(val media: Media) : Route()

    @Serializable
    data class VideoViewer(val uri: String) : Route()
}
