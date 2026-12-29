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
    val offlineAccount = OfflineAccountRule(
        filter = ArticleFilter.Articles(articleStatus = ArticleStatus.UNREAD),
    )

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private val device = UiDevice.getInstance(instrumentation)

    @Before
    fun seed() {
        offlineAccount.delegate.seed((1..3).map(::article))
    }

    @Test
    fun drawerHasContentAfterALinkToTheOpenList() = assertDrawerHasContentAfter(ArticleStatus.UNREAD)

    @Test
    fun drawerHasContentAfterALinkToAnotherList() = assertDrawerHasContentAfter(ArticleStatus.ALL)

    @Test
    fun refreshFinishesAfterALinkToTheOpenList() = assertRefreshFinishesAfter(ArticleStatus.UNREAD)

    @Test
    fun refreshFinishesAfterALinkToAnotherList() = assertRefreshFinishesAfter(ArticleStatus.ALL)

    @Test
    fun readerSkipsArticlesReadBeforeTheLink() {
        launchList { scenario ->
            // Starts a list session, which sets the reader's cutoff.
            device.findObject(By.desc(string(R.string.filter_starred))).click()
            assertTrue(device.wait(Until.gone(By.text("Seed article 1")), TIMEOUT_MILLIS))
            device.findObject(By.desc(string(R.string.filter_unread))).click()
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

    private fun assertDrawerHasContentAfter(status: ArticleStatus) {
        launchList { scenario ->
            scenario.open(DeepLink.articlesUri(status))
            SystemClock.sleep(SETTLE_MILLIS)

            device.findObject(By.desc(string(R.string.feed_nav_drawer_open))).click()

            assertTrue(
                "Expected the drawer to list its feeds",
                device.wait(
                    Until.hasObject(By.desc(string(R.string.feed_nav_drawer_refresh_all))),
                    TIMEOUT_MILLIS,
                ),
            )
        }
    }

    private fun assertRefreshFinishesAfter(status: ArticleStatus) {
        launchList { scenario ->
            val release = CompletableDeferred<Unit>()
            offlineAccount.delegate.enqueueRefresh(listOf(article(9)), release = release)
            pullToRefresh()
            SystemClock.sleep(SETTLE_MILLIS)

            scenario.open(DeepLink.articlesUri(status))
            SystemClock.sleep(SETTLE_MILLIS)
            release.complete(Unit)
            SystemClock.sleep(SETTLE_MILLIS)

            assertTrue(
                "Expected the refresh to save its article",
                runCatching { offlineAccount.delegate.isRead("seed-9") }.isSuccess,
            )
        }
    }

    private fun launchList(block: (ActivityScenario<MainActivity>) -> Unit) {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            assertTrue(waitForText("Seed article 1"))
            block(scenario)
        }
    }

    private fun ActivityScenario<MainActivity>.open(uri: Uri) {
        onActivity { activity ->
            instrumentation.callActivityOnNewIntent(activity, Intent(Intent.ACTION_VIEW, uri))
        }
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
