package com.capyreader.app.refresher

import com.capyreader.app.sync.SendArticleStatusWorker
import org.koin.androidx.workmanager.dsl.worker
import org.koin.dsl.module

val refresherModule = module {
    single { FeedRefresher(account = get(), get(), get(), get(), get()) }
    worker { RefreshFeedsWorker(get(), get()) }
    worker { SendArticleStatusWorker(get(), get()) }
}
