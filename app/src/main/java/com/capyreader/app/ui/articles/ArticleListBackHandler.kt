package com.capyreader.app.ui.articles

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import com.capyreader.app.common.asState
import com.capyreader.app.preferences.AppPreferences
import com.capyreader.app.preferences.BackAction
import com.jocmp.capy.ArticleFilter
import org.koin.compose.koinInject

/**
 * Back from the article list goes to the sources, unless "Navigate to Parent" is set: then a feed
 * goes to its folder, and a folder or other source to all articles, before the sources.
 */
@Composable
fun ArticleListBackHandler(
    filter: ArticleFilter,
    onOpenList: (filter: ArticleFilter) -> Unit,
    enabled: Boolean,
    appPreferences: AppPreferences = koinInject(),
) {
    val backAction by appPreferences.articleListOptions.backAction.asState()

    BackHandler(enabled && backAction == BackAction.NAVIGATE_TO_PARENT && filter !is ArticleFilter.Articles) {
        onOpenList(parentFilter(filter))
    }
}

private fun parentFilter(filter: ArticleFilter): ArticleFilter {
    val folderTitle = (filter as? ArticleFilter.Feeds)?.folderTitle

    return if (folderTitle != null) {
        ArticleFilter.Folders(folderTitle = folderTitle, folderStatus = filter.status)
    } else {
        ArticleFilter.Articles(articleStatus = filter.status)
    }
}
