package app.himuse.office

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.WindowInsets
import android.view.View
import android.view.ViewGroup
import android.webkit.*
import android.widget.*
import org.json.JSONObject
import java.io.File

/**
 * One Muse account slot = one Android process (:slot1 .. :slot10).
 *
 * Session isolation: WebView.setDataDirectorySuffix("slotN") is called
 * before any WebView exists in this process, so each slot process gets its
 * own app_webview_slotN directory — separate cookies, DOM storage and
 * login session per Muse account. Slots stay logged in simultaneously and
 * never overwrite each other. Limit: 10 slots (reference free tier).
 *
 * Safety boundary: the user logs in himself on Muse's own page
 * (https://muse.ai). This activity never reads page content, never
 * injects JavaScript, never captures/stores/logs credentials, and never
 * sends messages automatically. It only reports login status back to the
 * main process through a small atomically-written status file.
 */
abstract class SlotActivity : Activity() {
    abstract val slotIndex: Int

    private lateinit var web: WebView
    private lateinit var progress: ProgressBar
    private lateinit var statusTv: TextView
    private lateinit var errorBox: LinearLayout
    private var empId: Long = -1
    private var empName: String = "Muse account"
    private var empRole: String = ""
    private var loginState: String = "opened" // not | opened | logged
    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var popup: WebView? = null
    private var popupDialog: AlertDialog? = null

    private val pink = Color.rgb(236, 95, 168)
    private val coral = Color.rgb(244, 114, 140)
    // Theme from MainActivity intent: 0 Gadha, 1 Halka, 2 Minimal Seto.
    private var themeMode = 0
    private val minimal get() = themeMode == 2
    private fun fg() = when (themeMode) {
        0 -> Color.rgb(255, 244, 238); 2 -> Color.rgb(17, 17, 17)
        else -> Color.rgb(38, 48, 52) }
    private fun sub() = when (themeMode) {
        0 -> Color.rgb(238, 200, 198); 2 -> Color.rgb(90, 90, 90)
        else -> Color.rgb(92, 116, 112) }
    private fun chipBg() = when (themeMode) {
        0 -> Color.argb(230, 110, 52, 72); 2 -> Color.rgb(240, 240, 240)
        else -> Color.WHITE }
    private fun primary() = if (minimal) Color.rgb(17, 17, 17) else coral
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun rounded(color: Int, radius: Int): GradientDrawable {
        val g = GradientDrawable(); g.shape = GradientDrawable.RECTANGLE
        g.cornerRadius = dp(radius).toFloat(); g.setColor(color); return g
    }
    private fun tv(text: String, size: Float, color: Int, bold: Boolean = false): TextView {
        val t = TextView(this); t.text = text; t.textSize = size; t.setTextColor(color)
        t.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT; return t
    }

    override fun onCreate(b: Bundle?) {
        // MUST run before any WebView is created in this process.
        try { WebView.setDataDirectorySuffix("slot$slotIndex") } catch (_: Exception) {}
        super.onCreate(b)
        installCrashHandler()   // FIRST, before anything risky
        try { applyGoMuseFullScreen() } catch (_: Throwable) {}
        empId = intent.getLongExtra("empId", -1)
        empName = intent.getStringExtra("empName") ?: "Muse account"
        empRole = intent.getStringExtra("empRole") ?: ""
        loginState = intent.getStringExtra("loginState") ?: "opened"
        themeMode = intent.getIntExtra("themeMode", 0).coerceIn(0, 2)
        Lang.mode = intent.getIntExtra("langMode", 0).coerceIn(0, 1)
        if (loginState == "not") loginState = "opened"
        registerBackCallback()
        try { buildUi() } catch (e: Throwable) {
            try { File(filesDir, "crash.txt").writeText("GoMuse slot buildUi crash $e") } catch (_: Throwable) {}
            finish(); return
        }
        if (intent.getBooleanExtra("clearAndFinish", false)) {
            clearSession { writeStatus("not"); toast(tr("$empName ko session safa bhayo", "$empName's session cleared")); finish() }
            return
        }
        writeStatus(loginState)
        web.loadUrl(MUSE_URL)
    }

    override fun onResume() {
        super.onResume()
        try { applyGoMuseFullScreen() } catch (_: Throwable) {}
    }
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) try { applyGoMuseFullScreen() } catch (_: Throwable) {}
    }

    private fun installCrashHandler() {
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try {
                val sw = java.io.StringWriter(); e.printStackTrace(java.io.PrintWriter(sw))
                File(filesDir, "crash.txt").writeText("GoMuse slot$slotIndex crash ${java.util.Date()}\n$sw")
            } catch (_: Exception) {}
            prev?.uncaughtException(t, e)
        }
    }

    private fun buildUi() {
        // v0.3.2 layout fix (Bishal screenshot): the old wrap-content header
        // (title + status + instruction + 3-chip action row that overflowed
        // the width) inflated and squeezed the WebView into the bottom half,
        // and targetSdk 35 edge-to-edge put the header under the status bar.
        // Now: fixed-height slim header + fixed bottom action bar, WebView
        // frame takes ALL remaining space via weight, insets applied.
        val root = LinearLayout(this); root.orientation = LinearLayout.VERTICAL
        root.background = when (themeMode) {
            2 -> rounded(Color.WHITE, 0)   // Minimal Seto: solid white, no gradient
            1 -> GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.rgb(196, 232, 222), Color.rgb(214, 240, 232)))
            else -> GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.rgb(122, 52, 44), Color.rgb(62, 18, 48))) }
        // True edge-to-edge (v0.4.1): root background fills the whole
        // display incl. status/cutout area (no dead band on top); only
        // header/action-bar heights grow by the safe inset / keyboard.

        // Slim header: one row, fixed 56dp.
        val header = LinearLayout(this); header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        header.setPadding(dp(10), 0, dp(10), 0)
        header.addView(chip(t("back")) { handleBack() })
        val titleCol = LinearLayout(this); titleCol.orientation = LinearLayout.VERTICAL
        titleCol.setPadding(dp(10), 0, dp(6), 0)
        titleCol.addView(tv("$empName · Slot $slotIndex", 16f,
            fg(), bold = true).apply {
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
        titleCol.addView(tv(empRole.ifBlank { "Muse account" }, 11f,
            sub()).apply {
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
        header.addView(titleCol, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(chip(t("reload")) { errorBox.visibility = View.GONE; web.reload() })
        root.addView(header, LinearLayout.LayoutParams(-1, dp(56)))

        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        progress.max = 100; progress.progress = 0
        root.addView(progress, LinearLayout.LayoutParams(-1, dp(3)))

        // WebView fills all remaining space.
        val frame = FrameLayout(this)
        web = WebView(this)
        setupWebView(web)
        frame.addView(web, FrameLayout.LayoutParams(-1, -1))

        errorBox = LinearLayout(this); errorBox.orientation = LinearLayout.VERTICAL
        errorBox.gravity = Gravity.CENTER
        errorBox.background = rounded(Color.rgb(255, 250, 246), 24)
        errorBox.setPadding(dp(22), dp(20), dp(22), dp(20))
        errorBox.visibility = View.GONE
        errorBox.addView(tv(tr("Muse page khulena", "Muse page did not load"), 19f, Color.rgb(60, 44, 52), bold = true)
            .apply { gravity = Gravity.CENTER })
        errorBox.addView(tv(tr("Internet check gara, feri try gara. Login yaha block bhayo bhane " +
                "browser ma kholera login gara — tara tyo session yo slot ma save hudaina, " +
                "tesaile pahila yahi feri try gara.",
                "Check your internet and try again. If login is blocked here, open it in the " +
                "browser — but that session will not save in this slot, so try here first."),
            14f, Color.rgb(100, 84, 92)).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(8), 0, dp(14)) })
        errorBox.addView(chip(t("retry"), primary()) {
            errorBox.visibility = View.GONE; web.loadUrl(MUSE_URL) })
        val eLp = FrameLayout.LayoutParams(-1, -2, Gravity.CENTER)
        eLp.setMargins(dp(24), 0, dp(24), 0)
        frame.addView(errorBox, eLp)
        root.addView(frame, LinearLayout.LayoutParams(-1, 0, 1f))

        // One-line status, tiny, above the bottom bar.
        statusTv = tv(statusLine(), 11.5f, if (themeMode == 0) Color.rgb(255, 220, 230) else sub(), bold = true)
        statusTv.gravity = Gravity.CENTER; statusTv.maxLines = 1
        statusTv.ellipsize = android.text.TextUtils.TruncateAt.END
        statusTv.setPadding(dp(10), dp(4), dp(10), 0)
        root.addView(statusTv, LinearLayout.LayoutParams(-1, dp(22)))

        // Slim bottom action bar: single line, no overflow.
        val actions = LinearLayout(this); actions.orientation = LinearLayout.HORIZONTAL
        actions.gravity = Gravity.CENTER_VERTICAL
        actions.setPadding(dp(10), dp(4), dp(10), dp(8))
        val loginBtn = chip(t("loginBhayo"), primary()) {
            loginState = "logged"; writeStatus("logged"); statusTv.text = statusLine()
            toast(tr("$empName login bhayo bhanera mark bhayo", "$empName marked as logged in"))
        }
        actions.addView(loginBtn, LinearLayout.LayoutParams(0, -2, 1f))
        actions.addView(View(this), LinearLayout.LayoutParams(dp(8), 1))
        actions.addView(chip(t("browser")) { openInBrowser() })
        actions.addView(View(this), LinearLayout.LayoutParams(dp(8), 1))
        actions.addView(chip(t("logout")) { confirmClear() })
        root.addView(actions, LinearLayout.LayoutParams(-1, dp(58)))
        applyEdgeToEdgeInsets(root) { left, top, right, bottom, ime ->
            header.setPadding(dp(10) + left, top, dp(10) + right, 0)
            header.layoutParams = LinearLayout.LayoutParams(-1, dp(56) + top)
            val extra = maxOf(bottom, ime)
            actions.setPadding(dp(10) + left, dp(4), dp(10) + right, dp(8) + extra)
            actions.layoutParams = LinearLayout.LayoutParams(-1, dp(58) + extra)
        }
        setContentView(root)
    }

    private fun statusLine(): String = when (loginState) {
        "logged" -> tr("● Login bhaisakeko chha — session yo slot mai save chha",
            "● Logged in — session saved in this slot")
        "not" -> tr("● Login bhako chhaina — mathi ko page ma login gara",
            "● Not logged in — log in on the page above")
        else -> tr("● Login gara, sakepachi tala 'Login bhayo' thicha",
            "● Log in, then tap 'Logged in' below")
    }

    private fun chip(label: String, bg: Int? = null,
                     onClick: () -> Unit): TextView {
        val bgColor = bg ?: chipBg()
        // White text only on dark/primary chips; black on light chips.
        val t = tv(label, 14f,
            if (bg != null || themeMode == 0) Color.WHITE else fg(), bold = true)
        t.gravity = Gravity.CENTER; t.maxLines = 1; t.background = rounded(bgColor, 24)
        t.setPadding(dp(14), dp(9), dp(14), dp(9)); t.isClickable = true
        t.setOnClickListener { onClick() }; return t
    }
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun setupWebView(w: WebView) {
        val s = w.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        @Suppress("DEPRECATION") s.databaseEnabled = true
        s.setSupportMultipleWindows(true)
        s.javaScriptCanOpenWindowsAutomatically = true
        s.loadWithOverviewMode = true
        s.useWideViewPort = true
        s.textZoom = 100
        w.setInitialScale(0)
        s.setSupportZoom(true)
        s.builtInZoomControls = true
        s.displayZoomControls = false
        s.mediaPlaybackRequiresUserGesture = true
        s.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        s.safeBrowsingEnabled = true
        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        cm.setAcceptThirdPartyCookies(w, true) // auth redirects may need it

        w.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest): Boolean {
                val url = req.url.toString()
                // Keep web navigation inside the slot; hand non-web schemes to the system.
                if (url.startsWith("https://") || url.startsWith("http://")) return false
                return try {
                    startActivity(Intent(Intent.ACTION_VIEW, req.url)); true
                } catch (_: Exception) { true }
            }
            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                progress.visibility = View.VISIBLE
            }
            override fun onPageFinished(view: WebView, url: String) {
                progress.visibility = View.GONE
                CookieManager.getInstance().flush()
            }
            override fun onReceivedError(view: WebView, req: WebResourceRequest,
                                         err: WebResourceError) {
                if (req.isForMainFrame) {
                    progress.visibility = View.GONE
                    errorBox.visibility = View.VISIBLE
                }
            }
            override fun onReceivedHttpError(view: WebView, req: WebResourceRequest,
                                             resp: WebResourceResponse) {
                // 4xx/5xx on main frame: show retry box, keep page if it rendered.
                if (req.isForMainFrame && resp.statusCode >= 500) errorBox.visibility = View.VISIBLE
            }
        }
        w.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, p: Int) {
                progress.progress = p
                progress.visibility = if (p in 1..99) View.VISIBLE else View.GONE
            }
            override fun onCreateWindow(view: WebView, isDialog: Boolean,
                                        isUserGesture: Boolean, resultMsg: android.os.Message): Boolean {
                // OAuth / auth popups stay inside this slot's process+profile.
                val pop = WebView(this@SlotActivity)
                setupWebView(pop)
                popup = pop
                val dialog = AlertDialog.Builder(this@SlotActivity)
                    .setView(pop)
                    .setNegativeButton(t("close")) { _, _ -> pop.destroy(); popup = null }
                    .create()
                dialog.setOnDismissListener { try { pop.destroy() } catch (_: Exception) {}; popup = null; popupDialog = null }
                popupDialog = dialog
                dialog.show()
                dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT)
                val transport = resultMsg.obj as WebView.WebViewTransport
                transport.webView = pop
                resultMsg.sendToTarget()
                return true
            }
            override fun onShowFileChooser(view: WebView,
                                           callback: ValueCallback<Array<Uri>>,
                                           params: FileChooserParams): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = callback
                return try {
                    @Suppress("DEPRECATION")
                    startActivityForResult(params.createIntent(), FILE_REQ)
                    true
                } catch (_: Exception) {
                    fileCallback = null; false
                }
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == FILE_REQ) {
            val result = if (resultCode == RESULT_OK && data != null)
                WebChromeClient.FileChooserParams.parseResult(resultCode, data) else null
            fileCallback?.onReceiveValue(result)
            fileCallback = null
        }
    }

    private fun confirmClear() {
        AlertDialog.Builder(this)
            .setTitle(tr("Logout garne ho — $empName?", "Log out — $empName?"))
            .setMessage(tr("Yo slot (Slot $slotIndex) ko matra login session clear hunchha. " +
                    "Aru Muse account haru lai kehi hudaina. Feri login garnu parchha.",
                "Only this slot (Slot $slotIndex) login session will be cleared. " +
                    "Other Muse accounts are untouched. You will need to log in again."))
            .setPositiveButton(tr("Session safa gara", "Clear session")) { _, _ ->
                clearSession {
                    loginState = "not"; writeStatus("not"); statusTv.text = statusLine()
                    toast(tr("Session safa bhayo — feri login gara", "Session cleared — log in again"))
                    web.loadUrl(MUSE_URL)
                }
            }
            .setNegativeButton(t("cancel"), null).show()
    }

    private fun clearSession(done: () -> Unit) {
        try {
            WebStorage.getInstance().deleteAllData()
            web.clearCache(true); web.clearHistory(); web.clearFormData()
            val cm = CookieManager.getInstance()
            // removeAllCookies is async: only finish (e.g. clear-and-close)
            // after the callback, or cookies could survive.
            cm.removeAllCookies { cm.flush(); runOnUiThread { done() } }
        } catch (_: Exception) { done() }
    }

    private fun openInBrowser() {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(MUSE_URL)))
            toast("Browser session yo slot ma save hudaina hai")
        } catch (_: Exception) { toast(tr("Browser khulena", "Browser did not open")) }
    }

    /** Report status to main process: atomic write (tmp + rename), main is
     *  the only writer of employees/tasks data — no multi-process prefs. */
    private fun writeStatus(state: String) {
        try {
            val o = JSONObject()
                .put("empId", empId).put("slot", slotIndex).put("loginState", state)
                .put("updatedAt", System.currentTimeMillis())
            val tmp = File(filesDir, "slot_status_$empId.tmp")
            tmp.writeText(o.toString())
            tmp.renameTo(File(filesDir, "slot_status_$empId.json"))
        } catch (_: Exception) {}
    }

    private fun registerBackCallback() {
        if (android.os.Build.VERSION.SDK_INT < 33) return
        try {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT
            ) { handleBack() }
        } catch (_: Throwable) {}
    }
    /** Back = 1 step: popup, then web history, then back to main app. */
    private fun handleBack() {
        try {
            val d = popupDialog
            if (d != null && d.isShowing) { d.dismiss(); return }
            if (::web.isInitialized && web.canGoBack()) { web.goBack(); return }
        } catch (_: Throwable) {}
        finish()
    }
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { handleBack() }

    override fun onPause() {
        super.onPause()
        try { CookieManager.getInstance().flush() } catch (_: Exception) {}
    }

    override fun onDestroy() {
        try { popup?.destroy() } catch (_: Exception) {}
        try { (web.parent as? ViewGroup)?.removeView(web); web.destroy() } catch (_: Exception) {}
        super.onDestroy()
    }

    companion object {
        const val MUSE_URL = "https://muse.ai"
        const val FILE_REQ = 4711
    }
}

// One activity class per slot process (manifest: android:process=":slotN").
class Slot1Activity : SlotActivity() { override val slotIndex = 1 }
class Slot2Activity : SlotActivity() { override val slotIndex = 2 }
class Slot3Activity : SlotActivity() { override val slotIndex = 3 }
class Slot4Activity : SlotActivity() { override val slotIndex = 4 }
class Slot5Activity : SlotActivity() { override val slotIndex = 5 }
class Slot6Activity : SlotActivity() { override val slotIndex = 6 }
class Slot7Activity : SlotActivity() { override val slotIndex = 7 }
class Slot8Activity : SlotActivity() { override val slotIndex = 8 }
class Slot9Activity : SlotActivity() { override val slotIndex = 9 }
class Slot10Activity : SlotActivity() { override val slotIndex = 10 }
