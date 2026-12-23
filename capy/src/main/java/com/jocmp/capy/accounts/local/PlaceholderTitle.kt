package com.jocmp.capy.accounts.local

import com.jocmp.capy.common.optionalURL

/** Stands in for a feed's title until a refresh finds the real one. */
internal fun placeholderTitle(feedURL: String): String {
    val host = optionalURL(feedURL)?.host.orEmpty().removePrefix("www.")

    return host.ifBlank { feedURL }
}
