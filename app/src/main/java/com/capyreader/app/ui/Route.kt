package com.capyreader.app.ui

import androidx.navigation3.runtime.NavKey
import com.capyreader.app.common.Media
import com.jocmp.capy.ArticleFilter
import com.jocmp.capy.accounts.Source
import kotlinx.serialization.Serializable

sealed class Route : NavKey {
    @Serializable
    data object AddAccount : Route()

    @Serializable
    data class Login(val source: Source) : Route()

    @Serializable
    data object Settings : Route()

    /** The account's feeds, folders and saved searches: the list pane, always under the article list. */
    @Serializable
    data object Sources : Route()

    /**
     * One source's article list, the detail pane beside [Sources]. [filter] is the list's source and
     * status; another source or status is another entry. The list copies it into
     * [com.capyreader.app.preferences.AppPreferences.filter], which the reader's neighbors, widgets
     * and the next launch read.
     */
    @Serializable
    data class ArticleList(val filter: ArticleFilter) : Route()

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

    companion object {
        /** The back stack for [filter]'s list: the list over the sources. */
        fun articles(filter: ArticleFilter): List<NavKey> = listOf(Sources, ArticleList(filter))
    }
}
