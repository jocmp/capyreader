package com.capyreader.app.ui.articles

import com.jocmp.capy.Account
import com.jocmp.capy.ArticleFilter
import com.jocmp.capy.ArticleStatus
import com.jocmp.capy.Feed
import com.jocmp.capy.Folder
import com.jocmp.capy.SavedSearch
import com.jocmp.capy.articles.SidebarItem
import com.jocmp.capy.countToday
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.shareIn

/**
 * The account's sources (feeds, folders, saved searches, the read-later feed) with their counts for
 * [status], and the order "next feed" walks them in. Shared by the Sources pane, which lists them,
 * and the article list, which needs the order to open the next source.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AccountSources(
    private val account: Account,
    private val status: Flow<ArticleStatus>,
    private val scope: CoroutineScope,
    private val computeDispatcher: CoroutineDispatcher,
) {
    private val counts = status.flatMapLatest { account.countAll(it) }.share()

    private val savedSearchCounts = status.flatMapLatest { account.countAllBySavedSearch(it) }.share()

    private val accountFeeds = account.feeds.share()

    val allFeeds: Flow<List<Feed>> = account.taggedFeeds.share()

    val allFolders: Flow<List<Folder>> = account.folders.share()

    val allSavedSearches: Flow<List<SavedSearch>> = account.savedSearches.share()

    val folders: Flow<List<Folder>> = combine(allFolders, counts, status) { folders, counts, status ->
        folders.map { copyFolderCounts(it, counts, status) }.withPositiveCount(status)
    }.share()

    val savedSearches: Flow<List<SavedSearch>> =
        combine(allSavedSearches, savedSearchCounts, status) { searches, counts, status ->
            searches.map { it.copy(count = counts.getOrDefault(it.id, 0)) }.withPositiveCount(status)
        }.share()

    val topLevelFeeds: Flow<List<Feed>> = combine(accountFeeds, counts, status) { feeds, counts, status ->
        feeds.filter { !it.isReadLater }
            .map { copyFeedCounts(it, counts) }
            .withPositiveCount(status)
    }.share()

    val readLaterFeed: Flow<Feed?> = combine(accountFeeds, counts) { feeds, counts ->
        feeds.find { it.isReadLater }?.let { copyFeedCounts(it, counts) }
    }.share()

    val statusCount: Flow<Long> = status.flatMapLatest { account.countAllByStatus(countableStatus(it)) }

    val todayCount: Flow<Long> = combine(counts, status) { _, status ->
        account.countToday(countableStatus(status))
    }

    /** Every source with a count, in drawer order, each linked to the one after it. */
    val sidebar: Flow<List<SidebarItem>> = combine(
        readLaterFeed,
        savedSearches,
        folders,
        topLevelFeeds,
        status,
    ) { readLater, searches, folders, feeds, status ->
        SidebarItem.buildList(
            status = status,
            readLaterFeed = readLater,
            savedSearches = searches,
            folders = folders,
            feeds = feeds,
        )
    }.flowOn(computeDispatcher)

    private fun <T> Flow<T>.share(): Flow<T> =
        flowOn(computeDispatcher).shareIn(
            scope = scope,
            started = SharingStarted.WhileSubscribed(5_000, replayExpirationMillis = 0),
            replay = 1,
        )

    private fun copyFolderCounts(folder: Folder, counts: Map<String, Long>, status: ArticleStatus): Folder {
        val folderFeeds = folder.feeds.map { copyFeedCounts(it, counts) }

        return folder.copy(
            feeds = folderFeeds.withPositiveCount(status).toMutableList(),
            count = folderFeeds.sumOf { it.count },
        )
    }

    private fun copyFeedCounts(feed: Feed, counts: Map<String, Long>): Feed =
        feed.copy(count = counts.getOrDefault(feed.id, 0))

    companion object {
        /**
         * The source after [current] in [sidebar]. When [current] has dropped out of the sidebar
         * (its count reached zero), walks on from where it was in [previous] until a source that's
         * still listed.
         */
        fun nextAfter(
            current: ArticleFilter,
            sidebar: List<SidebarItem>,
            previous: SidebarItem?,
        ): SidebarItem? {
            sidebar.find { it.isSelected(current) }?.let { return it.next }

            var search = previous?.takeIf { it.isSelected(current) }?.next

            while (search != null) {
                val searchFilter = search.toFilter(current.status)
                val match = sidebar.find { it.isSelected(searchFilter) }
                if (match != null) {
                    return match
                }
                search = search.next
            }

            return null
        }
    }
}

fun countableStatus(status: ArticleStatus): ArticleStatus =
    if (status == ArticleStatus.STARRED) ArticleStatus.STARRED else ArticleStatus.UNREAD

fun countableStatus(filter: ArticleFilter): ArticleStatus = countableStatus(filter.status)
