package com.jocmp.capy.persistence

import com.jocmp.capy.ArticleFilter
import com.jocmp.capy.ArticleStatus
import com.jocmp.capy.Feed
import com.jocmp.capy.FeedPriority
import com.jocmp.capy.InMemoryDatabaseProvider
import com.jocmp.capy.MarkRead
import com.jocmp.capy.articles.SortOrder
import com.jocmp.capy.db.Database
import com.jocmp.capy.fixtures.ArticleFixture
import com.jocmp.capy.fixtures.FeedFixture
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlin.test.assertEquals

class CuratedArticlesTest {
    private lateinit var database: Database
    private lateinit var records: ArticleRecords

    private val now = ZonedDateTime.of(2026, 6, 15, 12, 0, 0, 0, ZoneOffset.UTC)
    private val since: OffsetDateTime = now.toOffsetDateTime()
    private val unread = ArticleFilter.Articles(ArticleStatus.UNREAD)
    private val today = ArticleFilter.Today(ArticleStatus.UNREAD)

    @Before
    fun setup() {
        database = InMemoryDatabaseProvider.build("777")
        records = ArticleRecords(database)
    }

    @Test
    fun `feeds with the fewest posts come first`() {
        val busy = createFeed("busy")
        val rare = createFeed("rare")
        createPosts(busy, hoursAgo = 1..2)
        createPosts(rare, hoursAgo = 48..48)

        assertEquals(listOf("rare-48", "busy-1", "busy-2"), listIDs(unread))
    }

    @Test
    fun `read posts count toward how often a feed posts`() {
        val mostlyRead = createFeed("mostly-read")
        val allUnread = createFeed("all-unread")
        createPosts(mostlyRead, hoursAgo = 1..1)
        createPosts(mostlyRead, hoursAgo = 100..104, read = true)
        createPosts(allUnread, hoursAgo = 50..51)

        assertEquals(listOf("all-unread-50", "all-unread-51", "mostly-read-1"), listIDs(unread))
    }

    @Test
    fun `only posts from the last 30 days count`() {
        val once = createFeed("once")
        val formerlyBusy = createFeed("formerly-busy")
        createPosts(once, hoursAgo = 2..3)
        createPosts(formerlyBusy, hoursAgo = 5..5)
        createPosts(formerlyBusy, hoursAgo = days(40)..days(40) + 9, read = true)

        assertEquals(listOf("formerly-busy-5", "once-2", "once-3"), listIDs(unread))
    }

    @Test
    fun `feeds with nothing unread in 30 days go last`() {
        val stale = createFeed("stale")
        val busy = createFeed("busy")
        createPosts(stale, hoursAgo = days(31)..days(31))
        createPosts(busy, hoursAgo = 1..5)

        assertEquals(listOf("busy-1", "busy-2", "busy-3", "stale-${days(31)}"), listIDs(unread))
    }

    @Test
    fun `a feed with only old unread posts goes last even when it posted recently`() {
        val stale = createFeed("stale")
        val busy = createFeed("busy")
        createPosts(stale, hoursAgo = days(31)..days(31))
        createPosts(stale, hoursAgo = 1..1, read = true)
        createPosts(busy, hoursAgo = 1..5)

        assertEquals("stale-${days(31)}", listIDs(unread).last())
    }

    @Test
    fun `ties go to the feed with the newest unread post`() {
        val older = createFeed("a-older")
        val newer = createFeed("b-newer")
        createPosts(older, hoursAgo = 10..10)
        createPosts(newer, hoursAgo = 4..4)

        assertEquals(listOf("b-newer-4", "a-older-10"), listIDs(unread))
    }

    @Test
    fun `lists up to three posts per feed`() {
        val four = createFeed("four")
        val three = createFeed("three")
        createPosts(four, hoursAgo = 1..4)
        createPosts(three, hoursAgo = 1..3)

        assertEquals(
            listOf("three-1", "three-2", "three-3", "four-1", "four-2", "four-3"),
            listIDs(unread)
        )
        assertEquals(6, records.byCurated.count(unread, since).executeAsOne())
    }

    @Test
    fun `read posts never appear on unread`() {
        val feed = createFeed("feed")
        createPosts(feed, hoursAgo = 1..1)
        createPosts(feed, hoursAgo = 2..9, read = true)

        assertEquals(listOf("feed-1"), listIDs(unread))
    }

    @Test
    fun `posts read while the list is open keep their place`() {
        val rare = createFeed("rare")
        val busy = createFeed("busy")
        createPosts(rare, hoursAgo = 30..30)
        createPosts(busy, hoursAgo = 1..5)
        val before = listIDs(unread)

        records.markAllRead(listOf("rare-30", "busy-2"), lastReadAt = now.plusMinutes(1))

        assertEquals(before, listIDs(unread))
        assertEquals(listOf("busy-1", "busy-3", "busy-4"), listIDs(unread, since = since.plusMinutes(2)))
    }

    @Test
    fun `only feeds with unlisted unread posts have more`() {
        createPosts(createFeed("three"), hoursAgo = 1..3)
        createPosts(createFeed("four"), hoursAgo = 1..4)
        createPosts(createFeed("read"), hoursAgo = 1..3)
        createPosts(Feed(id = "read", subscriptionID = "read", title = "read", feedURL = ""), hoursAgo = 4..6, read = true)
        assertEquals(listOf("four"), feedsWithMore(unread))

        records.markAllRead(listOf("four-1"), lastReadAt = now.plusMinutes(1))
        assertEquals(listOf("four"), feedsWithMore(unread))

        records.markAllRead(listOf("four-4"), lastReadAt = now.plusMinutes(1))
        assertEquals(emptyList(), feedsWithMore(unread))
    }

    @Test
    fun `today only counts today's posts as more`() {
        val feed = createFeed("feed")
        createPosts(feed, hoursAgo = 1..3)
        createPosts(feed, hoursAgo = 30..30)

        assertEquals(emptyList(), feedsWithMore(today))
        assertEquals(listOf("feed"), feedsWithMore(unread))
    }

    @Test
    fun `today leaves out feeds with nothing unread today`() {
        val current = createFeed("current")
        val yesterday = createFeed("yesterday")
        val read = createFeed("read")
        createPosts(current, hoursAgo = 1..1)
        createPosts(current, hoursAgo = 30..30)
        createPosts(yesterday, hoursAgo = 30..30)
        createPosts(read, hoursAgo = 2..2, read = true)

        assertEquals(listOf("current-1"), listIDs(today))
    }

    @Test
    fun `today ranks by 30 days of posts`() {
        val quietToday = createFeed("quiet-today")
        val rare = createFeed("rare")
        createPosts(quietToday, hoursAgo = 1..1)
        createPosts(quietToday, hoursAgo = 100..110, read = true)
        createPosts(rare, hoursAgo = 2..3)

        assertEquals(listOf("rare-2", "rare-3", "quiet-today-1"), listIDs(today))
    }

    @Test
    fun `leaves out feeds hidden from the main list`() = runTest {
        val hidden = FeedRecords(database).upsert(
            feedID = "hidden",
            subscriptionID = "hidden",
            title = "hidden",
            feedURL = "https://example.com/hidden",
            siteURL = null,
            faviconURL = null,
            priority = FeedPriority.CATEGORY.value,
        )!!
        createPosts(hidden, hoursAgo = 1..1)
        createPosts(createFeed("main"), hoursAgo = 1..1)

        assertEquals(listOf("main-1"), listIDs(unread))
    }

    @Test
    fun `neighbors follow the list and skip unlisted posts`() {
        createPosts(createFeed("rare"), hoursAgo = 50..50)
        createPosts(createFeed("busy"), hoursAgo = 1..5)
        createPosts(createFeed("busiest"), hoursAgo = 1..9)

        assertEquals(null to "busy-1", neighbors("rare-50"))
        assertEquals("busy-2" to "busiest-1", neighbors("busy-3"))
        assertEquals(null to "rare-50", neighbors("busy-4"))
    }

    @Test
    fun `marking a range follows the list and skips unlisted posts`() {
        createPosts(createFeed("rare"), hoursAgo = 50..50)
        createPosts(createFeed("busy"), hoursAgo = 1..5)
        records.markAllRead(listOf("busy-1"), lastReadAt = now.plusMinutes(1))

        assertEquals(listOf("rare-50", "busy-2"), unreadIDs(MarkRead.After("busy-2")))
        assertEquals(listOf("busy-2", "busy-3"), unreadIDs(MarkRead.Before("busy-2")))
        assertEquals(emptyList(), unreadIDs(MarkRead.After("busy-5")))
    }

    @Test
    fun `marking all includes unlisted posts`() {
        createPosts(createFeed("busy"), hoursAgo = 1..5)

        assertEquals((1..5).map { "busy-$it" }.toSet(), unreadIDs(MarkRead.All).toSet())
    }

    @Test
    fun `search results stay newest first`() {
        createPosts(createFeed("rare"), hoursAgo = 50..50)
        createPosts(createFeed("busy"), hoursAgo = 1..5)

        val neighbors = records.neighbors(
            filter = unread,
            sortOrder = SortOrder.CURATED,
            since = since,
            articleID = "busy-3",
            query = "Test",
        )

        assertEquals("busy-2" to "busy-4", neighbors)
    }

    private fun createFeed(id: String) = FeedFixture(database).create(feedID = id, title = id)

    private fun createPosts(feed: Feed, hoursAgo: IntRange, read: Boolean = false) {
        hoursAgo.forEach { hours ->
            ArticleFixture(database).create(
                id = "${feed.id}-$hours",
                feed = feed,
                read = read,
                publishedAt = now.minusHours(hours.toLong()).toEpochSecond(),
            )
        }
    }

    private fun days(count: Int) = count * 24

    private fun listIDs(filter: ArticleFilter, since: OffsetDateTime = this.since) =
        records.byCurated.all(filter, since = since).executeAsList().map { it.id }

    private fun feedsWithMore(filter: ArticleFilter) = records.byCurated.feedsWithMore(filter, since).executeAsList()

    private fun neighbors(articleID: String) = records.neighbors(
        filter = unread,
        sortOrder = SortOrder.CURATED,
        since = since,
        articleID = articleID,
    )

    private fun unreadIDs(range: MarkRead) = records.unreadArticleIDs(
        filter = unread,
        range = range,
        sortOrder = SortOrder.CURATED,
        query = null,
        since = since,
    )
}
