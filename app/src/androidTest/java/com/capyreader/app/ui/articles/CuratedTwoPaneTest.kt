package com.capyreader.app.ui.articles

import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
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
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.koin.core.context.GlobalContext
import java.time.ZonedDateTime

/** Shrinks the display density so that a phone is wide enough for the list and reader side by side. */
class CuratedTwoPaneTest {
    private val unread = ArticleFilter.Articles(articleStatus = ArticleStatus.UNREAD)

    @get:Rule
    val offlineAccount = OfflineAccountRule(filter = unread)

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private val device = UiDevice.getInstance(instrumentation)

    private val appPreferences
        get() = GlobalContext.get().get<AppPreferences>()

    private val sortOrder
        get() = appPreferences.articleListOptions.getSortOrder(unread)

    private val swipeBetweenArticles
        get() = appPreferences.readerOptions.enableHorizontaPagination

    private var previousSwipeBetweenArticles = false

    @Before
    fun setup() {
        device.executeShellCommand("wm density ${device.displayWidth * 160 / WIDTH_DP}")

        previousSwipeBetweenArticles = swipeBetweenArticles.get()
        swipeBetweenArticles.set(true)

        val now = ZonedDateTime.now()
        offlineAccount.delegate.seedFeed("Busy", (1..5).map {
            OfflineArticle(id = "busy-$it", title = "Busy post $it", publishedAt = now.minusHours(it * 2L))
        })
        offlineAccount.delegate.seedFeed("Rare", listOf(
            OfflineArticle(id = "rare-1", title = "Rare post", publishedAt = now.minusHours(3))
        ))
    }

    @After
    fun tearDown() {
        device.executeShellCommand("wm density reset")
        swipeBetweenArticles.set(previousSwipeBetweenArticles)
        sortOrder.delete()
    }

    @Test
    fun changingSortKeepsReaderOpenAndListAtTop() {
        val now = ZonedDateTime.now()
        val others = (1..12).map { feed ->
            OfflineArticle(id = "feed-$feed", title = "Feed $feed post", publishedAt = now.minusHours(10L + feed))
        }
        others.forEachIndexed { index, article -> offlineAccount.delegate.seedFeed("Feed ${index + 1}", listOf(article)) }
        val unseen = others.map { it.id } + "rare-1"
        sortOrder.set(SortOrder.NEWEST_FIRST)
        appPreferences.articleListOptions.markReadOnScroll.set(true)

        ActivityScenario.launch(MainActivity::class.java).use {
            click(By.text("Busy post 1"))
            assertTrue(waitForReader())
            assertTrue(waitUntil { isRead("busy-1") })

            click(By.desc(string(R.string.article_list_sort_title)))
            click(By.text(string(R.string.article_list_sort_curated)))
            Thread.sleep(SETTLE_MILLIS)

            // Busy is ranked last, so neither it nor its next post is in view.
            assertTrue(waitForReader())
            assertTrue(waitFor("Rare post"))
            assertEquals(emptyList<String>(), unseen.filter(::isRead))

            swipeToNext()
            assertTrue("Expected the next curated post to be read", waitUntil { isRead("busy-2") })
            Thread.sleep(SETTLE_MILLIS)

            assertTrue(waitFor("Rare post"))
            assertEquals(emptyList<String>(), unseen.filter(::isRead))
        }
    }

    @Test
    fun nextStartsAtTopWhenSortedAfterRefresh() {
        sortOrder.set(SortOrder.NEWEST_FIRST)

        ActivityScenario.launch(MainActivity::class.java).use {
            click(By.text("Busy post 1"))
            assertTrue(waitForReader())
            assertTrue(waitUntil { isRead("busy-1") })
            Thread.sleep(SETTLE_MILLIS)

            val x = device.displayWidth / 5
            device.swipe(x, (device.displayHeight * 0.3).toInt(), x, (device.displayHeight * 0.8).toInt(), 40)
            Thread.sleep(SETTLE_MILLIS)

            click(By.desc(string(R.string.article_list_sort_title)))
            click(By.text(string(R.string.article_list_sort_curated)))
            assertTrue(waitFor("Rare"))
            device.waitForIdle()
            swipeToNext()

            assertTrue("Expected the first curated post to be read", waitUntil { isRead("rare-1") })
        }
    }

    private fun swipeToNext() {
        val y = device.displayHeight / 2
        device.swipe((device.displayWidth * 0.95).toInt(), y, (device.displayWidth * 0.6).toInt(), y, 10)
    }

    private fun isRead(id: String) = offlineAccount.delegate.isRead(id)

    private fun click(selector: BySelector) {
        device.wait(Until.findObject(selector), TIMEOUT_MILLIS).click()
    }

    private fun waitFor(text: String) = device.wait(Until.hasObject(By.text(text)), TIMEOUT_MILLIS) == true

    private fun waitForReader() =
        device.wait(Until.hasObject(By.desc(string(R.string.article_style_options))), TIMEOUT_MILLIS) == true

    private fun waitUntil(condition: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + TIMEOUT_MILLIS
        while (System.currentTimeMillis() < end) {
            if (condition()) return true
            Thread.sleep(100)
        }
        return condition()
    }

    private fun string(id: Int) = instrumentation.targetContext.getString(id)

    companion object {
        private const val WIDTH_DP = 900
        private const val SETTLE_MILLIS = 2_000L
        private const val TIMEOUT_MILLIS = 10_000L
    }
}
