package com.capyreader.app.ui.articles.reader

import android.app.Activity
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * Shows a WebView's fullscreen view over the activity.
 *
 * [show] must attach the view before `onShowCustomView` returns. WebView checks visibility
 * right after, and a view that isn't in a visible window yet marks the page as hidden,
 * which makes YouTube pause. A dialog's window arrives too late.
 */
class FullscreenVideoHost(private val activity: Activity?) {
    var isShowing by mutableStateOf(false)
        private set

    private var current: FullscreenVideo? = null

    fun show(view: View, callback: WebChromeClient.CustomViewCallback) {
        val decorView = activity?.window?.decorView as? ViewGroup

        if (decorView == null || current != null) {
            callback.onCustomViewHidden()
            return
        }

        val content = decorView.findViewById<View>(android.R.id.content)

        current = FullscreenVideo(
            view = view,
            callback = callback,
            content = content,
            contentAccessibility = content.importantForAccessibility,
            hiddenBars = visibleSystemBars(decorView),
        )

        view.setBackgroundColor(Color.BLACK)
        // WebView's own flag stays on the view where playback started, which may be long gone.
        view.keepScreenOn = true
        decorView.addView(
            view,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        view.requestFocus()
        content.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS

        insetsController(activity)?.apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }

        isShowing = true
    }

    fun requestExit() {
        current?.callback?.onCustomViewHidden()
    }

    fun hide() {
        val video = current ?: return
        current = null

        (video.view.parent as? ViewGroup)?.removeView(video.view)
        video.content.importantForAccessibility = video.contentAccessibility
        insetsController(activity)?.show(video.hiddenBars)

        isShowing = false
    }
}

private class FullscreenVideo(
    val view: View,
    val callback: WebChromeClient.CustomViewCallback,
    val content: View,
    val contentAccessibility: Int,
    val hiddenBars: Int,
)

/** The reader may already hide the navigation bar, so only bars hidden here are restored. */
private fun visibleSystemBars(view: View): Int {
    val insets = ViewCompat.getRootWindowInsets(view) ?: return WindowInsetsCompat.Type.systemBars()

    return listOf(
        WindowInsetsCompat.Type.statusBars(),
        WindowInsetsCompat.Type.navigationBars(),
        WindowInsetsCompat.Type.captionBar(),
    )
        .filter { insets.isVisible(it) }
        .fold(0) { types, type -> types or type }
}

private fun insetsController(activity: Activity?): WindowInsetsControllerCompat? {
    val window = activity?.window ?: return null

    return WindowCompat.getInsetsController(window, window.decorView)
}
