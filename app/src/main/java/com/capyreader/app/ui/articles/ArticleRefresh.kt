package com.capyreader.app.ui.articles

import android.app.Application
import com.capyreader.app.common.isOnWifi
import com.capyreader.app.preferences.AppPreferences
import com.capyreader.app.ui.articles.feeds.AngleRefreshState
import com.capyreader.app.ui.widget.WidgetUpdater
import com.jocmp.capy.Account
import com.jocmp.capy.ArticleFilter
import com.jocmp.capy.common.UnauthorizedError
import com.jocmp.capy.common.launchIO
import com.jocmp.capy.logging.CapyLog
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/**
 * Foreground refreshes for the signed-in account, shared by the Sources pane (refresh all) and the
 * article list (pull to refresh). Lives with the account rather than a screen, so a refresh started
 * from one pane is seen by the other: the list starts a new session when any refresh completes.
 */
class ArticleRefresh(
    private val account: Account,
    private val appPreferences: AppPreferences,
    private val application: Application,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)

    private var refreshJob: Job? = null

    private val _allState = MutableStateFlow(AngleRefreshState.STOPPED)

    /** Refresh all's progress, for the Sources pane's refresh button. */
    val allState: StateFlow<AngleRefreshState> = _allState

    private val _isRefreshing = MutableStateFlow(false)

    val isRefreshing: StateFlow<Boolean> = _isRefreshing

    private val _initialized = MutableStateFlow(account.preferences.lastRefreshedAt.get() > 0)

    /** False until the account has refreshed at least once, so an empty list isn't shown as empty. */
    val initialized: StateFlow<Boolean> = _initialized

    private val _skipReason = MutableStateFlow<RefreshSkipReason?>(null)

    val skipReason: StateFlow<RefreshSkipReason?> = _skipReason

    private val _unauthorized = MutableStateFlow(UnauthorizedMessageState.HIDE)

    val showUnauthorizedMessage: StateFlow<UnauthorizedMessageState> = _unauthorized

    private val _completed = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Emits each time a refresh finishes, skipped or not. */
    val completed: SharedFlow<Unit> = _completed

    private var started = false

    /**
     * Refreshes everything if the account has never refreshed, and sends queued status changes
     * every [syncFlushInterval] until the account is closed. Called by each pane; only the first
     * call does anything.
     */
    fun start(syncFlushInterval: Duration? = SYNC_FLUSH_INTERVAL) {
        if (started) {
            return
        }
        started = true

        if (syncFlushInterval != null) {
            scope.launch {
                while (true) {
                    delay(syncFlushInterval)
                    account.sendArticleStatus()
                }
            }
        }

        if (!_initialized.value) {
            refreshAll()
        }
    }

    /**
     * Refreshes [filter], replacing any refresh in progress, then calls [onComplete] on the
     * refresh's dispatcher. A replaced refresh doesn't complete.
     */
    fun refresh(filter: ArticleFilter, onComplete: () -> Unit = {}) {
        cancelRefresh()
        launchRefresh(filter, onComplete)
    }

    fun refreshAll() {
        if (_allState.value == AngleRefreshState.RUNNING) {
            return
        }

        cancelRefresh()
        _allState.value = AngleRefreshState.RUNNING

        launchRefresh(ArticleFilter.default()) {
            _allState.value = AngleRefreshState.SETTLING
            _initialized.value = true
        }
    }

    fun clearSkipReason() {
        _skipReason.value = null
    }

    fun dismissUnauthorizedMessage() {
        _unauthorized.value = UnauthorizedMessageState.LATER
    }

    fun close() {
        scope.cancel()
    }

    private fun cancelRefresh() {
        if (refreshJob?.isActive == true) {
            refreshJob?.cancel()
            _allState.value = AngleRefreshState.STOPPED
        }
    }

    private fun launchRefresh(filter: ArticleFilter, onComplete: () -> Unit) {
        _isRefreshing.value = true

        refreshJob = scope.launch {
            try {
                refreshFilter(filter)
            } finally {
                if (!coroutineContext.job.isCancelled) {
                    _isRefreshing.value = false
                    _completed.tryEmit(Unit)
                    onComplete()
                }
            }
        }
    }

    private suspend fun refreshFilter(filter: ArticleFilter) {
        if (appPreferences.refreshOnWiFiOnly.get() && !application.isOnWifi()) {
            CapyLog.info("refresh_skipped_mobile", mapOf("type" to "foreground"))
            _skipReason.value = RefreshSkipReason.Mobile
            return
        }

        account.refresh(filter).onFailure { throwable ->
            if (throwable is UnauthorizedError && _unauthorized.value == UnauthorizedMessageState.HIDE) {
                _unauthorized.value = UnauthorizedMessageState.SHOW
            }
        }

        scope.launchIO {
            WidgetUpdater.update(application.applicationContext)
        }
    }

    enum class UnauthorizedMessageState {
        HIDE,
        SHOW,
        LATER,
    }

    companion object {
        val SYNC_FLUSH_INTERVAL = 2.minutes
    }
}
