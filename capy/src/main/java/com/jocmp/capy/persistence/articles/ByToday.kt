package com.jocmp.capy.persistence.articles

import app.cash.sqldelight.Query
import com.jocmp.capy.Article
import com.jocmp.capy.ArticleStatus
import com.jocmp.capy.MarkRead
import com.jocmp.capy.articles.SortOrder
import com.jocmp.capy.db.Database
import com.jocmp.capy.persistence.toStatusPair
import java.time.OffsetDateTime

/** Articles published in the last 24 hours. */
class ByToday(private val database: Database, private val byStatus: ByArticleStatus) {
    fun all(
        status: ArticleStatus,
        query: String? = null,
        limit: Long,
        offset: Long,
        sortOrder: SortOrder,
        since: OffsetDateTime?,
    ): Query<Article> = byStatus.all(
        status = status,
        query = query,
        limit = limit,
        offset = offset,
        sortOrder = sortOrder,
        since = since,
        publishedSince = startOf(since),
    )

    fun unreadArticleIDs(
        status: ArticleStatus,
        range: MarkRead,
        sortOrder: SortOrder,
        query: String?,
        since: OffsetDateTime?,
    ): Query<String> = byStatus.unreadArticleIDs(
        status = status,
        range = range,
        sortOrder = sortOrder,
        query = query,
        publishedSince = startOf(since),
    )

    fun count(
        status: ArticleStatus,
        query: String? = null,
        since: OffsetDateTime? = null,
    ): Query<Long> {
        val (read, starred) = status.toStatusPair

        return database.articlesByStatusQueries.countToday(
            read = read,
            starred = starred,
            query = query,
            lastReadAt = mapLastRead(read, since),
            lastUnstarredAt = mapLastUnstarred(starred, since),
            publishedSince = startOf(since),
        )
    }

    fun neighbors(
        status: ArticleStatus,
        sortOrder: SortOrder,
        since: OffsetDateTime?,
        articleID: String,
        query: String? = null,
    ): Pair<String?, String?> = byStatus.neighbors(
        status = status,
        sortOrder = sortOrder,
        since = since,
        articleID = articleID,
        publishedSince = startOf(since),
        query = query,
    )

    /**
     * Counts back from when the list was opened rather than from now, so the list and the reader,
     * which run their queries at different times, agree on what today is.
     */
    private fun startOf(since: OffsetDateTime?): Long =
        (since ?: OffsetDateTime.now()).minusHours(24).toEpochSecond()
}
