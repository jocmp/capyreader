package com.capyreader.app.ui.articles

import com.capyreader.app.preferences.AppPreferences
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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Finds where a list goes when its feed or folder is removed or renamed, or the unread-only switch
 * changes. Checked against the database, so it doesn't matter whether a sync or a screen made the
 * change, or if that screen is still around.
 */
class ListFollower(
    private val account: Account,
    private val appPreferences: AppPreferences,
) {
    private val renames = mutableMapOf<String, String>()

    /** Held for a whole rename, so its old title isn't mistaken for a removed folder. */
    private val mutex = Mutex()

    /** Emits once [filter] points at something that no longer exists or can't be shown that way. */
    fun replacement(filter: ArticleFilter): Flow<ArticleFilter> {
        val status = appPreferences.feedStatus.changes()

        val replacements = when (filter) {
            is ArticleFilter.Articles -> emptyFlow()
            is ArticleFilter.Today -> status.map(filter::withStatus)

            is ArticleFilter.SavedSearches -> combine(account.savedSearches, status) { savedSearches, status ->
                val exists = savedSearches.any { it.id == filter.savedSearchID }

                if (exists) filter.withStatus(status) else ArticleFilter.Today(status)
            }

            is ArticleFilter.Feeds, is ArticleFilter.Folders ->
                combine(account.taggedFeeds.flowOn(Dispatchers.Default), status) { feeds, status ->
                    mutex.withLock { follow(filter, feeds, status) }
                }
        }

        return replacements.filter { it != filter }
    }

    suspend fun renameFolder(form: EditFolderFormEntry): Result<Folder> = withContext(NonCancellable) {
        mutex.withLock {
            withIOContext { account.editFolder(form) }
                .onSuccess { renames[form.previousTitle] = it.title }
        }
    }

    private suspend fun follow(filter: ArticleFilter, feeds: List<Feed>, status: ArticleStatus): ArticleFilter {
        val today = ArticleFilter.Today(status)

        return when (filter) {
            is ArticleFilter.Feeds -> {
                val feed = withIOContext { account.findFeed(filter.feedID) }

                when {
                    feed == null -> today
                    // The switch doesn't apply to Saved.
                    feed.isReadLater -> filter.withStatus(ArticleStatus.ALL)
                    filter.folderTitle == null -> filter.withStatus(status)
                    else -> followFolder(
                        filter = filter,
                        title = filter.folderTitle.orEmpty(),
                        removed = filter.copy(folderTitle = feeds.findFolderTitle(filter.feedID)),
                    ).withStatus(status)
                }
            }

            is ArticleFilter.Folders ->
                followFolder(filter, title = filter.folderTitle, removed = today).withStatus(status)

            else -> filter
        }
    }

    private suspend fun followFolder(
        filter: ArticleFilter,
        title: String,
        removed: ArticleFilter,
    ): ArticleFilter {
        if (hasFolder(title)) {
            renames.remove(title)
            return filter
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
