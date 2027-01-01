package com.jocmp.capy

import kotlinx.serialization.Serializable

@Serializable
sealed class ArticleFilter(open val status: ArticleStatus) {
    /** Whether the list can use [com.jocmp.capy.articles.SortOrder.CURATED]. */
    val canCurate: Boolean
        get() = status == ArticleStatus.UNREAD && (this is Articles || this is Today)

    fun isFolderSelected(folder: Folder): Boolean {
        return this is Folders && this.folderTitle == folder.title
    }

    fun isFeedSelected(feed: Feed): Boolean {
        return this is Feeds && this.feedID == feed.id && this.folderTitle.orEmpty() == feed.folderName
    }

    fun isSavedSearchSelected(savedSearch: SavedSearch): Boolean {
        return this is SavedSearches && this.savedSearchID == savedSearch.id
    }

    fun hasArticlesSelected(): Boolean {
        return this is Articles
    }

    fun hasTodaySelected(): Boolean {
        return this is Today
    }

    fun withStatus(status: ArticleStatus): ArticleFilter {
        return when (this) {
            is Articles -> copy(articleStatus = status)
            is Feeds -> copy(feedStatus = status)
            is Folders -> copy(folderStatus = status)
            is SavedSearches -> copy(savedSearchStatus = status)
            is Today -> copy(todayStatus = status)
        }
    }

    fun withRenamedFolder(previousTitle: String, title: String): ArticleFilter {
        return when {
            this is Folders && folderTitle == previousTitle -> copy(folderTitle = title)
            this is Feeds && folderTitle == previousTitle -> copy(folderTitle = title)
            else -> this
        }
    }

    @Serializable
    data class Articles(val articleStatus: ArticleStatus) : ArticleFilter(articleStatus) {
        override val status: ArticleStatus
            get() = articleStatus
    }

    @Serializable
    data class Feeds(val feedID: String, val folderTitle: String?, val feedStatus: ArticleStatus) :
        ArticleFilter(feedStatus) {
        override val status: ArticleStatus
            get() = feedStatus
    }

    @Serializable
    data class Folders(val folderTitle: String, val folderStatus: ArticleStatus) :
        ArticleFilter(folderStatus) {
        override val status: ArticleStatus
            get() = folderStatus
    }

    @Serializable
    data class SavedSearches(
        val savedSearchID: String,
        val savedSearchStatus: ArticleStatus
    ) : ArticleFilter(savedSearchStatus) {
        override val status: ArticleStatus
            get() = savedSearchStatus
    }

    @Serializable
    data class Today(val todayStatus: ArticleStatus) : ArticleFilter(todayStatus) {
        override val status: ArticleStatus
            get() = todayStatus
    }

    companion object {
        fun default() = Articles(articleStatus = ArticleStatus.ALL)
    }
}
