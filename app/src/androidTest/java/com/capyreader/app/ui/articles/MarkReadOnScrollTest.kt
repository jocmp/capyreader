package com.capyreader.app.ui.articles

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.capyreader.app.MainActivity
import com.capyreader.app.R
import com.capyreader.app.preferences.AppPreferences
import com.capyreader.app.testing.OfflineAccountRule
import com.capyreader.app.testing.OfflineArticle
import com.jocmp.capy.ArticleFilter
import com.jocmp.capy.ArticleStatus
import com.jocmp.capy.articles.SortOrder
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import java.time.ZonedDateTime

@RunWith(AndroidJUnit4::class)
class MarkReadOnScrollTest {
    @get:Rule
    val offlineAccount = OfflineAccountRule(
        filter = ArticleFilter.Articles(articleStatus = ArticleStatus.UNREAD),
        markReadOnScroll = true,
    )

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private val device = UiDevice.getInstance(instrumentation)

    private val delegate
        get() = offlineAccount.delegate

    @Test
    fun refreshMidScrollKeepsNewArticlesUnread() {
        val now = ZonedDateTime.now()
        val seeded = (1..40).map {
            OfflineArticle(
                id = "seed-$it",
                title = "Seed article $it",
                publishedAt = now.minusHours(it.toLong()),
            )
        }
        val fresh = (1..10).map {
            OfflineArticle(
                id = "fresh-$it",
                title = "Fresh article $it",
                publishedAt = now.minusMinutes(it.toLong()),
            )
        }

        delegate.seed(seeded)

        ActivityScenario.launch(MainActivity::class.java).use {
            assertTrue(waitForText("Seed article 1"))

            repeat(4) { swipeUp() }

            assertTrue(
                "Expected scrolling to mark seeded articles read",
                waitUntil { readIDs(seeded).isNotEmpty() }
            )

            val readBeforeRefresh = readIDs(seeded)
            val release = CompletableDeferred<Unit>()
            delegate.enqueueRefresh(fresh, release)

            openDrawer()
            device.findObject(By.desc(string(R.string.feed_nav_drawer_refresh_all))).click()
            closeDrawer()

            repeat(2) { swipeUp() }
            SystemClock.sleep(SETTLE_MILLIS)

            release.complete(Unit)

            assertTrue(waitForText("Fresh article 1"))
            SystemClock.sleep(SETTLE_MILLIS)

            assertEquals(emptyList<String>(), readIDs(fresh))
            assertTrue(readBeforeRefresh.all(delegate::isRead))

            swipeUp()

            assertTrue(
                "Expected the reset watermark to mark fresh articles read on the next scroll",
                waitUntil { readIDs(fresh).isNotEmpty() }
            )
        }
    }

    @Test
    fun refreshAfterMidDragRefreshReturnsToTop() {
        val now = ZonedDateTime.now()

        fun articles(name: String, range: IntRange, publishedAt: (Long) -> ZonedDateTime) = range.map {
            OfflineArticle(
                id = "$name-$it",
                title = "$name article $it",
                publishedAt = publishedAt(it.toLong()),
            )
        }

        delegate.seed(articles("Seed", 1..40, now::minusHours))

        ActivityScenario.launch(MainActivity::class.java).use {
            assertTrue(waitForText("Seed article 1"))

            val release = CompletableDeferred<Unit>()
            delegate.enqueueRefresh(articles("Fresh", 1..10, now::minusMinutes), release)
            refreshAll()

            dragWithPause {
                release.complete(Unit)
                SystemClock.sleep(SETTLE_MILLIS)
            }
            SystemClock.sleep(SETTLE_MILLIS)

            delegate.enqueueRefresh(articles("Later", 1..5, now::minusSeconds))
            refreshAll()

            assertTrue(waitForText("Later article 1"))
        }
    }

    @Test
    fun reorderedCuratedListKeepsUnseenArticlesUnread() {
        val now = ZonedDateTime.now()
        val sortOrder = GlobalContext.get().get<AppPreferences>().articleListOptions
            .getSortOrder(ArticleFilter.Articles(articleStatus = ArticleStatus.UNREAD))

        fun article(feed: String, minutesAgo: Long) = OfflineArticle(
            id = "$feed-$minutesAgo",
            title = "$feed article $minutesAgo",
            publishedAt = now.minusMinutes(minutesAgo),
        )

        // Ties go to the newest post, so A is listed first until it posts again.
        val second = (11L..15L).map { article("B", it) }
        delegate.seedFeed("A", (1L..5L).map { article("A", it) })
        delegate.seedFeed("B", second)
        listOf("C", "D", "E").forEach { feed -> delegate.seedFeed(feed, (21L..30L).map { article(feed, it) }) }
        sortOrder.set(SortOrder.CURATED)

        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                assertTrue(waitForText("A article 1"))
                SystemClock.sleep(SETTLE_MILLIS)

                delegate.seedFeed("A", listOf(article("A", 0)))
                SystemClock.sleep(SETTLE_MILLIS)

                assertEquals(emptyList<String>(), readIDs(second))
            }
        } finally {
            sortOrder.delete()
        }
    }

    @Test
    fun curatedListReorderedMidDragKeepsUnseenArticlesUnread() {
        val now = ZonedDateTime.now()
        val sortOrder = GlobalContext.get().get<AppPreferences>().articleListOptions
            .getSortOrder(ArticleFilter.Articles(articleStatus = ArticleStatus.UNREAD))

        fun article(feed: Int, minutesAgo: Long) = OfflineArticle(
            id = "$feed-$minutesAgo",
            title = "Feed $feed article $minutesAgo",
            publishedAt = now.minusMinutes(minutesAgo),
        )

        val feeds = (1..12).associateWith { feed -> (1L..5L).map { article(feed, feed * 10 + it) } }
        feeds.forEach { (feed, articles) -> delegate.seedFeed("$feed", articles) }
        sortOrder.set(SortOrder.CURATED)

        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                assertTrue(waitForText("Feed 1 article 11"))

                dragWithPause {
                    // Feed 1 now posts the most, so every other feed moves above it.
                    delegate.seedFeed("1", listOf(article(1, 0)))
                    SystemClock.sleep(SETTLE_MILLIS)
                }
                SystemClock.sleep(SETTLE_MILLIS * 2)

                assertEquals(emptyList<String>(), readIDs(feeds.filterKeys { it > 6 }.values.flatten()))
            }
        } finally {
            sortOrder.delete()
        }
    }

    @Test
    fun scrollingSearchResultsMarksOnlyMatchesRead() {
        val (matches, others) = seedSearchArticles()

        ActivityScenario.launch(MainActivity::class.java).use {
            search("Match")

            repeat(4) { swipeUpAboveKeyboard() }

            assertTrue(
                "Expected scrolling search results to mark matches read",
                waitUntil { readIDs(matches).isNotEmpty() }
            )
            assertEquals(emptyList<String>(), readIDs(others))
        }
    }

    @Test
    fun markBelowInSearchResultsMarksOnlyMatchesRead() {
        val (matches, others) = seedSearchArticles()

        ActivityScenario.launch(MainActivity::class.java).use {
            search("Match")

            device.wait(Until.findObject(By.text("Match article 2")), TIMEOUT_MILLIS).longClick()
            assertTrue(waitForText(string(R.string.article_actions_mark_below_as_read)))
            device.findObject(By.text(string(R.string.article_actions_mark_below_as_read))).click()

            val below = matches.drop(1)

            assertTrue(
                "Expected matches below the selected result to be marked read",
                waitUntil { readIDs(below) == below.map { it.id } }
            )
            assertEquals(emptyList<String>(), readIDs(matches.take(1)))
            assertEquals(emptyList<String>(), readIDs(others))
        }
    }

    private fun seedSearchArticles(): Pair<List<OfflineArticle>, List<OfflineArticle>> {
        val now = ZonedDateTime.now()
        val matches = (1..30).map {
            OfflineArticle(
                id = "match-$it",
                title = "Match article $it",
                publishedAt = now.minusHours(it.toLong()),
            )
        }
        val others = (1..30).map {
            OfflineArticle(
                id = "other-$it",
                title = "Other article $it",
                publishedAt = now.minusHours(it.toLong()).minusMinutes(30),
            )
        }

        delegate.seed(matches + others)

        return matches to others
    }

    private fun search(query: String) {
        assertTrue(waitForText("Match article 1"))
        device.findObject(By.desc(string(R.string.filter_action_menu_search_articles))).click()
        device.wait(Until.findObject(By.clazz("android.widget.EditText")), TIMEOUT_MILLIS).text = query
        assertTrue(
            "Expected search to filter out non-matching articles",
            device.wait(Until.gone(By.text("Other article 1")), TIMEOUT_MILLIS) == true
        )
        SystemClock.sleep(SETTLE_MILLIS)
    }

    private fun swipeUpAboveKeyboard() {
        val x = device.displayWidth / 2

        device.swipe(
            x,
            (device.displayHeight * 0.5).toInt(),
            x,
            (device.displayHeight * 0.15).toInt(),
            SWIPE_STEPS,
        )
    }

    private fun readIDs(articles: List<OfflineArticle>): List<String> {
        return articles.map { it.id }.filter(delegate::isRead)
    }

    private fun refreshAll() {
        openDrawer()
        device.findObject(By.desc(string(R.string.feed_nav_drawer_refresh_all))).click()
        closeDrawer()
    }

    private fun openDrawer() {
        device.findObject(By.desc(string(R.string.feed_nav_drawer_open))).click()
        waitForDescription(string(R.string.feed_nav_drawer_refresh_all))
    }

    private fun closeDrawer() {
        device.pressBack()
        device.wait(Until.gone(By.desc(string(R.string.feed_nav_drawer_refresh_all))), TIMEOUT_MILLIS)
        SystemClock.sleep(SETTLE_MILLIS)
    }

    private fun swipeUp() {
        val x = device.displayWidth / 2

        device.swipe(
            x,
            (device.displayHeight * 0.75).toInt(),
            x,
            (device.displayHeight * 0.35).toInt(),
            SWIPE_STEPS,
        )
    }

    private fun dragWithPause(whilePaused: () -> Unit) {
        val x = device.displayWidth / 2f
        val start = device.displayHeight * 0.6f
        val end = device.displayHeight * 0.5f
        val downTime = SystemClock.uptimeMillis()

        fun inject(action: Int, y: Float) {
            val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, x, y, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            instrumentation.uiAutomation.injectInputEvent(event, true)
            event.recycle()
        }

        inject(MotionEvent.ACTION_DOWN, start)
        (1..SWIPE_STEPS).forEach { step ->
            inject(MotionEvent.ACTION_MOVE, start + (end - start) * step / SWIPE_STEPS)
        }
        whilePaused()
        (1..SWIPE_STEPS).forEach { step ->
            inject(MotionEvent.ACTION_MOVE, end - end * 0.7f * step / SWIPE_STEPS)
        }
        inject(MotionEvent.ACTION_UP, end * 0.3f)
    }

    private fun waitForText(text: String): Boolean {
        return device.wait(Until.hasObject(By.text(text)), TIMEOUT_MILLIS) == true
    }

    private fun waitForDescription(description: String): Boolean {
        return device.wait(Until.hasObject(By.desc(description)), TIMEOUT_MILLIS) == true
    }

    private fun waitUntil(condition: () -> Boolean): Boolean {
        val deadline = SystemClock.uptimeMillis() + TIMEOUT_MILLIS

        while (SystemClock.uptimeMillis() < deadline) {
            if (condition()) {
                return true
            }
            SystemClock.sleep(POLL_MILLIS)
        }

        return condition()
    }

    private fun string(id: Int) = instrumentation.targetContext.getString(id)

    companion object {
        private const val TIMEOUT_MILLIS = 5_000L
        private const val POLL_MILLIS = 100L
        private const val SETTLE_MILLIS = 1_000L
        private const val SWIPE_STEPS = 50
    }
}
