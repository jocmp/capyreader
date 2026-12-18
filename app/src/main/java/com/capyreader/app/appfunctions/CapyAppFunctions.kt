package com.capyreader.app.appfunctions

import android.net.Uri
import androidx.annotation.RequiresApi
import androidx.appfunctions.AppFunctionAppUnknownException
import androidx.appfunctions.AppFunctionDeclaration
import androidx.appfunctions.AppFunctionElementNotFoundException
import androidx.appfunctions.AppFunctionException
import androidx.appfunctions.AppFunctionInvalidArgumentException
import androidx.appfunctions.AppFunctionNotSupportedException
import androidx.appfunctions.AppFunctionService
import androidx.appfunctions.AppFunctionServiceEntryPoint
import androidx.core.net.toUri
import androidx.core.text.HtmlCompat
import com.capyreader.app.preferences.AppPreferences
import com.capyreader.app.sync.SendArticleStatusWorker
import com.jocmp.capy.Account
import com.jocmp.capy.Article
import com.jocmp.capy.ArticleFilter
import com.jocmp.capy.ArticleStatus
import com.jocmp.capy.Feed
import com.jocmp.capy.FeedPriority
import com.jocmp.capy.MarkRead
import com.jocmp.capy.accounts.AddFeedResult
import com.jocmp.capy.accounts.Source
import com.jocmp.capy.articles.SortOrder
import com.jocmp.capy.db.Database
import com.jocmp.capy.persistence.ArticleRecords
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import org.koin.android.ext.android.get
import java.time.OffsetDateTime

@RequiresApi(36)
@AppFunctionServiceEntryPoint(
    serviceName = "CapyAppFunctionService",
    appFunctionXmlFileName = "capy_app_function_service",
)
abstract class CapyAppFunctions : AppFunctionService() {
    /**
     * Finds the user's subscribed feeds by title or folder name.
     *
     * @param searchQuery Text to match against feed titles and folder names, ignoring case.
     *   If null or blank, returns every subscribed feed.
     * @return The matching feeds with their IDs, folders, and unread counts, sorted by title.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun findFeeds(searchQuery: String? = null): List<FeedSummary> = runFunction {
        val query = searchQuery?.trim().orEmpty()

        feedSummaries(account()).filter { feed ->
            query.isBlank() ||
                feed.title.contains(query, ignoreCase = true) ||
                feed.folderTitles.any { it.contains(query, ignoreCase = true) }
        }
    }

    /**
     * Searches articles in the user's feeds, newest first.
     *
     * @param searchQuery Text to match against article titles and summaries, ignoring case.
     *   If null or blank, returns the newest articles.
     * @param feedId Limits results to one feed. Takes precedence over folderTitle.
     * @param folderTitle Limits results to the feeds in one folder, matched exactly.
     * @param unreadOnly If true, returns only unread articles.
     * @param starredOnly If true, returns only starred articles. Can't be combined with unreadOnly.
     * @param limit The maximum number of articles to return, from 1 to 100. Defaults to 20.
     * @return The matching articles without their bodies.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun searchArticles(
        searchQuery: String? = null,
        feedId: String? = null,
        folderTitle: String? = null,
        unreadOnly: Boolean = false,
        starredOnly: Boolean = false,
        limit: Int = 0,
    ): List<ArticleSummary> = runFunction {
        if (unreadOnly && starredOnly) {
            throw AppFunctionInvalidArgumentException("unreadOnly and starredOnly can't both be true.")
        }

        val status = when {
            unreadOnly -> ArticleStatus.UNREAD
            starredOnly -> ArticleStatus.STARRED
            else -> ArticleStatus.ALL
        }

        account()

        val records = ArticleRecords(get<Database>())
        val query = searchQuery?.trim()?.ifBlank { null }
        val pageSize = if (limit <= 0) DEFAULT_LIMIT else limit.coerceAtMost(MAX_LIMIT)
        val since = OffsetDateTime.now()

        val articles = when {
            !feedId.isNullOrBlank() -> records.byFeed.all(
                feedIDs = listOf(feedId),
                status = status,
                query = query,
                since = since,
                limit = pageSize.toLong(),
                sortOrder = SortOrder.NEWEST_FIRST,
                offset = 0,
                priority = FeedPriority.FEED,
            )

            !folderTitle.isNullOrBlank() -> records.byFeed.all(
                feedIDs = folderFeedIDs(folderTitle),
                status = status,
                query = query,
                since = since,
                limit = pageSize.toLong(),
                sortOrder = SortOrder.NEWEST_FIRST,
                offset = 0,
                priority = FeedPriority.CATEGORY,
            )

            else -> records.byStatus.all(
                status = status,
                query = query,
                since = since,
                limit = pageSize.toLong(),
                sortOrder = SortOrder.NEWEST_FIRST,
                offset = 0,
            )
        }

        articles.executeAsList().map { it.toSummary() }
    }

    /**
     * Gets the readable text of an article.
     *
     * Returns the content the feed provides, which for some feeds is only a summary.
     * Doesn't mark the article as read.
     *
     * @param articleId The ID of the article.
     * @return The article and its body as plain text, truncated to about 20,000 characters.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun getArticleText(articleId: String): ArticleText = runFunction {
        val article = findArticle(account(), articleId)
        val text = HtmlCompat
            .fromHtml(readableHTML(article.content), HtmlCompat.FROM_HTML_MODE_COMPACT)
            .toString()
            .replace(OBJECT_REPLACEMENT, "")
            .trim()
        val isTruncated = text.length > MAX_TEXT_LENGTH

        ArticleText(
            article = article.toSummary(),
            text = text.take(MAX_TEXT_LENGTH),
            isTruncated = isTruncated,
        )
    }

    /**
     * Marks one article as read or unread.
     *
     * @param articleId The ID of the article.
     * @param isRead True to mark the article as read, false to mark it as unread.
     * @return The updated article.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun setArticleRead(articleId: String, isRead: Boolean): ArticleSummary = runFunction {
        val account = account()
        findArticle(account, articleId)

        if (isRead) {
            account.markRead(articleId)
        } else {
            account.markUnread(articleId)
        }

        sendStatuses(account)

        findArticle(account, articleId).toSummary()
    }

    /**
     * Stars or unstars one article.
     *
     * @param articleId The ID of the article.
     * @param isStarred True to star the article, false to remove its star.
     * @return The updated article.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun setArticleStarred(articleId: String, isStarred: Boolean): ArticleSummary = runFunction {
        val account = account()
        findArticle(account, articleId)

        if (isStarred) {
            account.addStar(articleId)
        } else {
            account.removeStar(articleId)
        }

        sendStatuses(account)

        findArticle(account, articleId).toSummary()
    }

    /**
     * Marks every unread article in one feed or one folder as read.
     *
     * @param feedId The feed to mark as read. Takes precedence over folderTitle.
     * @param folderTitle The folder to mark as read, matched exactly. One of feedId or
     *   folderTitle is required.
     * @return How many articles changed from unread to read.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun markAllRead(feedId: String? = null, folderTitle: String? = null): MarkReadResult = runFunction {
        val account = account()

        val filter = when {
            !feedId.isNullOrBlank() -> {
                account.findFeed(feedId)
                    ?: throw AppFunctionElementNotFoundException("No feed has the ID $feedId.")

                ArticleFilter.Feeds(
                    feedID = feedId,
                    folderTitle = null,
                    feedStatus = ArticleStatus.UNREAD,
                )
            }

            !folderTitle.isNullOrBlank() -> {
                account.findFolder(folderTitle)
                    ?: throw AppFunctionElementNotFoundException("No folder is named $folderTitle.")

                ArticleFilter.Folders(
                    folderTitle = folderTitle,
                    folderStatus = ArticleStatus.UNREAD,
                )
            }

            else -> throw AppFunctionInvalidArgumentException("Pass a feedId or a folderTitle.")
        }

        val articleIDs = account.unreadArticleIDs(
            filter = filter,
            range = MarkRead.All,
            sortOrder = SortOrder.NEWEST_FIRST,
            query = null,
        )

        account.markAllRead(articleIDs)
        sendStatuses(account)

        MarkReadResult(markedCount = articleIDs.size)
    }

    /**
     * Subscribes to a feed from a website or feed address.
     *
     * @param feedUrl The address of a website or feed, such as "example.com" or
     *   "https://example.com/feed.xml".
     * @return The new subscription, or the feeds to choose from when the address offers several.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun addFeed(feedUrl: String): AddFeedResponse = runFunction {
        if (feedUrl.isBlank()) {
            throw AppFunctionInvalidArgumentException("feedUrl can't be blank.")
        }

        val account = account()
        val result = account.addFeed(url = feedUrl.trim())

        when (result) {
            is AddFeedResult.Success -> AddFeedResponse(
                feed = feedSummaries(account).firstOrNull { it.feedId == result.feed.id },
                feedChoices = emptyList(),
            )

            is AddFeedResult.MultipleChoices -> AddFeedResponse(
                feed = null,
                feedChoices = result.choices.map { FeedChoice(feedUrl = it.feedURL, title = it.title) },
            )

            is AddFeedResult.Failure -> throw result.error.toAppFunctionException(feedUrl)
        }
    }

    private suspend fun <T> runFunction(block: suspend () -> T): T = withContext(Dispatchers.IO) {
        try {
            block()
        } catch (e: AppFunctionException) {
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw AppFunctionAppUnknownException(e.message ?: "Capy Reader couldn't complete the request.")
        }
    }

    private fun account(): Account {
        if (!get<AppPreferences>().isLoggedIn) {
            throw AppFunctionNotSupportedException("No account is set up in Capy Reader yet.")
        }

        return get<Account>()
    }

    private fun sendStatuses(account: Account) {
        if (account.source != Source.LOCAL) {
            SendArticleStatusWorker.enqueue(this)
        }
    }

    private fun readableHTML(html: String): String {
        return Jsoup.parse(html)
            .apply { select("style, script, noscript").remove() }
            .body()
            .html()
    }

    private suspend fun findArticle(account: Account, articleId: String): Article {
        return account.findArticle(articleId)
            ?: throw AppFunctionElementNotFoundException("No article has the ID $articleId.")
    }

    private fun folderFeedIDs(folderTitle: String): List<String> {
        val feedIDs = get<Database>()
            .taggingsQueries
            .findFeedIDs(folderTitle = folderTitle)
            .executeAsList()

        if (feedIDs.isEmpty()) {
            throw AppFunctionElementNotFoundException("No folder is named $folderTitle.")
        }

        return feedIDs
    }

    private suspend fun feedSummaries(account: Account): List<FeedSummary> {
        val unreadCounts = account.countAll(ArticleStatus.UNREAD).first()

        return account.taggedFeeds.first()
            .groupBy { it.id }
            .map { (feedID, tagged) -> tagged.first().toSummary(tagged, unreadCounts[feedID] ?: 0) }
            .sortedBy { it.title.lowercase() }
    }

    private fun Feed.toSummary(tagged: List<Feed>, unreadCount: Long) = FeedSummary(
        feedId = id,
        title = title,
        folderTitles = tagged.map { it.folderName }.filter { it.isNotBlank() },
        siteUrl = siteURL.ifBlank { null }?.toUri(),
        unreadCount = unreadCount,
    )

    private fun Article.toSummary() = ArticleSummary(
        articleId = id,
        title = title,
        feedId = feedID,
        feedTitle = feedName,
        author = author,
        url = url?.toString()?.let(Uri::parse),
        publishedAt = publishedAt.toInstant(),
        summary = summary,
        isRead = read,
        isStarred = starred,
    )

    private fun AddFeedResult.Error.toAppFunctionException(feedUrl: String): AppFunctionException {
        return when (this) {
            is AddFeedResult.Error.FeedNotFound ->
                AppFunctionElementNotFoundException("No feed was found at $feedUrl.")

            is AddFeedResult.Error.ConnectionError,
            is AddFeedResult.Error.NetworkError ->
                AppFunctionAppUnknownException("Couldn't connect to $feedUrl or the sync service.")

            is AddFeedResult.Error.SaveFailure ->
                AppFunctionAppUnknownException("The sync service couldn't save the subscription.")
        }
    }

    companion object {
        private const val DEFAULT_LIMIT = 20
        private const val MAX_LIMIT = 100
        private const val MAX_TEXT_LENGTH = 20_000
        private const val OBJECT_REPLACEMENT = "\uFFFC"
    }
}
