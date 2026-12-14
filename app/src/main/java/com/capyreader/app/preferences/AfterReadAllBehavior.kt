package com.capyreader.app.preferences

import com.capyreader.app.R

enum class AfterReadAllBehavior {
    NOTHING,
    OPEN_SOURCES,
    OPEN_NEXT_FEED;

    val translationKey: Int
        get() = when (this) {
            NOTHING -> R.string.after_read_all_behavior_default
            OPEN_SOURCES -> R.string.after_read_all_behavior_open_sources
            OPEN_NEXT_FEED -> R.string.after_read_all_behavior_open_next_feed
        }

    companion object {
        val default
            get() = NOTHING

        /** Reads a saved name. "Open Navigation Drawer" became going back to the feeds. */
        fun fromName(name: String): AfterReadAllBehavior =
            if (name == "OPEN_DRAWER") {
                OPEN_SOURCES
            } else {
                entries.find { it.name == name } ?: default
            }
    }
}
