package com.capyreader.app.ui.articles

import com.capyreader.app.ui.addintent.AddLinkViewModel
import com.capyreader.app.ui.articles.audio.AudioPlayerController
import com.capyreader.app.ui.articles.feeds.edit.EditFeedViewModel
import com.capyreader.app.ui.articles.reader.VideoAspectRatios
import com.capyreader.app.ui.articles.reader.VideoPlayerViewModel
import com.capyreader.app.ui.articles.feeds.FeedsViewModel
import com.jocmp.capy.ArticleFilter
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module
import org.koin.dsl.onClose

internal val articlesModule = module {
    single { ArticleSessionCutoff() }
    single { ListFollower(account = get(), appPreferences = get()) }
    single {
        PageRefresher(
            account = get(),
            appPreferences = get(),
            application = get(),
        )
    } onClose { it?.close() }
    factory {
        AddFeedViewModel(
            account = get(),
        )
    }
    factory {
        AddLinkViewModel(
            account = get(),
        )
    }
    single {
        VideoAspectRatios(
            context = get()
        )
    }
    single {
        AudioPlayerController(
            context = get()
        )
    }
    viewModel { (filter: ArticleFilter) ->
        ArticleScreenViewModel(
            initialFilter = filter,
            account = get(),
            appPreferences = get(),
            notificationHelper = get(),
            application = get(),
            articleCutoff = get(),
            listFollower = get(),
            refresher = get(),
        )
    }
    viewModel {
        FeedsViewModel(
            account = get(),
            application = get(),
            appPreferences = get(),
            listFollower = get(),
            articleCutoff = get(),
            notificationHelper = get(),
        )
    }
    viewModel {
        ArticleViewModel(
            account = get(),
            appPreferences = get(),
            application = get(),
            notificationHelper = get(),
            articleCutoff = get(),
        )
    }
    viewModel {
        VideoPlayerViewModel(
            application = get(),
        )
    }
    viewModel {
        EditFeedViewModel(
            account = get(),
        )
    }
}
