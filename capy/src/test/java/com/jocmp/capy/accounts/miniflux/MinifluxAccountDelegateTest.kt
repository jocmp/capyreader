package com.jocmp.capy.accounts.miniflux

import com.jocmp.capy.AccountDelegate
import com.jocmp.capy.AccountPreferences
import com.jocmp.capy.ArticleFilter
import com.jocmp.capy.InMemoryDataStore
import com.jocmp.capy.InMemoryDatabaseProvider
import com.jocmp.capy.accounts.AddFeedResult
import com.jocmp.capy.common.TimeHelpers.nowUTC
import com.jocmp.capy.common.UnauthorizedError
import com.jocmp.capy.db.Database
import com.jocmp.capy.fixtures.ArticleFixture
import com.jocmp.capy.fixtures.FeedFixture
import com.jocmp.capy.persistence.ArticleRecords
import com.jocmp.capy.persistence.EnclosureRecords
import com.jocmp.minifluxclient.Category
import com.jocmp.minifluxclient.CreateCategoryRequest
import com.jocmp.minifluxclient.CreateFeedRequest
import com.jocmp.minifluxclient.CreateFeedResponse
import com.jocmp.minifluxclient.Enclosure
import com.jocmp.minifluxclient.Entry
import com.jocmp.minifluxclient.EntryIDResultSet
import com.jocmp.minifluxclient.EntryResultSet
import com.jocmp.minifluxclient.EntryStatus
import com.jocmp.minifluxclient.Feed
import com.jocmp.minifluxclient.Icon
import com.jocmp.minifluxclient.IconData
import com.jocmp.minifluxclient.Miniflux
import com.jocmp.minifluxclient.ServerVersion
import com.jocmp.minifluxclient.UpdateEntriesRequest
import com.jocmp.minifluxclient.UpdateFeedRequest
import com.jocmp.capy.logging.CapyLog
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import kotlinx.coroutines.test.runTest
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Test
import retrofit2.Response
import java.net.SocketTimeoutException
import kotlin.test.BeforeTest
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MinifluxAccountDelegateTest {
    private val accountID = "777"
    private lateinit var database: Database
    private lateinit var miniflux: Miniflux
    private lateinit var feedFixture: FeedFixture
    private lateinit var delegate: AccountDelegate

    private val category = Category(
        id = 1,
        title = "Tech",
        user_id = 100
    )

    private val icon = Icon(
        feed_id = 2,
        icon_id = 1
    )

    private val arsTechnicaFeed = Feed(
        id = 2,
        user_id = 100,
        title = "Ars Technica",
        site_url = "https://arstechnica.com",
        feed_url = "https://feeds.arstechnica.com/arstechnica/index",
        checked_at = "2024-02-23T17:47:45.708056Z",
        etag_header = null,
        last_modified_header = null,
        parsing_error_message = null,
        parsing_error_count = 0,
        scraper_rules = null,
        rewrite_rules = null,
        crawler = false,
        blocklist_rules = null,
        keeplist_rules = null,
        user_agent = null,
        username = null,
        password = null,
        disabled = false,
        ignore_http_cache = false,
        fetch_via_proxy = false,
        category = category,
        icon = icon
    )

    private val vergeFeed = Feed(
        id = 5,
        user_id = 100,
        title = "The Verge",
        site_url = "https://theverge.com",
        feed_url = "https://www.theverge.com/rss/index.xml",
        checked_at = "2025-02-09T14:02:28.994289Z",
        etag_header = null,
        last_modified_header = null,
        parsing_error_message = null,
        parsing_error_count = 0,
        scraper_rules = null,
        rewrite_rules = null,
        crawler = false,
        blocklist_rules = null,
        keeplist_rules = null,
        user_agent = null,
        username = null,
        password = null,
        disabled = false,
        ignore_http_cache = false,
        fetch_via_proxy = false,
        category = null,
        icon = null
    )

    private val feeds = listOf(arsTechnicaFeed, vergeFeed)
    private val categories = listOf(category)

    private val arsTechnicaArticle = Entry(
        id = 4375836222,
        user_id = 100,
        feed_id = 2,
        status = EntryStatus.UNREAD,
        hash = "abc123",
        title = "Reddit admits more moderator protests could hurt its business",
        url = "https://arstechnica.com/?p=2005526",
        comments_url = null,
        published_at = "2024-02-23T17:42:38.000000Z",
        created_at = "2024-02-23T17:47:45.708056Z",
        changed_at = "2024-02-23T17:47:45.708056Z",
        content = "<p>Reddit filed to go public on Thursday (PDF), revealing various details of the social media company's inner workings.</p>",
        author = "Scharon Harding",
        share_code = null,
        starred = false,
        reading_time = 5,
        enclosures = null,
        feed = null
    )

    private val vergeArticle = Entry(
        id = 4718104685,
        user_id = 100,
        feed_id = 5,
        status = EntryStatus.READ,
        hash = "def456",
        title = "Amazfit Active 2 review: outsized bang for your buck",
        url = "https://www.theverge.com/smartwatch-review/608342/amazfit-active-2-review",
        comments_url = null,
        published_at = "2025-02-09T14:00:00.000000Z",
        created_at = "2025-02-09T14:02:28.994289Z",
        changed_at = "2025-02-09T14:02:28.994289Z",
        content = "<p>This $130 smartwatch certainly doesn't look it.</p>",
        author = "Victoria Song",
        share_code = null,
        starred = false,
        reading_time = 8,
        enclosures = listOf(
            Enclosure(
                id = 1,
                user_id = 100,
                entry_id = 4718104685,
                url = "https://www.podtrac.com/pts/redirect.mp3/pdst.fm/e/chtbl.com/track/524GE/traffic.megaphone.fm/VMP2413819050.mp3",
                mime_type = "audio/mpeg",
                size = 45678900
            )
        ),
        feed = null
    )

    private val entries = listOf(arsTechnicaArticle, vergeArticle)

    @BeforeTest
    fun setup() {
        mockkObject(CapyLog)
        every { CapyLog.warn(any(), any()) }.returns(Unit)
        every { CapyLog.info(any(), any()) }.returns(Unit)

        database = InMemoryDatabaseProvider.build(accountID)
        feedFixture = FeedFixture(database)
        miniflux = mockk()
        delegate = MinifluxAccountDelegate(database, miniflux, AccountPreferences(InMemoryDataStore()))
    }

    @Test
    fun refresh_updatesEntries() = runTest {
        coEvery { miniflux.feeds() }.returns(Response.success(feeds))
        coEvery { miniflux.icon(1) }.returns(
            Response.success(IconData(id = 1, data = "image/png;base64,abc", mime_type = "image/png"))
        )
        coEvery { miniflux.entries(starred = true, limit = 250, order = "id", direction = "asc", afterEntryId = null) }.returns(
            Response.success(
                EntryResultSet(
                    total = 0,
                    entries = emptyList()
                )
            )
        )
        coEvery { miniflux.entries(status = EntryStatus.UNREAD.value, limit = 250, order = "id", direction = "asc", afterEntryId = null) }.returns(
            Response.success(
                EntryResultSet(
                    total = 1,
                    entries = listOf(arsTechnicaArticle)
                )
            )
        )
        coEvery {
            miniflux.entries(
                limit = 250,
                offset = 0,
                order = "published_at",
                direction = "desc",
                changedAfter = null,
            )
        }.returns(
            Response.success(
                EntryResultSet(
                    total = 2,
                    entries = entries
                )
            )
        )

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

        val feedsInDb = database
            .feedsQueries
            .all()
            .executeAsList()

        assertEquals(expected = 2, actual = feedsInDb.size)
        assertEquals(expected = listOf(null, "Tech"), actual = taggedNames.sortedWith(nullsFirst(naturalOrder())))
        assertEquals(expected = 1, actual = articles.size)

        val enclosures = EnclosureRecords(database).findByArticle(vergeArticle.id.toString())
        assertEquals(expected = 1, actual = enclosures.size)
    }

    @Test
    fun refresh_skipsArticlesPastAutoDeleteCutoff() = runTest {
        val starredReadArticle = vergeArticle.copy(id = 4718104686, starred = true)

        coEvery { miniflux.feeds() }.returns(Response.success(feeds))
        coEvery { miniflux.icon(1) }.returns(
            Response.success(IconData(id = 1, data = "image/png;base64,abc", mime_type = "image/png"))
        )
        coEvery { miniflux.entries(starred = true, limit = 250, order = "id", direction = "asc", afterEntryId = null) }.returns(
            Response.success(EntryResultSet(total = 1, entries = listOf(starredReadArticle)))
        )
        coEvery { miniflux.entries(status = EntryStatus.UNREAD.value, limit = 250, order = "id", direction = "asc", afterEntryId = null) }.returns(
            Response.success(EntryResultSet(total = 1, entries = listOf(arsTechnicaArticle)))
        )
        coEvery {
            miniflux.entries(
                limit = 250,
                offset = 0,
                order = "published_at",
                direction = "desc",
                changedAfter = null,
            )
        }.returns(
            Response.success(
                EntryResultSet(
                    total = 3,
                    entries = listOf(arsTechnicaArticle, vergeArticle, starredReadArticle)
                )
            )
        )

        delegate.refresh(ArticleFilter.default(), cutoffDate = nowUTC())

        val articleRecords = ArticleRecords(database)

        assertNotNull(articleRecords.find(arsTechnicaArticle.id.toString()))
        assertNotNull(articleRecords.find(starredReadArticle.id.toString()))
        assertNull(articleRecords.find(vergeArticle.id.toString()))
    }

    @Test
    fun refresh_usesEntryIDsEndpointOnSupportedServer() = runTest {
        stubRefresh(version = "2.3.2")
        coEvery { miniflux.entryIDs(starred = true, limit = 10_000, offset = 0) }.returns(
            Response.success(EntryIDResultSet(total = 0, entry_ids = emptyList()))
        )
        coEvery { miniflux.entryIDs(status = EntryStatus.UNREAD.value, limit = 10_000, offset = 0) }.returns(
            Response.success(EntryIDResultSet(total = 2, entry_ids = listOf(arsTechnicaArticle.id, vergeArticle.id)))
        )

        delegate.refresh(ArticleFilter.default())

        assertUnread(arsTechnicaArticle, vergeArticle)
        coVerify(exactly = 0) {
            miniflux.entries(status = any(), starred = any(), limit = any(), order = "id", direction = "asc", afterEntryId = any())
        }
    }

    @Test
    fun refresh_pagesByEntryIDOnOlderServer() = runTest {
        stubRefresh(version = "2.3.1")
        coEvery { miniflux.entries(starred = true, limit = 250, order = "id", direction = "asc", afterEntryId = null) }.returns(
            Response.success(EntryResultSet(total = 0, entries = emptyList()))
        )
        coEvery { miniflux.entries(status = EntryStatus.UNREAD.value, limit = 250, order = "id", direction = "asc", afterEntryId = null) }.returns(
            Response.success(EntryResultSet(total = 2, entries = listOf(arsTechnicaArticle)))
        )
        coEvery {
            miniflux.entries(status = EntryStatus.UNREAD.value, limit = 250, order = "id", direction = "asc", afterEntryId = arsTechnicaArticle.id)
        }.returns(
            Response.success(EntryResultSet(total = 1, entries = listOf(vergeArticle.copy(status = EntryStatus.UNREAD))))
        )

        delegate.refresh(ArticleFilter.default())

        assertUnread(arsTechnicaArticle, vergeArticle)
        coVerify(exactly = 0) { miniflux.entryIDs(any(), any(), any(), any()) }
    }

    @Test
    fun refresh_fallsBackWhenEntryIDsEndpointIsMissing() = runTest {
        stubRefresh(version = "2.3.2")
        coEvery { miniflux.entryIDs(any(), any(), any(), any()) }.returns(
            Response.error(404, "Not Found".toResponseBody())
        )
        stubPagedEntryIDs(unread = listOf(arsTechnicaArticle, vergeArticle))

        delegate.refresh(ArticleFilter.default())

        assertUnread(arsTechnicaArticle, vergeArticle)
    }

    @Test
    fun refresh_fallsBackWhenEntryIDsEndpointIsRejected() = runTest {
        stubRefresh(version = "2.3.2")
        coEvery { miniflux.entryIDs(any(), any(), any(), any()) }.returns(
            Response.error(405, "Method Not Allowed".toResponseBody())
        )
        stubPagedEntryIDs(unread = listOf(arsTechnicaArticle, vergeArticle))

        val result = delegate.refresh(ArticleFilter.default())

        assertTrue(result.isSuccess)
        assertUnread(arsTechnicaArticle, vergeArticle)
    }

    @Test
    fun refresh_entryIDsUnauthorized() = runTest {
        stubRefresh(version = "2.3.2")
        coEvery { miniflux.entryIDs(any(), any(), any(), any()) }.returns(
            Response.error(401, "Unauthorized".toResponseBody())
        )

        val result = delegate.refresh(ArticleFilter.default())

        assertTrue(result.exceptionOrNull() is UnauthorizedError)
    }

    @Test
    fun refresh_acceptsNullEntryIDs() = runTest {
        stubRefresh(version = "2.3.2")
        coEvery { miniflux.entryIDs(starred = true, limit = 10_000, offset = 0) }.returns(
            Response.success(EntryIDResultSet(total = 0, entry_ids = null))
        )
        coEvery { miniflux.entryIDs(status = EntryStatus.UNREAD.value, limit = 10_000, offset = 0) }.returns(
            Response.success(EntryIDResultSet(total = 1, entry_ids = listOf(arsTechnicaArticle.id)))
        )

        val result = delegate.refresh(ArticleFilter.default())

        assertTrue(result.isSuccess)
        assertUnread(arsTechnicaArticle)
    }

    @Test
    fun refresh_stopsPagingWhenServerIgnoresEntryIDCursor() = runTest {
        stubRefresh(version = "2.3.1")
        coEvery { miniflux.entries(starred = true, limit = 250, order = "id", direction = "asc", afterEntryId = any()) }.returns(
            Response.success(EntryResultSet(total = 0, entries = emptyList()))
        )
        coEvery { miniflux.entries(status = EntryStatus.UNREAD.value, limit = 250, order = "id", direction = "asc", afterEntryId = any()) }.returns(
            Response.success(EntryResultSet(total = 1_000, entries = listOf(arsTechnicaArticle)))
        )

        val result = delegate.refresh(ArticleFilter.default())

        assertTrue(result.isSuccess)
        assertUnread(arsTechnicaArticle)
        coVerify(exactly = 2) {
            miniflux.entries(status = EntryStatus.UNREAD.value, limit = 250, order = "id", direction = "asc", afterEntryId = any())
        }
    }

    @Test
    fun refresh_fallsBackWhenEntryIDsKeepChanging() = runTest {
        stubRefresh(version = "2.3.2")
        coEvery { miniflux.entryIDs(starred = true, limit = 10_000, offset = 0) }.returns(
            Response.success(EntryIDResultSet(total = 0, entry_ids = emptyList()))
        )
        coEvery { miniflux.entryIDs(status = EntryStatus.UNREAD.value, limit = 10_000, offset = 0) }.returns(
            Response.success(EntryIDResultSet(total = 2, entry_ids = listOf(arsTechnicaArticle.id)))
        )
        coEvery { miniflux.entryIDs(status = EntryStatus.UNREAD.value, limit = 10_000, offset = 1) }.returns(
            Response.success(EntryIDResultSet(total = 3, entry_ids = listOf(vergeArticle.id)))
        )
        stubPagedEntryIDs(unread = listOf(arsTechnicaArticle, vergeArticle))

        delegate.refresh(ArticleFilter.default())

        assertUnread(arsTechnicaArticle, vergeArticle)
        coVerify(exactly = 3) { miniflux.entryIDs(status = EntryStatus.UNREAD.value, limit = 10_000, offset = 0) }
    }

    @Test
    fun refresh_IOException() = runTest {
        val networkError = SocketTimeoutException("Network timeout")
        coEvery { miniflux.feeds() }.throws(networkError)

        val result = delegate.refresh(ArticleFilter.default())

        assertEquals(result, Result.failure(networkError))
    }

    @Test
    fun refresh_fetchesMissingUnreadEntries() = runTest {
        coEvery { miniflux.feeds() }.returns(Response.success(feeds))
        coEvery { miniflux.icon(1) }.returns(
            Response.success(IconData(id = 1, data = "image/png;base64,abc", mime_type = "image/png"))
        )
        coEvery { miniflux.entries(starred = true, limit = 250, order = "id", direction = "asc", afterEntryId = null) }.returns(
            Response.success(EntryResultSet(total = 0, entries = emptyList()))
        )
        coEvery { miniflux.entries(status = EntryStatus.UNREAD.value, limit = 250, order = "id", direction = "asc", afterEntryId = null) }.returns(
            Response.success(EntryResultSet(total = 1, entries = listOf(arsTechnicaArticle)))
        )
        coEvery {
            miniflux.entries(
                limit = 250,
                offset = 0,
                order = "published_at",
                direction = "desc",
                changedAfter = null,
            )
        }.returns(Response.success(EntryResultSet(total = 0, entries = emptyList())))
        coEvery { miniflux.entry(arsTechnicaArticle.id) }.returns(Response.success(arsTechnicaArticle))

        delegate.refresh(ArticleFilter.default())

        val article = ArticleRecords(database).find(arsTechnicaArticle.id.toString())

        assertNotNull(article)
        assertEquals(expected = false, actual = article.read)
    }

    @Test
    fun refresh_overlapsChangedAfterWithLastRefresh() = runTest {
        val preferences = AccountPreferences(InMemoryDataStore())
        val lastRefreshedAt = nowUTC().minusHours(1).toEpochSecond()
        preferences.lastRefreshedAt.set(lastRefreshedAt)
        delegate = MinifluxAccountDelegate(database, miniflux, preferences)

        coEvery { miniflux.feeds() }.returns(Response.success(feeds))
        coEvery { miniflux.icon(1) }.returns(
            Response.success(IconData(id = 1, data = "image/png;base64,abc", mime_type = "image/png"))
        )
        coEvery { miniflux.entries(starred = true, limit = 250, order = "id", direction = "asc", afterEntryId = null) }.returns(
            Response.success(EntryResultSet(total = 0, entries = emptyList()))
        )
        coEvery { miniflux.entries(status = EntryStatus.UNREAD.value, limit = 250, order = "id", direction = "asc", afterEntryId = null) }.returns(
            Response.success(EntryResultSet(total = 0, entries = emptyList()))
        )
        coEvery {
            miniflux.entries(
                limit = 250,
                offset = 0,
                order = "published_at",
                direction = "desc",
                changedAfter = lastRefreshedAt - 300,
            )
        }.returns(Response.success(EntryResultSet(total = 0, entries = emptyList())))

        val startedAt = nowUTC().toEpochSecond()
        val result = delegate.refresh(ArticleFilter.default())
        val finishedAt = nowUTC().toEpochSecond()

        assertTrue(result.isSuccess)
        assertTrue(preferences.lastRefreshedAt.get() in startedAt..finishedAt)
    }

    @Test
    fun refresh_failedEntriesResponse() = runTest {
        val preferences = AccountPreferences(InMemoryDataStore())
        delegate = MinifluxAccountDelegate(database, miniflux, preferences)
        val existingArticle = ArticleFixture(database).create(
            feed = feedFixture.create(feedID = arsTechnicaFeed.id.toString()),
            read = false,
        )

        coEvery { miniflux.feeds() }.returns(Response.success(feeds))
        coEvery { miniflux.icon(1) }.returns(
            Response.success(IconData(id = 1, data = "image/png;base64,abc", mime_type = "image/png"))
        )
        coEvery { miniflux.entries(starred = true, limit = 250, order = "id", direction = "asc", afterEntryId = null) }.returns(
            Response.success(EntryResultSet(total = 0, entries = emptyList()))
        )
        coEvery { miniflux.entries(status = EntryStatus.UNREAD.value, limit = 250, order = "id", direction = "asc", afterEntryId = null) }.returns(
            Response.error(502, "Bad Gateway".toResponseBody())
        )

        val result = delegate.refresh(ArticleFilter.default())

        assertTrue(result.isFailure)
        assertEquals(expected = 0L, actual = preferences.lastRefreshedAt.get())
        assertEquals(
            expected = false,
            actual = ArticleRecords(database).find(existingArticle.id)?.read
        )
    }

    @Test
    fun markRead() = runTest {
        val id = 777L

        coEvery { miniflux.updateEntries(any()) } returns Response.success(Unit)

        delegate.markRead(listOf(id.toString()))

        coVerify {
            miniflux.updateEntries(
                UpdateEntriesRequest(
                    entry_ids = listOf(id),
                    status = EntryStatus.READ
                )
            )
        }
    }

    @Test
    fun markUnread() = runTest {
        val id = 777L

        coEvery { miniflux.updateEntries(any()) } returns Response.success(Unit)

        delegate.markUnread(listOf(id.toString()))

        coVerify {
            miniflux.updateEntries(
                UpdateEntriesRequest(
                    entry_ids = listOf(id),
                    status = EntryStatus.UNREAD
                )
            )
        }
    }

    @Test
    fun addStar() = runTest {
        val id = 777L

        coEvery { miniflux.toggleBookmark(any()) } returns Response.success(Unit)

        delegate.addStar(listOf(id.toString()))

        coVerify { miniflux.toggleBookmark(id) }
    }

    @Test
    fun removeStar() = runTest {
        val id = 777L

        coEvery { miniflux.toggleBookmark(any()) } returns Response.success(Unit)

        delegate.removeStar(listOf(id.toString()))

        coVerify { miniflux.toggleBookmark(id) }
    }

    @Test
    fun addFeed() = runTest {
        val url = "https://wheresyoured.at/feed"
        val feedID = 2819820L

        coEvery {
            miniflux.createFeed(CreateFeedRequest(feed_url = url, category_id = null))
        } returns Response.success(CreateFeedResponse(feed_id = feedID))

        coEvery { miniflux.feed(feedID) }.returns(Response.success(arsTechnicaFeed))
        coEvery { miniflux.icon(1) }.returns(
            Response.success(IconData(id = 1, data = "image/png;base64,abc", mime_type = "image/png"))
        )

        coEvery { miniflux.entries(starred = true, limit = any(), order = "id", direction = "asc", afterEntryId = any()) }.returns(
            Response.success(EntryResultSet(total = 0, entries = emptyList()))
        )
        coEvery { miniflux.entries(status = EntryStatus.UNREAD.value, limit = any(), order = "id", direction = "asc", afterEntryId = any()) }.returns(
            Response.success(EntryResultSet(total = 0, entries = emptyList()))
        )
        coEvery {
            miniflux.entries(
                limit = any(),
                offset = any(),
                order = any(),
                direction = any()
            )
        }.returns(Response.success(EntryResultSet(total = 0, entries = emptyList())))

        val result = delegate.addFeed(
            url = url,
            folderTitles = emptyList(),
            title = ""
        ) as AddFeedResult.Success
        val feed = result.feed

        assertEquals(
            expected = "Ars Technica",
            actual = feed.title
        )
    }

    @Test
    fun addFeed_Failure() = runTest {
        val url = "https://example.com/invalid"

        coEvery {
            miniflux.createFeed(CreateFeedRequest(feed_url = url, category_id = null))
        } returns Response.error(404, mockk(relaxed = true))

        val result = delegate.addFeed(url = url, folderTitles = emptyList(), title = "")

        assertTrue(result is AddFeedResult.Failure)
    }

    @Test
    fun addFeed_failedEntriesResponse() = runTest {
        val url = "https://wheresyoured.at/feed"
        val feedID = 2819820L

        coEvery {
            miniflux.createFeed(CreateFeedRequest(feed_url = url, category_id = null))
        } returns Response.success(CreateFeedResponse(feed_id = feedID))
        coEvery { miniflux.feed(feedID) }.returns(Response.success(arsTechnicaFeed))
        coEvery { miniflux.icon(1) }.returns(
            Response.success(IconData(id = 1, data = "image/png;base64,abc", mime_type = "image/png"))
        )
        coEvery { miniflux.entries(starred = true, limit = any(), order = "id", direction = "asc", afterEntryId = any()) }.returns(
            Response.error(502, "Bad Gateway".toResponseBody())
        )
        coEvery { miniflux.entries(status = EntryStatus.UNREAD.value, limit = any(), order = "id", direction = "asc", afterEntryId = any()) }.returns(
            Response.success(EntryResultSet(total = 0, entries = emptyList()))
        )

        val result = delegate.addFeed(url = url, folderTitles = emptyList(), title = "")

        assertTrue(result is AddFeedResult.Success)
    }

    @Test
    fun refresh_movesFeedToNewCategory() = runTest {
        val news = Category(id = 2, title = "News", user_id = 100)
        stubRefresh(version = "2.3.1")
        stubPagedEntryIDs(unread = emptyList())
        stubChangedEntries()

        delegate.refresh(ArticleFilter.default()).getOrThrow()
        database.foldersQueries.upsert(name = "Tech", expanded = true)
        assertEquals(expected = listOf("Tech"), actual = folderNames(arsTechnicaFeed))

        coEvery { miniflux.feeds() }.returns(
            Response.success(listOf(arsTechnicaFeed.copy(category = news), vergeFeed))
        )
        delegate.refresh(ArticleFilter.default()).getOrThrow()

        assertEquals(expected = listOf("News"), actual = folderNames(arsTechnicaFeed))
        assertEquals(expected = emptyList(), actual = database.foldersQueries.all().executeAsList().map { it.name })
    }

    @Test
    fun refresh_removesTaggingWhenFeedHasNoCategory() = runTest {
        stubRefresh(version = "2.3.1")
        stubPagedEntryIDs(unread = emptyList())
        stubChangedEntries()
        delegate.refresh(ArticleFilter.default()).getOrThrow()

        coEvery { miniflux.feeds() }.returns(
            Response.success(listOf(arsTechnicaFeed.copy(category = null), vergeFeed))
        )
        delegate.refresh(ArticleFilter.default()).getOrThrow()

        assertEquals(expected = emptyList(), actual = folderNames(arsTechnicaFeed))
        assertEquals(expected = 2, actual = database.feedsQueries.all().executeAsList().size)
    }

    @Test
    fun refresh_keepsTaggingsWhenFeedsAreUnavailable() = runTest {
        stubRefresh(version = "2.3.1")
        stubPagedEntryIDs(unread = emptyList())
        stubChangedEntries()
        delegate.refresh(ArticleFilter.default()).getOrThrow()

        val unavailable = listOf<Response<List<Feed>>>(
            Response.error(500, "".toResponseBody()),
            Response.success(null),
        )

        unavailable.forEach { response ->
            coEvery { miniflux.feeds() }.returns(response)
            delegate.refresh(ArticleFilter.default())

            assertEquals(expected = listOf("Tech"), actual = folderNames(arsTechnicaFeed))
        }
    }

    @Test
    fun refresh_unauthorized() = runTest {
        coEvery { miniflux.feeds() }.returns(Response.error(401, "Unauthorized".toResponseBody()))

        val result = delegate.refresh(ArticleFilter.default())

        assertTrue(result.exceptionOrNull() is UnauthorizedError)
    }

    @Test
    fun updateFeed_modifyTitle() = runTest {
        val feed = feedFixture.create()
        val feedTitle = "The Verge Mobile Podcast"

        coEvery {
            miniflux.updateFeed(
                feedID = feed.id.toLong(),
                request = UpdateFeedRequest(title = feedTitle, category_id = null)
            )
        }.returns(Response.success(vergeFeed))

        val updated = delegate.updateFeed(
            feed = feed,
            title = feedTitle,
            folderTitles = emptyList(),
        ).getOrThrow()

        assertEquals(expected = feedTitle, actual = updated.title)
    }

    @Test
    fun updateFeed_modifyCategoryToExisting() = runTest {
        val feed = feedFixture.create(folderNames = listOf("Tech"))
        val newCategory = Category(id = 2, title = "News", user_id = 100)

        coEvery {
            miniflux.categories()
        }.returns(Response.success(listOf(category, newCategory)))

        coEvery {
            miniflux.updateFeed(
                feedID = feed.id.toLong(),
                request = UpdateFeedRequest(title = feed.title, category_id = newCategory.id)
            )
        }.returns(Response.success(vergeFeed))

        delegate.updateFeed(
            feed = feed,
            title = feed.title,
            folderTitles = listOf("News"),
        ).getOrThrow()

        val allTaggings = database.taggingsQueries
            .findFeedTaggingsToDelete(feedID = feed.id, excludedNames = emptyList())
            .executeAsList()

        val nonNewsTaggings = database.taggingsQueries
            .findFeedTaggingsToDelete(feedID = feed.id, excludedNames = listOf("News"))
            .executeAsList()

        assertEquals(expected = 1, actual = allTaggings.size)
        assertEquals(expected = 0, actual = nonNewsTaggings.size)
    }

    @Test
    fun updateFeed_newCategory() = runTest {
        val feed = feedFixture.create(folderNames = listOf("Tech"))
        val createdCategory = Category(id = 3, title = "Science", user_id = 100)

        coEvery {
            miniflux.categories()
        }.returns(Response.success(listOf(category)))

        coEvery {
            miniflux.createCategory(CreateCategoryRequest(title = "Science"))
        }.returns(Response.success(createdCategory))

        coEvery {
            miniflux.updateFeed(
                feedID = feed.id.toLong(),
                request = UpdateFeedRequest(title = feed.title, category_id = createdCategory.id)
            )
        }.returns(Response.success(vergeFeed))

        delegate.updateFeed(
            feed = feed,
            title = feed.title,
            folderTitles = listOf("Science"),
        ).getOrThrow()

        val allTaggings = database.taggingsQueries
            .findFeedTaggingsToDelete(feedID = feed.id, excludedNames = emptyList())
            .executeAsList()

        val nonScienceTaggings = database.taggingsQueries
            .findFeedTaggingsToDelete(feedID = feed.id, excludedNames = listOf("Science"))
            .executeAsList()

        assertEquals(expected = 1, actual = allTaggings.size)
        assertEquals(expected = 0, actual = nonScienceTaggings.size)
    }

    private fun stubRefresh(version: String) {
        coEvery { miniflux.version() }.returns(Response.success(ServerVersion(version = version)))
        coEvery { miniflux.feeds() }.returns(Response.success(feeds))
        coEvery { miniflux.icon(1) }.returns(
            Response.success(IconData(id = 1, data = "image/png;base64,abc", mime_type = "image/png"))
        )
        coEvery {
            miniflux.entries(
                limit = 250,
                offset = 0,
                order = "published_at",
                direction = "desc",
                changedAfter = null,
            )
        }.returns(Response.success(EntryResultSet(total = 2, entries = entries)))
    }

    private fun stubChangedEntries() {
        coEvery {
            miniflux.entries(
                limit = 250,
                offset = 0,
                order = "published_at",
                direction = "desc",
                changedAfter = any(),
            )
        }.returns(Response.success(EntryResultSet(total = 0, entries = emptyList())))
    }

    private fun stubPagedEntryIDs(unread: List<Entry>) {
        coEvery { miniflux.entries(starred = true, limit = 250, order = "id", direction = "asc", afterEntryId = null) }.returns(
            Response.success(EntryResultSet(total = 0, entries = emptyList()))
        )
        coEvery { miniflux.entries(status = EntryStatus.UNREAD.value, limit = 250, order = "id", direction = "asc", afterEntryId = null) }.returns(
            Response.success(EntryResultSet(total = unread.size, entries = unread.map { it.copy(status = EntryStatus.UNREAD) }))
        )
    }

    private fun folderNames(feed: Feed) =
        database.feedsQueries.tagged().executeAsList()
            .filter { it.id == feed.id.toString() }
            .mapNotNull { it.name }

    private suspend fun assertUnread(vararg expected: Entry) {
        val records = ArticleRecords(database)

        expected.forEach { entry ->
            assertEquals(expected = false, actual = records.find(entry.id.toString())?.read, message = entry.title)
        }
    }
}
