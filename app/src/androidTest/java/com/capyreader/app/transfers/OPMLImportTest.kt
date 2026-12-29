package com.capyreader.app.transfers

import android.Manifest
import android.app.Activity
import android.app.Instrumentation.ActivityMonitor
import android.app.Instrumentation.ActivityResult
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.annotation.StringRes
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.capyreader.app.MainActivity
import com.capyreader.app.R
import com.capyreader.app.testing.OfflineAccountRule
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Covers the whole import: picker result, worker, saved feeds, and the refresh that follows. */
@RunWith(AndroidJUnit4::class)
class OPMLImportTest {
    @get:Rule
    val offlineAccount = OfflineAccountRule(stubDelegate = false)

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private val context = instrumentation.targetContext

    private val device = UiDevice.getInstance(instrumentation)

    private val server = MockWebServer()

    private val feeds = FeedDispatcher()

    private val opmlFile = File(context.cacheDir, "subscriptions.opml")

    private val filePicker = FilePickerStub(Uri.fromFile(opmlFile))

    @Before
    fun setUp() {
        grantNotifications()

        server.dispatcher = feeds
        server.start()

        opmlFile.writeText(
            """
            <opml version="2.0">
              <body>
                <outline text="$FOLDER_TITLE">
                  <outline text="$TITLED_FEED" type="rss" xmlUrl="${server.url(TITLED_PATH)}"/>
                </outline>
                <outline type="rss" xmlUrl="${server.url(UNTITLED_PATH)}"/>
              </body>
            </opml>
            """.trimIndent()
        )

        instrumentation.addMonitor(filePicker)
    }

    @After
    fun tearDown() {
        instrumentation.removeMonitor(filePicker)
        feeds.release()
        server.close()
        opmlFile.delete()
    }

    @Test
    fun importLoadsFeedsAndArticles() {
        ActivityScenario.launch(MainActivity::class.java).use {
            tap(By.desc(string(R.string.feed_nav_drawer_open)))
            tap(By.text(string(R.string.settings_top_bar_title)))
            tap(By.text(string(R.string.settings_account_title)))
            tap(By.text(string(R.string.opml_import_button_text)))

            find(By.text(string(R.string.settings_import_progress_placeholder)))
            feeds.release()
            find(By.text(string(R.string.opml_import_button_text)))

            device.pressBack()
            find(By.text(string(R.string.settings_top_bar_title)))
            device.pressBack()

            find(By.text("Article from $TITLED_PATH"))
            find(By.text("Article from $UNTITLED_PATH"))

            tap(By.desc(string(R.string.feed_nav_drawer_open)))
            tap(By.text(string(R.string.feed_nav_drawer_title)))

            find(By.text(FOLDER_TITLE))
            // Untitled in the file, so this name can only come from the refresh
            find(By.text("Channel $UNTITLED_PATH"))
        }
    }

    private fun tap(selector: BySelector) = find(selector).click()

    private fun find(selector: BySelector) = device
        .wait(Until.findObject(selector), TIMEOUT_MILLIS)
        .also { assertNotNull("Expected to find $selector", it) }

    private fun string(@StringRes id: Int) = context.getString(id)

    private fun grantNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            instrumentation.uiAutomation.grantRuntimePermission(
                context.packageName,
                Manifest.permission.POST_NOTIFICATIONS,
            )
        }
    }

    /** Stands in for the system file picker, which varies by Android version. */
    private class FilePickerStub(private val uri: Uri) : ActivityMonitor() {
        override fun onStartActivity(intent: Intent): ActivityResult? {
            if (intent.action != Intent.ACTION_GET_CONTENT) {
                return null
            }

            return ActivityResult(Activity.RESULT_OK, Intent().setData(uri))
        }
    }

    /** Holds every feed until [release] so the in-progress state can't be missed. */
    private class FeedDispatcher : Dispatcher() {
        private val released = CountDownLatch(1)

        fun release() = released.countDown()

        override fun dispatch(request: RecordedRequest): MockResponse {
            released.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)

            val path = request.url.encodedPath

            if (path != TITLED_PATH && path != UNTITLED_PATH) {
                return MockResponse(code = 404)
            }

            return MockResponse.Builder()
                .addHeader("Content-Type", "application/rss+xml")
                .body(
                    """
                    <rss version="2.0">
                      <channel>
                        <title>Channel $path</title>
                        <link>https://offline.invalid</link>
                        <item>
                          <title>Article from $path</title>
                          <link>https://offline.invalid$path</link>
                        </item>
                      </channel>
                    </rss>
                    """.trimIndent()
                )
                .build()
        }
    }

    companion object {
        private const val TIMEOUT_MILLIS = 10_000L

        private const val FOLDER_TITLE = "Offline Folder"

        private const val TITLED_FEED = "Titled Feed"

        private const val TITLED_PATH = "/titled.xml"

        private const val UNTITLED_PATH = "/untitled.xml"
    }
}
