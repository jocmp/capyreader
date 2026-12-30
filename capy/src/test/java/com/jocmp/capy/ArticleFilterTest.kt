package com.jocmp.capy

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class ArticleFilterTest {
    @Test
    fun withStatus_copiesExistingFilter() {
        val filter = ArticleFilter.Feeds(
            feedID = "1",
            folderTitle = null,
            feedStatus = ArticleStatus.ALL
        )

        val nextFilter = filter.withStatus(status = ArticleStatus.UNREAD)

        assertNotEquals(filter.status, nextFilter.status)
        assertEquals(expected = ArticleStatus.UNREAD, actual = nextFilter.status)
    }

    @Test
    fun withRenamedFolder_ignoresOtherFolders() {
        val filter = ArticleFilter.Folders(folderTitle = "News", folderStatus = ArticleStatus.ALL)

        assertEquals(
            expected = filter,
            actual = filter.withRenamedFolder(previousTitle = "Tech", title = "Technology")
        )
    }

    @Test
    fun `a feed opened without its folder is still selected`() {
        val feed = Feed(id = "1", subscriptionID = "1", title = "Feed", feedURL = "", folderName = "Tech")
        val filter = ArticleFilter.Feeds("1", folderTitle = null, feedStatus = ArticleStatus.ALL)

        assertTrue(filter.isFeedSelected(feed))
        assertFalse(filter.copy(folderTitle = "News").isFeedSelected(feed))
    }
}
