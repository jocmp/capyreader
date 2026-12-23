package com.jocmp.capy.opml

import com.jocmp.capy.Account
import com.jocmp.capy.InMemoryDatabaseProvider
import com.jocmp.capy.accounts.Source
import com.jocmp.capy.db.Database
import com.jocmp.capy.fixtures.AccountFixture
import com.jocmp.capy.testFile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class OPMLImporterTest {
    @JvmField
    @Rule
    val folder = TemporaryFolder()

    private val accountID = "777"
    private lateinit var account: Account
    private lateinit var database: Database

    @Before
    fun setup() {
        database = InMemoryDatabaseProvider.build(accountID)

        account = AccountFixture.create(
            id = accountID,
            database = database,
            parentFolder = folder,
        )
    }

    @Test
    fun `it imports feeds and folders`() = runTest {
        val inputStream = testFile("nested_import.xml").inputStream()

        OPMLImporter(database).import(inputStream = inputStream)

        val topLevelFeeds = account.feeds.first().map { it.title }.toSet()
        val newsFeeds = account.folders.first().first().feeds.map { it.title }.toSet()

        assertEquals(expected = setOf("Daring Fireball", "Julia Evans"), actual = topLevelFeeds)
        assertEquals(
            expected = setOf("BBC News - World", "NetNewsWire", "Block Club Chicago"),
            actual = newsFeeds
        )
    }

    @Test
    fun `it handles feeds nested in multiple folders`() = runTest {
        val inputStream = testFile("multiple_matching_feeds.xml").inputStream()

        OPMLImporter(database).import(inputStream = inputStream)

        val topLevelFeeds = account.feeds.first().map { it.title }.toSet()
        val folders = account.folders.first()
        val appleFeeds = folders.find { it.title == "Apple" }!!.feeds.map { it.title }.toSet()
        val blogFeeds = folders.find { it.title == "Blogs" }!!.feeds.map { it.title }.toSet()
        val newsFeeds = folders.find { it.title == "News" }!!.feeds.map { it.title }.toSet()

        assertEquals(expected = setOf("Julia Evans"), actual = topLevelFeeds)
        assertEquals(expected = setOf("Daring Fireball"), actual = blogFeeds)
        assertEquals(expected = setOf("Daring Fireball"), actual = appleFeeds)
        assertEquals(
            expected = setOf("BBC News - World", "NetNewsWire", "Block Club Chicago"),
            actual = newsFeeds
        )
    }

    @Test
    fun `it handles invalid https URLs`() = runTest {
        val inputStream = testFile("newsblur.xml").inputStream()

        OPMLImporter(database).import(inputStream = inputStream)

        val topLevelFeeds = account.feeds.first().map { it.title }.toSet()

        assertEquals(expected = setOf("Daring Fireball"), actual = topLevelFeeds)
    }

    @Test
    fun `it keeps site URLs from the file`() = runTest {
        importOutlines("""<outline title="Daring Fireball" htmlUrl="https://daringfireball.net/" xmlUrl="$FEED_URL"/>""")

        assertEquals(expected = "https://daringfireball.net/", actual = account.findFeed(FEED_URL)?.siteURL)
    }

    @Test
    fun `it falls back to text for feed and folder titles`() = runTest {
        importOutlines("""<outline text="Blogs"><outline text="Daring Fireball" xmlUrl="$FEED_URL"/></outline>""")

        val folder = account.folders.first().single()

        assertEquals(expected = "Blogs", actual = folder.title)
        assertEquals(expected = listOf("Daring Fireball"), actual = folder.feeds.map { it.title })
    }

    @Test
    fun `it falls back to the host when a feed is untitled`() = runTest {
        importOutlines("""<outline xmlUrl="https://www.example.com/feed.xml"/>""")

        assertEquals(expected = listOf("example.com"), actual = account.feeds.first().map { it.title })
    }

    @Test
    fun `it keeps existing details when the file omits them`() = runTest {
        importOutlines("""<outline title="Daring Fireball" htmlUrl="https://daringfireball.net/" xmlUrl="$FEED_URL"/>""")
        importOutlines("""<outline xmlUrl="$FEED_URL"/>""")

        val feed = account.findFeed(FEED_URL)

        assertEquals(expected = "Daring Fireball", actual = feed?.title)
        assertEquals(expected = "https://daringfireball.net/", actual = feed?.siteURL)
    }

    @Test
    fun `it fails when the file has no feeds`() = runTest {
        assertFailsWith<IllegalArgumentException> { importOutlines("") }
    }

    @Test
    fun `it rejects accounts that are not local`() = runTest {
        val feedbin = AccountFixture.create(parentFolder = folder, source = Source.FEEDBIN)

        assertFailsWith<IllegalStateException> {
            feedbin.import(testFile("nested_import.xml").inputStream())
        }
    }

    private suspend fun importOutlines(outlines: String) {
        val opml = """<opml version="2.0"><body>$outlines</body></opml>"""

        OPMLImporter(database).import(opml.byteInputStream())
    }

    companion object {
        private const val FEED_URL = "https://daringfireball.net/feeds/main"
    }
}
