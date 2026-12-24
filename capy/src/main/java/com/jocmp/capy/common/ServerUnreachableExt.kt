package com.jocmp.capy.common

import retrofit2.HttpException
import java.io.EOFException
import java.io.IOException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** Includes Cloudflare's codes for an origin or tunnel that is down */
internal val GATEWAY_ERRORS = setOf(502, 503, 504, 520, 521, 522, 523, 524, 530)

/**
 * Narrower than [isIOError], which also matches malformed JSON such as a Wi-Fi login page.
 */
val Throwable.isServerUnreachable
    get() = when (this) {
        is UnknownHostException, is SocketException, is SocketTimeoutException -> true
        is HttpException -> code() in GATEWAY_ERRORS
        // OkHttp's error for a connection closed without a response, e.g. by a port forwarder
        is IOException -> cause is EOFException
        else -> false
    }

/** The server itself answered, even if it rejected the request. */
val Throwable.isServerResponse
    get() = this is UnauthorizedError || (this is HttpException && !isServerUnreachable)
