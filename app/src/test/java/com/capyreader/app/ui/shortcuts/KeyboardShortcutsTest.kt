package com.capyreader.app.ui.shortcuts

import android.view.KeyEvent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class KeyboardShortcutsTest {
    private val shortcuts = KeyboardShortcuts()

    @After
    fun tearDown() {
        stopKoin()
    }

    @Test
    fun `maps letters by character`() {
        assertEquals(ShortcutAction.NEXT_ARTICLE, action(char = 'j'))
        assertEquals(ShortcutAction.PREVIOUS_ARTICLE, action(char = 'k'))
        assertEquals(ShortcutAction.TOGGLE_STAR, action(char = 's'))
        assertEquals(ShortcutAction.MARK_ALL_READ, action(char = 'A', shift = true))
        assertEquals(ShortcutAction.SHOW_HELP, action(char = '?', shift = true))
    }

    @Test
    fun `ignores shortcuts with ctrl, alt, or meta`() {
        assertNull(action(char = 'j', otherModifiers = true))
    }

    @Test
    fun `unknown keys are not shortcuts`() {
        assertNull(action(char = 'x'))
        assertNull(action(char = 'a'))
    }

    @Test
    fun `shift space pages up`() {
        assertEquals(ShortcutAction.PAGE_DOWN, action(keyCode = KeyEvent.KEYCODE_SPACE, char = ' '))
        assertEquals(ShortcutAction.PAGE_UP, action(keyCode = KeyEvent.KEYCODE_SPACE, char = ' ', shift = true))
    }

    @Test
    fun `reader handlers run before list handlers`() {
        val calls = mutableListOf<String>()

        shortcuts.register(ShortcutScope.READER) { calls.add("reader"); true }
        shortcuts.register(ShortcutScope.LIST) { calls.add("list"); true }

        assertTrue(shortcuts.dispatch(ShortcutAction.NEXT_ARTICLE))
        assertEquals(listOf("reader"), calls)
    }

    @Test
    fun `falls through to the list when the reader passes`() {
        val calls = mutableListOf<String>()

        shortcuts.register(ShortcutScope.LIST) { calls.add("list"); true }
        shortcuts.register(ShortcutScope.READER) { calls.add("reader"); false }

        assertTrue(shortcuts.dispatch(ShortcutAction.REFRESH))
        assertEquals(listOf("reader", "list"), calls)
    }

    @Test
    fun `unregistered handlers no longer run`() {
        val unregister = shortcuts.register(ShortcutScope.LIST) { true }
        unregister()

        assertFalse(shortcuts.dispatch(ShortcutAction.REFRESH))
    }

    @Test
    fun `takes space before views so a focused button does not click`() {
        val pages = mutableListOf<ShortcutAction>()
        shortcuts.register(ShortcutScope.READER) { pages.add(it); true }

        assertTrue(shortcuts.interceptKey(down(KeyEvent.KEYCODE_SPACE), isTextInputActive = false))
        assertTrue(shortcuts.interceptKey(up(KeyEvent.KEYCODE_SPACE), isTextInputActive = false))
        assertEquals(listOf(ShortcutAction.PAGE_DOWN), pages)
    }

    @Test
    fun `leaves keys to text fields`() {
        shortcuts.register(ShortcutScope.LIST) { true }

        assertFalse(shortcuts.interceptKey(down(KeyEvent.KEYCODE_J), isTextInputActive = true))
    }

    @Test
    fun `enter and escape wait until no view handles them`() {
        shortcuts.register(ShortcutScope.READER) { true }

        assertFalse(shortcuts.interceptKey(down(KeyEvent.KEYCODE_ENTER), isTextInputActive = false))
        assertFalse(shortcuts.interceptKey(down(KeyEvent.KEYCODE_ESCAPE), isTextInputActive = false))
        assertTrue(shortcuts.unhandledKey(down(KeyEvent.KEYCODE_ESCAPE)))
    }

    @Test
    fun `passes keys through when no handler takes them`() {
        assertFalse(shortcuts.interceptKey(down(KeyEvent.KEYCODE_J), isTextInputActive = false))
        assertFalse(shortcuts.interceptKey(up(KeyEvent.KEYCODE_J), isTextInputActive = false))
    }

    @Test
    fun `question mark toggles help`() {
        val down = KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SLASH, 0, KeyEvent.META_SHIFT_ON)

        assertTrue(shortcuts.unhandledKey(down))
        assertTrue(shortcuts.isHelpVisible)

        shortcuts.unhandledKey(down)
        assertFalse(shortcuts.isHelpVisible)
    }

    private fun down(keyCode: Int) = KeyEvent(KeyEvent.ACTION_DOWN, keyCode)

    private fun up(keyCode: Int) = KeyEvent(KeyEvent.ACTION_UP, keyCode)

    private fun action(
        keyCode: Int = KeyEvent.KEYCODE_UNKNOWN,
        char: Char,
        shift: Boolean = false,
        otherModifiers: Boolean = false,
    ) = shortcutAction(keyCode, char, shift, otherModifiers)
}
