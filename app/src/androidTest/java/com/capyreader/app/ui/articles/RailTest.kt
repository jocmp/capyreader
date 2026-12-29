package com.capyreader.app.ui.articles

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
import com.capyreader.app.preferences.AppPreferences
import com.capyreader.app.testing.OfflineAccountDelegate
import com.capyreader.app.testing.launchLink
import com.capyreader.app.ui.DeepLink
import com.capyreader.app.testing.OfflineAccountRule
import com.capyreader.app.testing.OfflineArticle
import com.jocmp.capy.Account
import com.jocmp.capy.ArticleStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import java.time.ZonedDateTime

@RunWith(AndroidJUnit4::class)
class RailTest {
    @get:Rule
    val offlineAccount = OfflineAccountRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private val device = UiDevice.getInstance(instrumentation)

    @Before
    fun seed() {
        offlineAccount.delegate.seed(
            listOf(
                OfflineArticle(id = "seed-1", title = "Seed article 1", publishedAt = ZonedDateTime.now()),
                OfflineArticle(id = "read-1", title = "Read article", publishedAt = ZonedDateTime.now().minusHours(1)),
            )
        )
        runBlocking { GlobalContext.get().get<Account>().markRead("read-1") }
    }

    @Test
    fun backWalksFromAFeedToFeedsToUnread() {
        ActivityScenario.launch(MainActivity::class.java).use {
            assertTrue(waitForText("Seed article 1"))
            assertFalse(device.hasObject(By.desc(string(R.string.action_mark_all_read))))

            openFeed()
            assertTrue(waitForText("Seed article 1"))
            assertTrue(device.hasObject(By.desc(string(R.string.action_mark_all_read))))

            device.pressBack()
            assertTrue(device.wait(Until.hasObject(By.desc(string(R.string.feed_nav_drawer_refresh_all))), TIMEOUT_MILLIS))

            device.pressBack()
            assertTrue(waitForText("Seed article 1"))
            assertTrue(waitForText(string(R.string.filter_unread)))
        }
    }

    @Test
    fun unreadOnlyAppliesToTheFeedsPageAndItsLists() {
        offlineAccount.delegate.seedFeed(id = "finished", title = "Read feed")

        ActivityScenario.launch(MainActivity::class.java).use {
            assertTrue(waitForText("Seed article 1"))
            openFeeds()
            assertTrue(waitForText("Read feed"))

            toggleUnreadOnly()
            assertTrue(device.wait(Until.gone(By.text("Read feed")), TIMEOUT_MILLIS))

            device.findObject(By.text(OfflineAccountDelegate.FEED_TITLE)).click()
            assertTrue(waitForText("Seed article 1"))
            assertFalse(device.hasObject(By.text("Read article")))

            toggleUnreadOnly()
            assertTrue(waitForText("Read article"))

            device.pressBack()
            assertTrue(waitForText("Read feed"))
        }
    }

    @Test
    fun swipingUpOpensTheNextFeed() {
        offlineAccount.delegate.seedFeed(id = "next", title = "Second feed")

        launchLink(DeepLink.feedUri(OfflineAccountDelegate.FEED_ID)).use {
            assertTrue(waitForText("Read article"))

            val x = device.displayWidth / 2
            device.swipe(x, (device.displayHeight * 0.8).toInt(), x, (device.displayHeight * 0.2).toInt(), 40)

            assertTrue(waitForText("Second feed"))
        }
    }

    @Test
    fun aNewLaunchStartsOnUnread() {
        launchLink(DeepLink.feedUri(OfflineAccountDelegate.FEED_ID)).use {
            assertTrue(waitForText("Read article"))
        }

        ActivityScenario.launch(MainActivity::class.java).use {
            assertTrue(waitForText(string(R.string.filter_unread)))
            assertTrue(waitForText("Seed article 1"))
            assertFalse(device.hasObject(By.text("Read article")))
        }
    }

    @Test
    fun aRefreshFinishesAfterGoingToFeeds() {
        val fresh = OfflineArticle(id = "fresh-1", title = "Fresh article", publishedAt = ZonedDateTime.now())
        val release = CompletableDeferred<Unit>()

        ActivityScenario.launch(MainActivity::class.java).use {
            assertTrue(waitForText("Seed article 1"))
            offlineAccount.delegate.enqueueRefresh(listOf(fresh), release)
            pullToRefresh()

            openFeeds()
            release.complete(Unit)
            SystemClock.sleep(SETTLE_MILLIS)

            assertTrue(runCatching { offlineAccount.delegate.isRead("fresh-1") }.isSuccess)
        }
    }

    @Test
    fun aSavedSearchKeepsItsTitleWithNothingUnread() {
        offlineAccount.delegate.seedSavedSearch(id = "1", name = "My search")
        GlobalContext.get().get<AppPreferences>().feedStatus.set(ArticleStatus.UNREAD)

        launchLink(Uri.parse("capy://saved-search/1")).use {
            assertTrue(waitForText("My search"))
        }
    }

    private fun pullToRefresh() {
        val x = device.displayWidth / 2

        device.swipe(x, (device.displayHeight * 0.3).toInt(), x, (device.displayHeight * 0.8).toInt(), 40)
        SystemClock.sleep(SETTLE_MILLIS)
    }

    private fun toggleUnreadOnly() {
        device.findObject(By.desc(string(R.string.filter_unread_only)).hasAncestor(By.checkable(true))).click()
    }

    private fun openFeed() {
        openFeeds()
        device.findObject(By.text(OfflineAccountDelegate.FEED_TITLE)).click()
    }

    private fun openFeeds() {
        device.findObject(By.desc(string(R.string.feed_nav_drawer_open))).click()
        waitForText(string(R.string.settings_top_bar_title))
        device.findObject(By.text(string(R.string.feed_nav_drawer_title))).click()
        assertTrue(waitForText(OfflineAccountDelegate.FEED_TITLE))
        device.wait(Until.gone(By.text(string(R.string.settings_top_bar_title))), TIMEOUT_MILLIS)
    }

    private fun waitForText(text: String): Boolean {
        return device.wait(Until.hasObject(By.text(text)), TIMEOUT_MILLIS) == true
    }

    private fun string(id: Int) = instrumentation.targetContext.getString(id)

    companion object {
        private const val TIMEOUT_MILLIS = 5_000L
        private const val SETTLE_MILLIS = 1_500L
    }
}
