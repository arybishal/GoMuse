package app.himuse.office

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Employee(var id: Long, var name: String, var role: String, var skill: String,
                    var color: Int, var status: String, var lastActive: String, var report: String,
                    var slotIndex: Int = 0,          // 1..10 real login slot
                    var loginState: String = "not",  // not | opened | logged (user-confirmed)
                    var lastOpened: String = "")
data class TaskItem(var id: Long, var employeeId: Long, var title: String,
                    var status: String, var result: String,
                    var preparedText: String = "")  // relay message to paste into the slot
data class Msg(val sender: String, val text: String, val time: String, val color: Int, val own: Boolean = false)

class MainActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private var dark = true
    private var screen = "accounts"
    private var accountTab = "Muse"
    private var selectedId = -1L
    private var editingId = -1L
    private var formColor = 0
    private val employees = mutableListOf<Employee>()
    private val tasks = mutableListOf<TaskItem>()
    private val museMsgs = mutableListOf<Msg>()
    private val agentMsgs = mutableListOf<Msg>()
    private val warmSlots = mutableSetOf<Int>()   // slots opened this app session
    private var totalOpens = 0
    private val opensByDay = mutableMapOf<String, Int>()
    private var relayTaskIds: List<Long> = emptyList()
    private var relayTitle = ""
    private var updateDismissedVersion = ""   // "Pachi" = don't re-nag this session
    private var updateCheckInFlight = false
    private var pendingInstallFile: File? = null
    private var awaitingInstallPermission = false
    private var msgBox: LinearLayout? = null
    private var msgScroll: ScrollView? = null
    private var alive = true

    // palette
    private val pink = Color.rgb(236, 95, 168)
    private val coral = Color.rgb(244, 114, 140)
    private val orange = Color.rgb(238, 150, 70)
    private fun fg() = if (dark) Color.rgb(255, 244, 238) else Color.rgb(38, 48, 52)
    private fun sub() = if (dark) Color.rgb(238, 200, 198) else Color.rgb(92, 116, 112)
    private fun card() = if (dark) Color.argb(225, 92, 42, 66) else Color.WHITE
    private fun card2() = if (dark) Color.argb(225, 112, 54, 80) else Color.rgb(255, 255, 255)
    private fun pill() = if (dark) Color.argb(230, 110, 52, 72) else Color.WHITE
    private fun accent() = if (dark) pink else Color.rgb(20, 150, 130)
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun now() = SimpleDateFormat("HH.mm", Locale.US).format(Date())

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        installCrashHandler()
        load()
        show("accounts")
        showCrashIfAny()
        checkForUpdate(manual = false)   // every app open, silent on failure
    }
    override fun onDestroy() { alive = false; handler.removeCallbacksAndMessages(null); super.onDestroy() }
    override fun onResume() {
        super.onResume()
        if (applySlotStatusFiles()) { save(); show(screen) }
        if (awaitingInstallPermission) {
            awaitingInstallPermission = false
            val f = pendingInstallFile
            if (f != null && f.exists()) {
                if (Build.VERSION.SDK_INT < 26 || packageManager.canRequestPackageInstalls())
                    launchInstall(f)
                else toast("Install permission chahinchha — Settings bata GoMuse lai allow gara, ani Settings → App Update bata feri try gara")
            }
        }
    }

    // ---------- crash safety ----------
    private fun installCrashHandler() {
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try {
                val sw = StringWriter(); e.printStackTrace(PrintWriter(sw))
                File(filesDir, "crash.txt").writeText("GoMuse crash ${Date()}\n$sw")
            } catch (_: Exception) {}
            prev?.uncaughtException(t, e)
        }
    }
    private fun showCrashIfAny() {
        val f = File(filesDir, "crash.txt")
        if (f.exists()) {
            val txt = try { f.readText().take(1500) } catch (_: Exception) { "" }
            f.delete()
            if (txt.isNotBlank()) AlertDialog.Builder(this)
                .setTitle("GoMuse crashed last time")
                .setMessage(txt).setPositiveButton("OK", null).show()
        }
    }

    // ---------- persistence ----------
    private fun prefs() = getSharedPreferences("himuse", Context.MODE_PRIVATE)
    private fun load() {
        dark = prefs().getBoolean("dark", true)
        totalOpens = prefs().getInt("totalOpens", 0)
        try {
            val od = JSONObject(prefs().getString("opensByDay", "{}"))
            od.keys().forEach { opensByDay[it] = od.optInt(it) }
        } catch (_: Exception) {}
        val ea = prefs().getString("employees", null)
        if (ea == null) {
            // Fresh install starts completely empty.
            save()
            return
        }
        val purgedIds = mutableSetOf<Long>()
        val arr = JSONArray(ea)
        for (i in 0 until arr.length()) { val o = arr.getJSONObject(i)
            val id = o.getLong("id")
            val slot = o.optInt("slot", 0)
            // Migration (v0.2.1): purge old pre-filled employees that were
            // never converted to a real login slot. Anything with a real
            // slot (1..10) is a real account and is always kept, even if it
            // started pre-filled and was converted by logging in.
            val wasPreFilled = o.optBoolean("example", id in 1L..4L)
            if (wasPreFilled && slot !in 1..10) { purgedIds.add(id); continue }
            employees.add(Employee(id, o.getString("name"), o.getString("role"),
                o.getString("skill"), o.getInt("color"), o.getString("status"),
                o.getString("last"), o.getString("report"),
                slotIndex = slot,
                loginState = o.optString("login", "not"),
                lastOpened = o.optString("opened", ""))) }
        val ta = JSONArray(prefs().getString("tasks", "[]"))
        for (i in 0 until ta.length()) { val o = ta.getJSONObject(i)
            if (o.getLong("emp") in purgedIds) continue
            tasks.add(TaskItem(o.getLong("id"), o.getLong("emp"), o.getString("title"),
                o.getString("status"), o.getString("result"), o.optString("prepared", ""))) }
        if (purgedIds.isNotEmpty()) {
            purgedIds.forEach { id ->
                try { File(filesDir, "slot_status_$id.json").delete() } catch (_: Exception) {}
            }
            save()
        }
    }
    private fun save() {
        val ea = JSONArray()
        employees.forEach { e -> ea.put(JSONObject().put("id", e.id).put("name", e.name)
            .put("role", e.role).put("skill", e.skill).put("color", e.color)
            .put("status", e.status).put("last", e.lastActive).put("report", e.report)
            .put("slot", e.slotIndex)
            .put("login", e.loginState).put("opened", e.lastOpened)) }
        val ta = JSONArray()
        tasks.forEach { t -> ta.put(JSONObject().put("id", t.id).put("emp", t.employeeId)
            .put("title", t.title).put("status", t.status).put("result", t.result).put("prepared", t.preparedText)) }
        val od = JSONObject(); opensByDay.forEach { (k, v) -> od.put(k, v) }
        prefs().edit().putBoolean("dark", dark).putString("employees", ea.toString())
            .putString("tasks", ta.toString()).putInt("totalOpens", totalOpens)
            .putString("opensByDay", od.toString()).apply()
    }
    // ---------- Muse account slots (core concept) ----------
    private fun loginLabel(e: Employee): String = when (e.loginState) {
        "logged" -> "● Logged in · Slot ${e.slotIndex}" +
            if (e.lastOpened.isNotBlank()) " · opened ${e.lastOpened}" else ""
        "opened" -> "● Login page opened · Slot ${e.slotIndex} — login confirm baki"
        else -> "● Not logged in · Slot ${e.slotIndex} — tap garera login gara"
    }
    private fun freeSlot(): Int {
        val used = employees.map { it.slotIndex }.toSet()
        return (1..10).firstOrNull { it !in used } ?: 0
    }
    private fun slotClass(slot: Int): Class<*> = when (slot) {
        1 -> Slot1Activity::class.java; 2 -> Slot2Activity::class.java
        3 -> Slot3Activity::class.java; 4 -> Slot4Activity::class.java
        5 -> Slot5Activity::class.java; 6 -> Slot6Activity::class.java
        7 -> Slot7Activity::class.java; 8 -> Slot8Activity::class.java
        9 -> Slot9Activity::class.java; else -> Slot10Activity::class.java
    }
    /** Open this employee's own Muse session (isolated process/profile). */
    private fun openSlot(e: Employee, clearAndFinish: Boolean = false) {
        if (e.slotIndex !in 1..10) { toast("${e.name} ko login slot chhaina — Add Muse Account bata naya slot banaune"); return }
        warmSlots.add(e.slotIndex)
        e.lastOpened = now(); e.lastActive = now()
        if (e.loginState == "not") e.loginState = "opened"
        totalOpens++
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        opensByDay[day] = (opensByDay[day] ?: 0) + 1
        save()
        val i = Intent(this, slotClass(e.slotIndex))
        i.putExtra("empId", e.id); i.putExtra("empName", e.name)
        i.putExtra("empRole", e.role); i.putExtra("loginState", e.loginState)
        i.putExtra("clearAndFinish", clearAndFinish)
        startActivity(i)
    }
    /** Slot processes report login status via atomic files; main process is
     *  the only writer of employees/tasks (no multi-process prefs). */
    private fun applySlotStatusFiles(): Boolean {
        var changed = false
        employees.forEach { e ->
            val f = File(filesDir, "slot_status_${e.id}.json")
            if (f.exists()) {
                try {
                    val o = JSONObject(f.readText())
                    val state = o.optString("loginState", e.loginState)
                    if (state != e.loginState) { e.loginState = state; changed = true }
                } catch (_: Exception) {}
            }
        }
        return changed
    }
    private fun preparedTaskText(e: Employee, instruction: String): String =
        "Hi ${e.name}, timi GoMuse office ko ${e.role} hau.\n" +
        "Timro responsibility: ${e.skill}\n\n" +
        "Task: $instruction\n\n" +
        "Afno responsibility ko part matra gara. Sakepachi report yesto format ma deu:\n" +
        "REPORT — ${e.name} (${e.role}): <ke garyau, result ke bhayo, next step ke chha>"
    private fun copyText(label: String, text: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        toast("Copy bhayo — slot kholera paste gara")
    }
    // ---------- ui helpers ----------
    private fun bgGrad(top: Int, bottom: Int): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(top, bottom))
    private fun rounded(color: Int, radius: Int, stroke: Int = 0): GradientDrawable {
        val g = GradientDrawable(); g.shape = GradientDrawable.RECTANGLE
        g.cornerRadius = dp(radius).toFloat(); g.setColor(color)
        if (stroke != 0) g.setStroke(dp(1), stroke)
        return g
    }
    private fun circleBg(color: Int, stroke: Int = 0): GradientDrawable {
        val g = GradientDrawable(); g.shape = GradientDrawable.OVAL; g.setColor(color)
        if (stroke != 0) g.setStroke(dp(3), stroke)
        return g
    }
    private fun tv(text: String, size: Float, color: Int, bold: Boolean = false, serif: Boolean = false): TextView {
        val t = TextView(this); t.text = text; t.textSize = size; t.setTextColor(color)
        t.typeface = when { serif && bold -> Typeface.create(Typeface.SERIF, Typeface.BOLD)
            serif -> Typeface.SERIF; bold -> Typeface.DEFAULT_BOLD; else -> Typeface.DEFAULT }
        return t
    }
    private fun col(vararg views: View): LinearLayout {
        val l = LinearLayout(this); l.orientation = LinearLayout.VERTICAL
        views.forEach { l.addView(it) }; return l
    }
    private fun row(vararg views: View): LinearLayout {
        val l = LinearLayout(this); l.orientation = LinearLayout.HORIZONTAL
        l.gravity = Gravity.CENTER_VERTICAL
        views.forEach { l.addView(it) }; return l
    }
    private fun lp(w: Int, h: Int, l: Int = 0, t: Int = 0, r: Int = 0, b: Int = 0): LinearLayout.LayoutParams {
        val p = LinearLayout.LayoutParams(if (w < 0) w else dp(w), if (h < 0) h else dp(h))
        p.setMargins(dp(l), dp(t), dp(r), dp(b)); return p
    }
    private fun weightLp(weight: Float, h: Int = ViewGroup.LayoutParams.WRAP_CONTENT): LinearLayout.LayoutParams {
        val p = LinearLayout.LayoutParams(0, h, weight); return p
    }
    private fun spacer(h: Int): View { val v = View(this); v.layoutParams = lp(1, h); return v }
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
    private fun toastShort(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
    private fun avatar(name: String, color: Int, size: Int): TextView {
        val t = tv(name.take(1).uppercase(), size * 0.42f, Color.WHITE, bold = true)
        t.gravity = Gravity.CENTER; t.background = circleBg(color)
        t.layoutParams = lp(size, size); return t
    }
    private fun iconCircle(icon: String, bg: Int, fgColor: Int, size: Int = 52, onClick: () -> Unit): TextView {
        val t = tv(icon, 20f, fgColor, bold = true); t.gravity = Gravity.CENTER
        t.background = circleBg(bg); t.layoutParams = lp(size, size)
        t.isClickable = true; t.setOnClickListener { onClick() }; return t
    }
    private fun logoView(size: Int): TextView {
        val t = tv("◉", size * 0.55f, Color.rgb(110, 200, 255), bold = true)
        t.gravity = Gravity.CENTER; t.background = rounded(Color.rgb(18, 16, 48), 16)
        t.layoutParams = lp(size, size); return t
    }
    private fun accentLine(): View {
        val v = View(this); v.background = rounded(accent(), 3); v.layoutParams = lp(52, 5, 2, 6, 0, 8); return v
    }
    private fun screenRoot(main: Boolean): Pair<FrameLayout, LinearLayout> {
        val root = FrameLayout(this)
        root.background = if (dark) bgGrad(Color.rgb(122, 52, 44), Color.rgb(62, 18, 48))
                          else bgGrad(Color.rgb(196, 232, 222), Color.rgb(214, 240, 232))
        val scroll = ScrollView(this); scroll.isFillViewport = true
        scroll.clipToPadding = false
        val content = LinearLayout(this); content.orientation = LinearLayout.VERTICAL
        // Bottom inset > nav height (120dp) so the last line/button always
        // scrolls fully clear of the floating bottom navigation.
        content.setPadding(dp(20), dp(18), dp(20), if (main) dp(152) else dp(24))
        scroll.addView(content); root.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        if (main) root.addView(bottomNav(), FrameLayout.LayoutParams(-1, dp(120), Gravity.BOTTOM))
        return root to content
    }
    private fun bottomNav(): FrameLayout {
        val wrap = FrameLayout(this)
        val bar = LinearLayout(this); bar.orientation = LinearLayout.HORIZONTAL
        // Bottom-align cells so every label shares one baseline low in the
        // bar, fully below the raised centre button (never covered by it).
        bar.gravity = Gravity.BOTTOM
        bar.setPadding(0, dp(6), 0, dp(10))
        bar.background = rounded(if (dark) Color.argb(240, 52, 24, 42) else Color.WHITE, 40,
            if (dark) Color.argb(70, 255, 255, 255) else Color.argb(30, 0, 0, 0))
        val items = listOf("Accounts" to "accounts", "Office" to "office", "Monitor" to "monitor",
            "Sessions" to "sessions", "Settings" to "settings")
        val icons = listOf("◉", "⌂", "", "▦", "⚙")
        items.forEachIndexed { i, (label, scr) ->
            val cell = LinearLayout(this); cell.orientation = LinearLayout.VERTICAL
            cell.gravity = Gravity.CENTER; cell.isClickable = true
            cell.setOnClickListener { show(scr) }
            if (i != 2) cell.addView(tv(icons[i], 19f, fg()).apply { gravity = Gravity.CENTER })
            else cell.addView(spacer(34))
            val active = screen == scr
            cell.addView(tv(label, 12.5f, if (active) fg() else sub(), bold = active).apply {
                gravity = Gravity.CENTER; isSingleLine = true })
            val dot = View(this); dot.background = circleBg(if (active) pink else Color.TRANSPARENT)
            dot.layoutParams = lp(6, 6, 0, 3); cell.addView(dot)
            bar.addView(cell, weightLp(1f))
        }
        val barLp = FrameLayout.LayoutParams(-1, dp(80), Gravity.BOTTOM)
        barLp.setMargins(dp(14), 0, dp(14), dp(12)); wrap.addView(bar, barLp)
        val centre = tv("∿", 30f, Color.WHITE, bold = true); centre.gravity = Gravity.CENTER
        centre.background = circleBg(coral, Color.WHITE); centre.isClickable = true
        centre.setOnClickListener { show("monitor") }
        // 64dp raised button: overlaps the bar top only, its bottom edge
        // stays above the Monitor label baseline row.
        val cLp = FrameLayout.LayoutParams(dp(64), dp(64), Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        wrap.addView(centre, cLp)
        return wrap
    }
    private fun headerRow(title: String, subtitle: String): LinearLayout {
        val l = col(tv(title, 42f, fg(), serif = true), accentLine(),
            tv(subtitle, 12.5f, sub(), bold = true))
        return l
    }
    private fun backHeader(title: String, backTo: String): LinearLayout {
        val back = iconCircle("‹", pill(), fg(), 46) { show(backTo) }
        val t = tv(title, 26f, fg(), bold = true); t.layoutParams = lp(-2, -2, 14)
        return row(back, t)
    }

    fun show(scr: String) {
        screen = scr; msgBox = null; msgScroll = null
        when (scr) {
            "accounts" -> homeScreen()
            "office" -> officeScreen()
            "monitor" -> monitorScreen()
            "sessions" -> sessionsScreen()
            "settings" -> settingsScreen()
            "museTalk" -> museTalkScreen()
            "agentTalk" -> agentTalkScreen()
            "broadcast" -> broadcastScreen()
            "features" -> featuresScreen()
            "employee" -> employeeScreen()
            "addEmployee" -> employeeFormScreen()
            "relay" -> relayScreen()
            else -> homeScreen()
        }
    }

    // ---------- HOME / ACCOUNTS ----------
    private fun homeScreen() {
        val (root, c) = screenRoot(true)
        val top = row(iconCircle("☰", pill(), fg()) { show("settings") },
            View(this).apply { layoutParams = weightLp(1f) },
            iconCircle(if (dark) "♡" else "♥", pill(), fg()) {
                dark = !dark; save(); show("accounts")
                toast(if (dark) "Dark theme" else "Light mint theme")
            })
        c.addView(top)
        val titleRow = row(col(tv("GoMuse", 46f, fg(), serif = true), accentLine(),
            tv("YOUR VIRTUAL AI OFFICE", 12.5f, sub(), bold = true)).apply { layoutParams = weightLp(1f) },
            logoView(58))
        titleRow.layoutParams = lp(-1, -2, 0, 10)
        c.addView(titleRow)
        // quick actions 2x2
        val actions = listOf("➤" to "Broadcast" to "broadcast", "▭" to "Muse Talk" to "museTalk",
            "◉" to "Agent Talk" to "agentTalk", "✦" to "Features" to "features")
        for (r in 0..1) {
            val rowL = LinearLayout(this); rowL.orientation = LinearLayout.HORIZONTAL
            rowL.layoutParams = lp(-1, -2, 0, 12)
            for (colI in 0..1) {
                val (iconLabel, scr) = actions[r * 2 + colI]
                val chip = row(iconCircle(iconLabel.first, if (dark) Color.argb(90, 236, 95, 168)
                        else Color.rgb(210, 240, 232), fg(), 40) { show(scr) },
                    tv(iconLabel.second, 16f, fg(), bold = true).apply { layoutParams = lp(-2, -2, 10) })
                chip.background = rounded(pill(), 35); chip.setPadding(dp(10), dp(8), dp(10), dp(8))
                chip.isClickable = true; chip.setOnClickListener { show(scr) }
                val p = weightLp(1f); p.setMargins(if (colI == 0) 0 else dp(10), 0, 0, 0)
                rowL.addView(chip, p)
            }
            c.addView(rowL)
        }
        // Pixel Office card
        val officeCard = LinearLayout(this); officeCard.orientation = LinearLayout.HORIZONTAL
        officeCard.gravity = Gravity.CENTER_VERTICAL
        officeCard.background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(Color.rgb(244, 176, 92), Color.rgb(222, 128, 54))).apply { cornerRadius = dp(28).toFloat() }
        officeCard.setPadding(dp(20), dp(18), dp(20), dp(18))
        officeCard.layoutParams = lp(-1, -2, 0, 18)
        val ocText = col(tv("Pixel Office", 30f, Color.rgb(255, 250, 240), serif = true),
            tv(if (employees.isEmpty()) "0 AI staff · Add your first Muse account" else "${employees.count { it.loginState == "logged" }} logged-in · ${employees.size} AI staff ready to work", 14f, Color.rgb(255, 238, 214)),
            tv("Open Office", 13.5f, Color.rgb(150, 82, 30), bold = true).apply {
                background = rounded(Color.rgb(255, 244, 226), 20)
                setPadding(dp(14), dp(6), dp(14), dp(6)); layoutParams = lp(-2, -2, 0, 10)
            })
        ocText.layoutParams = weightLp(1f)
        officeCard.addView(ocText); officeCard.addView(logoView(72))
        officeCard.isClickable = true; officeCard.setOnClickListener { show("office") }
        c.addView(officeCard)
        // Unmissable primary action: add a real Muse account slot.
        c.addView(addAccountButton(16))
        c.addView(tv("Tap ＋ Add Muse Account → name/role halne → Muse login page khulchha → " +
            "afno account login garne → tyo account timro AI employee banchha.",
            12.5f, sub()).apply { layoutParams = lp(-1, -2, 4, 8) })
        // Muse Accounts
        val accHead = row(tv("Muse Accounts", 27f, fg(), serif = true).apply { layoutParams = weightLp(1f) },
            tv("${employees.size} cards", 12.5f, fg()).apply {
                background = rounded(card(), 16); setPadding(dp(12), dp(5), dp(12), dp(5)) })
        accHead.layoutParams = lp(-1, -2, 0, 22); c.addView(accHead)
        val tabs = LinearLayout(this); tabs.orientation = LinearLayout.HORIZONTAL
        tabs.layoutParams = lp(-1, -2, 0, 10)
        // Equal-weight tab cells: labels can never be squeezed/ellipsised
        // by each other or by the fixed-size search button (v0.3.0 showed
        // "So-" / "Agent" on narrow screens).
        listOf("Muse", "Social", "Agent AI").forEach { tab ->
            val cell = col(tv(tab, 16f, if (accountTab == tab) fg() else sub(), bold = accountTab == tab)
                    .apply { isSingleLine = true },
                View(this).apply { background = rounded(if (accountTab == tab) accent() else Color.TRANSPARENT, 3)
                    layoutParams = lp(42, 4, 0, 5) })
            cell.isClickable = true; cell.setOnClickListener { accountTab = tab; show("accounts") }
            tabs.addView(cell, weightLp(1f))
        }
        tabs.addView(iconCircle("⌕", pill(), fg(), 44) { toast("Search employees — coming later") })
        c.addView(tabs)
        when (accountTab) {
            "Muse" -> {
                if (employees.isEmpty()) {
                    c.addView(infoCard("No Muse accounts yet",
                        "Tap ＋ Add Muse Account above, give the employee a name and role, " +
                        "then log in with your real Muse account. Each account gets its own " +
                        "separate login session slot (max 10)."))
                }
                employees.forEach { e -> c.addView(employeeCard(e)) }
                if (employees.isNotEmpty()) c.addView(addAccountButton(16))
                c.addView(tv("Harek slot = euta real Muse account, afnai separate login session. Max 10 account slots.",
                    12.5f, sub()).apply { layoutParams = lp(-1, -2, 4, 10) })
            }
            "Social" -> c.addView(infoCard("Social accounts",
                "Connect social accounts as employees in a later version. Muse account slots and Agent AI work now."))
            else -> {
                listOf("Muse" to pink, "Gemini" to Color.rgb(90, 160, 230),
                    "ChatGPT" to Color.rgb(80, 190, 140), "Claude" to orange).forEach { (name, colr) ->
                    val cardL = row(avatar(name, colr, 52),
                        col(tv(name, 18f, fg(), bold = true),
                            tv("Agent Talk member · simulated, API keys next", 13f, sub())).apply {
                            layoutParams = lp(-2, -2, 14) })
                    cardL.background = rounded(card(), 24); cardL.setPadding(dp(16), dp(12), dp(16), dp(12))
                    cardL.layoutParams = lp(-1, -2, 0, 12); cardL.isClickable = true
                    cardL.setOnClickListener { show("agentTalk") }
                    c.addView(cardL)
                }
            }
        }
        setContentView(root)
    }
    private fun employeeCard(e: Employee): LinearLayout {
        val cardL = row(avatar(e.name, e.color, 56),
            col(tv(e.name, 19f, fg(), bold = true),
                tv(loginLabel(e), 13f, if (e.loginState == "logged") accent() else sub(), bold = true),
                tv("${e.role} · Last active ${e.lastActive}", 13f, sub()))
                .apply { layoutParams = lp(-2, -2, 14).apply { weight = 1f; width = 0 } },
            iconCircle("···", pill(), fg(), 44) { selectedId = e.id; show("employee") })
        cardL.background = rounded(card(), 26); cardL.setPadding(dp(16), dp(13), dp(16), dp(13))
        cardL.layoutParams = lp(-1, -2, 0, 12); cardL.isClickable = true
        cardL.setOnClickListener { openSlot(e) }
        return cardL
    }
    private fun infoCard(title: String, body: String): LinearLayout {
        val l = col(tv(title, 18f, fg(), bold = true),
            tv(body, 14.5f, sub()).apply { layoutParams = lp(-1, -2, 0, 6) })
        l.background = rounded(card(), 26); l.setPadding(dp(18), dp(16), dp(18), dp(16))
        l.layoutParams = lp(-1, -2, 0, 14); return l
    }

    /** Big unmissable Add Muse Account button, reused on Home, empty
     *  states, Pixel Office, Broadcast and Monitor. */
    private fun addAccountButton(topMargin: Int = 16): TextView {
        val add = tv("＋  Add Muse Account", 17.5f, Color.WHITE, bold = true)
        add.gravity = Gravity.CENTER; add.background = rounded(coral, 28)
        add.setPadding(dp(16), dp(16), dp(16), dp(16))
        add.layoutParams = lp(-1, -2, 0, topMargin)
        add.isClickable = true
        add.setOnClickListener { editingId = -1; formColor = 0; show("addEmployee") }
        return add
    }

    // ---------- PIXEL OFFICE ----------
    private fun officeScreen() {
        val (root, c) = screenRoot(true)
        c.addView(headerRow("Pixel Office", "YOUR VIRTUAL AI OFFICE — TAP A WORKER TO OPEN"))
        val view = PixelOfficeView(this)
        val latest = tasks.lastOrNull { it.status == "Done" }
        view.bubbleText = latest?.let { "${empName(it.employeeId)}: ${it.result}" }
            ?: employees.firstOrNull { it.report != "No report yet" }?.let { "${it.name}: ${it.report}" }
            ?: if (employees.isEmpty()) "No staff yet — add account" else "Discussion: No report"
        view.workers = employees.map { OfficeWorker(it.name, it.color, it.status) }
        view.onTap = { w ->
            val e = employees.firstOrNull { it.name == w.name }
            if (e != null) AlertDialog.Builder(this).setTitle("${e.name} — ${e.role}")
                .setMessage("${loginLabel(e)}\nStatus: ${e.status}\nLast active: ${e.lastActive}\n\nLatest report:\n${e.report}")
                .setPositiveButton("Open Muse session") { _, _ -> openSlot(e) }
                .setNeutralButton("Detail") { _, _ -> selectedId = e.id; show("employee") }
                .setNegativeButton("Close", null).show()
        }
        view.layoutParams = lp(-1, 400, 0, 18)
        c.addView(view)
        if (employees.isEmpty()) {
            c.addView(infoCard("Office khali chha",
                "Kunai Muse account add bhako chhaina. Pahilo account add gara — login garepachi " +
                "tyo employee yaha pixel worker bhayera aauchha."))
            c.addView(addAccountButton(14))
        }
        c.addView(tv("A pixel-art office floor plan: pixel sprite workers type in the work area, " +
            "then walk the hallway to the meeting room, kitchen, lounge, or boss office. Their speech " +
            "bubbles show the task/status from each slot's latest report — not real-time monitoring. " +
            "Staff count follows your Muse slots (${employees.size} now). Tap a worker to open them.",
            14.5f, if (dark) Color.rgb(246, 224, 220) else fg()).apply { layoutParams = lp(-1, -2, 0, 18) })
        c.addView(tv("Office window weather: Bright morning", 14.5f, fg(), bold = true)
            .apply { layoutParams = lp(-1, -2, 0, 14) })
        val btn = tv("✦  Office: meetings, photo, sound, seasonal", 15f, fg(), bold = true)
        btn.gravity = Gravity.CENTER; btn.background = rounded(card(), 30)
        btn.setPadding(dp(14), dp(16), dp(14), dp(16)); btn.layoutParams = lp(-1, -2, 0, 14)
        btn.isClickable = true
        btn.setOnClickListener { toast("Office events come in v0.4 — workers already move and report here.") }
        c.addView(btn)
        setContentView(root)
    }
    private fun empName(id: Long) = employees.firstOrNull { it.id == id }?.name ?: "Employee"

    // ---------- MONITOR ----------
    private fun monitorScreen() {
        val (root, c) = screenRoot(true)
        c.addView(headerRow("Monitor", "ACCOUNTS LINKED ON THIS DEVICE"))
        val summary = LinearLayout(this); summary.orientation = LinearLayout.VERTICAL
        summary.background = rounded(card(), 28); summary.setPadding(dp(18), dp(16), dp(18), dp(16))
        summary.layoutParams = lp(-1, -2, 0, 18)
        summary.addView(row(tv("Session Summary", 19f, fg(), bold = true).apply { layoutParams = weightLp(1f) },
            tv("$totalOpens slot opens total", 12f, Color.rgb(255, 205, 228)).apply {
                background = rounded(Color.argb(80, 236, 95, 168), 16)
                setPadding(dp(10), dp(4), dp(10), dp(4)) }))
        val done = tasks.count { it.status == "Done" }
        val realSlots = employees
        val linked = realSlots.count { it.loginState == "logged" }
        val stats = listOf("Profiles" to "${employees.size} Accounts",
            "Session data" to "$linked/${realSlots.size} linked",
            "Warm Tabs" to "${warmSlots.size} Warm", "Total Opens" to "${totalOpens}×")
        for (r in 0..1) {
            val rowL = LinearLayout(this); rowL.orientation = LinearLayout.HORIZONTAL
            rowL.layoutParams = lp(-1, -2, 0, 12)
            for (colI in 0..1) {
                val (lab, val_) = stats[r * 2 + colI]
                val cell = col(tv(lab, 13f, sub()), tv(val_, 21f, fg(), bold = true))
                cell.background = rounded(card2(), 20); cell.setPadding(dp(14), dp(10), dp(14), dp(10))
                val p = weightLp(1f); p.setMargins(if (colI == 0) 0 else dp(10), 0, 0, 0)
                rowL.addView(cell, p)
            }
            summary.addView(rowL)
        }
        c.addView(summary)
        // 7-day activity
        val chart = LinearLayout(this); chart.orientation = LinearLayout.VERTICAL
        chart.background = rounded(card(), 28); chart.setPadding(dp(18), dp(16), dp(18), dp(16))
        chart.layoutParams = lp(-1, -2, 0, 16)
        chart.addView(tv("7-Day Session Activity", 19f, fg(), bold = true))
        val bars = LinearLayout(this); bars.orientation = LinearLayout.HORIZONTAL
        bars.gravity = Gravity.BOTTOM; bars.layoutParams = lp(-1, 150, 0, 12)
        val cal = java.util.Calendar.getInstance()
        val dayFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val nameFmt = SimpleDateFormat("EEE", Locale.US)
        val last7 = (6 downTo 0).map { back ->
            val c2 = cal.clone() as java.util.Calendar
            c2.add(java.util.Calendar.DAY_OF_YEAR, -back)
            nameFmt.format(c2.time) to (opensByDay[dayFmt.format(c2.time)] ?: 0)
        }
        val maxV = maxOf(1, last7.maxOf { it.second })
        last7.forEach { (day, v) ->
                val cell = LinearLayout(this); cell.orientation = LinearLayout.VERTICAL
                cell.gravity = Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM
                cell.addView(tv("$v", 13f, fg(), bold = true).apply { gravity = Gravity.CENTER })
                val bar = View(this)
                bar.background = rounded(if (v > 0) Color.rgb(244, 140, 90) else Color.rgb(236, 95, 120), 8)
                bar.layoutParams = lp(26, if (v > 0) maxOf(14, 96 * v / maxV) else 7, 0, 4)
                cell.addView(bar)
                cell.addView(tv(day, 12.5f, sub()).apply { gravity = Gravity.CENTER; layoutParams = lp(-2, -2, 0, 5) })
                bars.addView(cell, weightLp(1f))
            }
        chart.addView(bars); c.addView(chart)
        // All slots progress
        val prog = LinearLayout(this); prog.orientation = LinearLayout.VERTICAL
        prog.background = rounded(card(), 28); prog.setPadding(dp(18), dp(16), dp(18), dp(16))
        prog.layoutParams = lp(-1, -2, 0, 16)
        prog.addView(tv("REPORT MONITOR — PROGRESS", 12f, sub(), bold = true))
        prog.addView(tv("All Slots Progress", 21f, fg(), bold = true).apply { layoutParams = lp(-1, -2, 0, 4) })
        prog.addView(tv("Harek slot ko report yaha aauchha. $linked of ${realSlots.size} Muse accounts " +
            "logged in chhan. Tasks done: $done of ${tasks.size}.", 13.5f, sub())
            .apply { layoutParams = lp(-1, -2, 0, 6) })
        if (employees.isEmpty()) {
            prog.addView(tv("No Muse accounts yet — 0 linked, 0 warm, 0 opens. Pahilo account add gara.",
                14f, fg()).apply { layoutParams = lp(-1, -2, 0, 10) })
            prog.addView(addAccountButton(12))
        }
        employees.forEach { e ->
            val eTasks = tasks.filter { it.employeeId == e.id }
            val line = row(avatar(e.name, e.color, 42),
                col(tv("${e.name} · ${e.status}", 15.5f, fg(), bold = true),
                    tv(loginLabel(e), 12.5f, sub()),
                    tv(e.report, 13f, sub()),
                    tv(if (eTasks.isEmpty()) "No tasks assigned" else
                        eTasks.joinToString("\n") { "• ${it.title} — ${it.status}" }, 13f, sub()))
                    .apply { layoutParams = lp(-2, -2, 12).apply { weight = 1f; width = 0 } })
            line.layoutParams = lp(-1, -2, 0, 14); line.isClickable = true
            line.setOnClickListener { selectedId = e.id; show("employee") }
            prog.addView(line)
        }
        c.addView(prog)
        setContentView(root)
    }

    // ---------- CHAT COMMON ----------
    private fun chatLayout(header: View, tabs: View?, msgs: List<Msg>, hint: String,
                           sendLabel: String, yellow: Boolean,
                           meta: String?, emptyText: String? = null,
                           onSend: (String) -> Unit): FrameLayout {
        val root = FrameLayout(this)
        root.background = if (yellow) bgGrad(Color.rgb(26, 24, 28), Color.rgb(18, 16, 20))
            else if (dark) bgGrad(Color.rgb(110, 46, 52), Color.rgb(58, 16, 50))
            else bgGrad(Color.rgb(196, 232, 222), Color.rgb(214, 240, 232))
        val colL = LinearLayout(this); colL.orientation = LinearLayout.VERTICAL
        colL.addView(header)
        if (tabs != null) colL.addView(tabs)
        val scroll = ScrollView(this); scroll.isFillViewport = true
        val box = LinearLayout(this); box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(16), dp(14), dp(16), dp(14))
        scroll.addView(box)
        colL.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        msgBox = box; msgScroll = scroll
        if (msgs.isEmpty() && emptyText != null) {
            val empty = tv(emptyText, 15f, if (yellow) Color.rgb(220, 214, 200) else sub())
            empty.gravity = Gravity.CENTER; empty.tag = "emptyState"
            empty.setPadding(dp(24), dp(40), dp(24), dp(24))
            box.addView(empty)
        }
        msgs.forEach { addMsgView(it, yellow) }
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
        if (meta != null) colL.addView(tv(meta, 12.5f, if (yellow) Color.GRAY else sub())
            .apply { setPadding(dp(20), dp(4), dp(20), 0) })
        val composer = LinearLayout(this); composer.orientation = LinearLayout.HORIZONTAL
        composer.gravity = Gravity.CENTER_VERTICAL
        composer.setPadding(dp(16), dp(10), dp(16), dp(16))
        val input = EditText(this); input.hint = hint; input.textSize = 15.5f
        input.setTextColor(if (yellow || !dark) Color.rgb(50, 44, 40) else Color.rgb(255, 240, 238))
        input.setHintTextColor(Color.rgb(150, 140, 138))
        input.background = rounded(if (yellow || !dark) Color.rgb(255, 252, 246)
            else Color.argb(240, 74, 32, 58), 32)
        input.setPadding(dp(20), dp(14), dp(20), dp(14))
        input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        composer.addView(input, weightLp(1f))
        val send = tv(sendLabel, 16f, if (yellow) Color.rgb(30, 28, 24) else Color.WHITE, bold = true)
        send.gravity = Gravity.CENTER
        send.background = if (yellow) circleBg(Color.rgb(250, 205, 30)) else rounded(Color.rgb(244, 130, 110), 32)
        send.layoutParams = lp(if (yellow) 58 else 84, 58, 10)
        send.isClickable = true
        send.setOnClickListener {
            val text = input.text.toString().trim()
            if (text.isEmpty()) { toast("Write something first"); return@setOnClickListener }
            input.setText(""); onSend(text)
        }
        composer.addView(send)
        colL.addView(composer)
        root.addView(colL, FrameLayout.LayoutParams(-1, -1))
        return root
    }
    private fun addMsgView(m: Msg, yellow: Boolean = false) {
        val box = msgBox ?: return
        box.findViewWithTag<View>("emptyState")?.let { box.removeView(it) }
        val line = LinearLayout(this); line.orientation = LinearLayout.HORIZONTAL
        line.layoutParams = lp(-1, -2, 0, 12)
        if (m.own) {
            line.gravity = Gravity.END
            val bubble = col(tv("You · Leader", 13f, Color.rgb(90, 60, 20), bold = true),
                tv(m.text, 15f, Color.rgb(60, 44, 52)).apply { layoutParams = lp(-2, -2, 0, 3) })
            bubble.background = rounded(Color.rgb(255, 226, 160), 22)
            bubble.setPadding(dp(16), dp(11), dp(16), dp(11))
            bubble.layoutParams = LinearLayout.LayoutParams(dp(270), -2)
            line.addView(bubble)
        } else {
            line.addView(avatar(m.sender, m.color, 44))
            val bubble = col(
                row(tv(m.sender, 14.5f, Color.rgb(50, 44, 40), bold = true).apply { layoutParams = weightLp(1f) },
                    tv(m.time, 12f, Color.rgb(150, 140, 128))),
                tv(m.text, 15f, Color.rgb(80, 72, 66)).apply { layoutParams = lp(-2, -2, 0, 3) })
            bubble.background = rounded(Color.rgb(255, 252, 246), 22)
            bubble.setPadding(dp(16), dp(11), dp(16), dp(11))
            val p = LinearLayout.LayoutParams(0, -2, 1f); p.setMargins(dp(10), 0, dp(24), 0)
            line.addView(bubble, p)
        }
        box.addView(line)
        msgScroll?.post { msgScroll?.fullScroll(View.FOCUS_DOWN) }
    }
    private fun pushMsg(list: MutableList<Msg>, m: Msg, yellow: Boolean = false) {
        list.add(m); if (alive) addMsgView(m, yellow)
    }
    private fun later(ms: Long, block: () -> Unit) {
        handler.postDelayed({ if (alive) block() }, ms)
    }

    // ---------- MUSE TALK ----------
    private fun museTalkScreen() {
        val header = LinearLayout(this); header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        header.background = rounded(Color.rgb(250, 205, 30), 0)
        header.setPadding(dp(16), dp(16), dp(16), dp(16))
        header.addView(tv("‹", 30f, Color.rgb(30, 28, 24), bold = true).apply {
            isClickable = true; setOnClickListener { show("accounts") } })
        header.addView(tv("  Muse Talk", 24f, Color.rgb(30, 28, 24), bold = true))
        header.addView(tv("  v2.14.0", 13f, Color.rgb(90, 78, 30)))
        header.addView(View(this).apply { layoutParams = weightLp(1f) })
        header.addView(iconCircle("···", Color.rgb(30, 28, 24), Color.rgb(250, 205, 30), 46) {
            toast(if (employees.isEmpty()) "No Muse accounts yet — Add Muse Account gara"
                else "Members: " + employees.joinToString { e ->
                    e.name + " (slot ${e.slotIndex}, ${e.loginState})" })
        })
        val tabs = LinearLayout(this); tabs.orientation = LinearLayout.HORIZONTAL
        tabs.setPadding(dp(14), dp(12), dp(14), dp(2))
        listOf("Chat", "Polling", "Approval", "Skill", "Statistik").forEachIndexed { i, t ->
            val chip = tv(t, 14f, if (i == 0) Color.rgb(30, 28, 24) else Color.rgb(220, 214, 200), bold = i == 0)
            chip.gravity = Gravity.CENTER
            if (i == 0) chip.background = rounded(Color.rgb(250, 205, 30), 22)
            chip.setPadding(dp(14), dp(8), dp(14), dp(8)); chip.isClickable = true
            chip.isSingleLine = true
            chip.setOnClickListener {
                if (i != 0) toast("$t — prototype: chat workflow is live, $t panel comes next.")
            }
            tabs.addView(chip, lp(-2, -2, 0, 0, 6))
        }
        val meta = when {
            employees.isEmpty() -> "No Muse accounts yet — Accounts ma ＋ Add Muse Account thicha"
            else -> "${employees.count { it.loginState == "logged" }}/${employees.size} Muse accounts logged in · instruction le task queue banauchha"
        }
        // Chips row scrolls horizontally so Statistik etc. never truncate.
        val tabsScroll = HorizontalScrollView(this)
        tabsScroll.isHorizontalScrollBarEnabled = false
        tabsScroll.addView(tabs)
        val root = chatLayout(header, tabsScroll, museMsgs, "Tulis pesan ke Muse Talk…", "➤", true,
            meta, emptyText = "No messages yet.\n\nPahila Accounts bata Muse account add/login gara, " +
                "ani yaha instruction deu — harek employee ko task tayar hunchha, report yahi group ma farkanchha.") { text ->
            pushMsg(museMsgs, Msg("You", text, now(), Color.rgb(250, 205, 30), own = true), true)
            startRelay(text, employees.toList(), fromMuseTalk = true)
        }
        setContentView(root)
    }


    // ---------- RELAY: Muse Talk / Broadcast task queue ----------
    /** Divide an instruction by responsibility. Each logged-in slot gets a
     *  prepared task message the user copies and sends himself inside that
     *  Muse account (no automation/scraping — account safety). */
    private fun startRelay(instruction: String, team: List<Employee>, fromMuseTalk: Boolean) {
        if (team.isEmpty()) {
            toast("Pahila Accounts bata Muse account add/login gara")
            if (fromMuseTalk) later(400) { show("accounts") }
            return
        }
        val created = mutableListOf<TaskItem>()
        team.forEach { e ->
            val t = TaskItem(System.currentTimeMillis() + e.id, e.id, instruction,
                "Prepared", "", preparedTaskText(e, instruction))
            tasks.add(t); created.add(t)
            e.status = "Task prepared"
        }
        save()
        if (fromMuseTalk) pushMsg(museMsgs, Msg("GoMuse",
            "Task tayar bhayo: " + team.joinToString { "${it.name} (${it.role})" } +
            ". Relay queue ma Copy task → Open slot → paste/send gara, report farkayepachi yahi group ma aauchha.",
            now(), Color.rgb(250, 205, 30)), true)
        relayTaskIds = created.map { it.id }
        relayTitle = instruction
        later(if (fromMuseTalk) 900 else 300) { show("relay") }
    }

    private fun relayScreen() {
        val (root, c) = screenRoot(false)
        c.addView(backHeader("Task Relay", "museTalk"))
        c.addView(tv("Instruction: \"$relayTitle\"", 16f, fg(), bold = true)
            .apply { layoutParams = lp(-1, -2, 0, 14) })
        c.addView(tv("Harek employee ko lagi: 1) Copy task  2) Open slot (tyo Muse account)  " +
            "3) Paste garera afai send gara  4) Report copy garera yaha Paste report gara. " +
            "App le afai message pathaudaina — timro account safe rakhna.",
            13.5f, sub()).apply { layoutParams = lp(-1, -2, 0, 8) })
        val queue = tasks.filter { it.id in relayTaskIds }
        if (queue.isEmpty()) c.addView(infoCard("Queue khali chha",
            "Muse Talk wa Broadcast bata instruction deu, task queue yaha banchha."))
        queue.forEach { t ->
            val e = employees.firstOrNull { it.id == t.employeeId } ?: return@forEach
            val cardL = LinearLayout(this); cardL.orientation = LinearLayout.VERTICAL
            cardL.background = rounded(card(), 26); cardL.setPadding(dp(18), dp(15), dp(18), dp(15))
            cardL.layoutParams = lp(-1, -2, 0, 14)
            cardL.addView(row(avatar(e.name, e.color, 46),
                col(tv("${e.name} — ${e.role}", 17f, fg(), bold = true),
                    tv("Status: ${t.status} · ${loginLabel(e)}", 13f, sub()))
                    .apply { layoutParams = lp(-2, -2, 12).apply { weight = 1f; width = 0 } }))
            cardL.addView(tv(t.preparedText, 13.5f, sub()).apply { layoutParams = lp(-1, -2, 0, 10) })
            if (t.result.isNotBlank()) cardL.addView(
                tv("Report: ${t.result}", 14f, fg()).apply { layoutParams = lp(-1, -2, 0, 10) })
            val btns = LinearLayout(this); btns.orientation = LinearLayout.HORIZONTAL
            btns.layoutParams = lp(-1, -2, 0, 12)
            fun relayBtn(label: String, primary: Boolean = false, action: () -> Unit): TextView {
                val b = tv(label, 14f, if (primary) Color.WHITE else fg(), bold = true)
                b.gravity = Gravity.CENTER
                b.background = rounded(if (primary) coral else pill(), 24)
                b.setPadding(dp(10), dp(11), dp(10), dp(11)); b.isClickable = true
                b.setOnClickListener { action() }; return b
            }
            btns.addView(relayBtn("Copy task", true) {
                copyText("GoMuse task ${e.name}", t.preparedText)
                if (t.status == "Prepared") { /* stays Prepared until user marks sent */ }
            }, weightLp(1f))
            btns.addView(relayBtn("Open slot") { openSlot(e) },
                weightLp(1f).apply { setMargins(dp(8), 0, 0, 0) })
            cardL.addView(btns)
            val btns2 = LinearLayout(this); btns2.orientation = LinearLayout.HORIZONTAL
            btns2.layoutParams = lp(-1, -2, 0, 8)
            btns2.addView(relayBtn(if (t.status == "Prepared") "Mark sent" else "Sent ✓") {
                if (t.status == "Prepared") {
                    t.status = "Sent"; e.status = "Working"; save(); show("relay")
                    toast("${e.name} lai task pathayeko mark bhayo")
                }
            }, weightLp(1f))
            btns2.addView(relayBtn("Paste report", true) { pasteReportDialog(t, e) },
                weightLp(1f).apply { setMargins(dp(8), 0, 0, 0) })
            cardL.addView(btns2)
            c.addView(cardL)
        }
        val doneCount = queue.count { it.status == "Done" }
        if (queue.isNotEmpty()) {
            val compile = tv("Final report group ma pathaune ($doneCount/${queue.size} done)",
                15.5f, Color.WHITE, bold = true)
            compile.gravity = Gravity.CENTER; compile.background = rounded(coral, 28)
            compile.setPadding(dp(16), dp(15), dp(16), dp(15))
            compile.layoutParams = lp(-1, -2, 0, 18); compile.isClickable = true
            compile.setOnClickListener {
                val lines = queue.joinToString("\n") { t ->
                    val e = employees.firstOrNull { it.id == t.employeeId }
                    "• ${e?.name} (${e?.role}) — ${t.status}" +
                        if (t.result.isNotBlank()) ": ${t.result}" else ""
                }
                pushMsg(museMsgs, Msg("GoMuse",
                    "FINAL REPORT — \"$relayTitle\"\n$lines", now(), Color.rgb(250, 205, 30)), true)
                toast("Final report Muse Talk ma gayo")
                show("museTalk")
            }
            c.addView(compile)
        }
        setContentView(root)
    }

    private fun pasteReportDialog(t: TaskItem, e: Employee) {
        val input = EditText(this)
        input.hint = "${e.name} ko report yaha paste gara…"
        input.textSize = 15f; input.minLines = 4
        input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        val wrap = LinearLayout(this); wrap.orientation = LinearLayout.VERTICAL
        wrap.setPadding(dp(22), dp(8), dp(22), 0); wrap.addView(input)
        AlertDialog.Builder(this)
            .setTitle("Paste report — ${e.name}")
            .setView(wrap)
            .setPositiveButton("Save report") { _, _ ->
                val report = input.text.toString().trim()
                if (report.isEmpty()) { toast("Report khali chha"); return@setPositiveButton }
                t.result = report; t.status = "Done"
                e.status = "Done"; e.lastActive = now(); e.report = report
                save()
                pushMsg(museMsgs, Msg(e.name, report, now(), Color.rgb(250, 205, 30)), true)
                toast("${e.name} ko report Muse Talk ma gayo")
                show("relay")
            }
            .setNegativeButton("Cancel", null).show()
    }

    // ---------- AGENT TALK ----------
    private fun agentTalkScreen() {
        val header = LinearLayout(this); header.orientation = LinearLayout.VERTICAL
        header.setPadding(dp(18), dp(16), dp(18), dp(6))
        val top = row(iconCircle("‹", pill(), fg(), 46) { show("accounts") },
            col(tv("Agent Talk", 25f, fg(), bold = true), accentLine()).apply {
                layoutParams = lp(-2, -2, 12).apply { weight = 1f; width = 0 } },
            tv("Guide", 14f, fg(), bold = true).apply {
                background = rounded(card(), 20); setPadding(dp(14), dp(8), dp(14), dp(8))
                isClickable = true; setOnClickListener {
                    AlertDialog.Builder(this@MainActivity).setTitle("Agent Talk Guide")
                        .setMessage("Muse, Gemini, ChatGPT and Claude sit in one room and you are the leader. " +
                            "Write a task: Muse divides it by responsibility, each model reports its part, " +
                            "then Muse posts the final report.\n\nReplies are simulated until API keys connect. Real API " +
                            "connections come next — Manage shows the provider fields, nothing is connected yet.")
                        .setPositiveButton("OK", null).show() } },
            tv("Manage", 14f, fg(), bold = true).apply {
                background = rounded(card(), 20); setPadding(dp(14), dp(8), dp(14), dp(8))
                layoutParams = lp(-2, -2, 8); isClickable = true
                setOnClickListener { manageDialog() } })
        header.addView(top)
        val memberBar = LinearLayout(this); memberBar.orientation = LinearLayout.HORIZONTAL
        memberBar.gravity = Gravity.CENTER_VERTICAL
        memberBar.background = rounded(card(), 30); memberBar.setPadding(dp(16), dp(10), dp(16), dp(10))
        memberBar.layoutParams = lp(-1, -2, 0, 10)
        listOf(pink, Color.rgb(90, 160, 230), Color.rgb(80, 190, 140), orange).forEach { colr ->
            val dot = View(this); dot.background = circleBg(colr); dot.layoutParams = lp(30, 30, 0, 0, -8)
            memberBar.addView(dot)
        }
        memberBar.addView(tv("   4 · Discussion · 1 round", 15.5f, fg(), bold = true))
        header.addView(memberBar)
        val welcome = tv("Welcome to Agent Talk. Muse, Gemini, ChatGPT, and Claude are gathered in " +
            "this room, and you are the leader. Tap the room bar for language, members, mode, and " +
            "rounds, enter each member's API key via Manage, then write your first task.",
            15.5f, if (dark) Color.rgb(255, 240, 238) else fg())
        welcome.background = rounded(card(), 26); welcome.setPadding(dp(18), dp(16), dp(18), dp(16))
        welcome.layoutParams = lp(-1, -2, 18, 8, 18)
        val headWrap = col(header, welcome)
        val models = listOf(
            Triple("Muse", pink, "leader — I divide the task and write the final report"),
            Triple("Gemini", Color.rgb(90, 160, 230), "research — I collect sources and facts"),
            Triple("ChatGPT", Color.rgb(80, 190, 140), "drafting — I write the first version"),
            Triple("Claude", orange, "review — I check quality and risks"))
        val root = chatLayout(headWrap, null, agentMsgs, "Write a task…", "Send", false,
            "1/4 ready · =1 turn · ≈0.0k tok · est. $0.0000 · simulated, API keys next",
            emptyText = "No messages yet — write your first task below.") { text ->
            pushMsg(agentMsgs, Msg("You", text, now(), coral, own = true))
            models.forEachIndexed { i, (name, colr, job) ->
                later(800L + i * 1100) {
                    pushMsg(agentMsgs, Msg(name,
                        "My part ($job): for \"$text\" — done in this simulated round. " +
                        "With an API key this will be my real answer.", now(), colr))
                }
            }
            later(800L + models.size * 1100 + 600) {
                pushMsg(agentMsgs, Msg("Muse",
                    "FINAL REPORT (simulated): \"$text\" — Gemini researched, ChatGPT drafted, " +
                    "Claude reviewed, I combined everything. Connect API keys for real work.",
                    now(), pink))
            }
        }
        setContentView(root)
    }
    private fun manageDialog() {
        val box = LinearLayout(this); box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(22), dp(10), dp(22), dp(4))
        box.addView(tv("Provider API keys — coming next", 17f, Color.rgb(40, 36, 40), bold = true))
        box.addView(tv("Not connected yet. Fields are shown for the API-key design; " +
            "no key is saved or sent anywhere in this prototype.", 13.5f, Color.GRAY)
            .apply { layoutParams = lp(-1, -2, 0, 6, 0, 8) })
        listOf("Muse (Meta Model API)", "Gemini", "ChatGPT (OpenAI)", "Claude (Anthropic)").forEach { name ->
            val f = EditText(this); f.hint = "$name API key"; f.isEnabled = false; f.textSize = 14f
            f.layoutParams = lp(-1, -2, 0, 8); box.addView(f)
        }
        AlertDialog.Builder(this).setView(box).setPositiveButton("Close", null).show()
    }

    // ---------- BROADCAST ----------
    private fun broadcastScreen() {
        val (root, c) = screenRoot(false)
        c.addView(backHeader("Broadcast", "accounts"))
        c.addView(tv("One instruction to your selected Muse accounts. Harek ko lagi task tayar hunchha — " +
            "copy garera tyo slot ma send gara, report farkau.",
            14f, sub()).apply { layoutParams = lp(-1, -2, 0, 12) })
        val checks = mutableListOf<Pair<Employee, CheckBox>>()
        employees.forEach { e ->
            val cb = CheckBox(this)
            cb.text = "${e.name} — ${e.role} · ${e.loginState}"
            cb.isChecked = true
            cb.textSize = 16f; cb.setTextColor(fg())
            cb.background = rounded(card(), 22); cb.setPadding(dp(14), dp(10), dp(14), dp(10))
            cb.layoutParams = lp(-1, -2, 0, 10); c.addView(cb); checks.add(e to cb)
        }
        if (employees.isEmpty()) {
            c.addView(infoCard("No Muse accounts yet",
                "Broadcast garna pahila Muse account add/login gara."))
            c.addView(addAccountButton(14))
        }
        val input = EditText(this); input.hint = "Broadcast instruction…"; input.textSize = 15.5f
        input.setTextColor(fg()); input.setHintTextColor(sub())
        input.background = rounded(card(), 26); input.setPadding(dp(18), dp(14), dp(18), dp(14))
        input.layoutParams = lp(-1, -2, 0, 16); c.addView(input)
        val results = LinearLayout(this); results.orientation = LinearLayout.VERTICAL
        val send = tv("Send Broadcast", 16.5f, Color.WHITE, bold = true)
        send.gravity = Gravity.CENTER; send.background = rounded(coral, 28)
        send.setPadding(dp(16), dp(15), dp(16), dp(15)); send.layoutParams = lp(-1, -2, 0, 14)
        send.isClickable = true
        send.setOnClickListener {
            val text = input.text.toString().trim()
            val chosen = checks.filter { it.second.isChecked }.map { it.first }
            if (text.isEmpty()) { toast("Write the broadcast instruction first"); return@setOnClickListener }
            if (chosen.isEmpty()) { toast("Select at least one employee"); return@setOnClickListener }
            results.removeAllViews()
            results.addView(infoCard("Broadcast tayar bhayo",
                "\"$text\" → ${chosen.joinToString { it.name }}" +
                "\nRelay queue khulchha: copy → open slot → paste/send → report farkau."))
            startRelay(text, chosen, fromMuseTalk = false)
        }
        c.addView(send); c.addView(results)
        setContentView(root)
    }

    // ---------- EMPLOYEE DETAIL + ASSIGN TASK ----------
    private fun employeeScreen() {
        val e = employees.firstOrNull { it.id == selectedId }
        if (e == null) { show("accounts"); return }
        val (root, c) = screenRoot(false)
        c.addView(backHeader(e.name, "accounts"))
        val head = row(avatar(e.name, e.color, 72),
            col(tv(e.name, 24f, fg(), bold = true), tv(e.role, 15f, sub()),
                tv("● ${e.status} · Last active ${e.lastActive}", 13.5f, sub()),
                tv(loginLabel(e), 13f, accent(), bold = true))
                .apply { layoutParams = lp(-2, -2, 16) })
        head.background = rounded(card(), 28); head.setPadding(dp(18), dp(16), dp(18), dp(16))
        head.layoutParams = lp(-1, -2, 0, 16); c.addView(head)
        // Login / session actions — the core concept
        val loginBtn = tv(
            if (e.loginState == "logged") "Open Muse session (Slot ${e.slotIndex})"
            else "Login gara — Muse page kholne (Slot ${e.slotIndex})",
            16f, Color.WHITE, bold = true)
        loginBtn.gravity = Gravity.CENTER; loginBtn.background = rounded(coral, 28)
        loginBtn.setPadding(dp(16), dp(15), dp(16), dp(15))
        loginBtn.layoutParams = lp(-1, -2, 0, 16); loginBtn.isClickable = true
        loginBtn.setOnClickListener { openSlot(e) }
        c.addView(loginBtn)
        run {
            val clearBtn = tv("Logout / Clear this slot's session", 14.5f, fg(), bold = true)
            clearBtn.gravity = Gravity.CENTER; clearBtn.background = rounded(card(), 26)
            clearBtn.setPadding(dp(14), dp(12), dp(14), dp(12))
            clearBtn.layoutParams = lp(-1, -2, 0, 10); clearBtn.isClickable = true
            clearBtn.setOnClickListener {
                AlertDialog.Builder(this).setTitle("Clear session — ${e.name}?")
                    .setMessage("Slot ${e.slotIndex} ko matra login clear hunchha. Aru account lai kehi hudaina.")
                    .setPositiveButton("Clear") { _, _ ->
                        e.loginState = "not"; save(); openSlot(e, clearAndFinish = true)
                    }.setNegativeButton("Cancel", null).show()
            }
            c.addView(clearBtn)
        }
        c.addView(infoCard("Skill / Instruction", e.skill))
        c.addView(infoCard("Latest report", e.report))
        // assign task
        c.addView(tv("Assign a task to ${e.name}", 18f, fg(), bold = true).apply { layoutParams = lp(-1, -2, 0, 20) })
        val input = EditText(this); input.hint = "Task title / instruction…"; input.textSize = 15.5f
        input.setTextColor(fg()); input.setHintTextColor(sub())
        input.background = rounded(card(), 26); input.setPadding(dp(18), dp(14), dp(18), dp(14))
        input.layoutParams = lp(-1, -2, 0, 10); c.addView(input)
        val assign = tv("Assign Task", 16f, Color.WHITE, bold = true)
        assign.gravity = Gravity.CENTER; assign.background = rounded(coral, 28)
        assign.setPadding(dp(16), dp(14), dp(16), dp(14)); assign.layoutParams = lp(-1, -2, 0, 12)
        assign.isClickable = true
        assign.setOnClickListener {
            val title = input.text.toString().trim()
            if (title.isEmpty()) { toast("Write the task first"); return@setOnClickListener }
            val task = TaskItem(System.currentTimeMillis(), e.id, title, "Prepared", "",
                preparedTaskText(e, title))
            tasks.add(task); e.status = "Task prepared"; save()
            relayTaskIds = listOf(task.id); relayTitle = title
            toast("Task tayar bhayo — copy garera ${e.name} ko slot ma send gara")
            show("relay")
        }
        c.addView(assign)
        val myTasks = tasks.filter { it.employeeId == e.id }.reversed()
        if (myTasks.isNotEmpty()) {
            c.addView(tv("Tasks", 18f, fg(), bold = true).apply { layoutParams = lp(-1, -2, 0, 20) })
            myTasks.forEach { t ->
                c.addView(infoCard("${t.title} — ${t.status}",
                    if (t.result.isBlank()) "Waiting for ${e.name} to finish…" else t.result))
            }
        }
        val btnRow = LinearLayout(this); btnRow.orientation = LinearLayout.HORIZONTAL
        btnRow.layoutParams = lp(-1, -2, 0, 22)
        val edit = tv("Edit Employee", 15.5f, fg(), bold = true)
        edit.gravity = Gravity.CENTER; edit.background = rounded(card(), 26)
        edit.setPadding(dp(14), dp(14), dp(14), dp(14)); edit.isClickable = true
        edit.setOnClickListener { editingId = e.id; formColor = e.color; show("addEmployee") }
        btnRow.addView(edit, weightLp(1f))
        val remove = tv("Remove", 15.5f, Color.WHITE, bold = true)
        remove.gravity = Gravity.CENTER; remove.background = rounded(Color.rgb(190, 60, 70), 26)
        remove.setPadding(dp(14), dp(14), dp(14), dp(14)); remove.isClickable = true
        remove.setOnClickListener {
            AlertDialog.Builder(this).setTitle("Remove ${e.name}?")
                .setMessage("Slot ${e.slotIndex} ko employee ra tasks delete hunchha. " +
                    "Session pani clear garna 'Remove + clear session' chhana.")
                .setPositiveButton("Remove") { _, _ ->
                    employees.removeAll { it.id == e.id }; tasks.removeAll { it.employeeId == e.id }
                    try { File(filesDir, "slot_status_${e.id}.json").delete() } catch (_: Exception) {}
                    save(); toast("${e.name} removed"); show("accounts")
                }
                .setNeutralButton("Remove + clear session") { _, _ ->
                    val slotEmp = e.copy()
                    employees.removeAll { it.id == e.id }; tasks.removeAll { it.employeeId == e.id }
                    save(); toast("${e.name} removed — session clear hudai chha")
                    openSlot(slotEmp, clearAndFinish = true); show("accounts")
                }
                .setNegativeButton("Cancel", null).show()
        }
        val rp = weightLp(1f); rp.setMargins(dp(10), 0, 0, 0); btnRow.addView(remove, rp)
        c.addView(btnRow)
        setContentView(root)
    }

    // ---------- ADD / EDIT EMPLOYEE ----------
    private fun employeeFormScreen() {
        val existing = employees.firstOrNull { it.id == editingId }
        val (root, c) = screenRoot(false)
        c.addView(backHeader(if (existing == null) "Add Muse Account" else "Edit Employee", "accounts"))
        c.addView(tv(if (existing == null)
            "Kasari add garne:\n" +
            "1) Employee ko name ra role halne (tala)\n" +
            "2) \"Add + Login gara\" button thichne\n" +
            "3) Muse login page khulchha — afno real Muse account login garne\n" +
            "4) Login sakepachi \"Login bhayo — Mark logged in\" thichne\n\n" +
            "Harek account ko afnai separate session slot ma save hunchha (max 10). " +
            "GoMuse le password kahile dekhdaina, store pani gardaina."
            else "Employee ko name/role/skill/colour update gara. Login session slot mai rahanchha.",
            14.5f, sub()).apply { layoutParams = lp(-1, -2, 0, 12) })
        fun field(label: String, hint: String, value: String): EditText {
            c.addView(tv(label, 15f, fg(), bold = true).apply { layoutParams = lp(-1, -2, 0, 18) })
            val f = EditText(this); f.hint = hint; f.setText(value); f.textSize = 15.5f
            f.setTextColor(fg()); f.setHintTextColor(sub())
            f.background = rounded(card(), 24); f.setPadding(dp(18), dp(14), dp(18), dp(14))
            f.layoutParams = lp(-1, -2, 0, 8); c.addView(f); return f
        }
        val nameF = field("Employee name", "Employee ko name lekha", existing?.name ?: "")
        val roleF = field("Role / Responsibility", "Employee ko role lekha — e.g. Research", existing?.role ?: "")
        val skillF = field("Skill / Instruction", "What should this employee always do?", existing?.skill ?: "")
        c.addView(tv("Avatar colour", 15f, fg(), bold = true).apply { layoutParams = lp(-1, -2, 0, 18) })
        val colors = listOf(Color.rgb(20, 170, 160), Color.rgb(40, 140, 235), Color.rgb(244, 160, 60),
            Color.rgb(150, 110, 230), pink, Color.rgb(80, 190, 140), Color.rgb(230, 90, 90), Color.rgb(90, 120, 200))
        if (formColor == 0) formColor = existing?.color ?: colors[employees.size % colors.size]
        val colorRow = LinearLayout(this); colorRow.orientation = LinearLayout.HORIZONTAL
        colorRow.layoutParams = lp(-1, -2, 0, 10)
        val dots = mutableListOf<Pair<Int, TextView>>()
        colors.forEach { colr ->
            val dot = tv(if (formColor == colr) "✓" else "", 18f, Color.WHITE, bold = true)
            dot.gravity = Gravity.CENTER
            dot.background = circleBg(colr, if (formColor == colr) Color.WHITE else 0)
            dot.layoutParams = lp(44, 44, 0, 0, 8); dot.isClickable = true
            dot.setOnClickListener {
                formColor = colr
                dots.forEach { (c2, d2) ->
                    d2.text = if (formColor == c2) "✓" else ""
                    d2.background = circleBg(c2, if (formColor == c2) Color.WHITE else 0)
                }
            }
            dots.add(colr to dot)
            colorRow.addView(dot)
        }
        c.addView(colorRow)
        val saveBtn = tv(if (existing == null) "Add + Login gara" else "Save Changes", 16.5f, Color.WHITE, bold = true)
        saveBtn.gravity = Gravity.CENTER; saveBtn.background = rounded(coral, 28)
        saveBtn.setPadding(dp(16), dp(15), dp(16), dp(15)); saveBtn.layoutParams = lp(-1, -2, 0, 24)
        saveBtn.isClickable = true
        saveBtn.setOnClickListener {
            val name = nameF.text.toString().trim()
            val role = roleF.text.toString().trim()
            val skill = skillF.text.toString().trim()
            if (name.isEmpty() || role.isEmpty()) { toast("Name and role are required"); return@setOnClickListener }
            if (existing == null) {
                val slot = freeSlot()
                if (slot == 0) { toast("10 wota account slot full bhayo — euta remove gara"); return@setOnClickListener }
                val e = Employee(System.currentTimeMillis(), name, role,
                    skill.ifBlank { "Help the team with $role." }, formColor, "Ready", now(), "No report yet",
                    slotIndex = slot, loginState = "opened")
                employees.add(e); selectedId = e.id; save()
                toastShort("$name slot $slot ma add bhayo — aba login gara")
                show("accounts")
                openSlot(e)
            } else {
                existing.name = name; existing.role = role
                existing.skill = skill.ifBlank { existing.skill }; existing.color = formColor
                save(); toast("$name updated"); selectedId = existing.id; show("employee")
            }
        }
        c.addView(saveBtn)
        setContentView(root)
    }

    // ---------- SESSIONS / SETTINGS / FEATURES ----------
    private fun sessionsScreen() {
        val (root, c) = screenRoot(true)
        c.addView(headerRow("Sessions", "YOUR ROOMS AND BROADCASTS"))
        if (employees.isEmpty() && tasks.isEmpty()) {
            c.addView(infoCard("No sessions yet",
                "Kunai Muse account add bhako chhaina, kunai task pani chhaina. " +
                "Pahilo account add gara — sessions yaha dekhinchhan."))
            c.addView(addAccountButton(14))
        }
        val rows = listOf(
            Triple("Muse Talk", "${employees.count { it.loginState == "logged" }} logged-in accounts · ${museMsgs.size} messages · group collaboration", "museTalk"),
            Triple("Agent Talk", "Muse · Gemini · ChatGPT · Claude · ${agentMsgs.size} messages", "agentTalk"),
            Triple("Broadcast", "One instruction to selected employees, one collected report", "broadcast"),
            Triple("Pixel Office", "${employees.size} workers · tap a worker to open them", "office"))
        rows.forEach { (title, body, scr) ->
            val cardL = col(tv(title, 19f, fg(), bold = true),
                tv(body, 14f, sub()).apply { layoutParams = lp(-1, -2, 0, 5) })
            cardL.background = rounded(card(), 26); cardL.setPadding(dp(18), dp(16), dp(18), dp(16))
            cardL.layoutParams = lp(-1, -2, 0, 14); cardL.isClickable = true
            cardL.setOnClickListener { show(scr) }
            c.addView(cardL)
        }
        if (tasks.isNotEmpty()) {
            c.addView(tv("Recent tasks", 18f, fg(), bold = true).apply { layoutParams = lp(-1, -2, 0, 20) })
            tasks.reversed().take(6).forEach { t ->
                c.addView(infoCard("${empName(t.employeeId)} — ${t.title}", "Status: ${t.status}" +
                    if (t.result.isBlank()) "" else "\n${t.result}"))
            }
        }
        setContentView(root)
    }
    private fun settingsScreen() {
        val (root, c) = screenRoot(true)
        c.addView(headerRow("Settings", "GOMUSE v${currentVersion()} — MULTI-LOGIN SLOTS"))
        val themeRow = row(col(tv("Light mint theme", 17f, fg(), bold = true),
            tv(if (dark) "Dark plum theme is on" else "Light mint theme is on", 13.5f, sub()))
            .apply { layoutParams = weightLp(1f) },
            Switch(this).apply { isChecked = !dark
                setOnCheckedChangeListener { _, checked -> dark = !checked; save(); show("settings") } })
        themeRow.background = rounded(card(), 26); themeRow.setPadding(dp(18), dp(14), dp(18), dp(14))
        themeRow.layoutParams = lp(-1, -2, 0, 18); c.addView(themeRow)
        c.addView(infoCard("Language", "English / Indonesian room labels (prototype). Full language picker comes later."))
        val realSlots = employees
        c.addView(infoCard("Muse account slots",
            "${realSlots.count { it.loginState == "logged" }} of ${realSlots.size} accounts logged in · " +
            "${warmSlots.size} warm tabs this session · max 10 slots.\n" +
            realSlots.joinToString("\n") { "• Slot ${it.slotIndex} ${it.name} — ${it.loginState}" }
                .ifBlank { "Kunai real account add bhako chhaina." }))
        // App Update (GitHub in-app updater)
        val updateCard = LinearLayout(this); updateCard.orientation = LinearLayout.VERTICAL
        updateCard.background = rounded(card(), 26)
        updateCard.setPadding(dp(18), dp(16), dp(18), dp(16))
        updateCard.layoutParams = lp(-1, -2, 0, 14)
        updateCard.addView(tv("App Update", 18f, fg(), bold = true))
        val lastCheck = prefs().getString("updateLastCheck", "") ?: ""
        updateCard.addView(tv("Current version: v${currentVersion()}\n" +
            "Auto-check: harek app open garda GitHub (arybishal/GoMuse) ma naya " +
            "release check hunchha. Update bhaye card aauchha — \"Update gara\" thiche " +
            "download + install yahi bata hunchha.\n" +
            if (lastCheck.isBlank()) "Last checked: ahile samma chhaina"
            else "Last checked: $lastCheck",
            13.5f, sub()).apply { layoutParams = lp(-1, -2, 0, 6) })
        val checkBtn = tv("Check for update", 15.5f, Color.WHITE, bold = true)
        checkBtn.gravity = Gravity.CENTER; checkBtn.background = rounded(coral, 26)
        checkBtn.setPadding(dp(14), dp(13), dp(14), dp(13))
        checkBtn.layoutParams = lp(-1, -2, 0, 14); checkBtn.isClickable = true
        checkBtn.setOnClickListener { checkForUpdate(manual = true) }
        updateCard.addView(checkBtn)
        val pending = pendingInstallFile
        if (pending != null && pending.exists()) {
            val installBtn = tv("Download bhako update install gara", 15f, fg(), bold = true)
            installBtn.gravity = Gravity.CENTER; installBtn.background = rounded(pill(), 26)
            installBtn.setPadding(dp(14), dp(12), dp(14), dp(12))
            installBtn.layoutParams = lp(-1, -2, 0, 10); installBtn.isClickable = true
            installBtn.setOnClickListener { installOrRequestPermission(pending) }
            updateCard.addView(installBtn)
        }
        c.addView(updateCard)
        c.addView(infoCard("About GoMuse",
            "One workspace. Multiple AI assistants. Collaborative work.\n\n" +
            "v${currentVersion()}: harek Muse account afnai isolated slot session ma login hunchha " +
            "(separate process + WebView profile). Timi afai Muse ko page ma login garchhau; " +
            "GoMuse le password dekhdaina/store gardaina, page content padhdaina, afai message " +
            "pathaudaina — task copy garera timi send garchhau, report farkauchhau. " +
            "Yo manual-send bato timro account safe rakhna ho (Muse terms le automated " +
            "data collection rokchha). App ma kunai demo data chhaina — fresh install khali " +
            "office bata suru hunchha, staff timra afnai logged-in account haru matra hun."))
        val reset = tv("Reset app data (login sessions rahanchhan)", 15.5f, Color.WHITE, bold = true)
        reset.gravity = Gravity.CENTER; reset.background = rounded(Color.rgb(190, 60, 70), 26)
        reset.setPadding(dp(14), dp(14), dp(14), dp(14)); reset.layoutParams = lp(-1, -2, 0, 18)
        reset.isClickable = true
        reset.setOnClickListener {
            AlertDialog.Builder(this).setTitle("Reset app data?")
                .setMessage("Employees, tasks, stats ra theme clear bhayera app khali office ma farkanchha. " +
                    "Slot login sessions clear hudainan — harek slot bata Logout/Clear gara.")
                .setPositiveButton("Reset") { _, _ ->
                    prefs().edit().clear().apply(); employees.clear(); tasks.clear()
                    museMsgs.clear(); agentMsgs.clear(); warmSlots.clear()
                    totalOpens = 0; opensByDay.clear(); load(); show("accounts")
                    toast("App data reset — khali office")
                }.setNegativeButton("Cancel", null).show()
        }
        c.addView(reset)
        setContentView(root)
    }

    // ---------- GITHUB IN-APP UPDATER ----------
    private fun currentVersion(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: "0.3.0"
    } catch (_: Exception) { "0.3.0" }

    /** Check arybishal/GoMuse latest GitHub release on a background thread.
     *  Automatic checks (every app open) fail silently; manual checks
     *  always report a result. */
    private fun checkForUpdate(manual: Boolean) {
        if (updateCheckInFlight) {
            if (manual) toast("Update check chaliraheko chha…")
            return
        }
        updateCheckInFlight = true
        if (manual) toast("Update check gardai chhu…")
        Thread {
            val (info, error) = UpdateChecker.check(currentVersion())
            handler.post {
                updateCheckInFlight = false
                if (!alive) return@post
                val stamp = SimpleDateFormat("yyyy-MM-dd HH.mm", Locale.US).format(Date())
                prefs().edit().putString("updateLastCheck", stamp).apply()
                when {
                    info != null -> {
                        if (manual || info.version != updateDismissedVersion)
                            showUpdateDialog(info)
                    }
                    error != null -> if (manual) {
                        toast(error)
                        if (screen == "settings") show("settings")
                    }
                    else -> if (manual) {
                        toast("GoMuse up to date chha (v${currentVersion()})")
                        if (screen == "settings") show("settings")
                    }
                }
            }
        }.start()
    }

    private fun showUpdateDialog(info: UpdateInfo) {
        val box = LinearLayout(this); box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(24), dp(20), dp(24), dp(16))
        box.background = rounded(card(), 28)
        box.addView(tv("Update available v${info.version}", 21f, fg(), bold = true, serif = true))
        box.addView(tv("Ahile v${currentVersion()} chha. Naya version ma ke chha:",
            13.5f, sub()).apply { layoutParams = lp(-1, -2, 0, 6) })
        box.addView(tv(info.notes, 14.5f, fg()).apply { layoutParams = lp(-1, -2, 0, 12) })
        val progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        progress.max = 100; progress.visibility = View.GONE
        progress.layoutParams = lp(-1, -2, 0, 16); box.addView(progress)
        val status = tv("", 13.5f, sub()).apply { layoutParams = lp(-1, -2, 0, 8) }
        box.addView(status)
        val btnRow = LinearLayout(this); btnRow.orientation = LinearLayout.HORIZONTAL
        btnRow.layoutParams = lp(-1, -2, 0, 18)
        val laterBtn = tv("Pachi", 15.5f, fg(), bold = true)
        laterBtn.gravity = Gravity.CENTER; laterBtn.background = rounded(pill(), 26)
        laterBtn.setPadding(dp(14), dp(14), dp(14), dp(14)); laterBtn.isClickable = true
        val updateBtn = tv("Update gara", 15.5f, Color.WHITE, bold = true)
        updateBtn.gravity = Gravity.CENTER; updateBtn.background = rounded(coral, 26)
        updateBtn.setPadding(dp(14), dp(14), dp(14), dp(14)); updateBtn.isClickable = true
        btnRow.addView(laterBtn, weightLp(1f))
        btnRow.addView(updateBtn, weightLp(1f).apply { setMargins(dp(10), 0, 0, 0) })
        box.addView(btnRow)
        val dialog = AlertDialog.Builder(this).setView(box).setCancelable(false).create()
        laterBtn.setOnClickListener {
            updateDismissedVersion = info.version   // next app open checks again
            dialog.dismiss()
        }
        updateBtn.setOnClickListener {
            updateBtn.isClickable = false; laterBtn.isClickable = false
            progress.visibility = View.VISIBLE; progress.progress = 0
            status.text = "Download hudai chha… 0%"
            val dest = File(File(cacheDir, "updates"), "GoMuse-v${info.version}.apk")
            Thread {
                val error = UpdateChecker.download(info, dest) { pct ->
                    handler.post {
                        if (pct >= 0) {
                            progress.progress = pct
                            status.text = "Download hudai chha… $pct%"
                        } else status.text = "Download hudai chha…"
                    }
                }
                handler.post {
                    if (!alive) return@post
                    if (error != null) {
                        status.text = error
                        progress.visibility = View.GONE
                        updateBtn.text = "Feri try gara"
                        updateBtn.isClickable = true; laterBtn.isClickable = true
                    } else {
                        status.text = "Download sakiyo — install khulchha"
                        dialog.dismiss()
                        installOrRequestPermission(dest)
                    }
                }
            }.start()
        }
        dialog.show()
    }

    private fun installOrRequestPermission(file: File) {
        pendingInstallFile = file
        if (Build.VERSION.SDK_INT >= 26 && !packageManager.canRequestPackageInstalls()) {
            AlertDialog.Builder(this)
                .setTitle("Install permission chahinchha")
                .setMessage("Update install garna Android le GoMuse lai " +
                    "\"Install unknown apps\" permission magchha. Settings khulchha — " +
                    "GoMuse lai allow gara, ani farke pachi install afai agadi badhchha.")
                .setPositiveButton("Settings kholne") { _, _ ->
                    awaitingInstallPermission = true
                    try {
                        startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:$packageName")))
                    } catch (_: Exception) {
                        awaitingInstallPermission = false
                        toast("Settings khulena — phone Settings → Apps → GoMuse → Install unknown apps allow gara")
                    }
                }
                .setNegativeButton("Pachi", null).show()
        } else launchInstall(file)
    }

    private fun launchInstall(file: File) {
        try {
            val uri = Uri.parse("content://app.himuse.office.apkprovider/${file.name}")
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        } catch (e: Exception) {
            toast("Install khulena — Settings → App Update bata feri try gara (${e.javaClass.simpleName})")
        }
    }

    private fun featuresScreen() {
        val (root, c) = screenRoot(false)
        c.addView(backHeader("Features", "accounts"))
        val feats = listOf(
            Triple("Add Muse Accounts", "Real Muse account login gara — harek account afnai separate session slot ma employee banchha (max 10).", "addEmployee"),
            Triple("Muse Talk", "Instruction deu, harek logged-in employee ko task tayar hunchha, report group ma farkanchha.", "museTalk"),
            Triple("Agent Talk", "Muse, Gemini, ChatGPT and Claude in one room, divided by responsibility.", "agentTalk"),
            Triple("Broadcast", "One instruction to selected employees, replies collected into one report.", "broadcast"),
            Triple("Pixel Office", "Watch your AI staff in the office; tap a worker for status and report.", "office"),
            Triple("Monitor", "Session summary, activity and All Slots Progress reports.", "monitor"))
        feats.forEach { (title, body, scr) ->
            val cardL = col(tv(title, 18f, fg(), bold = true),
                tv(body, 14f, sub()).apply { layoutParams = lp(-1, -2, 0, 5) })
            cardL.background = rounded(card(), 26); cardL.setPadding(dp(18), dp(15), dp(18), dp(15))
            cardL.layoutParams = lp(-1, -2, 0, 13); cardL.isClickable = true
            cardL.setOnClickListener {
                if (scr == "addEmployee") { editingId = -1; formColor = 0 }
                show(scr)
            }
            c.addView(cardL)
        }
        c.addView(tv("Note: real Muse slots ma timi afai login/send garchhau (account safety). " +
            "Agent Talk replies simulated hun jaba samma API keys connect hudainan.",
            12.5f, sub()).apply { layoutParams = lp(-1, -2, 4, 14) })
        setContentView(root)
    }
}
