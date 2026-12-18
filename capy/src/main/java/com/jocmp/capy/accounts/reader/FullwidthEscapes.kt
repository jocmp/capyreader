package com.jocmp.capy.accounts.reader

import com.jocmp.capy.accounts.Source

/**
 * FreshRSS's Google Reader API replaces `&`, `<` and `>` with their fullwidth
 * forms in article titles and authors. Maps them back for FreshRSS only, since
 * other Reader API servers send these characters as-is.
 */
internal fun String.withoutFullwidthEscapes(source: Source): String {
    return replaceEscapes(source, TEXT_ESCAPES)
}

/**
 * Feed names get FreshRSS's extended escaping, which also covers
 * `" ^ ? \ / , ;`. Its `'` to `’` swap is left alone, since a curly
 * apostrophe is far more often genuine.
 */
internal fun String.withoutFullwidthFeedNameEscapes(source: Source): String {
    return replaceEscapes(source, FEED_NAME_ESCAPES)
}

private fun String.replaceEscapes(source: Source, escapes: Map<Char, Char>): String {
    if (source != Source.FRESHRSS || none { it in escapes }) {
        return this
    }

    return map { escapes[it] ?: it }.joinToString("")
}

private val TEXT_ESCAPES = mapOf(
    '＆' to '&',
    '＜' to '<',
    '＞' to '>',
)

private val FEED_NAME_ESCAPES = TEXT_ESCAPES + mapOf(
    '＂' to '"',
    '＾' to '^',
    '？' to '?',
    '＼' to '\\',
    '／' to '/',
    '，' to ',',
    '；' to ';',
)
