package com.jocmp.mercury.extractors.custom.www.se.pl

import com.jocmp.mercury.Mercury
import com.jocmp.mercury.ParseOptions
import kotlinx.coroutines.runBlocking
import org.jsoup.Jsoup
import kotlin.test.Test
import kotlin.test.assertEquals

class WwwSePlExtractorTest {
    @Test
    fun `keeps captions free of the info button`() {
        val html = WwwSePlExtractorTest::class.java.getResource("/fixtures/bialystok.se.pl/1740023079333.html")!!.readText()
        val result = runBlocking { Mercury.parse("https://bialystok.se.pl/example", ParseOptions(html = html)) }
        val figures = Jsoup.parseBodyFragment(result.content.orEmpty()).select("figure").eachText()

        assertEquals("Poszukiwany 31-latek na widok policjantów wyskoczył z okna", figures.first())
    }
}
