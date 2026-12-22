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

    private val pink = Color.rgb(236, 95, 168)
    private val coral = Color.rgb(244, 114, 140)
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
        installCrashHandler()
        empId = intent.getLongExtra("empId", -1)
        empName = intent.getStringExtra("empName") ?: "Muse account"
        empRole = intent.getStringExtra("empRole") ?: ""
        loginState = intent.getStringExtra("loginState") ?: "opened"
        if (loginState == "not") loginState = "opened"
        buildUi()
        if (intent.getBooleanExtra("clearAndFinish", false)) {
            clearSession { writeStatus("not"); toast("$empName ko session safa bhayo"); finish() }
            return
        }
        writeStatus(loginState)
        web.loadUrl(MUSE_URL)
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
        root.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.rgb(122, 52, 44), Color.rgb(62, 18, 48)))
        root.setOnApplyWindowInsetsListener { v, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars())
            v.setPadding(0, bars.top, 0, bars.bottom)
            insets
        }

        // Slim header: one row, fixed 56dp.
        val header = LinearLayout(this); header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        header.setPadding(dp(10), 0, dp(10), 0)
        header.addView(chip("‹ Pachhadi") { finish() })
        val titleCol = LinearLayout(this); titleCol.orientation = LinearLayout.VERTICAL
        titleCol.setPadding(dp(10), 0, dp(6), 0)
        titleCol.addView(tv("$empName · Slot $slotIndex", 16f,
            Color.rgb(255, 244, 238), bold = true).apply {
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
        titleCol.addView(tv(empRole.ifBlank { "Muse account" }, 11f,
            Color.rgb(238, 200, 198)).apply {
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
        header.addView(titleCol, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(chip("⟳ Feri") { errorBox.visibility = View.GONE; web.reload() })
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
        errorBox.addView(tv("Muse page khulena", 19f, Color.rgb(60, 44, 52), bold = true)
            .apply { gravity = Gravity.CENTER })
        errorBox.addView(tv("Internet check gara, feri try gara. Login yaha block bhayo bhane " +
            "browser ma kholera login gara — tara tyo session yo slot ma save hudaina, " +
            "tesaile pahila yahi feri try gara.", 14f, Color.rgb(100, 84, 92)).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(8), 0, dp(14)) })
        errorBox.addView(chip("Feri try gara", coral) {
            errorBox.visibility = View.GONE; web.loadUrl(MUSE_URL) })
        val eLp = FrameLayout.LayoutParams(-1, -2, Gravity.CENTER)
        eLp.setMargins(dp(24), 0, dp(24), 0)
        frame.addView(errorBox, eLp)
        root.addView(frame, LinearLayout.LayoutParams(-1, 0, 1f))

        // One-line status, tiny, above the bottom bar.
        statusTv = tv(statusLine(), 11.5f, Color.rgb(255, 220, 230), bold = true)
        statusTv.gravity = Gravity.CENTER; statusTv.maxLines = 1
        statusTv.ellipsize = android.text.TextUtils.TruncateAt.END
        statusTv.setPadding(dp(10), dp(4), dp(10), 0)
        root.addView(statusTv, LinearLayout.LayoutParams(-1, dp(22)))

        // Slim bottom action bar: single line, no overflow.
        val actions = LinearLayout(this); actions.orientation = LinearLayout.HORIZONTAL
        actions.gravity = Gravity.CENTER_VERTICAL
        actions.setPadding(dp(10), dp(4), dp(10), dp(8))
        val loginBtn = chip("✓ Login bhayo", coral) {
            loginState = "logged"; writeStatus("logged"); statusTv.text = statusLine()
            toast("$empName login bhayo bhanera mark bhayo")
        }
        actions.addView(loginBtn, LinearLayout.LayoutParams(0, -2, 1f))
        actions.addView(View(this), LinearLayout.LayoutParams(dp(8), 1))
        actions.addView(chip("Browser") { openInBrowser() })
        actions.addView(View(this), LinearLayout.LayoutParams(dp(8), 1))
        actions.addView(chip("Logout") { confirmClear() })
        root.addView(actions, LinearLayout.LayoutParams(-1, dp(58)))
        setContentView(root)
        root.requestApplyInsets()
    }

    private fun statusLine(): String = when (loginState) {
        "logged" -> "● Login bhaisakeko chha — session yo slot mai save chha"
        "not" -> "● Login bhako chhaina — mathi ko page ma login gara"
        else -> "● Login gara, sakepachi tala 'Login bhayo' thicha"
    }

    private fun chip(label: String, bg: Int = Color.argb(230, 110, 52, 72),
                     onClick: () -> Unit): TextView {
        val t = tv(label, 14f, Color.WHITE, bold = true)
        t.gravity = Gravity.CENTER; t.maxLines = 1; t.background = rounded(bg, 24)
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
                    .setNegativeButton("Banda gara") { _, _ -> pop.destroy(); popup = null }
                    .create()
                dialog.setOnDismissListener { try { pop.destroy() } catch (_: Exception) {}; popup = null }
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
            .setTitle("Logout garne ho — $empName?")
            .setMessage("Yo slot (Slot $slotIndex) ko matra login session clear hunchha. " +
                "Aru Muse account haru lai kehi hudaina. Feri login garnu parchha.")
            .setPositiveButton("Session safa gara") { _, _ ->
                clearSession {
                    loginState = "not"; writeStatus("not"); statusTv.text = statusLine()
                    toast("Session safa bhayo — feri login gara")
                    web.loadUrl(MUSE_URL)
                }
            }
            .setNegativeButton("Radda gara", null).show()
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
        } catch (_: Exception) { toast("Browser khulena") }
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

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (web.canGoBack()) web.goBack() else finish()
    }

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
