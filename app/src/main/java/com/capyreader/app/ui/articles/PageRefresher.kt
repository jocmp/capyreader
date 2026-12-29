package com.capyreader.app.ui.articles

import android.app.Application
import com.capyreader.app.common.isOnWifi
import com.capyreader.app.preferences.AppPreferences
import com.capyreader.app.ui.widget.WidgetUpdater
import com.jocmp.capy.Account
import com.jocmp.capy.ArticleFilter
import com.jocmp.capy.common.UnauthorizedError
import com.jocmp.capy.logging.CapyLog
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

enum class RefreshOutcome {
    FINISHED,
    SKIPPED_ON_MOBILE,
    UNAUTHORIZED,
}

/**
 * Refreshes on behalf of a page, but keeps going when that page closes. Asking again for a refresh
 * that is already running waits for it, and asking for a different one replaces it.
 */
class PageRefresher(
    private val account: Account,
    private val appPreferences: AppPreferences,
    private val application: Application,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)

    private var running: RunningRefresh? = null

    suspend fun refresh(filter: ArticleFilter): RefreshOutcome = findOrStart(filter).await()

    fun close() = scope.cancel()

    @Synchronized
    private fun findOrStart(filter: ArticleFilter): Deferred<RefreshOutcome> {
        running?.takeIf { it.filter == filter && it.outcome.isActive }?.let { return it.outcome }
        running?.outcome?.cancel()

        return scope.async { run(filter) }.also { running = RunningRefresh(filter, it) }
    }

    private suspend fun run(filter: ArticleFilter): RefreshOutcome {
        if (appPreferences.refreshOnWiFiOnly.get() && !application.isOnWifi()) {
            CapyLog.info("refresh_skipped_mobile", mapOf("type" to "foreground"))
            return RefreshOutcome.SKIPPED_ON_MOBILE
        }

        val result = account.refresh(filter)

        scope.launch { WidgetUpdater.update(application) }

        return if (result.exceptionOrNull() is UnauthorizedError) {
            RefreshOutcome.UNAUTHORIZED
        } else {
            RefreshOutcome.FINISHED
        }
    }

    private class RunningRefresh(val filter: ArticleFilter, val outcome: Deferred<RefreshOutcome>)
}
