package com.capyreader.app.ui.settings.panels

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.capyreader.app.notifications.SyncFailureNotifier
import com.capyreader.app.preferences.AppPreferences
import com.capyreader.app.preferences.EInkDevice
import com.capyreader.app.transfers.OPMLImportWorker
import com.jocmp.capy.Account
import com.jocmp.capy.AccountManager
import com.jocmp.capy.accounts.Source
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AccountSettingsViewModel(
    private val accountManager: AccountManager,
    val account: Account,
    private val appPreferences: AppPreferences,
    private val syncFailureNotifier: SyncFailureNotifier,
    application: Application
) : AndroidViewModel(application) {
    val accountSource: Source = account.source

    var isImporting by mutableStateOf(false)
        private set

    val accountURL = account.preferences.url.get()

    val accountName = account.preferences.username.get()

    val lastRefreshedAt = account.preferences.lastRefreshedAt
        .changes()
        .map { LastRefreshed.from(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LastRefreshed.Never)

    fun removeAccount() {
        syncFailureNotifier.cancel()
        appPreferences.clearAll()
        EInkDevice.applyDefaults(appPreferences)
        accountManager.removeAccount(accountID = account.id)
    }

    fun startOPMLImport(uri: Uri?) {
        uri ?: return

        val requestID = OPMLImportWorker.performAsync(applicationContext, uri)

        viewModelScope.launch {
            WorkManager.getInstance(applicationContext)
                .getWorkInfoByIdFlow(requestID)
                .collect { workInfo: WorkInfo? ->
                    isImporting = workInfo != null && !workInfo.state.isFinished
                }
        }
    }

    private val applicationContext: Context
        get() = getApplication<Application>().applicationContext
}
