package com.capyreader.app.ui

import android.net.Uri
import androidx.navigation3.runtime.NavKey
import com.jocmp.capy.ArticleFilter
import com.jocmp.capy.ArticleStatus

/**
 * Parses a `capy://` deep link into a synthetic Nav3 back stack.
 *
 * The article id is the resource, so it's a path segment (percent-encoded by the caller, since
 * article ids are URLs; [Uri] decodes it back). The feed is optional context as a query param.
 *
 * - `capy://article/<articleID>` (optionally `?feedID=<feedID>`) → list + the article reader.
 *   With `feedID` the list is that feed; without it, the Unread list.
 * - `capy://unread`, or its older names `capy://articles` and `capy://articles/unread`.
 * - `capy://starred`
 * - `capy://feeds` -> the Feeds page.
 * - `capy://feed/<feedID>`, `capy://folder/<title>` and `capy://saved-search/<id>` -> that list, on
 *   top of the Feeds page.
 *
 * Returns `null` for anything we don't recognize, so the caller can fall back to its default.
 */
object DeepLink {
    const val SCHEME = "capy"

    /**
     * `capy://article/<articleID>` (optionally `?feedID=`). The article id is a path segment, so
     * [Uri.Builder.appendPath] percent-encodes it (article ids are URLs).
     */
    fun articleUri(articleID: String, feedID: String? = null): Uri =
        Uri.Builder()
            .scheme(SCHEME)
            .authority("article")
            .appendPath(articleID)
            .apply { if (!feedID.isNullOrBlank()) appendQueryParameter("feedID", feedID) }
            .build()

    fun unreadUri(): Uri = Uri.Builder().scheme(SCHEME).authority("unread").build()

    fun starredUri(): Uri = Uri.Builder().scheme(SCHEME).authority("starred").build()

    fun feedUri(feedID: String): Uri =
        Uri.Builder().scheme(SCHEME).authority("feed").appendPath(feedID).build()

    fun folderUri(title: String): Uri =
        Uri.Builder().scheme(SCHEME).authority("folder").appendPath(title).build()

    /**
     * Feeds, folders and saved searches open with [feedStatus], the same as from the Feeds page.
     */
    fun parse(uri: Uri?, feedStatus: ArticleStatus = ArticleStatus.ALL): List<NavKey>? {
        if (uri?.scheme != SCHEME) return null

        val id = uri.pathSegments.firstOrNull()

        return when (uri.host) {
            "article" -> {
                val articleID = id ?: return null
                val feedID = uri.getQueryParameter("feedID")
                val list = if (!feedID.isNullOrBlank()) {
                    Route.ArticleList(feedFilter(feedID).withStatus(feedStatus))
                } else {
                    Route.ArticleList.Unread
                }
                listOf(list, Route.ArticleDetail(articleID))
            }

            "unread", "articles" -> listOf(Route.ArticleList.Unread)

            "starred" -> listOf(Route.ArticleList(ArticleFilter.Articles(ArticleStatus.STARRED)))

            "feeds" -> listOf(Route.Feeds)

            "feed", "folder", "saved-search" -> {
                id ?: return null
                val filter = when (uri.host) {
                    "feed" -> feedFilter(id)
                    "folder" -> ArticleFilter.Folders(id, folderStatus = ArticleStatus.ALL)
                    else -> ArticleFilter.SavedSearches(id, savedSearchStatus = ArticleStatus.ALL)
                }
                listOf(Route.Feeds, Route.ArticleList(filter.withStatus(feedStatus)))
            }

            else -> null
        }
    }

    private fun feedFilter(feedID: String) =
        ArticleFilter.Feeds(feedID = feedID, folderTitle = null, feedStatus = ArticleStatus.ALL)
}
