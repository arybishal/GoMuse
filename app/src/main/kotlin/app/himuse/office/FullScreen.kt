package app.himuse.office

import android.app.Activity
import android.graphics.Color
import android.os.Build
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager

/**
 * GoMuse full screen: hides status/navigation bars, complete display
 * edge-to-edge; edge swipe shows bars briefly then auto-hides.
 *
 * v0.3.4 crash fix: EVERYTHING here is defensive. v0.3.3 called
 * WindowInsets.Type.* / getInsets(Type) unguarded in the activities'
 * insets listeners — those APIs exist only on API 30+, so on Android
 * 9/10 (minSdk 28, e.g. LDPlayer) the first layout pass threw
 * NoSuchMethodError and the app never opened. Full-screen must never
 * be able to crash startup: failures fall back to normal bars.
 */
/**
 * Smoothness (v0.4.0): ask the display for its highest refresh rate
 * (120Hz phone ma 120fps). Guarded by API, never crashes startup.
 */
fun Activity.requestHighestRefreshRate() {
    try {
        val w = window ?: return
        if (Build.VERSION.SDK_INT >= 23) {
            @Suppress("DEPRECATION")
            val display = if (Build.VERSION.SDK_INT >= 30) display
                else windowManager.defaultDisplay
            val best = display?.supportedModes?.maxByOrNull { it.refreshRate }
            if (best != null) {
                w.attributes = w.attributes.apply {
                    preferredDisplayModeId = best.modeId
                }
            }
        }
    } catch (_: Throwable) {}
}

fun Activity.applyGoMuseFullScreen() {
    requestHighestRefreshRate()
    try {
        val w = window ?: return
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                w.attributes = w.attributes.apply {
                    layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            } catch (_: Throwable) {}
        }
        try {
            @Suppress("DEPRECATION") w.statusBarColor = Color.TRANSPARENT
            @Suppress("DEPRECATION") w.navigationBarColor = Color.TRANSPARENT
        } catch (_: Throwable) {}
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                w.setDecorFitsSystemWindows(false)
                w.insetsController?.let { c ->
                    c.systemBarsBehavior =
                        WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    c.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                }
            } catch (_: Throwable) {}
        } else {
            try {
                @Suppress("DEPRECATION")
                w.decorView.systemUiVisibility =
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                    View.SYSTEM_UI_FLAG_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            } catch (_: Throwable) {}
        }
    } catch (_: Throwable) {
        // Never let full-screen kill the app; normal bars are fine.
    }
}

/**
 * True edge-to-edge insets (v0.4.1, Bishal screenshot 23:01): the root
 * itself is NEVER padded — padding the root left a dead "negative
 * space" band at the top (only background showed, scrolled content was
 * clipped at the padding edge, "+ Muse Account thapa" cut) and lifted
 * the bottom nav off the bottom edge over the staff cards.
 * Instead the background fills the whole display (status/cutout area
 * included) and callers apply ONLY the safe inset where content sits:
 * top content padding = cutout top, bottom bar/composer padding =
 * cutout bottom or keyboard (IME), whichever is larger.
 * API-safe: WindowInsets.Type is API 30+ only and stays inside this
 * guarded helper (v0.3.3 crash lesson); older Android uses the legacy
 * display-cutout insets and adjustResize for the keyboard.
 * Any failure = zero insets, never a crash.
 * onInsets(left, top, right, bottom, imeBottom) in px.
 */
fun applyEdgeToEdgeInsets(root: View,
                          onInsets: (Int, Int, Int, Int, Int) -> Unit) {
    try {
        root.setOnApplyWindowInsetsListener { _, insets ->
            try {
                var left = 0; var top = 0; var right = 0
                var bottom = 0; var ime = 0
                if (Build.VERSION.SDK_INT >= 30) {
                    val cut = insets.getInsets(WindowInsets.Type.displayCutout())
                    ime = insets.getInsets(WindowInsets.Type.ime()).bottom
                    left = cut.left; top = cut.top; right = cut.right
                    bottom = cut.bottom
                } else {
                    val cut = insets.displayCutout
                    if (cut != null) {
                        left = cut.safeInsetLeft; top = cut.safeInsetTop
                        right = cut.safeInsetRight; bottom = cut.safeInsetBottom
                    }
                    // Keyboard on API < 30: adjustResize shrinks the
                    // window, so no extra IME padding (systemWindow
                    // insets would add a dead nav-bar-sized band).
                    ime = 0
                }
                onInsets(left, top, right, bottom, ime)
            } catch (_: Throwable) {
                try { onInsets(0, 0, 0, 0, 0) } catch (_: Throwable) {}
            }
            insets
        }
        root.requestApplyInsets()
    } catch (_: Throwable) {}
}
