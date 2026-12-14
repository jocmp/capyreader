package com.capyreader.app.ui.shortcuts

import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

val LocalKeyboardShortcuts = staticCompositionLocalOf { KeyboardShortcuts() }

/**
 * Hardware keyboard shortcuts, routed from [com.capyreader.app.MainActivity]. Screens register a
 * handler per [ShortcutScope]; the reader goes before the list, so `j` moves through articles in
 * the reader and opens one from the list when no article is open.
 *
 * Once a key is pressed, Android leaves touch mode and Compose focuses the first button, which
 * would take Space as a click. So most keys are taken in [interceptKey], before views, unless a
 * text field is taking input. Enter, Esc, and arrow keys wait for [unhandledKey] so a focused
 * button still clicks and focus can still move.
 */
class KeyboardShortcuts {
    private val handlers = mutableListOf<Registration>()

    private val consumedKeys = mutableSetOf<Int>()

    var isHelpVisible by mutableStateOf(false)

    fun register(scope: ShortcutScope, handler: (ShortcutAction) -> Boolean): () -> Unit {
        val registration = Registration(scope, handler)
        handlers.add(registration)

        return { handlers.remove(registration) }
    }

    fun interceptKey(event: KeyEvent, isTextInputActive: Boolean): Boolean {
        if (isTextInputActive || isLateKey(event.keyCode)) {
            return false
        }

        return handleKey(event)
    }

    fun unhandledKey(event: KeyEvent): Boolean {
        return handleKey(event)
    }

    private fun handleKey(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_UP) {
            return consumedKeys.remove(event.keyCode)
        }

        if (event.action != KeyEvent.ACTION_DOWN) {
            return false
        }

        val action = shortcutAction(
            keyCode = event.keyCode,
            char = event.getUnicodeChar(event.metaState and KeyEvent.META_SHIFT_MASK).toChar(),
            shift = event.isShiftPressed,
            otherModifiers = event.isCtrlPressed || event.isAltPressed || event.isMetaPressed,
        ) ?: return false

        val consumed = when {
            action == ShortcutAction.SHOW_HELP -> {
                isHelpVisible = !isHelpVisible
                true
            }

            event.repeatCount > 0 && !action.repeats -> event.keyCode in consumedKeys
            else -> dispatch(action)
        }

        if (consumed) {
            consumedKeys.add(event.keyCode)
        }

        return consumed
    }

    private fun isLateKey(keyCode: Int): Boolean {
        return when (keyCode) {
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER,
            KeyEvent.KEYCODE_ESCAPE,
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT -> true

            else -> false
        }
    }

    fun dispatch(action: ShortcutAction): Boolean {
        val ordered = handlers.asReversed().sortedByDescending { it.scope.ordinal }

        return ordered.any { it.handler(action) }
    }

    private class Registration(
        val scope: ShortcutScope,
        val handler: (ShortcutAction) -> Boolean,
    )
}

/** Handlers in later scopes run first. */
enum class ShortcutScope {
    LIST,
    READER,
}

enum class ShortcutAction(val repeats: Boolean = false) {
    NEXT_ARTICLE,
    PREVIOUS_ARTICLE,
    OPEN_ARTICLE,
    CLOSE_ARTICLE,
    OPEN_IN_BROWSER,
    TOGGLE_STAR,
    TOGGLE_READ,
    TOGGLE_FULL_CONTENT,
    PAGE_DOWN(repeats = true),
    PAGE_UP(repeats = true),
    SCROLL_DOWN(repeats = true),
    SCROLL_UP(repeats = true),
    SCROLL_TO_TOP,
    SCROLL_TO_BOTTOM,
    REFRESH,
    MARK_ALL_READ,
    SEARCH,
    TOGGLE_FEEDS,
    SHOW_HELP,
}

fun shortcutAction(
    keyCode: Int,
    char: Char,
    shift: Boolean,
    otherModifiers: Boolean,
): ShortcutAction? {
    if (otherModifiers) {
        return null
    }

    when (keyCode) {
        KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_NUMPAD_ENTER -> return ShortcutAction.OPEN_ARTICLE

        KeyEvent.KEYCODE_ESCAPE -> return ShortcutAction.CLOSE_ARTICLE

        KeyEvent.KEYCODE_SPACE -> return if (shift) ShortcutAction.PAGE_UP else ShortcutAction.PAGE_DOWN
        KeyEvent.KEYCODE_PAGE_DOWN -> return ShortcutAction.PAGE_DOWN
        KeyEvent.KEYCODE_PAGE_UP -> return ShortcutAction.PAGE_UP
        KeyEvent.KEYCODE_DPAD_DOWN -> return ShortcutAction.SCROLL_DOWN
        KeyEvent.KEYCODE_DPAD_UP -> return ShortcutAction.SCROLL_UP
        KeyEvent.KEYCODE_DPAD_RIGHT -> return ShortcutAction.NEXT_ARTICLE
        KeyEvent.KEYCODE_DPAD_LEFT -> return ShortcutAction.PREVIOUS_ARTICLE
        KeyEvent.KEYCODE_MOVE_HOME -> return ShortcutAction.SCROLL_TO_TOP
        KeyEvent.KEYCODE_MOVE_END -> return ShortcutAction.SCROLL_TO_BOTTOM
    }

    return when (char) {
        'j', 'n' -> ShortcutAction.NEXT_ARTICLE
        'k', 'p' -> ShortcutAction.PREVIOUS_ARTICLE
        'o' -> ShortcutAction.OPEN_ARTICLE
        'u' -> ShortcutAction.CLOSE_ARTICLE
        'v' -> ShortcutAction.OPEN_IN_BROWSER
        's', 'f' -> ShortcutAction.TOGGLE_STAR
        'm' -> ShortcutAction.TOGGLE_READ
        'c' -> ShortcutAction.TOGGLE_FULL_CONTENT
        'r' -> ShortcutAction.REFRESH
        'A' -> ShortcutAction.MARK_ALL_READ
        '/' -> ShortcutAction.SEARCH
        'b' -> ShortcutAction.TOGGLE_FEEDS
        'g' -> ShortcutAction.SCROLL_TO_TOP
        'G' -> ShortcutAction.SCROLL_TO_BOTTOM
        '?' -> ShortcutAction.SHOW_HELP
        else -> null
    }
}
