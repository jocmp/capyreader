package com.capyreader.app.ui.articles

import android.net.Uri
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.capyreader.app.R
import com.capyreader.app.preferences.AppPreferences
import com.capyreader.app.testing.OfflineAccountRule
import com.capyreader.app.testing.OfflineArticle
import com.capyreader.app.testing.launchLink
import com.jocmp.capy.Account
import com.jocmp.capy.ArticleStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import java.time.ZonedDateTime

@RunWith(AndroidJUnit4::class)
class FeedsPageTest {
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
        device.wait(Until.findObject(By.clazz("android.widget.EditText")), TIMEOUT_MILLIS).text = "News"
        device.findObjects(By.text(string(R.string.edit_feed_submit))).last().click()

        assertTrue(waitForText(string(R.string.folder_action_edit_success)))
        assertTrue(waitForText("News"))
    }

    private fun launchFeeds(block: () -> Unit) {
        launchLink(Uri.parse("capy://feeds")).use {
            assertTrue(waitForText("Charlie"))
            block()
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
