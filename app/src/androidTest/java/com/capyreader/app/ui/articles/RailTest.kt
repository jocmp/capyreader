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
import com.capyreader.app.preferences.AfterReadAllBehavior
import com.capyreader.app.preferences.AppPreferences
import com.capyreader.app.testing.OfflineAccountDelegate
import com.capyreader.app.testing.OfflineAccountRule
import com.capyreader.app.testing.OfflineArticle
import com.capyreader.app.testing.launchLink
import com.capyreader.app.ui.DeepLink
import com.jocmp.capy.Account
import com.jocmp.capy.ArticleFilter
import com.jocmp.capy.ArticleStatus
import java.time.ZonedDateTime
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext

@RunWith(AndroidJUnit4::class)
class RailTest {
    @get:Rule
    val offlineAccount = OfflineAccountRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private val device = UiDevice.getInstance(instrumentation)

    private val appPreferences
        get() = GlobalContext.get().get<AppPreferences>()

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
    fun markAllAsReadIsOnFeedsAndTodayButNotUnread() {
        ActivityScenario.launch(MainActivity::class.java).use {
            assertTrue(waitForText("Seed article 1"))
            assertFalse(device.hasObject(By.desc(string(R.string.action_mark_all_read))))

            select(OfflineAccountDelegate.FEED_TITLE)
            assertTrue(waitForText("Read article"))
            assertTrue(device.hasObject(By.desc(string(R.string.action_mark_all_read))))

            select(string(R.string.filter_today))
            assertTrue(waitForText("Read article"))
            assertTrue(device.hasObject(By.desc(string(R.string.action_mark_all_read))))
        }
    }

    @Test
    fun unreadOnlyAppliesToTheRailsFeedsAndTheirLists() {
        offlineAccount.delegate.seedFeed(id = "finished", title = "Read feed")

        ActivityScenario.launch(MainActivity::class.java).use {
            assertTrue(waitForText("Seed article 1"))
            openRail()
            assertTrue(waitForText("Read feed"))

            toggleUnreadOnly()
            assertTrue(device.wait(Until.gone(By.text("Read feed")), TIMEOUT_MILLIS))

            selectRow(OfflineAccountDelegate.FEED_TITLE)
            assertTrue(waitForText("Seed article 1"))
            assertFalse(device.hasObject(By.text("Read article")))

            toggleUnreadOnly()
            assertTrue(waitForText("Read article"))

            openRail()
            assertTrue(waitForText("Read feed"))
        }
    }

    @Test
    fun unreadOnlyFromTheRailChangesTheOpenList() {
        launchLink(Uri.parse("capy://today")).use {
            assertTrue(waitForText("Read article"))

            openRail()
            toggleUnreadOnly()
            device.pressBack()

            assertTrue(device.wait(Until.gone(By.text("Read article")), TIMEOUT_MILLIS))
            assertTrue(waitForText("Seed article 1"))
        }
    }

    @Test
    fun aNewLaunchReopensTheLastList() {
        launchLink(DeepLink.feedUri(OfflineAccountDelegate.FEED_ID)).use {
            assertTrue(waitForText("Read article"))
            device.pressBack()
            SystemClock.sleep(SETTLE_MILLIS)
        }

        ActivityScenario.launch(MainActivity::class.java).use {
            assertTrue(waitForText(OfflineAccountDelegate.FEED_TITLE))
            assertTrue(waitForText("Read article"))
        }
    }

    @Test
    fun aNewLaunchOpensTodayWhenTheLastListIsGone() {
        appPreferences.lastList.set(ArticleFilter.Feeds("gone", folderTitle = null, feedStatus = ArticleStatus.ALL))

        ActivityScenario.launch(MainActivity::class.java).use {
            assertTrue(waitForText(string(R.string.filter_today)))
            assertTrue(waitForText("Read article"))
        }
    }

    @Test
    fun anEmptyTodayPointsToUnread() {
        offlineAccount.delegate.seed(
            listOf(OfflineArticle(id = "old", title = "Old article", publishedAt = ZonedDateTime.now().minusDays(3)))
        )
        runBlocking { GlobalContext.get().get<Account>().markRead("seed-1") }
        // Articles read in the same second as the list opens would stay on it.
        SystemClock.sleep(SETTLE_MILLIS)
        appPreferences.feedStatus.set(ArticleStatus.UNREAD)

        launchLink(Uri.parse("capy://today")).use {
            assertTrue(waitForText(string(R.string.article_list_empty_today)))

            device.findObject(By.text(string(R.string.article_list_empty_today_action))).click()

            assertTrue(waitForText("Old article"))
        }
    }

    @Test
    fun markingAllAsReadOpensTheRailWhenSetTo() {
        val options = appPreferences.articleListOptions
        val previousBehavior = options.afterReadAllBehavior.get()
        val previousConfirm = options.confirmMarkAllRead.get()
        options.afterReadAllBehavior.set(AfterReadAllBehavior.OPEN_DRAWER)
        options.confirmMarkAllRead.set(false)

        try {
            launchLink(Uri.parse("capy://today")).use {
                assertTrue(waitForText("Seed article 1"))
                device.findObject(By.desc(string(R.string.action_mark_all_read))).click()

                assertTrue(waitForText(string(R.string.settings_top_bar_title)))
            }
        } finally {
            options.afterReadAllBehavior.set(previousBehavior)
            options.confirmMarkAllRead.set(previousConfirm)
        }
    }

    @Test
    fun onlyTheFeedsScroll() {
        (100..399).forEach { offlineAccount.delegate.seedFeed(id = "feed-$it", title = "Feed $it") }

        ActivityScenario.launch(MainActivity::class.java).use {
            assertTrue(waitForText("Seed article 1"))
            openRail()
            assertTrue(waitForText("Feed 100"))
            assertFalse(device.hasObject(By.text("Feed 399")))

            device.swipe(200, (device.displayHeight * 0.85).toInt(), 200, (device.displayHeight * 0.6).toInt(), 20)
            assertTrue(device.wait(Until.gone(By.text("Feed 100")), TIMEOUT_MILLIS))

            assertTrue(device.hasObject(By.desc(string(R.string.nav_add_feed))))
            listOf(
                R.string.filter_today,
                R.string.filter_starred,
                R.string.feed_nav_drawer_title,
                R.string.settings_top_bar_title,
            ).forEach { assertTrue(string(it), device.hasObject(By.text(string(it)))) }
        }
    }

    @Test
    fun aRefreshFinishesAfterOpeningAnotherList() {
        val fresh = OfflineArticle(id = "fresh-1", title = "Fresh article", publishedAt = ZonedDateTime.now())
        val release = CompletableDeferred<Unit>()

        ActivityScenario.launch(MainActivity::class.java).use {
            assertTrue(waitForText("Seed article 1"))
            offlineAccount.delegate.enqueueRefresh(listOf(fresh), release)
            pullToRefresh()

            select(string(R.string.filter_starred))
            release.complete(Unit)
            SystemClock.sleep(SETTLE_MILLIS)

            assertTrue(runCatching { offlineAccount.delegate.isRead("fresh-1") }.isSuccess)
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

    private fun select(row: String) {
        openRail()
        selectRow(row)
    }

    private fun openRail() {
        device.findObject(By.desc(string(R.string.feed_nav_drawer_open))).click()
        assertTrue(waitForText(string(R.string.settings_top_bar_title)))
        SystemClock.sleep(SETTLE_MILLIS)
    }

    private fun selectRow(row: String) {
        device.wait(Until.findObject(By.text(row).hasAncestor(By.clickable(true))), TIMEOUT_MILLIS).click()
        assertTrue(device.wait(Until.gone(By.text(string(R.string.settings_top_bar_title))), TIMEOUT_MILLIS))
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
