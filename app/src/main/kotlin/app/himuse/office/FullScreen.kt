package app.himuse.office

import android.app.Activity
import android.graphics.Color
import android.os.Build
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager

/**
 * GoMuse full screen (v0.3.3, Bishal: "complete screen occupy garos"):
 * every screen (MainActivity home/office/monitor/sessions/settings/
 * Muse Talk/Agent Talk + every slot login) hides the status bar and
 * navigation bar and occupies the complete display edge-to-edge.
 * Swipe from an edge shows the bars briefly, then they auto-hide
 * (BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE / IMMERSIVE_STICKY).
 *
 * Call from onCreate, onResume and onWindowFocusChanged(true) so bars
 * re-hide after dialogs, keyboard, installer or system settings return.
 * Layout safety is handled by the activities' window-insets listeners,
 * which pad only for the display cutout (notch) and the keyboard (IME),
 * never for the hidden system bars, so content does not jump when the
 * transient bars appear.
 */
fun Activity.applyGoMuseFullScreen() {
    val w = window
    // Content may extend into the notch/cutout area (short edges);
    // activities pad for the cutout insets where needed.
    if (Build.VERSION.SDK_INT >= 28) {
        w.attributes = w.attributes.apply {
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }
    @Suppress("DEPRECATION")
    w.statusBarColor = Color.TRANSPARENT
    @Suppress("DEPRECATION")
    w.navigationBarColor = Color.TRANSPARENT
    if (Build.VERSION.SDK_INT >= 30) {
        w.setDecorFitsSystemWindows(false)
        w.insetsController?.let { c ->
            c.systemBarsBehavior =
                WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            c.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
        }
    } else {
        // API 28-29 legacy immersive sticky: swipe reveals bars briefly,
        // they auto-hide again; layout stays full-bleed behind them.
        @Suppress("DEPRECATION")
        w.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
            View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE
    }
}
