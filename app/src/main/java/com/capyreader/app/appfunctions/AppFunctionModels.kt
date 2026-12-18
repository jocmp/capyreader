package com.capyreader.app.appfunctions

import android.net.Uri
import androidx.appfunctions.AppFunctionSerializable
import java.time.Instant

/** A feed the user subscribes to. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class FeedSummary(
    /** The ID of the feed. */
    val feedId: String,
    /** The display title of the feed. */
    val title: String,
    /** The folders the feed belongs to. Empty when the feed is in no folder. */
    val folderTitles: List<String>,
    /** The address of the website that publishes the feed, if known. */
    val siteUrl: Uri?,
    /** The number of unread articles in the feed. */
    val unreadCount: Long,
)

/** An article from one of the user's feeds, without its body. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class ArticleSummary(
    /** The ID of the article. */
    val articleId: String,
    /** The headline of the article. */
    val title: String,
    /** The ID of the feed that published the article. */
    val feedId: String,
    /** The display title of the feed that published the article. */
    val feedTitle: String,
    /** The author of the article, if the feed names one. */
    val author: String?,
    /** The article's address on the web, if it has one. */
    val url: Uri?,
    /** When the article was published. */
    val publishedAt: Instant,
    /** A short plain-text excerpt of the article. */
    val summary: String,
    /** Whether the user has read the article. */
    val isRead: Boolean,
    /** Whether the user has starred the article. */
    val isStarred: Boolean,
)

/** The readable text of an article. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class ArticleText(
    /** The article the text belongs to. */
    val article: ArticleSummary,
    /** The article body as plain text, without markup or images. */
    val text: String,
    /** Whether the text was cut short because the article is very long. */
    val isTruncated: Boolean,
)

/** The outcome of marking a feed or folder as read. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class MarkReadResult(
    /** The number of articles that changed from unread to read. */
    val markedCount: Int,
)

/** A feed found at an address that has more than one feed. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class FeedChoice(
    /** The address of the feed. */
    val feedUrl: String,
    /** The title the website gives the feed. */
    val title: String,
)

/** The outcome of subscribing to a feed. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class AddFeedResponse(
    /** The new subscription. Null when the address offers several feeds to choose from. */
    val feed: FeedSummary?,
    /** The feeds found when the address offers more than one. Empty when a feed was added. */
    val feedChoices: List<FeedChoice>,
)
