package com.jocmp.capy.accounts

import com.jocmp.capy.AccountPreferences
import com.jocmp.capy.common.TimeHelpers.nowUTC
import com.jocmp.capy.common.toDateTimeFromSeconds
import java.time.ZonedDateTime

private const val RETENTION_DAYS = 90L

/** Read, unstarred articles from before this date are deleted. */
internal fun retentionCutoff(): ZonedDateTime = nowUTC().minusDays(RETENTION_DAYS)

/**
 * Local feeds can still list articles that a shorter retention deleted along with their read status.
 * Saves the date it reached back to, so that those articles return as read. The date is kept, since
 * a feed that hasn't changed won't list its articles on the first refresh.
 */
internal fun AccountPreferences.migrateAutoDelete() {
    val lastCleanup = lastRefreshedAt.get().toDateTimeFromSeconds

    val previousCutoff = when (legacyAutoDelete.get()) {
        "WEEKLY" -> lastCleanup.minusWeeks(1)
        "EVERY_TWO_WEEKS" -> lastCleanup.minusWeeks(2)
        "EVERY_MONTH" -> lastCleanup.minusMonths(1)
        else -> return
    }

    readBefore.set(previousCutoff.toEpochSecond())
    legacyAutoDelete.set("")
}
