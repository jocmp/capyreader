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
import com.capyreader.app.preferences.AppPreferences
import com.capyreader.app.testing.OfflineAccountRule
import com.capyreader.app.testing.OfflineArticle
import com.capyreader.app.ui.DeepLink
import com.jocmp.capy.ArticleFilter
import com.jocmp.capy.ArticleStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import java.time.ZonedDateTime

@RunWith(AndroidJUnit4::class)
class RouteFilterTest {
    @get:Rule
    val offlineAccount = OfflineAccountRule(
        filter = ArticleFilter.Articles(articleStatus = ArticleStatus.UNREAD),
    )

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private val device = UiDevice.getInstance(instrumentation)

    private val savedFilter
        get() = GlobalContext.get().get<AppPreferences>().filter.get()

    @Before
    fun seed() {
        offlineAccount.delegate.seed(
            listOf(OfflineArticle(id = "seed-1", title = "Seed article 1", publishedAt = ZonedDateTime.now()))
        )
    }

    @Test
    fun selectingAStatusChangesTheListAndSurvivesRecreation() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            assertTrue(waitForText("Seed article 1"))

            device.findObject(By.desc(string(R.string.filter_starred))).click()

            assertTrue(waitForNoText("Seed article 1"))
            assertEquals(ArticleFilter.Articles(ArticleStatus.STARRED), savedFilter)

            scenario.recreate()

            assertTrue(waitForNoText("Seed article 1"))
            assertEquals(ArticleFilter.Articles(ArticleStatus.STARRED), savedFilter)
        }
    }

    @Test
    fun deepLinkChangesTheOpenList() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            assertTrue(waitForText("Seed article 1"))
            device.findObject(By.desc(string(R.string.filter_starred))).click()
            assertTrue(waitForNoText("Seed article 1"))

            scenario.onActivity { activity ->
                instrumentation.callActivityOnNewIntent(
                    activity,
                    Intent(Intent.ACTION_VIEW, DeepLink.articlesUri(ArticleStatus.UNREAD)),
                )
            }

            assertTrue(waitForText("Seed article 1"))
            assertEquals(ArticleFilter.Articles(ArticleStatus.UNREAD), savedFilter)
        }
    }

    @Test
    fun deepLinkClosesAnOpenSearch() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            assertTrue(waitForText("Seed article 1"))
            device.findObject(By.desc(string(R.string.filter_action_menu_search_articles))).click()
            device.wait(Until.findObject(By.clazz("android.widget.EditText")), TIMEOUT_MILLIS).text = "Nope"
            assertTrue(waitForNoText("Seed article 1"))

            scenario.onActivity { activity ->
                instrumentation.callActivityOnNewIntent(
                    activity,
                    Intent(Intent.ACTION_VIEW, DeepLink.articlesUri(ArticleStatus.ALL)),
                )
            }

            assertTrue(waitForText("Seed article 1"))
        }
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
