package com.jocmp.capy.accounts.miniflux

internal object MinifluxVersion {
    private val ENTRY_IDS = listOf(2, 3, 2)

    /** `/v1/entries/ids` arrived in 2.3.2. An unknown or unparseable version reports false. */
    fun supportsEntryIDs(version: String): Boolean {
        val components = parse(version) ?: return false

        return compare(components, ENTRY_IDS) >= 0
    }

    /** Accepts a non-numeric suffix on a component, e.g. "2.3.2-dev". */
    private fun parse(version: String): List<Int>? {
        if (version.isBlank()) {
            return null
        }

        return version.split(".").map { part ->
            part.takeWhile { it.isDigit() }.toIntOrNull() ?: return null
        }
    }

    private fun compare(left: List<Int>, right: List<Int>): Int {
        val size = maxOf(left.size, right.size)

        return (0 until size)
            .map { index -> left.getOrElse(index) { 0 }.compareTo(right.getOrElse(index) { 0 }) }
            .firstOrNull { it != 0 } ?: 0
    }
}
