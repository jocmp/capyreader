package com.capyreader.app.ui.articles

import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.capyreader.app.MainActivity
import com.capyreader.app.R
import com.capyreader.app.common.AudioEnclosure
import com.capyreader.app.preferences.AppPreferences
import com.capyreader.app.testing.OfflineAccountRule
import com.capyreader.app.testing.OfflineArticle
import com.capyreader.app.ui.articles.audio.AudioPlayerController
import com.jocmp.capy.ArticleFilter
import com.jocmp.capy.ArticleStatus
import com.jocmp.capy.articles.SortOrder
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.koin.core.context.GlobalContext
import java.time.ZonedDateTime

class CuratedListTest {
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
        sortOrder.delete()
        previousSwipeBetweenArticles = swipeBetweenArticles.get()
        swipeBetweenArticles.set(true)

        val now = ZonedDateTime.now()

        offlineAccount.delegate.seedFeed("Busy", (1..5).map {
            OfflineArticle(id = "busy-$it", title = "Busy post $it", publishedAt = now.minusHours(it.toLong()))
        })
        offlineAccount.delegate.seedFeed("Rare", listOf(
            OfflineArticle(id = "rare-1", title = "Rare post", publishedAt = now.minusDays(3))
        ))
    }

    @After
    fun tearDown() {
        sortOrder.delete()
        swipeBetweenArticles.set(previousSwipeBetweenArticles)
    }

    @Test
    fun curatedListGroupsFeedsAndOpensThem() {
        ActivityScenario.launch(MainActivity::class.java).use {
            assertTrue(waitFor("Busy post 5"))

            click(By.desc(string(R.string.article_list_sort_title)))
            click(By.text(string(R.string.article_list_sort_curated)))

            assertTrue(device.wait(Until.gone(By.text("Busy post 4")), TIMEOUT_MILLIS) == true)
            assertTrue(top("Rare") < top("Rare post"))
            assertTrue(top("Rare post") < top("Busy"))

            click(By.text("Rare post"))
            assertTrue(waitForReader())
            device.pressBack()
            assertTrue(waitFor("Busy post 3"))
            assertTrue(device.hasObject(By.text("Rare post")))

            assertTrue(top("Busy post 3") < top(SHOW_MORE))
            click(By.text(SHOW_MORE))
            assertTrue(waitFor("Busy post 5"))
            assertFalse(device.hasObject(By.text("Rare post")))
        }
    }

    @Test
    fun feedTitleOpensFeed() {
        sortOrder.set(SortOrder.CURATED)

        ActivityScenario.launch(MainActivity::class.java).use {
            click(By.text("Busy"))
            assertTrue(waitFor("Busy post 5"))
            assertFalse(device.hasObject(By.text("Rare post")))
        }
    }

    @Test
    fun readerSkipsUnlistedPostsAfterReturning() {
        sortOrder.set(SortOrder.CURATED)

        ActivityScenario.launch(MainActivity::class.java).use {
            click(By.text("Busy post 1"))
            assertTrue(waitForReader())
            assertTrue("Expected a swipe to open the next post", swipeOpens("Busy post 2"))
            device.pressBack()

            click(By.text("Busy post 3"))
            assertTrue(waitForReader())
            assertFalse("Expected Busy post 3 to be the last article", swipeOpens("Busy post 4"))
        }
    }

    @Test
    fun audioPlayerOpensReaderInCuratedList() {
        sortOrder.set(SortOrder.CURATED)
        val audio = GlobalContext.get().get<AudioPlayerController>()

        ActivityScenario.launch(MainActivity::class.java).use {
            click(By.text("Busy post 1"))
            assertTrue(waitForReader())
            device.pressBack()
            assertTrue(waitFor("Busy post 3"))

            audio.play(
                AudioEnclosure(
                    articleID = "busy-1",
                    url = "https://offline.invalid/busy-1.mp3",
                    title = "Playing busy post",
                    feedName = "Busy",
                    durationSeconds = null,
                    artworkUrl = null,
                )
            )

            try {
                click(By.text("Playing busy post"))
                assertTrue(waitForReader())
                assertTrue("Expected a swipe to open the next post", swipeOpens("Busy post 2"))
            } finally {
                audio.dismiss()
            }
        }
    }

    private fun swipeOpens(title: String): Boolean {
        device.swipe(
            (device.displayWidth * 0.8).toInt(),
            device.displayHeight / 2,
            (device.displayWidth * 0.1).toInt(),
            device.displayHeight / 2,
            10,
        )
        return device.wait(Until.hasObject(By.textContains(title)), SHORT_TIMEOUT_MILLIS) == true
    }

    private fun click(selector: BySelector) {
        device.wait(Until.findObject(selector), TIMEOUT_MILLIS).click()
    }

    private fun top(text: String) = device.wait(Until.findObject(By.text(text)), TIMEOUT_MILLIS).visibleBounds.top

    private fun waitFor(text: String) = device.wait(Until.hasObject(By.text(text)), TIMEOUT_MILLIS) == true

    private fun waitForReader() =
        device.wait(Until.hasObject(By.desc(string(R.string.article_style_options))), TIMEOUT_MILLIS) == true

    private fun string(id: Int) = instrumentation.targetContext.getString(id)

    companion object {
        private const val SHOW_MORE = "Show more"
        private const val TIMEOUT_MILLIS = 5_000L
        private const val SHORT_TIMEOUT_MILLIS = 2_000L
    }
}
