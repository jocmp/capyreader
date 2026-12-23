package com.jocmp.capy.accounts.reader

import com.jocmp.capy.accounts.Source
import kotlin.test.Test
import kotlin.test.assertEquals

class FullwidthEscapesTest {
    @Test
    fun `maps fullwidth escapes back for FreshRSS`() {
        val result = "Pixel Watch 5, 4, ＆ 3 ＜beta＞".withoutFullwidthEscapes(Source.FRESHRSS)

        assertEquals(expected = "Pixel Watch 5, 4, & 3 <beta>", actual = result)
    }

    @Test
    fun `leaves other Reader API servers unchanged`() {
        val title = "研究＆開発"

        assertEquals(expected = title, actual = title.withoutFullwidthEscapes(Source.READER))
    }

    @Test
    fun `article text keeps extended fullwidth punctuation`() {
        val title = "你好，世界？"

        assertEquals(expected = title, actual = title.withoutFullwidthEscapes(Source.FRESHRSS))
    }

    @Test
    fun `maps extended escapes back in feed names`() {
        val result = "Science ＆ Tech， News ／ Daily？ It’s ＂live＂".withoutFullwidthFeedNameEscapes(Source.FRESHRSS)

        assertEquals(expected = "Science & Tech, News / Daily? It’s \"live\"", actual = result)
    }

    @Test
    fun `leaves feed names from other Reader API servers unchanged`() {
        val name = "Tech， News"

        assertEquals(expected = name, actual = name.withoutFullwidthFeedNameEscapes(Source.READER))
    }

    @Test
    fun `leaves text without escapes unchanged`() {
        val title = "Apple’s iPhone 16 launch event"

        assertEquals(expected = title, actual = title.withoutFullwidthEscapes(Source.FRESHRSS))
    }
}
