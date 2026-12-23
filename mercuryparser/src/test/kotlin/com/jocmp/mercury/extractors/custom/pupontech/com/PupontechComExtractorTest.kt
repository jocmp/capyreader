package com.jocmp.mercury.extractors.custom.pupontech.com

import com.jocmp.mercury.Mercury
import com.jocmp.mercury.ParseOptions
import com.jocmp.mercury.ParseResult
import com.jocmp.mercury.extractors.Extractors
import com.jocmp.mercury.utils.text.excerptContent
import kotlinx.coroutines.runBlocking
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PupontechComExtractorTest {
    @Test
    fun `is selected properly`() {
        assertEquals("pupontech.com", Extractors.get(URL)?.domain)
    }

    @Test
    fun `returns the title`() {
        assertEquals("The Weekly Sniff 007", result.title)
    }

    @Test
    fun `returns the author`() {
        assertEquals("AY", result.author)
    }

    @Test
    fun `returns the date published`() {
        assertEquals(Instant.parse("2026-12-20T12:18:15Z"), result.datePublished)
    }

    @Test
    fun `returns the dek`() {
        assertEquals(
            "A roundup of links (linkdump) from optimistically, the past week but more likely past month.",
            result.dek,
        )
    }

    @Test
    fun `returns the lead image url`() {
        assertEquals(
            "https://cdn.synaps.media/pupontech/content/images/2026/09/dog-logo-3-768x812-Links-copy.webp",
            result.leadImageUrl,
        )
    }

    @Test
    fun `returns the content`() {
        assertEquals(
            "Links A roundup of links (linkdump) from optimistically, the past week but more",
            excerptContent(content.text(), 13),
        )
    }

    @Test
    fun `keeps the hero image without its placeholder`() {
        val images = content.select(".single-media img")

        assertEquals(listOf("Pupontech Links Logo"), images.map { it.attr("alt") })
    }

    @Test
    fun `keeps every bookmark card and heading`() {
        assertBookmarksAndHeadings(content)
    }

    @Test
    fun `generic extraction keeps every bookmark card and heading`() {
        val generic = parse("https://ghost.example.com/the-weekly-sniff-007/", fallback = true)

        assertBookmarksAndHeadings(Jsoup.parseBodyFragment(generic.content.orEmpty()).body())
    }

    @Test
    fun `excludes related posts and comments`() {
        assertFalse(content.text().contains("More like this"))
        assertFalse(content.text().contains("Member discussion"))
    }

    private fun assertBookmarksAndHeadings(content: Element) {
        val cards = content.select("figure.kg-bookmark-card")

        assertEquals(11, cards.size)
        cards.forEach { card ->
            assertTrue(card.select("a[href] .kg-bookmark-title").hasText(), "Missing title: $card")
            assertTrue(card.select("a[href] .kg-bookmark-description").hasText(), "Missing description: $card")
            assertEquals(1, card.select("img").size, "Expected only the thumbnail: $card")
        }
        assertEquals(
            listOf("Best in show", "Small web finds", "Tools and systems", "Loose links"),
            content.select("h2").map { it.text() },
        )
    }

    companion object {
        private const val URL = "https://pupontech.com/the-weekly-sniff-007/"

        private val fixture: String by lazy {
            PupontechComExtractorTest::class.java
                .getResource("/fixtures/pupontech.com/the-weekly-sniff-007.html")!!
                .readText()
        }

        private val result: ParseResult by lazy { parse(URL, fallback = false) }

        private val content by lazy { Jsoup.parseBodyFragment(result.content.orEmpty()).body() }

        private fun parse(
            url: String,
            fallback: Boolean,
        ): ParseResult = runBlocking { Mercury.parse(url, ParseOptions(html = fixture, fallback = fallback)) }
    }
}
