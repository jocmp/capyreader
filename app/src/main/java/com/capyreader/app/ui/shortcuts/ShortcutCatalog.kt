package com.capyreader.app.ui.shortcuts

import android.content.Context
import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.KeyboardShortcutInfo
import androidx.annotation.StringRes
import com.capyreader.app.R

data class ShortcutKey(
    val label: String,
    val keyCode: Int,
    val shift: Boolean = false,
)

data class ShortcutEntry(
    @StringRes val description: Int,
    val keys: List<ShortcutKey>,
)

data class ShortcutGroup(
    @StringRes val title: Int,
    val entries: List<ShortcutEntry>,
)

private fun key(label: String, keyCode: Int, shift: Boolean = false) = ShortcutKey(label, keyCode, shift)

private val J = key("J", KeyEvent.KEYCODE_J)
private val K = key("K", KeyEvent.KEYCODE_K)
private val N = key("N", KeyEvent.KEYCODE_N)
private val P = key("P", KeyEvent.KEYCODE_P)
private val ENTER = key("Enter", KeyEvent.KEYCODE_ENTER)
private val SPACE = key("Space", KeyEvent.KEYCODE_SPACE)
private val SHIFT_SPACE = key("Shift + Space", KeyEvent.KEYCODE_SPACE, shift = true)

val shortcutCatalog = listOf(
    ShortcutGroup(
        title = R.string.keyboard_shortcuts_group_navigation,
        entries = listOf(
            ShortcutEntry(R.string.keyboard_shortcuts_next_article, listOf(J, N, key("→", KeyEvent.KEYCODE_DPAD_RIGHT))),
            ShortcutEntry(R.string.keyboard_shortcuts_previous_article, listOf(K, P, key("←", KeyEvent.KEYCODE_DPAD_LEFT))),
            ShortcutEntry(R.string.keyboard_shortcuts_open_article, listOf(key("O", KeyEvent.KEYCODE_O), ENTER)),
            ShortcutEntry(R.string.keyboard_shortcuts_close_article, listOf(key("U", KeyEvent.KEYCODE_U), key("Esc", KeyEvent.KEYCODE_ESCAPE))),
            ShortcutEntry(R.string.keyboard_shortcuts_toggle_feeds, listOf(key("B", KeyEvent.KEYCODE_B))),
            ShortcutEntry(R.string.keyboard_shortcuts_search, listOf(key("/", KeyEvent.KEYCODE_SLASH))),
        ),
    ),
    ShortcutGroup(
        title = R.string.keyboard_shortcuts_group_article,
        entries = listOf(
            ShortcutEntry(R.string.keyboard_shortcuts_toggle_star, listOf(key("S", KeyEvent.KEYCODE_S), key("F", KeyEvent.KEYCODE_F))),
            ShortcutEntry(R.string.keyboard_shortcuts_toggle_read, listOf(key("M", KeyEvent.KEYCODE_M))),
            ShortcutEntry(R.string.keyboard_shortcuts_open_in_browser, listOf(key("V", KeyEvent.KEYCODE_V))),
            ShortcutEntry(R.string.keyboard_shortcuts_toggle_full_content, listOf(key("C", KeyEvent.KEYCODE_C))),
        ),
    ),
    ShortcutGroup(
        title = R.string.keyboard_shortcuts_group_scrolling,
        entries = listOf(
            ShortcutEntry(R.string.keyboard_shortcuts_page_down, listOf(SPACE, key("Page Down", KeyEvent.KEYCODE_PAGE_DOWN))),
            ShortcutEntry(R.string.keyboard_shortcuts_page_up, listOf(SHIFT_SPACE, key("Page Up", KeyEvent.KEYCODE_PAGE_UP))),
            ShortcutEntry(R.string.keyboard_shortcuts_scroll_down, listOf(key("↓", KeyEvent.KEYCODE_DPAD_DOWN))),
            ShortcutEntry(R.string.keyboard_shortcuts_scroll_up, listOf(key("↑", KeyEvent.KEYCODE_DPAD_UP))),
            ShortcutEntry(R.string.keyboard_shortcuts_scroll_to_top, listOf(key("G", KeyEvent.KEYCODE_G), key("Home", KeyEvent.KEYCODE_MOVE_HOME))),
            ShortcutEntry(R.string.keyboard_shortcuts_scroll_to_bottom, listOf(key("Shift + G", KeyEvent.KEYCODE_G, shift = true), key("End", KeyEvent.KEYCODE_MOVE_END))),
        ),
    ),
    ShortcutGroup(
        title = R.string.keyboard_shortcuts_group_list,
        entries = listOf(
            ShortcutEntry(R.string.keyboard_shortcuts_refresh, listOf(key("R", KeyEvent.KEYCODE_R))),
            ShortcutEntry(R.string.keyboard_shortcuts_mark_all_read, listOf(key("Shift + A", KeyEvent.KEYCODE_A, shift = true))),
            ShortcutEntry(R.string.keyboard_shortcuts_show_help, listOf(key("?", KeyEvent.KEYCODE_SLASH, shift = true))),
        ),
    ),
)

/** The same shortcuts for the system list shown with Meta + /. */
fun systemShortcutGroups(context: Context): List<KeyboardShortcutGroup> {
    return shortcutCatalog.map { group ->
        val infos = group.entries.flatMap { entry ->
            val description = context.getString(entry.description)

            entry.keys.map { key ->
                val modifiers = if (key.shift) KeyEvent.META_SHIFT_ON else 0
                KeyboardShortcutInfo(description, key.keyCode, modifiers)
            }
        }

        KeyboardShortcutGroup(context.getString(group.title), infos)
    }
}
