package com.jocmp.capy.opml

import com.jocmp.capy.Account
import com.jocmp.capy.common.optionalURL
import java.io.InputStream
import java.net.URL

/**
 * Saves feeds and folders from the file alone. Articles and any details missing
 * from the file are filled in by the next refresh.
 */
internal class OPMLImporter(private val account: Account) {
    internal suspend fun import(inputStream: InputStream) {
        val entries = findEntries(OPMLHandler.parse(inputStream))

        require(entries.isNotEmpty()) { "No feeds found in OPML file" }

        val feeds = entries.groupBy { it.url.toString() }.map { (feedURL, forms) ->
            ImportedFeed(
                feedURL = feedURL,
                title = forms.map { it.title }.firstOrNull { it.isNotBlank() },
                siteURL = forms.firstNotNullOfOrNull { it.siteURL }?.toString(),
                folderTitles = forms.flatMap { it.folderTitles }.distinct(),
            )
        }

        account.saveImportedFeeds(feeds)
    }

    private fun findEntries(outlines: List<Outline>): List<AddFeedForm> {
        val feedEntries = mutableListOf<AddFeedForm>()

        outlines.forEach { outline ->
            if (outline is Outline.FeedOutline) {
                val feed = outline.feed
                val xmlURL = optionalURL(feed.xmlUrl)

                if (xmlURL != null) {
                    feedEntries.add(
                        AddFeedForm(
                            url = xmlURL,
                            title = feed.title.orEmpty(),
                            siteURL = optionalURL(feed.htmlUrl),
                        )
                    )
                }
            } else if (outline is Outline.FolderOutline) {
                val feeds = flattenFolder(outline.folder)

                feeds.forEach {
                    val xmlURL = optionalURL(it.xmlUrl)

                    if (xmlURL != null) {
                        feedEntries.add(
                            AddFeedForm(
                                url = xmlURL,
                                title = it.title.orEmpty(),
                                siteURL = optionalURL(it.htmlUrl),
                                folderTitles = folderTitle(outline.title)
                            )
                        )
                    }
                }
            }
        }

        return feedEntries
    }

    private fun flattenFolder(folder: Folder): List<Feed> {
        return folder.feeds + folder.folders.flatMap { flattenFolder(it) }
    }

    private fun folderTitle(title: String?): List<String> {
        return if (title.isNullOrBlank()) {
            emptyList()
        } else {
            listOf(title)
        }
    }

    private data class AddFeedForm(
        val url: URL,
        val title: String = "",
        val siteURL: URL? = null,
        val folderTitles: List<String> = emptyList()
    )
}

internal data class ImportedFeed(
    val feedURL: String,
    val title: String?,
    val siteURL: String?,
    val folderTitles: List<String>,
)
