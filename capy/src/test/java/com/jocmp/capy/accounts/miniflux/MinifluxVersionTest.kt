package com.jocmp.capy.accounts.miniflux

import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MinifluxVersionTest {
    @Test
    fun supportsEntryIDs_fromMinimumVersion() {
        assertTrue(MinifluxVersion.supportsEntryIDs("2.3.2"))
        assertTrue(MinifluxVersion.supportsEntryIDs("2.3.10"))
        assertTrue(MinifluxVersion.supportsEntryIDs("2.4"))
        assertTrue(MinifluxVersion.supportsEntryIDs("3.0.0"))
        assertTrue(MinifluxVersion.supportsEntryIDs("2.3.2-dev"))
    }

    @Test
    fun supportsEntryIDs_belowMinimumVersion() {
        assertFalse(MinifluxVersion.supportsEntryIDs("2.3.1"))
        assertFalse(MinifluxVersion.supportsEntryIDs("2.3"))
        assertFalse(MinifluxVersion.supportsEntryIDs("2.0.49"))
    }

    @Test
    fun supportsEntryIDs_unknownVersion() {
        assertFalse(MinifluxVersion.supportsEntryIDs(""))
        assertFalse(MinifluxVersion.supportsEntryIDs("dev"))
        assertFalse(MinifluxVersion.supportsEntryIDs("2.x.2"))
    }
}
