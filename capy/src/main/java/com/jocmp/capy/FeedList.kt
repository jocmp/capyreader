package com.jocmp.capy

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** The rail's feeds, in order, with unread counts. */
data class FeedList(
    val savedSearches: List<SavedSearch> = emptyList(),
    val folders: List<Folder> = emptyList(),
    val feeds: List<Feed> = emptyList(),
    /** Where saved pages go, on accounts that support it. */
    val savedFeed: Feed? = null,
) {
    val isEmpty: Boolean
        get() = savedSearches.isEmpty() && folders.isEmpty() && feeds.isEmpty()

    /** Leaves out whatever is completely read when [status] is unread. */
    fun showing(status: ArticleStatus): FeedList {
        if (status != ArticleStatus.UNREAD) {
            return this
        }

        return copy(
            savedSearches = savedSearches.filter { it.count > 0 },
            folders = folders.filter { it.count > 0 }
                .map { folder -> folder.copy(feeds = folder.feeds.filter { it.count > 0 }) },
            feeds = feeds.filter { it.count > 0 },
        )
    }

    /**
     * The list below [current] on the rail, opened with [status]. Skips feeds, folders and saved
     * searches that are completely read when either list only shows unread articles.
     */
    fun next(current: ArticleFilter, status: ArticleStatus): ArticleFilter? {
        val skipsRead = ArticleStatus.UNREAD in listOf(current.status, status)
        val rows = pages() + rows()
        val index = rows.indexOfFirst { it.isSameList(current) }
            .takeIf { it >= 0 }
            ?: rows.indexOfFirst { it.filter.hasSameFeed(current) }

        return rows.drop(index + 1)
            .find { it.isVisible && (!skipsRead || it.count == null || it.count > 0) }
            ?.let { if (it.isFixed) it.filter else it.filter.withStatus(status) }
    }

    /** The rail's own pages. They're never skipped, since what they show isn't up to their unread count. */
    private fun pages(): List<Row> = listOfNotNull(
        Row(ArticleFilter.Today(ArticleStatus.ALL), count = null),
        Row(ArticleFilter.Articles(ArticleStatus.UNREAD), count = null, isFixed = true),
        Row(ArticleFilter.Articles(ArticleStatus.STARRED), count = null, isFixed = true),
        savedFeed?.let {
            Row(ArticleFilter.Feeds(it.id, folderTitle = null, ArticleStatus.ALL), count = null, isFixed = true)
        },
    )

    private fun rows(): List<Row> =
        savedSearches.map { Row(ArticleFilter.SavedSearches(it.id, ArticleStatus.ALL), it.count) } +
            folders.flatMap { folder ->
                listOf(Row(ArticleFilter.Folders(folder.title, ArticleStatus.ALL), folder.count)) +
                    folder.feeds.map { it.toRow(folderTitle = folder.title, isVisible = folder.expanded) }
            } +
            feeds.map { it.toRow() }

    private fun Feed.toRow(folderTitle: String? = null, isVisible: Boolean = true) =
        Row(ArticleFilter.Feeds(id, folderTitle, ArticleStatus.ALL), count, isVisible)

    /** Links open a feed without saying which folder it's in. */
    private fun ArticleFilter.hasSameFeed(other: ArticleFilter) =
        this is ArticleFilter.Feeds && other is ArticleFilter.Feeds && feedID == other.feedID

    /** [isFixed] rows always open with their own status. */
    private class Row(
        val filter: ArticleFilter,
        val count: Long?,
        val isVisible: Boolean = true,
        val isFixed: Boolean = false,
    ) {
        fun isSameList(other: ArticleFilter) =
            filter == if (isFixed) other else other.withStatus(ArticleStatus.ALL)
    }
}

val Account.feedList: Flow<FeedList>
    get() = combine(
        savedSearches,
        folders,
        feeds,
        countAll(ArticleStatus.UNREAD),
        countAllBySavedSearch(ArticleStatus.UNREAD),
    ) { savedSearches, folders, feeds, counts, savedSearchCounts ->
        FeedList(
            savedSearches = savedSearches.map { it.copy(count = savedSearchCounts.getOrDefault(it.id, 0)) },
            folders = folders.map { folder ->
                val children = folder.feeds.map { it.withCount(counts) }

                folder.copy(feeds = children, count = children.sumOf { it.count })
            },
            feeds = feeds.filterNot { it.isReadLater }.map { it.withCount(counts) },
            savedFeed = (feeds + folders.flatMap { it.feeds }).find { it.isReadLater },
        )
    }

private fun Feed.withCount(counts: Map<String, Long>) = copy(count = counts.getOrDefault(id, 0))
