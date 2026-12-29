package com.capyreader.app.ui.articles

import com.jocmp.capy.Account
import com.jocmp.capy.ArticleFilter
import com.jocmp.capy.ArticleStatus
import com.jocmp.capy.EditFolderFormEntry
import com.jocmp.capy.Feed
import com.jocmp.capy.Folder
import com.jocmp.capy.common.withIOContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Finds where a list goes when its feed or folder is removed or renamed, or its filter doesn't apply. Checked against the
 * database, so it doesn't matter whether a sync or a screen made the change, or if that screen is
 * still around.
 */
class ListFollower(private val account: Account) {
    private val renames = mutableMapOf<String, String>()

    /** Held for a whole rename, so its old title isn't mistaken for a removed folder. */
    private val mutex = Mutex()

    /** Emits once [filter] points at something that no longer exists or can't be shown that way. */
    fun replacement(filter: ArticleFilter): Flow<ArticleFilter> {
        if (filter !is ArticleFilter.Feeds && filter !is ArticleFilter.Folders) {
            return emptyFlow()
        }

        return account.taggedFeeds
            .flowOn(Dispatchers.Default)
            .mapNotNull { feeds -> mutex.withLock { findReplacement(filter, feeds) } }
    }

    suspend fun renameFolder(form: EditFolderFormEntry): Result<Folder> = withContext(NonCancellable) {
        mutex.withLock {
            withIOContext { account.editFolder(form) }
                .onSuccess { renames[form.previousTitle] = it.title }
        }
    }

    private suspend fun findReplacement(filter: ArticleFilter, feeds: List<Feed>): ArticleFilter? {
        val everything = ArticleFilter.Articles(articleStatus = filter.status)
        val feed = (filter as? ArticleFilter.Feeds)?.let { withIOContext { account.findFeed(it.feedID) } }

        return when (filter) {
            is ArticleFilter.Feeds -> when {
                feed == null -> everything
                // Links carry the unread-only filter, which doesn't apply to Saved.
                feed.isReadLater && filter.status == ArticleStatus.UNREAD -> filter.withStatus(ArticleStatus.ALL)
                filter.folderTitle == null -> null
                else -> followFolder(
                    filter = filter,
                    title = filter.folderTitle.orEmpty(),
                    removed = filter.copy(folderTitle = feeds.findFolderTitle(filter.feedID)),
                )
            }

            is ArticleFilter.Folders -> followFolder(filter, title = filter.folderTitle, removed = everything)
            else -> null
        }
    }

    private suspend fun followFolder(
        filter: ArticleFilter,
        title: String,
        removed: ArticleFilter,
    ): ArticleFilter? {
        if (hasFolder(title)) {
            renames.remove(title)
            return null
        }

        val renamed = findRenamed(title) ?: return removed

        return filter.withRenamedFolder(previousTitle = title, title = renamed)
    }

    /** Looks both ways, since a sync that was already running can restore the old title for a while. */
    private suspend fun findRenamed(title: String): String? {
        renames[title]?.takeIf { hasFolder(it) }?.let { return it }

        val previousTitle = renames.entries.find { it.value == title }?.key ?: return null

        if (!hasFolder(previousTitle)) {
            return null
        }
        renames.remove(previousTitle)
        renames[title] = previousTitle

        return previousTitle
    }

    private fun List<Feed>.findFolderTitle(feedID: String): String? {
        return find { it.id == feedID && it.folderName.isNotBlank() }?.folderName
    }

    private suspend fun hasFolder(title: String) = withIOContext { account.findFolder(title) } != null
}
