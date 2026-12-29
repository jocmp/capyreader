package com.capyreader.app.ui.articles

import android.content.Intent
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.ZonedDateTime

@RunWith(AndroidJUnit4::class)
class RouteFilterTest {
    @get:Rule
    val offlineAccount = OfflineAccountRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private val device = UiDevice.getInstance(instrumentation)

    @Before
    fun seed() {
        offlineAccount.delegate.seed(
            listOf(OfflineArticle(id = "seed-1", title = "Seed article 1", publishedAt = ZonedDateTime.now()))
        )
    }

    @Test
    fun choosingARailPageChangesTheListAndSurvivesRecreation() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            assertTrue(waitForText("Seed article 1"))

            openFromRail(R.string.filter_starred)

            assertTrue(waitForNoText("Seed article 1"))
            assertTrue(waitForText(string(R.string.filter_starred)))

            scenario.recreate()

            assertTrue(waitForNoText("Seed article 1"))
            assertTrue(waitForText(string(R.string.filter_starred)))
        }
    }

    @Test
    fun deepLinkChangesTheOpenList() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            assertTrue(waitForText("Seed article 1"))
            openFromRail(R.string.filter_starred)
            assertTrue(waitForNoText("Seed article 1"))

            scenario.onActivity { activity ->
                instrumentation.callActivityOnNewIntent(
                    activity,
                    Intent(Intent.ACTION_VIEW, DeepLink.unreadUri()),
                )
            }

            assertTrue(waitForText("Seed article 1"))
            assertTrue(waitForText(string(R.string.filter_unread)))
        }
    }

    @Test
    fun deepLinkClosesAnOpenSearch() {
        launchLink(DeepLink.feedUri(OfflineAccountDelegate.FEED_ID)).use { scenario ->
            assertTrue(waitForText("Seed article 1"))
            device.findObject(By.desc(string(R.string.filter_action_menu_search_articles))).click()
            device.wait(Until.findObject(By.clazz("android.widget.EditText")), TIMEOUT_MILLIS).text = "Nope"
            assertTrue(waitForNoText("Seed article 1"))

            scenario.onActivity { activity ->
                instrumentation.callActivityOnNewIntent(
                    activity,
                    Intent(Intent.ACTION_VIEW, DeepLink.unreadUri()),
                )
            }

            assertTrue(waitForText("Seed article 1"))
        }
    }

    private fun openFromRail(id: Int) {
        device.findObject(By.desc(string(R.string.feed_nav_drawer_open))).click()
        device.wait(Until.findObject(By.text(string(id)).hasAncestor(By.clickable(true))), TIMEOUT_MILLIS).click()
        device.wait(Until.gone(By.text(string(R.string.settings_top_bar_title))), TIMEOUT_MILLIS)
    }

    private fun waitForText(text: String): Boolean {
        return device.wait(Until.hasObject(By.text(text)), TIMEOUT_MILLIS) == true
    }

    private fun waitForNoText(text: String): Boolean {
        return device.wait(Until.gone(By.text(text)), TIMEOUT_MILLIS) == true
    }

    private fun string(id: Int) = instrumentation.targetContext.getString(id)

    companion object {
        private const val TIMEOUT_MILLIS = 5_000L
    }
}
