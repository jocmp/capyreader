package com.capyreader.app.ui.articles

import android.app.Application
import com.capyreader.app.preferences.AppPreferences
import com.jocmp.capy.Account
import com.jocmp.capy.ArticleFilter
import com.jocmp.capy.ArticleStatus
import com.jocmp.capy.common.UnauthorizedError
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class PageRefresherTest {
    private val application = RuntimeEnvironment.getApplication() as Application

    private val appPreferences = AppPreferences(application)

    private val account = mockk<Account>(relaxed = true) {
        coEvery { refresh(any()) } returns Result.success(Unit)
    }

    private val refresher = PageRefresher(account, appPreferences, application)

    @Before
    fun setUp() {
        appPreferences.clearAll()
    }

    @After
    fun tearDown() {
        refresher.close()
        stopKoin()
    }

    @Test
    fun `refresh waits for Wi-Fi when set to`() = runBlocking {
        appPreferences.refreshOnWiFiOnly.set(true)

        assertEquals(RefreshOutcome.SKIPPED_ON_MOBILE, refresher.refresh(ArticleFilter.default()))
        coVerify(exactly = 0) { account.refresh(any()) }
    }

    @Test
    fun `refresh reports an unauthorized account`() = runBlocking {
        coEvery { account.refresh(any()) } returns Result.failure(UnauthorizedError())

        assertEquals(RefreshOutcome.UNAUTHORIZED, refresher.refresh(ArticleFilter.default()))
    }

    @Test
    fun `refreshing something else replaces a running refresh`() = runBlocking {
        coEvery { account.refresh(ArticleFilter.default()) } coAnswers { awaitCancellation() }

        supervisorScope {
            val replaced = async { refresher.refresh(ArticleFilter.default()) }
            yield()

            val folder = ArticleFilter.Folders("Tech", folderStatus = ArticleStatus.ALL)
            assertEquals(RefreshOutcome.FINISHED, refresher.refresh(folder))
            replaced.join()
            assertTrue(replaced.isCancelled)
        }
        Unit
    }
}
