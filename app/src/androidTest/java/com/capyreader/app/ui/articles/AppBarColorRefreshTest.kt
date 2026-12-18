package com.capyreader.app.ui.articles

import android.graphics.Color
import android.util.Log
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.capyreader.app.MainActivity
import com.capyreader.app.testing.OfflineAccountRule
import com.capyreader.app.testing.OfflineArticle
import com.jocmp.capy.ArticleFilter
import com.jocmp.capy.ArticleStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.ZonedDateTime

@RunWith(AndroidJUnit4::class)
class AppBarColorRefreshTest {
    @get:Rule
    val offlineAccount = OfflineAccountRule(
        filter = ArticleFilter.Articles(articleStatus = ArticleStatus.UNREAD),
        markReadOnScroll = MARK_READ_ON_SCROLL,
    )

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private val device = UiDevice.getInstance(instrumentation)

    @Test
    fun pullToRefreshLeavesAppBarDefaultAtTop() {
        val now = ZonedDateTime.now()

        offlineAccount.delegate.seed(
            (1..40).map {
                OfflineArticle(
                    id = "seed-$it",
                    title = "Seed article $it",
                    publishedAt = now.minusHours(it.toLong()),
                )
            }
        )

        ActivityScenario.launch(MainActivity::class.java).use {
            assertTrue(waitForText("Seed article 1"))
            device.waitForIdle()
            Thread.sleep(1_000)
            val defaultColor = sample("launch")

            repeat(ROUNDS) { round ->
                offlineAccount.delegate.enqueueRefresh(
                    (1..5).map {
                        OfflineArticle(
                            id = "fresh-$round-$it",
                            title = "Fresh article $round-$it",
                            publishedAt = now.plusMinutes((round * 10 + it).toLong()),
                        )
                    }
                )

                pullToRefresh()
                assertTrue(waitForText("Fresh article $round-1"))
                Thread.sleep(1_500)

                assertEquals(
                    "round $round: app bar should stay default after pull to refresh",
                    hex(defaultColor),
                    hex(sample("round $round after refresh")),
                )

                repeat(2) { swipe(up = true) }
                Thread.sleep(800)

                assertNotEquals(
                    "round $round: app bar should change color when scrolled",
                    hex(defaultColor),
                    hex(sample("round $round scrolled down")),
                )

                repeat(5) { swipe(up = false) }
                Thread.sleep(1_500)
                val atTop = sample("round $round back at top")

                assertEquals(
                    "round $round: app bar should be default color at top",
                    hex(defaultColor),
                    hex(atTop),
                )
            }
        }
    }

    private fun sample(label: String): Int {
        val bitmap = instrumentation.uiAutomation.takeScreenshot()
        val color = bitmap.getPixel(bitmap.width - 4, statusBarHeight() + 4)
        Log.d(TAG, "$label color=${hex(color)}")
        return color
    }

    private fun statusBarHeight(): Int {
        val resources = instrumentation.targetContext.resources
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        return resources.getDimensionPixelSize(id)
    }

    private fun pullToRefresh() {
        val x = device.displayWidth / 2
        device.swipe(x, (device.displayHeight * 0.3).toInt(), x, (device.displayHeight * 0.75).toInt(), 40)
    }

    private fun swipe(up: Boolean) {
        val x = device.displayWidth / 2
        val low = (device.displayHeight * 0.75).toInt()
        val high = (device.displayHeight * 0.35).toInt()

        if (up) {
            device.swipe(x, low, x, high, 20)
        } else {
            device.swipe(x, high, x, low, 20)
        }
    }

    private fun waitForText(text: String): Boolean {
        return device.wait(Until.hasObject(By.text(text)), 10_000) == true
    }

    private fun hex(color: Int) = String.format("#%06X", 0xFFFFFF and color) +
        " a=${Color.alpha(color)}"

    companion object {
        private const val TAG = "ABAR"
        private const val ROUNDS = 2
        private const val MARK_READ_ON_SCROLL = true
    }
}
