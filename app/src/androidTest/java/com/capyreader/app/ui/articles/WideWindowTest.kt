package com.capyreader.app.ui.articles

import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import com.capyreader.app.MainActivity
import com.capyreader.app.R
import com.capyreader.app.testing.OfflineAccountDelegate
import com.capyreader.app.testing.OfflineAccountRule
import com.capyreader.app.testing.OfflineArticle
import com.capyreader.app.testing.launchLink
import com.capyreader.app.ui.DeepLink
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.ZonedDateTime

@RunWith(AndroidJUnit4::class)
class WideWindowTest {
    @get:Rule
    val offlineAccount = OfflineAccountRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private val device = UiDevice.getInstance(instrumentation)

    @Before
    fun seed() {
        offlineAccount.delegate.seed(
            listOf(
                OfflineArticle(
                    id = "seed-1",
                    title = "Seed article 1",
                    publishedAt = ZonedDateTime.now(),
                    contentHTML = (1..80).joinToString("") { "<p>Paragraph $it</p>" },
                )
            )
        )
    }

    @After
    fun resetWindow() {
        device.executeShellCommand("wm size reset")
        device.executeShellCommand("wm density reset")
    }

    @Test
    fun backFromAFeedReturnsToFeeds() {
        resizeWindow(TABLET)

        launchLink(DeepLink.feedUri(OfflineAccountDelegate.FEED_ID)).use {
            find("Seed article 1")
            SystemClock.sleep(SETTLE_MILLIS)

            device.pressBack()

            val refresh = By.desc(string(R.string.feed_nav_drawer_refresh_all))
            assertTrue("Expected the Feeds page", device.wait(Until.hasObject(refresh), TIMEOUT_MILLIS))
        }
    }

    @Test
    fun backFromAnArticleInStarredReturnsToUnread() {
        resizeWindow(TABLET)
        offlineAccount.star("seed-1")

        launchLink(DeepLink.starredUri()).use {
            find("Seed article 1").click()
            find("Paragraph 1")

            device.pressBack()
            SystemClock.sleep(SETTLE_MILLIS)

            assertTrue("Expected the app to stay open", device.currentPackageName == PACKAGE)
        }
    }

    @Test
    fun fullscreenKeepsTheReadersPlace() {
        resizeWindow(TABLET)

        ActivityScenario.launch(MainActivity::class.java).use {
            find("Seed article 1").click()
            find("Paragraph 1")
            repeat(3) { swipeInReader(from = 0.8, to = 0.3) }
            // Scrolling back a little brings the top bar back.
            swipeInReader(from = 0.4, to = 0.6)
            SystemClock.sleep(SETTLE_MILLIS)
            assertFalse(device.hasObject(By.text("Paragraph 1")))

            val row = device.findObject(By.text("Seed article 1")).visibleBounds
            val search = device.findObject(By.desc(string(R.string.filter_action_menu_search_articles))).visibleBounds
            // The button has no label: it's the first one to the right of the list, level with search.
            device.findObjects(By.clickable(true))
                .filter { search.centerY() in it.visibleBounds.top..it.visibleBounds.bottom }
                .filter { it.visibleBounds.left > maxOf(row.right, search.right) }
                .minBy { it.visibleBounds.left }
                .click()
            assertTrue("Expected the list to close", device.wait(Until.gone(By.text("Seed article 1")), TIMEOUT_MILLIS))
            SystemClock.sleep(SETTLE_MILLIS)

            assertFalse("Expected the reader to keep its place", device.hasObject(By.text("Paragraph 1")))
        }
    }

    @Test
    fun theBackArrowReturnsToFeedsWithAnArticleOpen() {
        resizeWindow(TABLET)

        launchLink(DeepLink.feedUri(OfflineAccountDelegate.FEED_ID)).use {
            find("Seed article 1").click()
            find("Paragraph 1")

            device.findObject(By.desc(string(R.string.feed_nav_drawer_title))).click()

            val refresh = By.desc(string(R.string.feed_nav_drawer_refresh_all))
            assertTrue("Expected the Feeds page", device.wait(Until.hasObject(refresh), TIMEOUT_MILLIS))
        }
    }

    @Test
    fun anExpandedRailDoesNotCoverANarrowerWindow() {
        resizeWindow(TABLET)

        ActivityScenario.launch(MainActivity::class.java).use {
            find("Seed article 1")
            device.findObject(By.desc(string(R.string.nav_toggle_rail))).click()
            SystemClock.sleep(SETTLE_MILLIS)

            resizeWindow(NARROW)
            find("Seed article 1")
            SystemClock.sleep(SETTLE_MILLIS)

            assertFalse("Expected the rail to be closed", device.hasObject(By.desc(string(R.string.nav_toggle_rail))))
        }
    }

    @Test
    fun settingsIsReachableOnAPhoneInLandscape() {
        resizeWindow(LANDSCAPE_PHONE)

        ActivityScenario.launch(MainActivity::class.java).use {
            find("Seed article 1")
            SystemClock.sleep(SETTLE_MILLIS)

            device.findObject(By.desc(string(R.string.feed_nav_drawer_open)))?.click()
            SystemClock.sleep(SETTLE_MILLIS)

            repeat(2) {
                device.swipe(120, (device.displayHeight * 0.8).toInt(), 120, (device.displayHeight * 0.4).toInt(), 40)
            }
            SystemClock.sleep(SETTLE_MILLIS)

            val starred = find(string(R.string.filter_starred)).visibleBounds
            val settings = find(string(R.string.settings_top_bar_title)).visibleBounds
            assertTrue("Settings $settings overlaps Starred $starred", settings.top >= starred.bottom)

            find(string(R.string.settings_top_bar_title)).click()
            find(string(R.string.settings_account_title))
        }
    }

    private fun resizeWindow(size: String) {
        device.executeShellCommand("wm density $DENSITY")
        device.executeShellCommand("wm size $size")
        SystemClock.sleep(SETTLE_MILLIS)
    }

    private fun swipeInReader(from: Double, to: Double) {
        val x = (device.displayWidth * 0.75).toInt()

        device.swipe(x, (device.displayHeight * from).toInt(), x, (device.displayHeight * to).toInt(), 40)
    }

    private fun find(text: String): UiObject2 {
        val found = device.wait(Until.findObject(By.text(text)), TIMEOUT_MILLIS)
        assertNotNull("Expected \"$text\"", found)
        return found
    }

    private fun string(id: Int) = instrumentation.targetContext.getString(id)

    companion object {
        private const val PACKAGE = "com.capyreader.app.debug"
        private const val DENSITY = 240
        private const val TABLET = "2000x1400"
        private const val NARROW = "800x1400"
        private const val LANDSCAPE_PHONE = "1200x540"
        private const val TIMEOUT_MILLIS = 5_000L
        private const val SETTLE_MILLIS = 1_500L
    }
}
