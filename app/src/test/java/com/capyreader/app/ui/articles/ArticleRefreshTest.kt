package com.capyreader.app.ui.articles

import android.app.Application
import app.cash.turbine.test
import com.capyreader.app.preferences.AppPreferences
import com.capyreader.app.ui.articles.feeds.AngleRefreshState
import com.jocmp.capy.Account
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.time.ZonedDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ArticleRefreshTest {
    private val testDispatcher = StandardTestDispatcher()

    private lateinit var account: Account
    private lateinit var appPreferences: AppPreferences
    private var lastRefreshedAt = 0L
    private var refresher: ArticleRefresh? = null

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)

        account = mockk(relaxed = true) {
            coEvery { refresh(any()) } returns Result.success(Unit)
            every { preferences } returns mockk(relaxed = true) {
                every { lastRefreshedAt } returns mockk(relaxed = true) {
                    every { get() } answers { this@ArticleRefreshTest.lastRefreshedAt }
                }
            }
        }

        appPreferences = AppPreferences(RuntimeEnvironment.getApplication()).also { it.clearAll() }
    }

    @After
    fun tearDown() {
        refresher?.close()
        Dispatchers.resetMain()
        stopKoin()
    }

    @Test
    fun `start refreshes an account that has never refreshed`() = runTest {
        val refresher = buildRefresher()

        refresher.start(syncFlushInterval = null)

        assertFalse(refresher.initialized.value)

        advanceUntilIdle()

        assertTrue(refresher.initialized.value)
        coVerify { account.refresh(any()) }
    }

    @Test
    fun `start skips the refresh when the account has refreshed before`() = runTest {
        lastRefreshedAt = ZonedDateTime.parse("2023-11-14T22:13:20Z").toEpochSecond()
        val refresher = buildRefresher()

        refresher.start(syncFlushInterval = null)
        advanceUntilIdle()

        assertTrue(refresher.initialized.value)
        coVerify(exactly = 0) { account.refresh(any()) }
    }

    @Test
    fun `refreshAll transitions from stopped, running, to settling`() = runTest {
        val refresher = buildRefresher()

        refresher.allState.test {
            assertEquals(AngleRefreshState.STOPPED, awaitItem())

            refresher.refreshAll()
            assertEquals(AngleRefreshState.RUNNING, awaitItem())

            advanceUntilIdle()

            assertEquals(AngleRefreshState.SETTLING, awaitItem())
        }
    }

    @Test
    fun `refreshAll guards against double calls while running`() = runTest {
        val refresher = buildRefresher()

        refresher.allState.test {
            assertEquals(AngleRefreshState.STOPPED, awaitItem())

            refresher.refreshAll()
            assertEquals(AngleRefreshState.RUNNING, awaitItem())

            refresher.refreshAll()

            advanceUntilIdle()

            assertEquals(AngleRefreshState.SETTLING, awaitItem())
        }

        coVerify(exactly = 1) { account.refresh(any()) }
    }

    private fun buildRefresher(): ArticleRefresh =
        ArticleRefresh(
            account = account,
            appPreferences = appPreferences,
            application = RuntimeEnvironment.getApplication() as Application,
            ioDispatcher = testDispatcher,
        ).also { refresher = it }
}
