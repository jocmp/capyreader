package com.jocmp.capy.persistence.articles

import app.cash.sqldelight.Query
import com.jocmp.capy.Article
import com.jocmp.capy.ArticleFilter
import com.jocmp.capy.MarkRead
import com.jocmp.capy.db.Database
import com.jocmp.capy.persistence.listMapper
import java.time.OffsetDateTime

/** Lists where [ArticleFilter.canCurate] is true, in [com.jocmp.capy.articles.SortOrder.CURATED] order. */
class ByCurated(private val database: Database) {
    fun all(
        filter: ArticleFilter,
        since: OffsetDateTime?,
        limit: Long = Long.MAX_VALUE,
        offset: Long = 0,
    ): Query<Article> {
        return database.articlesByCuratedQueries.all(
            lastReadAt = since?.toEpochSecond(),
            publishedSince = publishedSince(filter, since),
            rankedSince = (since ?: OffsetDateTime.now()).minusDays(RANKED_DAYS).toEpochSecond(),
            postsPerFeed = POSTS_PER_FEED,
            limit = limit,
            offset = offset,
            mapper = ::listMapper,
        )
    }

    fun count(filter: ArticleFilter, since: OffsetDateTime?): Query<Long> {
        return database.articlesByCuratedQueries.countAll(
            lastReadAt = since?.toEpochSecond(),
            publishedSince = publishedSince(filter, since),
            postsPerFeed = POSTS_PER_FEED,
        )
    }

    /** IDs of feeds with unread posts beyond the ones that are listed. */
    fun feedsWithMore(filter: ArticleFilter, since: OffsetDateTime?): Query<String> {
        return database.articlesByCuratedQueries.feedsWithMore(
            lastReadAt = since?.toEpochSecond(),
            publishedSince = publishedSince(filter, since),
            postsPerFeed = POSTS_PER_FEED,
        ) { feedID -> feedID.orEmpty() }
    }

    fun neighbors(
        filter: ArticleFilter,
        since: OffsetDateTime?,
        articleID: String,
    ): Pair<String?, String?> {
        val ids = all(filter, since).executeAsList().map { it.id }
        val index = ids.indexOf(articleID)

        if (index == -1) {
            // No longer listed, such as when it was read before a refresh. Next starts at the top.
            return null to ids.firstOrNull()
        }

        return ids.getOrNull(index - 1) to ids.getOrNull(index + 1)
    }

    /** Unread posts listed above or below an article, including it. */
    fun unreadArticleIDs(
        filter: ArticleFilter,
        range: MarkRead,
        since: OffsetDateTime?,
    ): List<String> {
        val articles = all(filter, since).executeAsList()

        val inRange = when (range) {
            is MarkRead.All -> articles
            is MarkRead.After -> articles.take(articles.indexOfFirst { it.id == range.articleID } + 1)
            is MarkRead.Before -> articles.dropWhile { it.id != range.articleID }
        }

        return inRange.filterNot { it.read }.map { it.id }
    }

    private fun publishedSince(filter: ArticleFilter, since: OffsetDateTime?) =
        if (filter is ArticleFilter.Today) mapTodayStartDate(since) else null

    companion object {
        const val POSTS_PER_FEED = 3L

        const val RANKED_DAYS = 30L
    }
}
