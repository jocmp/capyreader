package com.jocmp.mercury.utils.dom

import org.jsoup.nodes.Element
import java.text.Normalizer

private val COMBINING_MARKS = Regex("\\p{M}+")
private val DUPLICATE_SUFFIX = Regex("-\\d+$")

/**
 * Whether a header's id is a slug of its own text, as most publishing platforms generate.
 * Such an id says nothing about the header's role, unlike `comments-title` on "11 Comments".
 */
internal fun Element.hasGeneratedHeaderId(): Boolean {
    if (tagName() !in HEADER_TAGS) {
        return false
    }

    val slug = slugCharacters(text())
    val id = id()

    // WordPress prefixes its ids with "h-"
    return slug.isNotEmpty() &&
        listOf(id, id.removePrefix("h-"), id.replace(DUPLICATE_SUFFIX, "")).any { slugCharacters(it) == slug }
}

private fun slugCharacters(value: String): String =
    Normalizer.normalize(value, Normalizer.Form.NFD)
        .replace(COMBINING_MARKS, "")
        .filter { it.isLetterOrDigit() }
        .lowercase()
