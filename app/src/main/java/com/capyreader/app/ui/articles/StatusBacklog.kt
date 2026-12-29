package com.capyreader.app.ui.articles

import android.content.Context
import com.capyreader.app.sync.SendArticleStatusWorker
import com.jocmp.capy.Account

/** Sends read and starred changes right away once enough of them are waiting. */
suspend fun Account.sendStatusBacklog(context: Context) {
    if (pendingStatusCount() > STATUS_BACKLOG_LIMIT) {
        SendArticleStatusWorker.enqueue(context)
    }
}

private const val STATUS_BACKLOG_LIMIT = 100
