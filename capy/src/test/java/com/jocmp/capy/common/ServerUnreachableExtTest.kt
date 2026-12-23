package com.jocmp.capy.common

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ServerUnreachableExtTest {
    @Test
    fun connectionErrors() {
        listOf(
            ConnectException(),
            NoRouteToHostException(),
            SocketTimeoutException(),
            UnknownHostException(),
        ).forEach { assertTrue(it.isServerUnreachable, "$it") }
    }

    @Test
    fun gatewayErrors() {
        listOf(502, 503, 504, 522, 530).forEach { assertTrue(httpError(it).isServerUnreachable, "$it") }
    }

    @Test
    fun connectionClosedWithoutResponse() {
        ServerSocket(0).use { server ->
            thread(isDaemon = true) {
                runCatching { while (true) server.accept().close() }
            }
            val request = Request.Builder().url("http://127.0.0.1:${server.localPort}/").build()

            val error = assertFailsWith<IOException> { OkHttpClient().newCall(request).execute() }

            assertTrue(error.isServerUnreachable, "$error")
        }
    }

    @Test
    fun serverResponses() {
        listOf(httpError(403), httpError(500), UnauthorizedError())
            .forEach { assertTrue(it.isServerResponse, "$it") }
        listOf(httpError(502), ConnectException(), IOException("malformed JSON"))
            .forEach { assertFalse(it.isServerResponse, "$it") }
    }

    @Test
    fun otherErrors() {
        listOf(
            httpError(403),
            httpError(500),
            UnauthorizedError(),
            SSLHandshakeException("bad certificate"),
            IOException("malformed JSON"),
        ).forEach { assertFalse(it.isServerUnreachable, "$it") }
    }

    private fun httpError(code: Int) =
        HttpException(Response.error<Unit>(code, "".toResponseBody()))
}
