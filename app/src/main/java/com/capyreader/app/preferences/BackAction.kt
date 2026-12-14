package com.capyreader.app.preferences

import com.capyreader.app.R

/**
 * What back does from the article list. The default goes to the feeds; a saved "Open Navigation
 * Drawer" falls back to it.
 */
enum class BackAction {
    SYSTEM_BACK,
    NAVIGATE_TO_PARENT;

    val translationKey: Int
        get() = when (this) {
            SYSTEM_BACK -> R.string.settings_gestures_list_back_navigation_system_back
            NAVIGATE_TO_PARENT -> R.string.settings_gestures_list_back_navigation_navigate_to_parent
        }

    companion object {
        val default = SYSTEM_BACK
    }
}
