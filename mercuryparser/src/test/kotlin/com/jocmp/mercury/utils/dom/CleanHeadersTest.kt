package com.jocmp.mercury.utils.dom

import com.jocmp.mercury.assertClean
import com.jocmp.mercury.dsl.Doc
import kotlin.test.Test
import kotlin.test.assertEquals

class CleanHeadersTest {
    @Test
    fun `parses html and returns the article`() {
        val doc =
            Doc.load(
                """
            <div>
              <h2>Lose me</h2>
              <p>What do you think?</p>
              <h2>Keep me</h2>
              <p>What do you think?</p>
            </div>
            """,
                isDocument = false,
            )

        val result = cleanHeaders(doc("*").first(), doc)
        assertClean(
            result("body").html(),
            """
            <div>
              <p>What do you think?</p>
              <h2>Keep me</h2>
              <p>What do you think?</p>
            </div>
            """,
        )
    }

    @Test
    fun `removes headers when the header text matches the title`() {
        val doc =
            Doc.load(
                """
            <div>
              <p>What do you think?</p>
              <h2>Title Match</h2>
              <p>What do you think?</p>
            </div>
            """,
                isDocument = false,
            )

        val result = cleanHeaders(doc("*").first(), doc, "Title Match")
        assertClean(
            result("body").html(),
            """
            <div>
              <p>What do you think?</p>
              <p>What do you think?</p>
            </div>
            """,
        )
    }

    @Test
    fun `removes headers with a negative weight`() {
        val doc =
            Doc.load(
                """
            <div>
              <p>What do you think?</p>
              <h2 class="advert">Bad Class, Bad Weight</h2>
              <p>What do you think?</p>
            </div>
            """,
                isDocument = false,
            )

        val result = cleanHeaders(doc("*").first(), doc)
        assertClean(
            result("body").html(),
            """
            <div>
              <p>What do you think?</p>
              <p>What do you think?</p>
            </div>
            """,
        )
    }

    @Test
    fun `keeps headers with keep class`() {
        val doc =
            Doc.load(
                """
            <div>
              <h3 class="mercury-parser-keep">Keep me</h3>
              <p>What do you think?</p>
            </div>
            """,
                isDocument = false,
            )

        val result = cleanHeaders(doc("*").first(), doc)
        assertClean(
            result("body").html(),
            """
            <div>
              <h3 class="mercury-parser-keep">Keep me</h3>
              <p>What do you think?</p>
            </div>
            """,
        )
    }

    @Test
    fun `keeps headers whose generated id looks like junk`() {
        assertEquals(
            listOf("Tools and systems", "Loose links", "Média kit", "Main features"),
            headersAfterCleaning(
                """<h2 id="tools-and-systems">Tools and systems</h2>""",
                """<h2 id="h-loose-links">Loose links</h2>""",
                """<h2 id="media-kit-1">Média kit</h2>""",
                """<h2 class="wp-block-heading" id="h-main-features">Main features</h2>""",
            ),
        )
    }

    @Test
    fun `removes headers whose id or class marks them as junk`() {
        assertEquals(
            emptyList(),
            headersAfterCleaning(
                """<h2 id="comments-title">11 Comments</h2>""",
                """<h3 id="respond">Leave a reply</h3>""",
                """<h3 class="related-title" id="more">More</h3>""",
            ),
        )
    }

    private fun headersAfterCleaning(vararg headers: String): List<String> {
        val doc = Doc.load("<div><p>Body</p>${headers.joinToString("")}</div>", isDocument = false)

        return cleanHeaders(doc("*").first(), doc)("h2, h3").elements.map { it.text() }
    }
}
