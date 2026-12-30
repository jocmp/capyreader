package com.jocmp.capy.accounts

import com.jocmp.capy.common.TimeHelpers.nowUTC
import java.time.ZonedDateTime

private const val RETENTION_DAYS = 90L

/** Read, unstarred articles from before this date are deleted. */
internal fun retentionCutoff(): ZonedDateTime = nowUTC().minusDays(RETENTION_DAYS)
