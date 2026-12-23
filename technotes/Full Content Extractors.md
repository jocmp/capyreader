# Full Content Extractors

Full content comes from `:mercuryparser`. The generic parser handles most sites. Add a custom extractor when it gets one site wrong; fix the generic parser only when the same problem shows up across many sites.

Paths below are relative to `mercuryparser/src`.

## Adding an extractor

Write the standard tests first, then the extractor.

1. **Save the page** as `test/resources/fixtures/<host>/<slug>.html`. Remove `<script>` tags that carry keys or tokens.
2. **Add an empty extractor** in `main/kotlin/com/jocmp/mercury/extractors/custom/`, in a package that mirrors the host, and register it in `AllExtractors`:

   ```kotlin
   val ExampleComExtractor =
       extractor("example.com") {
       }
   ```

3. **Add the standard tests** below as `<Host>ExtractorTest`, in the same package under `test/kotlin`. Take the expected values from the page itself, never from the parser's output.
4. **Watch them fail:** `./gradlew :mercuryparser:test --tests '*ExampleComExtractorTest*'`. Only `is selected properly` should pass.
5. **Fill in the selectors** until they pass. Meta tags are read with `attr("meta[name=\"og:title\"]", "value")`, even when the page uses `property` and `content`.
6. **Add custom tests** for whatever the generic parser got wrong, and for anything removed.

## Standard tests

Every extractor gets these, one test per field. Drop a test only when the site doesn't have that field. Keep `fallback = false` so the generic parser can't fill in for a broken selector.

```kotlin
class ExampleComExtractorTest {
    @Test
    fun `is selected properly`() {
        assertEquals("example.com", Extractors.get(URL)?.domain)
    }

    @Test
    fun `returns the title`() {
        assertEquals("The article title", result.title)
    }

    @Test
    fun `returns the author`() {
        assertEquals("The byline", result.author)
    }

    @Test
    fun `returns the date published`() {
        assertEquals(Instant.parse("2026-12-20T12:18:15Z"), result.datePublished)
    }

    @Test
    fun `returns the dek`() {
        assertEquals("The subtitle", result.dek)
    }

    @Test
    fun `returns the lead image url`() {
        assertEquals("https://example.com/lead.jpg", result.leadImageUrl)
    }

    @Test
    fun `returns the content`() {
        assertEquals("The first 13 words of the article", excerptContent(content.text(), 13))
    }

    companion object {
        private const val URL = "https://example.com/slug"

        private val result: ParseResult by lazy {
            val html = ExampleComExtractorTest::class.java.getResource("/fixtures/example.com/slug.html")!!.readText()

            runBlocking { Mercury.parse(URL, ParseOptions(html = html, fallback = false)) }
        }

        private val content by lazy { Jsoup.parseBodyFragment(result.content.orEmpty()).body() }
    }
}
```

## Changing the generic parser

Passing tests aren't enough here, because most extractors have no content tests. Compare the parsed output of every fixture before and after the change.
