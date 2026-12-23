package com.jocmp.capy.opml

import com.jocmp.capy.accounts.local.placeholderTitle
import com.jocmp.capy.common.optionalURL
import com.jocmp.capy.common.withIOContext
import com.jocmp.capy.db.Database
import com.jocmp.capy.persistence.TaggingRecords
import java.io.InputStream
import java.net.URL

/**
 * Saves feeds and folders from the file alone. Articles and any details missing
 * from the file are filled in by the next refresh.
 */
internal class OPMLImporter(private val database: Database) {
    private val taggingRecords = TaggingRecords(database)

    internal suspend fun import(inputStream: InputStream) = withIOContext {
        val entries = findEntries(OPMLHandler.parse(inputStream))

        require(entries.isNotEmpty()) { "No feeds found in OPML file" }

        database.transaction {
            entries.groupBy { it.url.toString() }.forEach { (feedURL, forms) ->
                upsertFeed(feedURL = feedURL, forms = forms)

                forms.flatMap { it.folderTitles }.distinct().forEach { folderTitle ->
                    taggingRecords.upsert(
                        id = "$feedURL:$folderTitle",
                        feedID = feedURL,
                        name = folderTitle,
                    )
                }
            }
        }
    }

    private fun upsertFeed(feedURL: String, forms: List<AddFeedForm>) {
        val existing = database.feedsQueries.find(feedURL).executeAsOneOrNull()
        val title = forms.map { it.title }.firstOrNull { it.isNotBlank() }
        val siteURL = forms.firstNotNullOfOrNull { it.siteURL }?.toString()

        database.feedsQueries.upsert(
            id = feedURL,
            subscription_id = feedURL,
            title = title ?: existing?.title ?: placeholderTitle(feedURL),
            feed_url = feedURL,
            site_url = existing?.site_url ?: siteURL,
            favicon_url = null,
            priority = null,
            itunes_image_url = null,
            read_later = false,
        )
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
