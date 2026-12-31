package com.jocmp.capy.persistence.articles

import com.jocmp.capy.articles.SortOrder
import java.time.OffsetDateTime

internal fun isDescendingOrder(sortOrder: SortOrder) = isNewestFirst(sortOrder)

/**
 * Anchor the 24h window on the session [since] (the list snapshot / reader cutoff) rather than
 * the current instant, so the list pager and the reader's neighbor query — which run at
 * different times — agree on the Today window instead of drifting apart near the boundary.
 */
internal fun mapTodayStartDate(since: OffsetDateTime?): Long {
    return (since ?: OffsetDateTime.now()).minusHours(24).toEpochSecond()
}

internal fun mapLastRead(read: Boolean?, value: OffsetDateTime?): Long? {
    if (read != null) {
        return value?.toEpochSecond()
    }

    return null
}

internal fun mapLastUnstarred(starred: Boolean?, value: OffsetDateTime?): Long? {
    if (starred != null) {
        return value?.toEpochSecond()
    }

    return null
}

