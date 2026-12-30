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
import com.capyreader.app.preferences.AppPreferences
import com.capyreader.app.testing.OfflineAccountRule
import com.capyreader.app.testing.OfflineArticle
import com.capyreader.app.testing.launchLink
import com.capyreader.app.ui.DeepLink
import com.jocmp.capy.Account
import com.jocmp.capy.ArticleStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import java.time.ZonedDateTime

/** Menus and dialogs of the feeds in the rail. */
@RunWith(AndroidJUnit4::class)
class RailFeedsTest {
    @get:Rule
    val offlineAccount = OfflineAccountRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private val device = UiDevice.getInstance(instrumentation)

    private val account
        get() = GlobalContext.get().get<Account>()

    @Before
    fun seed() {
        val names = listOf("Alpha", "Bravo", "Charlie")
        names.forEach { name ->
            offlineAccount.delegate.seedFeed(id = name, title = name)
            offlineAccount.delegate.seedFolder("Tech", feedID = name)
        }
        offlineAccount.delegate.seed(
            names.map { OfflineArticle(id = "$it-1", title = it, publishedAt = ZonedDateTime.now(), feedID = it) }
        )
        runBlocking { account.expandFolder("Tech", expanded = true) }
        GlobalContext.get().get<AppPreferences>().feedStatus.set(ArticleStatus.UNREAD)
    }

    @Test
    fun markingAFeedAsReadClearsItFromTheOpenList() {
        launchLink(DeepLink.unreadUri()).use {
            assertTrue(waitForText("Bravo"))
            SystemClock.sleep(SETTLE_MILLIS)
            device.findObject(By.desc(string(R.string.feed_nav_drawer_open))).click()
            SystemClock.sleep(SETTLE_MILLIS)

            openMenuItem("Bravo", R.string.action_mark_all_read)
            SystemClock.sleep(SETTLE_MILLIS)
            device.pressBack()
            SystemClock.sleep(SETTLE_MILLIS)

            assertTrue(device.hasObject(By.text("Alpha")))
            assertFalse(device.hasObject(By.text("Bravo")))
        }
    }

    @Test
    fun unsubscribeKeepsItsFeedWhenAnotherIsFinished() = launchFeeds {
        openMenuItem("Bravo", R.string.feed_action_unsubscribe)
        val message = instrumentation.targetContext.getString(R.string.feed_action_unsubscribe_message, "Bravo")
        assertTrue(waitForText(message))

        runBlocking { account.markRead("Alpha-1") }
        SystemClock.sleep(SETTLE_MILLIS)

        assertTrue(device.hasObject(By.text(message)))
    }

    @Test
    fun renamingAFolderConfirmsIt() = launchFeeds {
        openMenuItem("Tech", R.string.folder_action_edit)
        type("News")
        device.findObjects(By.text(string(R.string.edit_feed_submit))).last().click()

        assertTrue(waitForText(string(R.string.folder_action_edit_success)))
        assertTrue(waitForText("News"))
    }

    @Test
    fun editingAFeedSurvivesItBeingFinished() = launchFeeds {
        openMenuItem("Bravo", R.string.feed_action_edit)
        type("Bravo blog")

        runBlocking { account.markRead("Bravo-1") }
        assertTrue(device.wait(Until.gone(By.text("Bravo")), TIMEOUT_MILLIS))
        SystemClock.sleep(SETTLE_MILLIS)

        assertTrue(device.hasObject(By.text("Bravo blog")))
    }

    @Test
    fun renamingAFolderSurvivesItBeingFinished() = launchFeeds {
        openMenuItem("Tech", R.string.folder_action_edit)
        type("News")

        runBlocking { listOf("Alpha-1", "Bravo-1", "Charlie-1").forEach { account.markRead(it) } }
        SystemClock.sleep(SETTLE_MILLIS)
        device.findObject(By.text(string(R.string.edit_feed_submit))).click()

        assertTrue(waitForText(string(R.string.folder_action_edit_success)))
        assertEquals("News", runBlocking { account.findFolder("News") }?.title)
    }

    @Test
    fun editingAFeedSurvivesRotation() = launchFeeds { scenario ->
        openMenuItem("Bravo", R.string.feed_action_edit)
        assertTrue(device.wait(Until.hasObject(By.clazz("android.widget.EditText")), TIMEOUT_MILLIS))

        scenario.recreate()
        SystemClock.sleep(SETTLE_MILLIS)

        assertTrue(device.hasObject(By.text("Bravo").clazz("android.widget.EditText")))
    }

    @Test
    fun aLinkClosesTheListsDialog() {
        launchLink(DeepLink.feedUri("Bravo")).use { scenario ->
            assertTrue(waitForText("Bravo"))
            device.wait(
                Until.findObject(By.desc(string(R.string.filter_action_menu_description))),
                TIMEOUT_MILLIS,
            ).click()
            device.wait(Until.findObject(By.text(string(R.string.feed_action_unsubscribe))), TIMEOUT_MILLIS).click()
            assertTrue(waitForText(unsubscribeMessage))

            scenario.follow(DeepLink.unreadUri())

            assertTrue(waitForText(string(R.string.filter_unread)))
            assertFalse(device.hasObject(By.text(unsubscribeMessage)))
        }
    }

    @Test
    fun aLinkClosesTheRailAndItsDialog() = launchFeeds { scenario ->
        openMenuItem("Bravo", R.string.feed_action_unsubscribe)
        assertTrue(waitForText(unsubscribeMessage))

        scenario.follow(DeepLink.feedUri("Alpha"))

        assertTrue(waitForText("Alpha"))
        assertFalse(device.hasObject(By.text(string(R.string.settings_top_bar_title))))
        assertFalse(device.hasObject(By.text(unsubscribeMessage)))
    }

    @Test
    fun editingAFeedSurvivesTheRailClosing() = launchFeeds {
        openMenuItem("Bravo", R.string.feed_action_edit)
        type("Bravo blog")

        try {
            // Wide enough for the rail to stand beside the page, which closes the one over it.
            device.executeShellCommand("wm density 240")
            device.executeShellCommand("wm size 2000x1400")
            SystemClock.sleep(SETTLE_MILLIS)

            assertTrue(waitForText("Bravo"))
            assertTrue(device.hasObject(By.clazz("android.widget.EditText")))
        } finally {
            device.executeShellCommand("wm size reset")
            device.executeShellCommand("wm density reset")
        }
    }

    private val unsubscribeMessage
        get() = instrumentation.targetContext.getString(R.string.feed_action_unsubscribe_message, "Bravo")

    private fun ActivityScenario<MainActivity>.follow(link: Uri) {
        onActivity { activity ->
            activity.startActivity(
                Intent(Intent.ACTION_VIEW, link, activity, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            )
        }
        SystemClock.sleep(SETTLE_MILLIS)
    }

    private fun type(text: String) {
        device.wait(Until.findObject(By.clazz("android.widget.EditText")), TIMEOUT_MILLIS).text = text
    }

    private fun launchFeeds(block: (ActivityScenario<MainActivity>) -> Unit) {
        launchLink(DeepLink.starredUri()).use { scenario ->
            device.wait(Until.findObject(By.desc(string(R.string.feed_nav_drawer_open))), TIMEOUT_MILLIS).click()
            assertTrue(waitForText("Charlie"))
            SystemClock.sleep(SETTLE_MILLIS)
            block(scenario)
        }
    }

    private fun openMenuItem(row: String, id: Int) {
        device.findObject(By.text(row)).longClick()
        device.wait(Until.findObject(By.text(string(id))), TIMEOUT_MILLIS).click()
    }

    private fun waitForText(text: String) = device.wait(Until.hasObject(By.text(text)), TIMEOUT_MILLIS)

    private fun string(id: Int) = instrumentation.targetContext.getString(id)

    companion object {
        private const val TIMEOUT_MILLIS = 5_000L
        private const val SETTLE_MILLIS = 1_500L
    }
}
