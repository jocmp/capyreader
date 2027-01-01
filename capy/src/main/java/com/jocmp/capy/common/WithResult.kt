package com.jocmp.capy.common

import retrofit2.HttpException
import retrofit2.Response

internal fun <T> withResult(response: Response<T>, handler: (result: T) -> Unit) {
    response.throwIfUnavailable()

    val result = response.body()

    if (!response.isSuccessful || result == null) {
        return
    }

    handler(result)
}

/** Throws when the account can't sync at all. Other errors may only affect one request. */
internal fun Response<*>.throwIfUnavailable() {
    if (code() == 401) {
        throw UnauthorizedError()
    }

    if (code() in GATEWAY_ERRORS) {
        throw HttpException(this)
    }
}
