package com.capyreader.app.ui.articles

import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.capyreader.app.MainActivity
import com.capyreader.app.R
import com.capyreader.app.testing.OfflineAccountDelegate
import com.capyreader.app.testing.launchLink
import com.capyreader.app.testing.OfflineAccountRule
import com.capyreader.app.testing.OfflineArticle
import com.capyreader.app.ui.DeepLink
import com.jocmp.capy.Account
import com.jocmp.capy.ArticleFilter
import com.jocmp.capy.ArticleStatus
import com.jocmp.capy.articles.SortOrder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import java.time.ZonedDateTime

/** A deep link that arrives while a list is already open. */
@RunWith(AndroidJUnit4::class)
class DeepLinkListTest {
    @get:Rule
    val offlineAccount = OfflineAccountRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private val device = UiDevice.getInstance(instrumentation)

    private val unread = DeepLink.unreadUri()

    private val feed = DeepLink.feedUri(OfflineAccountDelegate.FEED_ID)

    @Before
    fun seed() {
        offlineAccount.delegate.seed((1..3).map(::article))
    }

    @Test
    fun railHasContentAfterALinkToTheOpenList() = assertRailHasContentAfterLink(from = unread)

    @Test
    fun railHasContentAfterALinkToAnotherList() = assertRailHasContentAfterLink(from = feed)

    @Test
    fun refreshFinishesAfterALinkToTheOpenList() = assertRefreshFinishesAfterLink(from = unread)

    @Test
    fun refreshFinishesAfterALinkToAnotherList() = assertRefreshFinishesAfterLink(from = feed)

    @Test
    fun readerSkipsArticlesReadBeforeTheLink() {
        launchList { scenario ->
            // Starts a list session, which sets the reader's cutoff.
            openFromRail(R.string.filter_starred)
            assertTrue(device.wait(Until.gone(By.text("Seed article 1")), TIMEOUT_MILLIS))
            openFromRail(R.string.filter_unread)
            assertTrue(waitForText("Seed article 1"))
            SystemClock.sleep(SETTLE_MILLIS)

            val account = GlobalContext.get().get<Account>()
            runBlocking { account.markRead("seed-2") }
            SystemClock.sleep(SETTLE_MILLIS)

            scenario.open(DeepLink.articleUri("seed-1", feedID = OfflineAccountDelegate.FEED_ID))
            assertTrue(device.wait(Until.hasObject(By.desc(string(R.string.article_style_options))), TIMEOUT_MILLIS))

            val (_, next) = runBlocking {
                account.neighbors(
                    filter = ArticleFilter.Feeds(
                        feedID = OfflineAccountDelegate.FEED_ID,
                        folderTitle = null,
                        feedStatus = ArticleStatus.UNREAD,
                    ),
                    sortOrder = SortOrder.NEWEST_FIRST,
                    since = GlobalContext.get().get<ArticleSessionCutoff>().value,
                    articleID = "seed-1",
                )
            }

            assertEquals("seed-3", next)
        }
    }

    private fun assertRailHasContentAfterLink(from: Uri) {
        launchList(from) { scenario ->
            scenario.open(DeepLink.unreadUri())
            SystemClock.sleep(SETTLE_MILLIS)

            device.findObject(By.desc(string(R.string.feed_nav_drawer_open))).click()

            assertTrue("Expected the rail to list its pages", waitForText(string(R.string.filter_starred)))
        }
    }

    private fun assertRefreshFinishesAfterLink(from: Uri) {
        launchList(from) { scenario ->
            val release = CompletableDeferred<Unit>()
            offlineAccount.delegate.enqueueRefresh(listOf(article(9)), release = release)
            pullToRefresh()
            SystemClock.sleep(SETTLE_MILLIS)

            scenario.open(DeepLink.unreadUri())
            SystemClock.sleep(SETTLE_MILLIS)
            release.complete(Unit)
            SystemClock.sleep(SETTLE_MILLIS)

            assertTrue(
                "Expected the refresh to save its article",
                runCatching { offlineAccount.delegate.isRead("seed-9") }.isSuccess,
            )
        }
    }

    private fun launchList(link: Uri = unread, block: (ActivityScenario<MainActivity>) -> Unit) {
        launchLink(link).use { scenario ->
            assertTrue(waitForText("Seed article 1"))
            block(scenario)
        }
    }

    private fun ActivityScenario<MainActivity>.open(uri: Uri) {
        onActivity { activity ->
            instrumentation.callActivityOnNewIntent(activity, Intent(Intent.ACTION_VIEW, uri))
        }
    }

    private fun openFromRail(id: Int) {
        device.findObject(By.desc(string(R.string.feed_nav_drawer_open))).click()
        device.wait(Until.findObject(By.text(string(id)).hasAncestor(By.clickable(true))), TIMEOUT_MILLIS).click()
        device.wait(Until.gone(By.text(string(R.string.settings_top_bar_title))), TIMEOUT_MILLIS)
    }

    private fun pullToRefresh() {
        val x = device.displayWidth / 2

        device.swipe(x, (device.displayHeight * 0.3).toInt(), x, (device.displayHeight * 0.8).toInt(), 40)
    }

    private fun article(index: Int) = OfflineArticle(
        id = "seed-$index",
        title = "Seed article $index",
        publishedAt = ZonedDateTime.now().minusMinutes(index.toLong()),
    )

    private fun waitForText(text: String): Boolean {
        return device.wait(Until.hasObject(By.text(text)), TIMEOUT_MILLIS) == true
    }

    private fun string(id: Int) = instrumentation.targetContext.getString(id)

    companion object {
        private const val TIMEOUT_MILLIS = 5_000L
        private const val SETTLE_MILLIS = 1_500L
    }
}
