package com.capyreader.app

import com.capyreader.app.preferences.AppPreferences
import com.capyreader.app.notifications.NotificationHelper
import com.capyreader.app.notifications.SyncFailureNotifier
import com.jocmp.capy.Account
import com.jocmp.capy.AccountManager
import com.jocmp.capy.DatabaseProvider
import com.jocmp.capy.db.Database
import org.koin.dsl.module

val accountModule = module {
    single<Database> {
        get<DatabaseProvider>().build(accountID = get<AppPreferences>().accountID.get())
    }
    single<Account> {
        get<AccountManager>().findByID(
            id = get<AppPreferences>().accountID.get(),
            database = get<Database>()
        )!!
    }
    single<NotificationHelper> { NotificationHelper(account = get(), applicationContext = get()) }
    single {
        SyncFailureNotifier(
            account = get(),
            appPreferences = get(),
            applicationContext = get(),
        )
    }
}
