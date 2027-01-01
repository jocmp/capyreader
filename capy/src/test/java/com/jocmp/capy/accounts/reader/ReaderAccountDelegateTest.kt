package com.jocmp.capy.accounts.reader

import com.jocmp.capy.AccountDelegate
import com.jocmp.capy.AccountPreferences
import com.jocmp.capy.Article
import com.jocmp.capy.ArticleFilter
import com.jocmp.capy.ArticleStatus
import com.jocmp.capy.InMemoryDataStore
import com.jocmp.capy.InMemoryDatabaseProvider
import com.jocmp.capy.SyncStatus
import com.jocmp.capy.accounts.AddFeedResult
import com.jocmp.capy.accounts.Source
import com.jocmp.capy.articles.SortOrder
import com.jocmp.capy.common.TimeHelpers.nowUTC
import com.jocmp.capy.common.isServerUnreachable
import com.jocmp.capy.db.Database
import com.jocmp.capy.fixtures.ArticleFixture
import com.jocmp.capy.fixtures.FeedFixture
import com.jocmp.capy.fixtures.FolderFixture
import com.jocmp.capy.logging.CapyLog
import com.jocmp.capy.persistence.ArticleRecords
import com.jocmp.capy.persistence.EnclosureRecords
import com.jocmp.capy.persistence.SyncStatusRecords
import com.jocmp.readerclient.Category
import com.jocmp.readerclient.GoogleReader
import com.jocmp.readerclient.Item
import com.jocmp.readerclient.Item.Link
import com.jocmp.readerclient.Item.Origin
import com.jocmp.readerclient.Item.Summary
import com.jocmp.readerclient.ItemRef
import com.jocmp.readerclient.taggedItemID
import com.jocmp.readerclient.Stream
import com.jocmp.readerclient.StreamItemIDsResult
import com.jocmp.readerclient.StreamItemsContentsResult
import com.jocmp.readerclient.Subscription
import com.jocmp.readerclient.SubscriptionListResult
import com.jocmp.readerclient.SubscriptionQuickAddResult
import com.jocmp.readerclient.Tag
import com.jocmp.readerclient.TagListResult
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import kotlinx.coroutines.test.runTest
import okhttp3.Headers
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.HttpException
import retrofit2.Response
import java.net.SocketTimeoutException
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReaderAccountDelegateTest {
    private val accountID = "777"
    private val postToken = "alice/foobar123"
    private lateinit var database: Database
    private lateinit var googleReader: GoogleReader
    private lateinit var feedFixture: FeedFixture
    private lateinit var folderFixture: FolderFixture
    private lateinit var delegate: AccountDelegate
    private lateinit var preferences: AccountPreferences

    private val arsTechnica = Subscription(
        id = "feed/2",
        title = "Ars Technica - All content",
        categories = listOf(
            Category(
                id = "user/1/label/Gadgets",
                label = "Gadgets"
            )
        ),
        url = "https://feeds.arstechnica.com/arstechnica/index",
        htmlUrl = "https://arstechnica.com",
        iconUrl = "",
        frssPriority = "main",
    )

    private val techTag = Tag(
        id = "user/1/label/Tech",
        type = Tag.Type.FOLDER,
    )

    private val chicagoTag = Tag(
        id = "user/-/label/Chicago",
        type = Tag.Type.TAG,
    )

    private val subscriptions = listOf(
        arsTechnica,
        Subscription(
            id = "feed/3",
            title = "The Verge",
            categories = listOf(
                Category(
                    id = "user/1/label/All",
                    label = "All"
                )
            ),
            url = "https://www.theverge.com/rss/index.xml",
            htmlUrl = "https://theverge.com",
            iconUrl = "",
            frssPriority = "main",
        ),
    )

    private val tags = listOf(
        techTag,
        chicagoTag,
    )

    private val unreadItem = Item(
        id = "tag:google.com,2005:reader/item/0000000000000010",
        published = 1723806013,
        title = "Rocket Report: ULA is losing engineers; SpaceX is launching every two days",
        canonical = listOf(Link("https://arstechnica.com/?p=2043638")),
        origin = Origin(
            streamId = "feed/2",
            title = "Ars Technica - All content",
            htmlUrl = "https://arstechnica.com",
        ),
        categories = listOf(
            "user/-/label/Tech"
        ),
        summary = Summary("Summary - Welcome to Edition 7.07 of the Rocket Report! SpaceX has not missed a beat since the Federal Aviation Administration gave the company a green light to resume Falcon 9 launches after a failure last month."),
        content = Item.Content("Content - Welcome to Edition 7.07 of the Rocket Report! SpaceX has not missed a beat since the Federal Aviation Administration gave the company a green light to resume Falcon 9 launches after a failure last month."),
        enclosure = listOf(
            Item.Enclosure(
                href = "https://example.com/enclosure.jpg",
                type = "image/jpeg"
            )
        )
    )

    private val items = listOf(unreadItem)

    private val unreadStarredItem = Item(
        id = "tag:google.com,2005:reader/item/0000000000000001",
        published = 1708710158,
        title = "Reddit admits more moderator protests could hurt its business",
        canonical = listOf(Link("https://arstechnica.com/?p=2005526")),
        author = "Scharon Harding",
        origin = Origin(
            streamId = "feed/2",
            title = "Ars Technica - All content",
            htmlUrl = "https://arstechnica.com",
        ),
        summary = Summary("Enlarge (credit: Jakub Porzycki/NurPhoto via Getty Images) Reddit filed to go public on Thursday (PDF), revealing various details of the social media company's inner workings. Among the revelations, Reddit acknowledged the threat of future user protests"),
        categories = listOf(
            "user/-/state/com.google/starred"
        )
    )

    private val readItem = Item(
        id = "tag:google.com,2005:reader/item/0000000000000002",
        title = "Apple’s iPhone 16 launch event is set for September",
        summary = Summary("Apple’s tagline: 'It’s Glowtime.'"),
        canonical = listOf(Link("https://www.theverge.com/2024/8/26/24223957/apple-iphone-16-launch-event-date-glowtime")),
        published = 1724521358,
        author = "Jay Peters",
        origin = Origin(
            streamId = "feed/3",
            title = "The Verge",
            htmlUrl = "https://theverge.com",
        ),
        categories = listOf(
            "user/-/state/com.google/read",
            "user/-/state/com.google/starred"
        )
    )

    @BeforeTest
    fun setup() {
        mockkObject(CapyLog)
        every { CapyLog.info(any(), any()) }.returns(Unit)
        every { CapyLog.warn(any(), any()) }.returns(Unit)

        database = InMemoryDatabaseProvider.build(accountID)
        feedFixture = FeedFixture(database)
        folderFixture = FolderFixture(database)
        googleReader = mockk()
        preferences = AccountPreferences(InMemoryDataStore())

        delegate = ReaderAccountDelegate(source = Source.FRESHRSS, database, googleReader, preferences)
    }

    @Test
    fun refresh_updatesEntries() = runTest {
        val itemRefs = listOf(ItemRef("16"))

        stubSubscriptions()
        stubTags()
        stubStarred()
        stubUnread(itemRefs)
        stubStreamItemsIDs(itemRefs)

        delegate.refresh(ArticleFilter.default())

        val articles = database
            .articlesQueries
            .countAllUnread()
            .executeAsList()

        val taggedNames = database
            .feedsQueries
            .tagged()
            .executeAsList()
            .map { it.name }

        val feeds = database
            .feedsQueries
            .all()
            .executeAsList()

        assertEquals(expected = 2, actual = feeds.size)

        assertEquals(expected = listOf("All", "Gadgets"), actual = taggedNames)

        assertEquals(expected = 1, actual = articles.size)

        val enclosures = EnclosureRecords(database).findByArticle("0000000000000010")
        assertEquals(expected = 1, actual = enclosures.size)
    }

    @Test
    fun refresh_removesSavedSearchArticlesMissingFromServer() = runTest {
        val savedSearchID = chicagoTag.id
        val keptItemRef = ItemRef("16")
        val removedArticleID = "0000000000000001"

        database.saved_searchesQueries.upsertArticle(
            saved_search_id = savedSearchID,
            article_id = keptItemRef.hexID,
        )
        database.saved_searchesQueries.upsertArticle(
            saved_search_id = savedSearchID,
            article_id = removedArticleID,
        )

        stubSubscriptions()
        stubTags()
        stubStarred()
        stubUnread()
        stubSavedSearchItemIDs(savedSearchID = savedSearchID, itemRefs = listOf(keptItemRef))

        delegate.refresh(ArticleFilter.default())

        val articleIDs = database.saved_searchesQueries
            .articlesBySavedSearchID(savedSearchID)
            .executeAsList()

        assertEquals(expected = listOf(keptItemRef.hexID), actual = articleIDs)
    }

    @Test
    fun refresh_keepsSavedSearchArticlesWhenLabelRequestFails() = runTest {
        val savedSearchID = chicagoTag.id
        val articleID = "0000000000000001"

        database.saved_searchesQueries.upsertArticle(
            saved_search_id = savedSearchID,
            article_id = articleID,
        )

        stubSubscriptions()
        stubTags()
        stubStarred()
        stubUnread()

        coEvery {
            googleReader.streamItemsIDs(
                streamID = savedSearchID,
                count = 10_000,
            )
        }.returns(Response.error(500, "Server Error".toResponseBody()))

        delegate.refresh(ArticleFilter.default())

        val articleIDs = database.saved_searchesQueries
            .articlesBySavedSearchID(savedSearchID)
            .executeAsList()

        assertEquals(expected = listOf(articleID), actual = articleIDs)
    }

    @Test
    fun refresh_keepsUnreadArticlesWhenUnreadRequestFails() = runTest {
        ArticleFixture(database).create(
            feed = feedFixture.create(feedID = arsTechnica.id),
            read = false,
        )

        stubSubscriptions()
        stubTags()
        stubStarred()

        coEvery {
            googleReader.streamItemsIDs(
                streamID = Stream.ReadingList().id,
                count = 10_000,
                excludedStreamID = Stream.Read().id,
            )
        }.returns(Response.error(500, "Server Error".toResponseBody()))

        delegate.refresh(ArticleFilter.default())

        val unreadArticles = database
            .articlesQueries
            .countAllUnread()
            .executeAsList()

        assertEquals(expected = 1, actual = unreadArticles.size)
    }

    @Test
    fun refresh_feedOnly() = runTest {
        delegate = ReaderAccountDelegate(source = Source.READER, database, googleReader, preferences)

        val id = "feed/2"
        val itemRefs = listOf(ItemRef("16"))

        stubStarred()
        stubUnread()
        stubStreamItemsIDs(itemRefs, stream = Stream.Feed(id))

        delegate.refresh(
            ArticleFilter.Feeds(
                feedID = id,
                feedStatus = ArticleStatus.UNREAD,
                folderTitle = ""
            )
        )

        val articles = database
            .articlesQueries
            .countAllUnread()
            .executeAsList()

        assertEquals(expected = 1, actual = articles.size)
    }

    @Test
    fun refresh_keepsOldArticlesThatJustArrived() = runTest {
        delegate = ReaderAccountDelegate(source = Source.READER, database, googleReader, preferences)

        val id = "feed/2"
        val oldReadItem = readItem.copy(
            id = "tag:google.com,2005:reader/item/0000000000000003",
            categories = listOf("user/-/state/com.google/read"),
        )
        val itemRefs = listOf(ItemRef("1"), ItemRef("2"), ItemRef("3"))

        feedFixture.create(feedID = "feed/2")
        feedFixture.create(feedID = "feed/3")
        stubStarred()
        stubUnread()
        stubStreamItemsIDs(
            itemRefs,
            responseItems = listOf(unreadStarredItem, readItem, oldReadItem),
            stream = Stream.Feed(id),
        )

        delegate.refresh(
            ArticleFilter.Feeds(
                feedID = id,
                feedStatus = ArticleStatus.ALL,
                folderTitle = ""
            ),
            cutoffDate = nowUTC().minusDays(7),
        )

        val articleRecords = ArticleRecords(database)

        assertNotNull(articleRecords.find(unreadStarredItem.hexID))
        assertNotNull(articleRecords.find(readItem.hexID))
        assertNotNull(articleRecords.find(oldReadItem.hexID))
    }

    @Test
    fun refresh_unwrapsCDATASummary() = runTest {
        delegate = ReaderAccountDelegate(source = Source.READER, database, googleReader, preferences)

        val id = "feed/3"
        val cdataItem = readItem.copy(
            summary = Summary("<![CDATA[ Apple’s tagline: <b>'It’s Glowtime.'</b> ]]>"),
        )
        val itemRefs = listOf(ItemRef("2"))

        feedFixture.create(feedID = id)
        stubStarred()
        stubUnread()
        stubStreamItemsIDs(
            itemRefs,
            responseItems = listOf(cdataItem),
            stream = Stream.Feed(id),
        )

        delegate.refresh(
            ArticleFilter.Feeds(
                feedID = id,
                feedStatus = ArticleStatus.ALL,
                folderTitle = ""
            ),
        )

        val article = ArticleRecords(database).find(cdataItem.hexID)

        assertEquals(expected = "Apple’s tagline: 'It’s Glowtime.'", actual = article?.summary)
    }

    @Test
    fun refresh_decodesFreshRSSFullwidthEscapes() = runTest {
        val id = "feed/3"
        val escapedItem = readItem.copy(
            title = "Pixel Watch 5, 4, ＆ 3",
            author = "Jay ＆ Peters",
        )
        val itemRefs = listOf(ItemRef("2"))

        feedFixture.create(feedID = id)
        stubStarred()
        stubUnread()
        stubStreamItemsIDs(
            itemRefs,
            responseItems = listOf(escapedItem),
            stream = Stream.Feed(id),
        )

        delegate.refresh(
            ArticleFilter.Feeds(
                feedID = id,
                feedStatus = ArticleStatus.ALL,
                folderTitle = ""
            ),
        )

        val article = ArticleRecords(database).find(escapedItem.hexID)

        assertEquals(expected = "Pixel Watch 5, 4, & 3", actual = article?.title)
        assertEquals(expected = "Jay & Peters", actual = article?.author)
    }

    @Test
    fun refresh_decodesFreshRSSFeedNameEscapes() = runTest {
        val itemRefs = listOf(ItemRef("16"))

        stubSubscriptions(listOf(arsTechnica.copy(title = "Ars Technica， Science ＆ Tech")))
        stubTags()
        stubStarred()
        stubUnread(itemRefs)
        stubStreamItemsIDs(itemRefs)

        delegate.refresh(ArticleFilter.default())

        val feed = database.feedsQueries.all().executeAsList().first()

        assertEquals(expected = "Ars Technica, Science & Tech", actual = feed.title)
    }

    @Test
    fun refresh_folderOnly() = runTest {
        delegate = ReaderAccountDelegate(source = Source.READER, database, googleReader, preferences)

        val folderTitle = "Tech"
        val feed = feedFixture.create(feedID = "feed/2")
        folderFixture.create(name = folderTitle, feed = feed)

        val itemRefs = listOf(ItemRef("16"))

        stubStarred()
        stubUnread()
        stubSubscriptions()
        stubStreamItemsIDs(itemRefs, stream = Stream.ReadingList())

        delegate.refresh(
            ArticleFilter.Folders(
                folderTitle = folderTitle,
                folderStatus = ArticleStatus.UNREAD,
            )
        )

        val articles = database
            .articlesQueries
            .countAllUnread()
            .executeAsList()

        assertEquals(expected = 1, actual = articles.size)
    }

    @Test
    fun `refresh Miniflux folder`() = runTest {
        delegate = ReaderAccountDelegate(source = Source.READER, database, googleReader, preferences)

        val folderTitle = "Tech"
        val feed = feedFixture.create(feedID = "feed/2")
        folderFixture.create(name = folderTitle, feed = feed)

        val itemRefs = listOf(ItemRef("16"))

        stubSubscriptions()
        stubStarred()
        stubUnread()
        stubStreamItemsIDs(itemRefs, stream = Stream.ReadingList())

        delegate.refresh(
            ArticleFilter.Folders(
                folderTitle = folderTitle,
                folderStatus = ArticleStatus.UNREAD,
            )
        )

        val articles = database
            .articlesQueries
            .countAllUnread()
            .executeAsList()

        assertEquals(expected = 1, actual = articles.size)
    }

    @Test
    fun refresh_findsMissingArticles() = runTest {
        delegate = ReaderAccountDelegate(source = Source.READER, database, googleReader, preferences)

        val readingListItems = listOf(unreadStarredItem, unreadItem)
        val readingListItemRefs = listOf("1", "16").map { ItemRef(it) }

        stubSubscriptions()
        stubTags()
        stubUnread(readingListItemRefs)
        stubStarred(listOf("1", "2").map { ItemRef(it) })

        stubStreamItemsIDs(stream = Stream.UserLabel(chicagoTag.id), itemRefs = emptyList())
        stubStreamItemsIDs(itemRefs = readingListItemRefs, readingListItems)
        stubStreamItemsIDs(itemRefs = emptyList(), stream = Stream.Read())

        val starredItems = listOf(unreadStarredItem, readItem)

        coEvery {
            googleReader.streamItemsContents(
                listOf(
                    unreadStarredItem,
                    readItem,
                    items.first()
                ).map { it.hexID.taggedItemID }, postToken = postToken
            )
        }.returns(Response.success(StreamItemsContentsResult(starredItems)))

        delegate.refresh(ArticleFilter.default())

        val starredArticles = ArticleRecords(database)
            .byStatus
            .all(
                ArticleStatus.STARRED,
                limit = 2,
                offset = 0,
                sortOrder = SortOrder.NEWEST_FIRST,
            )
            .executeAsList()

        val unreadArticle = starredArticles.find { it.id == unreadStarredItem.hexID }!!
        val readArticle = starredArticles.find { it.id == readItem.hexID }!!

        assertFalse(unreadArticle.read)
        assertTrue(readArticle.read)
    }


    @Test
    fun refresh_setsLastRefreshedAt() = runTest {
        stubSubscriptions()
        stubTags()
        stubStarred()
        stubUnread()

        assertEquals(expected = 0L, actual = preferences.lastRefreshedAt.get())

        delegate.refresh(ArticleFilter.default())

        assertTrue(preferences.lastRefreshedAt.get() > 0L)
    }

    @Test
    fun refresh_IOException() = runTest {
        val networkError = SocketTimeoutException("Sorry networked charlie")
        coEvery { googleReader.subscriptionList() }.throws(networkError)

        val result = delegate.refresh(ArticleFilter.default())

        assertEquals(result, Result.failure(networkError))
    }

    @Test
    fun refresh_gatewayError() = runTest {
        coEvery { googleReader.subscriptionList() }
            .returns(Response.error(502, "Bad Gateway".toResponseBody()))

        val result = delegate.refresh(ArticleFilter.default())

        assertTrue(result.exceptionOrNull()!!.isServerUnreachable)
        assertEquals(expected = 0L, actual = preferences.lastRefreshedAt.get())
    }

    @Test
    fun refresh_gatewayErrorOnItemIDs() = runTest {
        stubSubscriptions()
        stubTags()
        coEvery {
            googleReader.streamItemsIDs(streamID = Stream.Starred().id, count = 10_000)
        }.returns(Response.error(530, "Tunnel error".toResponseBody()))

        val result = delegate.refresh(ArticleFilter.default())

        assertTrue(result.exceptionOrNull()!!.isServerUnreachable)
        assertEquals(expected = 0L, actual = preferences.lastRefreshedAt.get())
    }

    @Test
    fun refresh_skipsSavedSearchThatTimesOut() = runTest {
        val label = tags.first { it.type == Tag.Type.TAG }
        stubSubscriptions()
        stubTags()
        stubStarred()
        stubUnread()
        coEvery {
            googleReader.streamItemsIDs(streamID = label.id, count = 10_000)
        }.returns(Response.error(504, "Gateway Timeout".toResponseBody()))

        val result = delegate.refresh(ArticleFilter.default())

        assertTrue(result.isSuccess)
        assertTrue(preferences.lastRefreshedAt.get() > 0L)
    }

    @Test
    fun addFeed_succeedsWhenRefreshFails() = runTest {
        stubPostToken()
        stubSubscriptions()
        coEvery {
            googleReader.streamItemsIDs(streamID = Stream.Starred().id, count = 10_000)
        }.returns(Response.error(502, "Bad Gateway".toResponseBody()))
        coEvery {
            googleReader.quickAddSubscription(url = "https://arstechnica.com", postToken = postToken)
        } returns Response.success(
            SubscriptionQuickAddResult(
                numResults = 1,
                streamId = arsTechnica.id,
                streamName = arsTechnica.title,
                query = arsTechnica.url
            )
        )

        val result = delegate.addFeed(
            url = "arstechnica.com",
            folderTitles = emptyList(),
            title = ""
        ) as AddFeedResult.Success

        assertEquals(expected = arsTechnica.id, actual = result.feed.id)
    }

    @Test
    fun addFeed_gatewayErrorOnRefresh() = runTest {
        stubPostToken()
        coEvery { googleReader.subscriptionList() }
            .returns(Response.error(502, "Bad Gateway".toResponseBody()))
        coEvery {
            googleReader.quickAddSubscription(url = "https://theverge.com", postToken = postToken)
        } returns Response.success(
            SubscriptionQuickAddResult(
                numResults = 0,
                error = "Already subscribed! https://theverge.com/rss"
            )
        )

        val result = delegate.addFeed(
            url = "theverge.com",
            folderTitles = emptyList(),
            title = ""
        ) as AddFeedResult.Failure

        assertTrue(result.error is AddFeedResult.Error.NetworkError)
    }

    @Test
    fun markRead() = runTest {
        val id = "0006265cd4de43c6"

        coEvery {
            googleReader.editTag(
                ids = listOf(id.taggedItemID),
                postToken = postToken,
                addTag = Stream.Read().id,
            )
        } returns Response.success("OK")

        stubPostToken()

        delegate.markRead(listOf(id))

        coVerify {
            googleReader.editTag(
                ids = listOf(id.taggedItemID),
                postToken = postToken,
                addTag = Stream.Read().id,
            )
        }
    }

    @Test
    fun markUnread() = runTest {
        val id = "0006265cd4de43c6"

        coEvery {
            googleReader.editTag(
                ids = listOf(id.taggedItemID),
                postToken = postToken,
                removeTag = Stream.Read().id,
            )
        } returns Response.success("OK")

        stubPostToken()

        delegate.markUnread(listOf(id))

        coVerify {
            googleReader.editTag(
                ids = listOf(id.taggedItemID),
                postToken = postToken,
                removeTag = Stream.Read().id,
            )
        }
    }

    @Test
    fun addStar() = runTest {
        val id = "0006265cd4de43c6"

        coEvery {
            googleReader.editTag(
                ids = listOf(id.taggedItemID),
                postToken = postToken,
                addTag = Stream.Starred().id,
            )
        } returns Response.success("OK")

        stubPostToken()

        delegate.addStar(listOf(id))

        coVerify {
            googleReader.editTag(
                ids = listOf(id.taggedItemID),
                postToken = postToken,
                addTag = Stream.Starred().id,
            )
        }
    }

    @Test
    fun removeStar() = runTest {
        val id = "0006265cd4de43c6"

        coEvery {
            googleReader.editTag(
                ids = listOf(id.taggedItemID),
                postToken = postToken,
                removeTag = Stream.Starred().id,
            )
        } returns Response.success("OK")

        stubPostToken()

        delegate.removeStar(listOf(id))

        coVerify {
            googleReader.editTag(
                ids = listOf(id.taggedItemID),
                postToken = postToken,
                removeTag = Stream.Starred().id,
            )
        }
    }

    @Test
    fun addSavedSearch() = runTest {
        val articleID = "0006265cd4de43c6"
        val savedSearchID = "user/-/label/Chicago"

        coEvery {
            googleReader.editTag(
                ids = listOf(articleID.taggedItemID),
                postToken = postToken,
                addTag = savedSearchID,
            )
        } returns Response.success("OK")

        stubPostToken()

        delegate.addSavedSearch(articleID, savedSearchID)

        coVerify {
            googleReader.editTag(
                ids = listOf(articleID.taggedItemID),
                postToken = postToken,
                addTag = savedSearchID,
            )
        }

        val savedSearchIDs = database.saved_searchesQueries
            .savedSearchIDsByArticle(articleID)
            .executeAsList()

        assertEquals(expected = listOf(savedSearchID), actual = savedSearchIDs)
    }

    @Test
    fun removeSavedSearch() = runTest {
        val articleID = "0006265cd4de43c6"
        val savedSearchID = "user/-/label/Chicago"

        database.saved_searchesQueries.upsertArticle(
            saved_search_id = savedSearchID,
            article_id = articleID
        )

        coEvery {
            googleReader.editTag(
                ids = listOf(articleID.taggedItemID),
                postToken = postToken,
                removeTag = savedSearchID,
            )
        } returns Response.success("OK")

        stubPostToken()

        delegate.removeSavedSearch(articleID, savedSearchID)

        coVerify {
            googleReader.editTag(
                ids = listOf(articleID.taggedItemID),
                postToken = postToken,
                removeTag = savedSearchID,
            )
        }

        val savedSearchIDs = database.saved_searchesQueries
            .savedSearchIDsByArticle(articleID)
            .executeAsList()

        assertEquals(expected = emptyList(), actual = savedSearchIDs)
    }

    @Test
    fun createSavedSearch() = runTest {
        val labelName = "Important"
        val expectedID = "user/-/label/Important"

        val result = delegate.createSavedSearch(labelName)

        assertTrue(result.isSuccess)
        assertEquals(expected = expectedID, actual = result.getOrNull())

        val savedSearch = database.saved_searchesQueries
            .find(expectedID)
            .executeAsOneOrNull()

        assertTrue(savedSearch != null)
        assertEquals(expected = labelName, actual = savedSearch?.name)
    }

    @Test
    fun addSavedSearch_rollbackOnFailure() = runTest {
        val articleID = "0006265cd4de43c6"
        val savedSearchID = "user/-/label/Chicago"

        coEvery {
            googleReader.editTag(
                ids = listOf(articleID.taggedItemID),
                postToken = postToken,
                addTag = savedSearchID,
            )
        } returns Response.error(500, "Server Error".toResponseBody())

        stubPostToken()

        val result = delegate.addSavedSearch(articleID, savedSearchID)

        assertTrue(result.isFailure)

        val savedSearchIDs = database.saved_searchesQueries
            .savedSearchIDsByArticle(articleID)
            .executeAsList()

        assertEquals(expected = emptyList(), actual = savedSearchIDs)
    }

    @Test
    fun removeSavedSearch_rollbackOnFailure() = runTest {
        val articleID = "0006265cd4de43c6"
        val savedSearchID = "user/-/label/Chicago"

        database.saved_searchesQueries.upsertArticle(
            saved_search_id = savedSearchID,
            article_id = articleID
        )

        coEvery {
            googleReader.editTag(
                ids = listOf(articleID.taggedItemID),
                postToken = postToken,
                removeTag = savedSearchID,
            )
        } returns Response.error(500, "Server Error".toResponseBody())

        stubPostToken()

        val result = delegate.removeSavedSearch(articleID, savedSearchID)

        assertTrue(result.isFailure)

        val savedSearchIDs = database.saved_searchesQueries
            .savedSearchIDsByArticle(articleID)
            .executeAsList()

        assertEquals(expected = listOf(savedSearchID), actual = savedSearchIDs)
    }

    @Test
    fun addFeed() = runTest {
        stubPostToken()
        stubUnread()
        stubStarred()
        stubStreamItemsIDs(stream = Stream.Feed("feed/4"))

        val subscription = Subscription(
            id = "feed/4",
            title = "404 Media",
            categories = listOf(
                Category(
                    id = "user/1/label/All",
                    label = "All"
                )
            ),
            url = "https://www.404media.co/rss/",
            htmlUrl = "https://www.404media.co/",
            iconUrl = "",
            frssPriority = "main",
        )

        stubSubscriptions(subscriptions + listOf(subscription))

        val response = Response.success(
            SubscriptionQuickAddResult(
                numResults = 1,
                streamId = "feed/4",
                streamName = "404 Media",
                query = "https://www.404media.co/rss/"
            )
        )

        val url = "https://404media.co"

        coEvery {
            googleReader.quickAddSubscription(url = url, postToken = postToken)
        } returns response

        val result = delegate.addFeed(
            url = url,
            folderTitles = emptyList(),
            title = ""
        ) as AddFeedResult.Success

        val feed = result.feed

        assertEquals(expected = subscription.id, actual = feed.id)
        assertEquals(expected = subscription.title, actual = feed.title)
        assertEquals(expected = subscription.url, actual = feed.feedURL)
        assertEquals(expected = subscription.htmlUrl, actual = feed.siteURL)
    }

    @Test
    fun addFeed_validationError() = runTest {
        stubPostToken()

        val response = Response.success(
            SubscriptionQuickAddResult(
                numResults = 0,
            )
        )

        coEvery {
            googleReader.quickAddSubscription(url = "https://theverge.com", postToken = postToken)
        } returns response

        val result = delegate.addFeed(
            url = "theverge.com",
            folderTitles = emptyList(),
            title = ""
        ) as AddFeedResult.Failure

        assertTrue(result.error is AddFeedResult.Error.FeedNotFound)
    }

    @Test
    fun addFeed_networkError() = runTest {
        stubPostToken()

        val responseBody = """
            {
              "error_message": "This feed already exists."
            }
        """.toResponseBody(contentType = "application/json".toMediaType())

        coEvery {
            googleReader.quickAddSubscription(url = "https://theverge.com", postToken = postToken)
        } returns Response.error(500, responseBody)

        val result = delegate.addFeed(
            url = "theverge.com",
            folderTitles = emptyList(),
            title = ""
        ) as AddFeedResult.Failure

        assertTrue(result.error is AddFeedResult.Error.FeedNotFound)
    }


    @Test
    fun updateFeed_modifyTitle() = runTest {
        stubPostToken()

        val feed = feedFixture.create(
            feedID = "feed/2",
            title = "something else"
        )

        val feedTitle = "Ars Technica"

        coEvery {
            googleReader.editSubscription(
                id = feed.id,
                actionID = "edit",
                title = feedTitle,
                addCategoryID = "user/-/label/Tech",
                postToken = postToken
            )
        }.returns(Response.success("OK"))

        val updated = delegate.updateFeed(
            feed = feed,
            title = feedTitle,
            folderTitles = listOf("Tech"),
        ).getOrThrow()

        assertEquals(expected = feedTitle, actual = updated.title)
    }

    @Test
    fun removeFeed() = runTest {
        stubPostToken()

        val feed = feedFixture.create(feedID = "feed/2")

        coEvery {
            googleReader.editSubscription(
                id = feed.id,
                actionID = "unsubscribe",
                postToken = postToken
            )
        }.returns(Response.success("OK"))

        val result = delegate.removeFeed(feed = feed)

        assertTrue(result.isSuccess)
    }

    @Test
    fun removeFeed_networkError() = runTest {
        stubPostToken()

        val feed = feedFixture.create(feedID = "feed/2")

        coEvery {
            googleReader.editSubscription(
                id = feed.id,
                actionID = "unsubscribe",
                postToken = postToken
            )
        }.returns(Response.error(400, "Bad Request!".toResponseBody()))

        val result = delegate.removeFeed(feed = feed)

        assertTrue(result.isFailure)
    }

    @Test
    fun refresh_keepsPendingLocalRead() = runTest {
        val article = createPendingArticle(read = false)
        ArticleRecords(database).markAllRead(listOf(article.id))
        SyncStatusRecords(database).insertStatus(article.id, SyncStatus.Key.READ, flag = true)

        stubSubscriptions()
        stubTags()
        stubStarred()
        stubUnread(listOf(article.itemRef))
        stubStreamItemsIDs()

        delegate.refresh(ArticleFilter.default())

        assertTrue(status(article.id).read)
    }

    @Test
    fun refresh_keepsPendingLocalUnread() = runTest {
        val article = createPendingArticle(read = true)
        ArticleRecords(database).markUnread(article.id)
        SyncStatusRecords(database).insertStatus(article.id, SyncStatus.Key.READ, flag = false)

        stubSubscriptions()
        stubTags()
        stubStarred()
        stubUnread()
        stubStreamItemsIDs()

        delegate.refresh(ArticleFilter.default())

        assertFalse(status(article.id).read)
    }

    @Test
    fun refresh_keepsPendingLocalUnstar() = runTest {
        val article = createPendingArticle(starred = true)
        ArticleRecords(database).removeStar(article.id)
        SyncStatusRecords(database).insertStatus(article.id, SyncStatus.Key.STARRED, flag = false)

        stubSubscriptions()
        stubTags()
        stubStarred(listOf(article.itemRef))
        stubUnread()
        stubStreamItemsIDs()

        delegate.refresh(ArticleFilter.default())

        assertFalse(status(article.id).starred)
    }

    @Test
    fun refresh_keepsPendingLocalStar() = runTest {
        val article = createPendingArticle(starred = false)
        ArticleRecords(database).addStar(article.id)
        SyncStatusRecords(database).insertStatus(article.id, SyncStatus.Key.STARRED, flag = true)

        stubSubscriptions()
        stubTags()
        stubStarred()
        stubUnread()
        stubStreamItemsIDs()

        delegate.refresh(ArticleFilter.default())

        assertTrue(status(article.id).starred)
    }

    @Test
    fun refresh_keepsLocalReadWhileSendIsInFlight() = runTest {
        val article = createPendingArticle(read = false)
        ArticleRecords(database).markAllRead(listOf(article.id))
        SyncStatusRecords(database).insertStatus(article.id, SyncStatus.Key.READ, flag = true)
        SyncStatusRecords(database).selectForSync()

        stubSubscriptions()
        stubTags()
        stubStarred()
        stubUnread(listOf(article.itemRef))
        stubStreamItemsIDs()

        delegate.refresh(ArticleFilter.default())

        assertTrue(status(article.id).read)
    }

    @Test
    fun refresh_pendingStarDoesNotBlockServerRead() = runTest {
        val article = createPendingArticle(read = false)
        ArticleRecords(database).addStar(article.id)
        SyncStatusRecords(database).insertStatus(article.id, SyncStatus.Key.STARRED, flag = true)

        stubSubscriptions()
        stubTags()
        stubStarred()
        stubUnread()
        stubStreamItemsIDs()

        delegate.refresh(ArticleFilter.default())

        assertTrue(status(article.id).read)
        assertTrue(status(article.id).starred)
    }

    @Test
    fun refresh_keepsPendingLocalChangesWhenContentIsRefetched() = runTest {
        val label = Stream.UserLabel(chicagoTag.id)
        val article = createPendingArticle(id = unreadItem.hexID, read = false)
        ArticleRecords(database).markAllRead(listOf(article.id))
        ArticleRecords(database).addStar(article.id)
        SyncStatusRecords(database).insertStatus(article.id, SyncStatus.Key.READ, flag = true)
        SyncStatusRecords(database).insertStatus(article.id, SyncStatus.Key.STARRED, flag = true)

        stubSubscriptions()
        stubStreamItemsIDs(listOf(article.itemRef), stream = label)

        delegate.refresh(
            ArticleFilter.SavedSearches(chicagoTag.id, savedSearchStatus = ArticleStatus.ALL)
        )

        assertEquals(expected = unreadItem.title, actual = ArticleRecords(database).find(article.id)?.title)
        assertTrue(status(article.id).read)
        assertTrue(status(article.id).starred)
    }

    private val Article.itemRef
        get() = ItemRef(id.toLong(16).toString())

    private fun createPendingArticle(
        id: String = "00000000000000aa",
        read: Boolean = true,
        starred: Boolean = false,
    ) = ArticleFixture(database).create(
        id = id,
        feed = feedFixture.create(feedID = arsTechnica.id),
        read = read,
        starred = starred,
    )

    private fun status(articleID: String) =
        database.articlesQueries.findStatus(articleID).executeAsOne()

    @Test
    fun refresh_fetchesOldReadArticlesOnce() = runTest {
        val feedID = "feed/3"
        val filter = ArticleFilter.Feeds(
            feedID = feedID,
            feedStatus = ArticleStatus.ALL,
            folderTitle = "",
        )
        val oldReadItem = readItem.copy(categories = listOf("user/-/state/com.google/read"))
        val cutoffDate = nowUTC().minusDays(7)

        feedFixture.create(feedID = feedID)
        stubStarred()
        stubUnread()
        stubStreamItemsIDs(listOf(ItemRef("2")), responseItems = listOf(oldReadItem), stream = Stream.Feed(feedID))

        delegate.refresh(filter, cutoffDate = cutoffDate)
        delegate.refresh(filter, cutoffDate = cutoffDate)

        coVerify(exactly = 1) {
            googleReader.streamItemsContents(listOf(oldReadItem.hexID.taggedItemID), postToken = postToken)
        }
    }

    @Test
    fun refresh_listsFeedItemsSinceCutoff() = runTest {
        val feedID = "feed/3"
        val cutoffDate = nowUTC().minusDays(7)

        feedFixture.create(feedID = feedID)
        stubStarred()
        stubUnread()
        stubStreamItemsIDs(stream = Stream.Feed(feedID))

        delegate.refresh(
            ArticleFilter.Feeds(feedID = feedID, feedStatus = ArticleStatus.ALL, folderTitle = ""),
            cutoffDate = cutoffDate,
        )

        coVerify(exactly = 1) {
            googleReader.streamItemsIDs(streamID = feedID, since = cutoffDate.toEpochSecond(), count = 10_000)
        }
    }

    private fun stubSubscriptions(subscriptions: List<Subscription> = this.subscriptions) {
        coEvery { googleReader.subscriptionList() }.returns(
            Response.success(
                SubscriptionListResult(
                    subscriptions
                )
            )
        )
    }

    private fun stubTags(tags: List<Tag> = this.tags) {
        coEvery { googleReader.tagList() }.returns(
            Response.success(TagListResult(tags))
        )

        tags.filter { it.type == Tag.Type.TAG }.forEach {
            stubSavedSearchItemIDs(savedSearchID = it.id)
        }
    }

    private fun stubSavedSearchItemIDs(
        savedSearchID: String,
        itemRefs: List<ItemRef> = emptyList(),
    ) {
        coEvery {
            googleReader.streamItemsIDs(
                streamID = savedSearchID,
                count = 10_000,
            )
        }.returns(Response.success(StreamItemIDsResult(itemRefs = itemRefs, continuation = null)))
    }

    private fun stubStarred(itemRefs: List<ItemRef> = emptyList()) {
        coEvery {
            googleReader.streamItemsIDs(
                streamID = Stream.Starred().id,
                count = 10_000,
            )
        }.returns(
            Response.success(
                StreamItemIDsResult(
                    itemRefs = itemRefs,
                    continuation = null
                )
            )
        )
    }

    private fun stubStreamItemsIDs(
        itemRefs: List<ItemRef> = emptyList(),
        responseItems: List<Item> = this.items,
        stream: Stream = Stream.ReadingList(),
    ) {
        coEvery {
            googleReader.streamItemsIDs(
                streamID = stream.id,
                since = any(),
                count = 10_000,
            )
        }.returns(Response.success(StreamItemIDsResult(itemRefs = itemRefs, continuation = null)))

        val errorResponse = okhttp3.Response.Builder()
            .code(401)
            .protocol(Protocol.HTTP_1_1)
            .headers(Headers.headersOf(GoogleReader.BAD_TOKEN_HEADER_KEY, "true"))
            .message("Unauthorized")
            .request(
                Request.Builder().url("http://localhost/").build()
            ).build()

        coEvery {
            googleReader.streamItemsContents(responseItems.map { it.hexID.taggedItemID }, postToken = null)
        }.returns(Response.error("".toResponseBody(), errorResponse))

        stubPostToken()

        coEvery {
            googleReader.streamItemsContents(responseItems.map { it.hexID.taggedItemID }, postToken = postToken)
        }.returns(Response.success(StreamItemsContentsResult(responseItems)))
    }

    private fun stubPostToken() {
        coEvery {
            googleReader.token()
        }.returns(Response.success(postToken))
    }

    private fun stubUnread(responseItemRefs: List<ItemRef> = emptyList()) {
        coEvery {
            googleReader.streamItemsIDs(
                streamID = Stream.ReadingList().id,
                count = 10_000,
                excludedStreamID = Stream.Read().id,
            )
        }.returns(
            Response.success(
                StreamItemIDsResult(
                    itemRefs = responseItemRefs,
                    continuation = null
                )
            )
        )
    }
}
