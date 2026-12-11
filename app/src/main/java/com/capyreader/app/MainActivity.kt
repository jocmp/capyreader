package com.capyreader.app

import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.Menu
import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer
import androidx.lifecycle.lifecycleScope
import androidx.navigation3.runtime.NavKey
import com.capyreader.app.preferences.AppPreferences
import com.capyreader.app.preferences.EInkDevice
import com.capyreader.app.ui.App
import com.capyreader.app.ui.AppMotionDurationScale
import com.capyreader.app.ui.DeepLink
import com.capyreader.app.ui.Route
import com.capyreader.app.ui.articles.detail.LocalPageTurnKeys
import com.capyreader.app.ui.articles.detail.PageTurnKeys
import com.capyreader.app.ui.shortcuts.KeyboardShortcuts
import com.capyreader.app.ui.shortcuts.LocalKeyboardShortcuts
import com.capyreader.app.ui.shortcuts.systemShortcutGroups
import com.jocmp.capy.ArticleStatus
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

class MainActivity : BaseActivity() {
    val appPreferences by inject<AppPreferences>()

    private var deepLink by mutableStateOf<List<NavKey>?>(null)

    private val motionDurationScale = AppMotionDurationScale()

    private val pageTurnKeys = PageTurnKeys()

    private val keyboardShortcuts = KeyboardShortcuts()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val startBackStack = resolveBackStack(intent)
        applyListFilter(startBackStack)
        EInkDevice.applyDefaults(appPreferences)
        observeReduceMotion()

        val recomposer = window.decorView.createLifecycleAwareWindowRecomposer(
            coroutineContext = motionDurationScale,
            lifecycle = lifecycle,
        )

        setContent(parent = recomposer) {
            CompositionLocalProvider(
                LocalPageTurnKeys provides pageTurnKeys,
                LocalKeyboardShortcuts provides keyboardShortcuts,
            ) {
                App(
                    startBackStack = startBackStack,
                    appPreferences = appPreferences,
                    deepLink = deepLink,
                    onDeepLinkConsumed = { deepLink = null },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        motionDurationScale.refreshSystemScale(contentResolver)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        return pageTurnKeys.interceptKey(event) ||
                keyboardShortcuts.interceptKey(event, isTextInputActive) ||
                super.dispatchKeyEvent(event)
    }

    private val isTextInputActive: Boolean
        get() = getSystemService(InputMethodManager::class.java)?.isAcceptingText == true

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        return pageTurnKeys.unhandledKey(event) ||
                keyboardShortcuts.unhandledKey(event) ||
                escapeAsBack(event) ||
                super.onKeyDown(keyCode, event)
    }

    /** Esc goes back (closes the article or search), but never backs out of the app. */
    private fun escapeAsBack(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_ESCAPE || !event.hasNoModifiers()) {
            return false
        }

        if (!onBackPressedDispatcher.hasEnabledCallbacks()) {
            return false
        }

        if (event.repeatCount == 0) {
            onBackPressedDispatcher.onBackPressed()
        }

        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        return pageTurnKeys.unhandledKey(event) ||
                keyboardShortcuts.unhandledKey(event) ||
                super.onKeyUp(keyCode, event)
    }

    override fun onProvideKeyboardShortcuts(
        data: MutableList<KeyboardShortcutGroup>,
        menu: Menu?,
        deviceId: Int,
    ) {
        super.onProvideKeyboardShortcuts(data, menu, deviceId)
        data.addAll(systemShortcutGroups(this))
    }

    private fun observeReduceMotion() {
        motionDurationScale.reduceMotion = appPreferences.reduceMotion.get()

        lifecycleScope.launch {
            appPreferences.reduceMotion.changes().collect { reduceMotion ->
                motionDurationScale.reduceMotion = reduceMotion
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // A deep link must never bypass the add-account flow when no account is configured.
        if (!hasAccount) return
        DeepLink.parse(intent.data, currentStatus)?.let { parsed ->
            applyListFilter(parsed)
            deepLink = parsed
        }
    }

    /**
     * Keep the persisted filter in sync with the deep link's list, so the list and the reader's
     * neighbor query (both read [AppPreferences.filter]) agree on which articles are siblings.
     */
    private fun applyListFilter(backStack: List<NavKey>) {
        (backStack.firstOrNull() as? Route.ArticleList)?.let {
            appPreferences.filter.set(it.filter)
        }
    }

    /**
     * Resolve the launch back stack. The account gate comes first: a deep link only applies once an
     * account exists, otherwise we always land on the add-account flow.
     */
    private fun resolveBackStack(intent: Intent): List<NavKey> {
        if (!hasAccount) {
            return listOf(Route.AddAccount)
        }

        return DeepLink.parse(intent.data, currentStatus)
            ?: listOf(Route.ArticleList(appPreferences.filter.get()))
    }

    private val hasAccount: Boolean
        get() = appPreferences.accountID.get().isNotBlank()

    private val currentStatus: ArticleStatus
        get() = appPreferences.filter.get().status
}
