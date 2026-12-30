package com.jocmp.capy.persistence.articles

import com.jocmp.capy.ArticleFilter
import com.jocmp.capy.ArticleStatus
import com.jocmp.capy.InMemoryDatabaseProvider
import com.jocmp.capy.MarkRead
import com.jocmp.capy.articles.SortOrder
import com.jocmp.capy.fixtures.ArticleFixture
import com.jocmp.capy.persistence.ArticleRecords
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import java.time.OffsetDateTime
import kotlin.test.assertEquals

class ByTodayTest {
    private val database = InMemoryDatabaseProvider.build("today")
    private val articleRecords = ArticleRecords(database)
    private val since = OffsetDateTime.now()

    @Before
    fun setUp() {
        createArticle("read", hoursAgo = 1, read = true)
        createArticle("new", hoursAgo = 2)
        createArticle("older", hoursAgo = 23)
        createArticle("yesterday", hoursAgo = 25)
    }

    @Test
    fun `lists what was published in the last day`() {
        assertEquals(listOf("read", "new", "older"), list(ArticleStatus.ALL))
        assertEquals(listOf("new", "older"), list(ArticleStatus.UNREAD))
    }

    @Test
    fun `counts what it lists`() = runTest {
        ArticleStatus.entries.forEach { status ->
            val count = articleRecords.byToday.count(status = status, since = since).executeAsOne()

            assertEquals(list(status).size.toLong(), count)
        }
        val unread = articleRecords.countUnread(ArticleFilter.Today(ArticleStatus.UNREAD), query = null)
        assertEquals(2, unread.first())
    }

    @Test
    fun `marking all as read leaves older articles alone`() {
        val articleIDs = articleRecords.unreadArticleIDs(
            filter = ArticleFilter.Today(ArticleStatus.ALL),
            range = MarkRead.All,
            sortOrder = SortOrder.NEWEST_FIRST,
            query = null,
            since = since,
        )

        assertEquals(setOf("new", "older"), articleIDs.toSet())
    }

    @Test
    fun `the reader stops at the last article of the day`() = runTest {
        val neighbors = articleRecords.neighbors(
            filter = ArticleFilter.Today(ArticleStatus.ALL),
            sortOrder = SortOrder.NEWEST_FIRST,
            since = since,
            articleID = "older",
        )

        assertEquals("new" to null, neighbors)
    }

    private fun list(status: ArticleStatus) = articleRecords.byToday.all(
        status = status,
        limit = 10,
        offset = 0,
        sortOrder = SortOrder.NEWEST_FIRST,
        since = since,
    ).executeAsList().map { it.id }

    private fun createArticle(id: String, hoursAgo: Long, read: Boolean = false) = ArticleFixture(database).create(
        id = id,
        read = read,
        publishedAt = since.minusHours(hoursAgo).toEpochSecond(),
    )
}
