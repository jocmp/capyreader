package com.capyreader.app.ui.articles

import android.os.SystemClock
import android.net.Uri
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.capyreader.app.MainActivity
import com.capyreader.app.R
import com.capyreader.app.testing.OfflineAccountDelegate.Companion.FEED_ID
import com.capyreader.app.testing.launchLink
import com.capyreader.app.ui.DeepLink
import com.capyreader.app.testing.OfflineAccountRule
import com.capyreader.app.testing.OfflineArticle
import com.jocmp.capy.Account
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

/** What an open list shows once its feed or folder is removed or renamed. */
@RunWith(AndroidJUnit4::class)
class RemovedListTest {
    @get:Rule
    val offlineAccount = OfflineAccountRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private val device = UiDevice.getInstance(instrumentation)

    private val delegate
        get() = offlineAccount.delegate

    private val feed = DeepLink.feedUri(FEED_ID)

    private val folder = DeepLink.folderUri("Tech")

    @Before
    fun seed() {
        delegate.seed(
            listOf(OfflineArticle(id = "seed-1", title = "Seed article 1", publishedAt = ZonedDateTime.now()))
        )
    }

    @Test
    fun unsubscribingLeavesTheFeedAfterRotation() = launchList(feed) { scenario ->
        delegate.editRelease = CompletableDeferred()
        openMenuItem(R.string.feed_action_unsubscribe)
        clickButton(R.string.feed_action_unsubscribe_confirm)

        rotateThenFinishEdit(scenario)

        assertLeftForFeeds()
    }

    @Test
    fun deletingAFolderLeavesItAfterRotation() = launchList(folder) { scenario ->
        delegate.editRelease = CompletableDeferred()
        openMenuItem(R.string.folder_action_delete_title)
        clickButton(R.string.folder_action_delete_confirm)

        rotateThenFinishEdit(scenario)

        assertLeftForFeeds()
    }

    @Test
    fun aSyncRemovingTheFeedLeavesIt() = launchList(feed) {
        delegate.dropFeed()

        assertLeftForFeeds()
    }

    @Test
    fun aSyncRemovingTheFolderLeavesIt() = launchList(folder) {
        delegate.dropFolder("Tech")

        assertLeftForFeeds()
    }

    @Test
    fun renamingAFolderKeepsItOpen() = launchList(folder) {
        renameFolder("Technology")

        assertOpen("Technology")
    }

    @Test
    fun renamingAFolderKeepsItOpenAfterRotation() = launchList(folder) { scenario ->
        delegate.editRelease = CompletableDeferred()
        renameFolder("Technology")

        rotateThenFinishEdit(scenario)

        assertOpen("Technology")
    }

    @Test
    fun aFailedRenameIsNotFollowedLater() = launchList(folder) {
        delegate.seedFolder("News")
        delegate.folderEditResult = Result.failure(Exception("offline"))
        renameFolder("News")
        SystemClock.sleep(SETTLE_MILLIS)

        delegate.dropFolder("Tech")

        assertLeftForFeeds()
    }

    @Test
    fun removingTheFeedKeepsTheReaderOpen() = launchList(feed) {
        device.findObject(By.text("Seed article 1")).click()
        assertTrue(device.wait(Until.hasObject(By.desc(string(R.string.article_style_options))), TIMEOUT_MILLIS))

        delegate.dropFeed()
        SystemClock.sleep(SETTLE_MILLIS)

        assertTrue(device.hasObject(By.desc(string(R.string.article_style_options))))
        device.pressBack()
        assertLeftForFeeds()
    }

    @Test
    fun aRenameReachesTheListBehindTheReader() = launchList(folder) {
        delegate.editRelease = CompletableDeferred()
        renameFolder("Technology")
        device.wait(Until.gone(By.text(string(R.string.edit_feed_submit))), TIMEOUT_MILLIS)

        device.findObject(By.text("Seed article 1")).click()
        assertTrue(device.wait(Until.hasObject(By.desc(string(R.string.article_style_options))), TIMEOUT_MILLIS))
        SystemClock.sleep(SETTLE_MILLIS)
        delegate.editRelease.complete(Unit)
        SystemClock.sleep(SETTLE_MILLIS)
        device.pressBack()

        assertOpen("Technology")
    }

    @Test
    fun aRenameFinishesAfterLeavingTheApp() = launchList(folder) { scenario ->
        delegate.editRelease = CompletableDeferred()
        renameFolder("Technology")
        SystemClock.sleep(SETTLE_MILLIS)

        scenario.close()
        delegate.editRelease.complete(Unit)
        SystemClock.sleep(SETTLE_MILLIS)

        val account = GlobalContext.get().get<Account>()
        assertEquals("Technology", runBlocking { account.findFolder("Technology") }?.title)
    }

    private fun launchList(link: Uri, block: (ActivityScenario<MainActivity>) -> Unit) {
        if (link == folder) {
            delegate.seedFolder("Tech")
        }

        launchLink(link).use { scenario ->
            assertTrue(device.wait(Until.hasObject(By.text("Seed article 1")), TIMEOUT_MILLIS))
            block(scenario)
        }
    }

    private fun renameFolder(title: String) {
        openMenuItem(R.string.folder_action_edit)
        device.wait(Until.findObject(By.clazz("android.widget.EditText")), TIMEOUT_MILLIS).text = title
        clickButton(R.string.edit_feed_submit)
    }

    private fun rotateThenFinishEdit(scenario: ActivityScenario<MainActivity>) {
        SystemClock.sleep(SETTLE_MILLIS)
        scenario.recreate()
        SystemClock.sleep(SETTLE_MILLIS)
        delegate.editRelease.complete(Unit)
    }

    /** Settles first, so a list that is right only for a moment fails. */
    private fun assertOpen(title: String) {
        SystemClock.sleep(SETTLE_MILLIS)

        assertTrue(device.hasObject(By.text(title)))
        assertTrue(device.hasObject(By.text("Seed article 1")))
    }

    private fun assertLeftForFeeds() {
        SystemClock.sleep(SETTLE_MILLIS)

        assertTrue(device.hasObject(By.desc(string(R.string.feed_nav_drawer_refresh_all))))
    }

    private fun openMenuItem(id: Int) {
        device.findObject(By.desc(string(R.string.filter_action_menu_description))).click()
        device.wait(Until.findObject(By.text(string(id))), TIMEOUT_MILLIS).click()
        device.wait(Until.hasObject(By.text(string(R.string.dialog_cancel))), TIMEOUT_MILLIS)
    }

    /** The dialog's button comes after a title that can share its text. */
    private fun clickButton(id: Int) {
        device.wait(Until.hasObject(By.text(string(id))), TIMEOUT_MILLIS)
        device.findObjects(By.text(string(id))).last().click()
    }

    private fun string(id: Int) = instrumentation.targetContext.getString(id)

    companion object {
        private const val TIMEOUT_MILLIS = 5_000L
        private const val SETTLE_MILLIS = 1_500L
    }
}
