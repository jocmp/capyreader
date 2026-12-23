package com.jocmp.feedfinder

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit
import kotlin.test.assertTrue

class DefaultFeedFinderTest {
    private val server = MockWebServer()

    @Before
    fun setup() {
        server.enqueue(stalledResponse())
        server.start()
    }

    @After
    fun tearDown() {
        server.close()
    }

    @Test
    fun `fetch fails when the body stalls`() = runBlocking {
        val finder = DefaultFeedFinder(client(readTimeoutMillis = 200))

        val result = withTimeout(5_000) { finder.fetch(feedURL()) }

        assertTrue(result.isFailure)
    }

    @Test
    fun `fetch can be cancelled while the body stalls`() = runBlocking {
        val finder = DefaultFeedFinder(client(readTimeoutMillis = 30_000))
        val fetch = async(Dispatchers.Default) { finder.fetch(feedURL()) }

        server.takeRequest(5, TimeUnit.SECONDS)

        withTimeout(5_000) { fetch.cancelAndJoin() }
    }

    private fun client(readTimeoutMillis: Long) = OkHttpClient.Builder()
        .readTimeout(readTimeoutMillis, TimeUnit.MILLISECONDS)
        .build()

    private fun feedURL() = server.url("/feed.xml").toString()

    private fun stalledResponse() = MockResponse.Builder()
        .body("<rss><channel>")
        .setHeader("Content-Length", "50000")
        .build()
}
