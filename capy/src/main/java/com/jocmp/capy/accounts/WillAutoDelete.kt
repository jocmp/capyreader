package com.jocmp.capy.accounts

import com.jocmp.capy.db.Database
import java.time.ZonedDateTime

/**
 * Matches deleteArticlesArrivedBefore: both the arrival and published dates must be past the
 * cutoff. Articles without a status row haven't arrived yet, so only the published date counts.
 */
internal fun Database.willAutoDelete(
    articleID: String,
    publishedAt: Long,
    read: Boolean,
    starred: Boolean,
    cutoffDate: ZonedDateTime?,
): Boolean {
    if (cutoffDate == null || !read || starred) {
        return false
    }

    val arrivedAt = articlesQueries.findStatus(articleID).executeAsOneOrNull()?.updated_at

    return maxOf(arrivedAt ?: publishedAt, publishedAt) < cutoffDate.toEpochSecond()
}
