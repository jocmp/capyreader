package com.capyreader.app.ui.articles

import com.capyreader.app.ui.addintent.AddLinkViewModel
import com.capyreader.app.ui.articles.audio.AudioPlayerController
import com.capyreader.app.ui.articles.feeds.edit.EditFeedViewModel
import com.capyreader.app.ui.articles.reader.VideoAspectRatios
import com.capyreader.app.ui.articles.reader.VideoPlayerViewModel
import com.jocmp.capy.ArticleFilter
import org.koin.core.module.dsl.onClose
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.withOptions
import org.koin.dsl.module

internal val articlesModule = module {
    single { ArticleSessionCutoff() }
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
    single {
        ArticleRefresh(
            account = get(),
            appPreferences = get(),
            application = get(),
        )
    } withOptions {
        onClose { it?.close() }
    }
    single {
        SourceActions(
            account = get(),
            appPreferences = get(),
            application = get(),
        )
    } withOptions {
        onClose { it?.close() }
    }
    viewModel {
        SourcesViewModel(
            account = get(),
            appPreferences = get(),
            application = get(),
            notificationHelper = get(),
            refresher = get(),
            articleCutoff = get(),
        )
    }
    viewModel { (filter: ArticleFilter) ->
        ArticleListViewModel(
            filter = filter,
            account = get(),
            appPreferences = get(),
            application = get(),
            notificationHelper = get(),
            articleCutoff = get(),
            refresher = get(),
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
    viewModel {
        EditFolderViewModel(
            account = get(),
            appPreferences = get(),
        )
    }
}
