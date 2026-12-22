package app.himuse.office

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Outline
import android.view.ViewOutlineProvider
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
                    var lastOpened: String = "",
                    var level: String = "Staff")  // Boss | Manager | Staff
data class TaskItem(var id: Long, var employeeId: Long, var title: String,
                    var status: String, var result: String,
                    var preparedText: String = "",  // relay message to paste into the slot
                    var roomId: Long = -1, var round: Int = 0,
                    var stage: String = "", var bossWork: String = "",
                    var bossManagerId: Long = -1)
/** Muse Talk relay group room (v0.4.0): members are real Muse staff. */
data class ChatRoom(var id: Long, var name: String,
                    val memberIds: MutableList<Long>, var round: Int = 1,
                    var created: String = "")
/** senderId: -1 = Bishal (leader), -2 = system, else employee id. */
data class RoomMsg(var id: Long, var roomId: Long, var senderId: Long,
                   var senderName: String, var text: String, var round: Int,
                   var status: String, var time: String)
data class Msg(val sender: String, val text: String, val time: String, val color: Int, val own: Boolean = false)

class MainActivity : Activity() {
    // Bottom nav (v0.4.4): full-width bar tala edge ma, centre button
    // bar mathi raised. Wrap = bar + raised bhag; wrap transparent,
    // pachhadi content dekhchha.
    private val NAV_BAR_H = 72
    private val NAV_WRAP_H = 96
    private val handler = Handler(Looper.getMainLooper())
    // Theme: 0 = Gadha (dark plum reference), 1 = Halka (light mint
    // reference), 2 = Minimal Seto (white bg, black font, flat, no gradient).
    private var themeMode = 0
    private var langMode = 0   // 0 Roman Nepali (default), 1 English
    private var officeName = "GoMuse Office"   // editable in Settings, default GoMuse Office
    private val dark get() = themeMode == 0
    private val minimal get() = themeMode == 2
    private var screen = "accounts"
    private var accountTab = "Muse"
    private var selectedId = -1L
    private var editingId = -1L
    private var formColor = 0
    private var formLevel = "Staff"
    private val employees = mutableListOf<Employee>()
    private val tasks = mutableListOf<TaskItem>()
    private val museMsgs = mutableListOf<Msg>()
    private val rooms = mutableListOf<ChatRoom>()
    private val roomMsgs = mutableListOf<RoomMsg>()
    private var selectedRoomId = -1L
    private var recipientId = 0L   // 0 = sabai member, else employee id
    private var manualMode = true  // Manual (default): message jastako testai; Template: role/context prompt
    private var employeesDamaged = false  // parse fail: never overwrite staff data
    private var allowEmptyStaffSave = false // only intentional delete/reset
    private var staffLoaded = false         // save() before load() must not wipe staff
    private var restoredStaff = 0
    private val photoCache = mutableMapOf<Long, Bitmap>()
    private var photoPickEmpId = -1L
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
    private val navStack = mutableListOf<String>()   // back = 1 step (v0.3.4)
    private var lastBackAt = 0L
    private var msgBox: LinearLayout? = null
    private var msgScroll: ScrollView? = null
    private var alive = true
    private val scrollPos = mutableMapOf<String, Int>()  // per-screen scrollY (v0.4.2 jump fix)

    // palette
    private val pink = Color.rgb(236, 95, 168)
    private val coral = Color.rgb(244, 114, 140)
    private val orange = Color.rgb(238, 150, 70)
    private fun fg() = when (themeMode) {
        0 -> Color.rgb(255, 244, 238); 2 -> Color.rgb(17, 17, 17)
        else -> Color.rgb(38, 48, 52) }
    private fun sub() = when (themeMode) {
        0 -> Color.rgb(238, 200, 198); 2 -> Color.rgb(90, 90, 90)
        else -> Color.rgb(92, 116, 112) }
    private fun card() = when (themeMode) {
        0 -> Color.argb(225, 92, 42, 66); 2 -> Color.rgb(245, 245, 245)
        else -> Color.WHITE }
    private fun card2() = when (themeMode) {
        0 -> Color.argb(225, 112, 54, 80); 2 -> Color.rgb(238, 238, 238)
        else -> Color.rgb(255, 255, 255) }
    private fun pill() = when (themeMode) {
        0 -> Color.argb(230, 110, 52, 72); 2 -> Color.rgb(240, 240, 240)
        else -> Color.WHITE }
    private fun accent() = when (themeMode) {
        0 -> pink; 2 -> Color.rgb(17, 17, 17); else -> Color.rgb(20, 150, 130) }
    // Primary button: coral in reference themes, black (white text) in Minimal Seto.
    private fun primary() = if (minimal) Color.rgb(17, 17, 17) else coral
    private fun themeName() = when (themeMode) {
        0 -> "Gadha theme"; 2 -> "Minimal Seto theme"; else -> "Halka theme" }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun now() = SimpleDateFormat("HH.mm", Locale.US).format(Date())

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        installCrashHandler()   // FIRST: even startup failures get recorded
        try { applyGoMuseFullScreen() } catch (_: Throwable) {}
        try { load() } catch (e: Throwable) {
            // Safe defaults; never crash-loop on bad prefs/data.
            themeMode = 0; langMode = 0; Lang.mode = 0; officeName = "GoMuse Office"
            recordCrash("load", e)
        }
        try { show("accounts", push = false) } catch (e: Throwable) {
            recordCrash("home", e); showFallback(e)
        }
        if (restoredStaff > 0) toast(tr("$restoredStaff staff backup bata farkiyo ✓",
            "$restoredStaff staff restored from backup ✓"))
        registerBackCallback()
        try { showCrashIfAny() } catch (_: Throwable) {}
        try { checkForUpdate(manual = false) } catch (_: Throwable) {}
    }
    private fun recordCrash(stage: String, e: Throwable) {
        try {
            val sw = StringWriter(); e.printStackTrace(PrintWriter(sw))
            File(filesDir, "crash.txt").writeText("GoMuse $stage crash ${Date()}\n$sw")
        } catch (_: Throwable) {}
    }
    /** Last-resort screen so a startup bug can never brick the app. */
    private fun showFallback(e: Throwable) {
        try {
            val root = LinearLayout(this); root.orientation = LinearLayout.VERTICAL
            root.setPadding(dp(28), dp(48), dp(28), dp(28))
            root.background = rounded(Color.rgb(62, 18, 48), 0)
            root.addView(tv("GoMuse", 34f, Color.WHITE, bold = true, serif = true))
            root.addView(tv(tr("App khulda problem bhayo, tara data safe chha. Feri try gara — bhayena bhane yo screenshot pathau.",
                    "Something went wrong opening the app, but your data is safe. Try again — if it persists, send this screenshot."),
                16f, Color.rgb(255, 230, 238)).apply { layoutParams = lp(-1, -2, 0, 16) })
            root.addView(tv(e.javaClass.simpleName + ": " + (e.message ?: ""), 13f,
                Color.rgb(238, 200, 198)).apply { layoutParams = lp(-1, -2, 0, 12) })
            val retry = tv(tr("Feri try gara", "Retry"), 16f, Color.WHITE, bold = true)
            retry.gravity = Gravity.CENTER; retry.background = rounded(coral, 28)
            retry.setPadding(dp(16), dp(15), dp(16), dp(15))
            retry.layoutParams = lp(-1, -2, 0, 24); retry.isClickable = true
            retry.setOnClickListener {
                try { load(); show("accounts", push = false) } catch (e2: Throwable) { recordCrash("retry", e2) }
            }
            root.addView(retry)
            setContentView(root)
        } catch (_: Throwable) {}
    }
    /** Predictive back (API 33+): same 1-step logic as onBackPressed. */
    private fun registerBackCallback() {
        if (Build.VERSION.SDK_INT < 33) return
        try {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT
            ) { handleBack() }
        } catch (_: Throwable) {}
    }
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { handleBack() }
    /** Back = exactly 1 step: previous screen, else Home, else
     *  double-back on Home exits. Never closes from inner screens. */
    private fun handleBack() {
        try {
            while (navStack.isNotEmpty()) {
                val prev = navStack.removeAt(navStack.size - 1)
                if (prev != screen) { show(prev, push = false); return }
            }
            if (screen != "accounts") { show("accounts", push = false); return }
            val nowMs = System.currentTimeMillis()
            if (nowMs - lastBackAt < 2000) { finish(); return }
            lastBackAt = nowMs
            toastShort(tr("Banda garna feri Back thicha", "Press Back again to exit"))
        } catch (_: Throwable) { try { show("accounts", push = false) } catch (_: Throwable) {} }
    }
    override fun onDestroy() { alive = false; handler.removeCallbacksAndMessages(null); super.onDestroy() }
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) try { applyGoMuseFullScreen() } catch (_: Throwable) {}
    }
    override fun onResume() {
        super.onResume()
        try { applyGoMuseFullScreen() } catch (_: Throwable) {}
        try { if (applySlotStatusFiles()) { save(); show(screen, push = false) } } catch (_: Throwable) {}
        if (awaitingInstallPermission) {
            awaitingInstallPermission = false
            val f = pendingInstallFile
            if (f != null && f.exists()) {
                if (Build.VERSION.SDK_INT < 26 || packageManager.canRequestPackageInstalls())
                    launchInstall(f)
                else toast(tr("Install permission chahinchha — Settings bata GoMuse lai allow gara, ani Settings → App Update bata feri try gara",
                        "Install permission needed — allow GoMuse in Settings, then try again from Settings → App Update"))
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
                .setTitle(tr("GoMuse pachhillo choti crash bhayo", "GoMuse crashed last time"))
                .setMessage(txt).setPositiveButton("OK", null).show()
        }
    }

    // ---------- persistence ----------
    private fun prefs() = getSharedPreferences("himuse", Context.MODE_PRIVATE)
    /** Tolerant per-item parse: one bad entry skips only itself, never
     *  wipes the whole staff list (v0.4.0 staff-data audit). */
    private fun parseEmployees(json: String?): MutableList<Employee>? {
        if (json.isNullOrBlank()) return null
        val arr = try { JSONArray(json) } catch (_: Throwable) { return null }
        val out = mutableListOf<Employee>()
        for (i in 0 until arr.length()) {
            try {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optLong("id", 0L); if (id == 0L) continue
                val slot = o.optInt("slot", 0)
                // Purge only old pre-filled demo staff never converted to
                // a real login slot; real slots (1..10) always kept.
                val wasPreFilled = o.optBoolean("example", id in 1L..4L)
                if (wasPreFilled && slot !in 1..10) continue
                out.add(Employee(id, o.optString("name", "Employee"), o.optString("role", ""),
                    o.optString("skill", ""), o.optInt("color", pink), o.optString("status", "Ready"),
                    o.optString("last", ""), o.optString("report", "No report yet"),
                    slotIndex = slot, loginState = o.optString("login", "not"),
                    lastOpened = o.optString("opened", ""),
                    level = o.optString("level", "Staff")
                        .takeIf { it in listOf("Boss", "Manager", "Staff") } ?: "Staff"))
            } catch (_: Throwable) { /* skip bad item only */ }
        }
        return out
    }
    private fun employeesJson(list: List<Employee>): String {
        val ea = JSONArray()
        list.forEach { e -> ea.put(JSONObject().put("id", e.id).put("name", e.name)
            .put("role", e.role).put("skill", e.skill).put("color", e.color)
            .put("status", e.status).put("last", e.lastActive).put("report", e.report)
            .put("slot", e.slotIndex).put("login", e.loginState).put("opened", e.lastOpened)
            .put("level", e.level)) }
        return ea.toString()
    }
    private fun load() {
        employees.clear(); tasks.clear(); rooms.clear(); roomMsgs.clear()
        employeesDamaged = false; restoredStaff = 0
        themeMode = prefs().getInt("themeMode", if (prefs().getBoolean("dark", true)) 0 else 1)
            .coerceIn(0, 2)
        langMode = prefs().getInt("langMode", 0).coerceIn(0, 1); Lang.mode = langMode
        manualMode = prefs().getBoolean("manualMsgMode", true)
        officeName = prefs().getString("officeName", "GoMuse Office")?.trim()
            ?.take(30)?.ifBlank { "GoMuse Office" } ?: "GoMuse Office"
        totalOpens = prefs().getInt("totalOpens", 0)
        try {
            val od = JSONObject(prefs().getString("opensByDay", "{}"))
            od.keys().forEach { opensByDay[it] = od.optInt(it) }
        } catch (_: Exception) {}
        // Staff: main copy -> backup pref -> backup file. If the main
        // copy is damaged/empty but a backup has staff, restore it.
        // (v0.3.4 bug: backup was written but never read back, and a
        // later save() overwrote staff with the empty list.)
        // Union-merge EVERY copy (main + backup pref + backup file):
        // a partial/empty main copy can never hide staff that a backup
        // still has. Main copy wins per id (newest fields).
        val mainJson = prefs().getString("employees", null)
        val mainStaff = parseEmployees(mainJson)
        if (mainJson != null && mainStaff == null) employeesDamaged = true
        val prefStaff = parseEmployees(prefs().getString("employees_backup", null))
        val fileStaff = try {
            parseEmployees(File(filesDir, "employees_backup.json")
                .takeIf { it.exists() }?.readText())
        } catch (_: Throwable) { null }
        val merged = linkedMapOf<Long, Employee>()
        listOf(fileStaff, prefStaff, mainStaff).forEach { list ->
            list?.forEach { merged[it.id] = it }
        }
        val staff = merged.values.toMutableList()
        val mainCount = mainStaff?.size ?: 0
        if (staff.size > mainCount) {
            restoredStaff = staff.size - mainCount; employeesDamaged = false
        }
        employees.addAll(staff)
        staffLoaded = true
        val ta = try { JSONArray(prefs().getString("tasks", "[]")) } catch (_: Throwable) { JSONArray() }
        for (i in 0 until ta.length()) {
            try { val o = ta.optJSONObject(i) ?: continue
                tasks.add(TaskItem(o.optLong("id"), o.optLong("emp"), o.optString("title", ""),
                    o.optString("status", "Prepared"), o.optString("result", ""),
                    o.optString("prepared", ""), o.optLong("room", -1), o.optInt("round", 0),
                    o.optString("stage", ""), o.optString("bossWork", ""),
                    o.optLong("bossManager", -1)))
            } catch (_: Throwable) {}
        }
        // Muse Talk rooms + messages (v0.4.0), tolerant parse.
        try {
            val ra = JSONArray(prefs().getString("rooms", "[]"))
            for (i in 0 until ra.length()) {
                val o = ra.optJSONObject(i) ?: continue
                val members = mutableListOf<Long>()
                val ma = o.optJSONArray("members")
                if (ma != null) for (j in 0 until ma.length()) members.add(ma.optLong(j))
                rooms.add(ChatRoom(o.optLong("id"), o.optString("name", "Group"),
                    members, o.optInt("round", 1).coerceAtLeast(1), o.optString("created", "")))
            }
            val ma2 = JSONArray(prefs().getString("roomMsgs", "[]"))
            for (i in 0 until ma2.length()) {
                val o = ma2.optJSONObject(i) ?: continue
                roomMsgs.add(RoomMsg(o.optLong("id"), o.optLong("room"), o.optLong("sender", -2),
                    o.optString("senderName", ""), o.optString("text", ""),
                    o.optInt("round", 1), o.optString("status", ""), o.optString("time", "")))
            }
        } catch (_: Throwable) {}
        if (restoredStaff > 0) save(sync = true)   // heal main copy from backup
        // Always refresh backups from a good load (sync, critical path)
        if (employees.isNotEmpty()) save(sync = true)
    }
    private fun save(sync: Boolean = false) {
        val ta = JSONArray()
        tasks.forEach { t -> ta.put(JSONObject().put("id", t.id).put("emp", t.employeeId)
            .put("title", t.title).put("status", t.status).put("result", t.result)
            .put("prepared", t.preparedText).put("room", t.roomId).put("round", t.round)
            .put("stage", t.stage).put("bossWork", t.bossWork)
            .put("bossManager", t.bossManagerId)) }
        val ra = JSONArray()
        rooms.forEach { r -> val ma = JSONArray(); r.memberIds.forEach { ma.put(it) }
            ra.put(JSONObject().put("id", r.id).put("name", r.name).put("members", ma)
                .put("round", r.round).put("created", r.created)) }
        val rma = JSONArray()
        roomMsgs.takeLast(500).forEach { m -> rma.put(JSONObject().put("id", m.id)
            .put("room", m.roomId).put("sender", m.senderId).put("senderName", m.senderName)
            .put("text", m.text).put("round", m.round).put("status", m.status).put("time", m.time)) }
        val od = JSONObject(); opensByDay.forEach { (k, v) -> od.put(k, v) }
        val ed = prefs().edit().putBoolean("dark", dark).putInt("themeMode", themeMode)
            .putInt("langMode", langMode).putString("officeName", officeName)
            .putString("tasks", ta.toString()).putString("rooms", ra.toString())
            .putString("roomMsgs", rma.toString()).putInt("totalOpens", totalOpens)
            .putBoolean("manualMsgMode", manualMode)
            .putString("opensByDay", od.toString())
        // NEVER overwrite staff data with an empty list unless the user
        // intentionally deleted/reset. Also never before load() ran
        // (startup save race) and never when any stored copy still has
        // staff. This is the v0.4.2 data safeguard.
        val storedHasStaff = employees.isEmpty() && !allowEmptyStaffSave && try {
            !parseEmployees(prefs().getString("employees", null)).isNullOrEmpty() ||
            !parseEmployees(prefs().getString("employees_backup", null)).isNullOrEmpty() ||
            !parseEmployees(File(filesDir, "employees_backup.json")
                .takeIf { it.exists() }?.readText()).isNullOrEmpty()
        } catch (_: Throwable) { false }
        if (staffLoaded && !(employees.isEmpty() && !allowEmptyStaffSave &&
                (employeesDamaged || storedHasStaff))) {
            ed.putString("employees", employeesJson(employees))
            if (employees.isNotEmpty()) {
                val json = employeesJson(employees)
                ed.putString("employees_backup", json)
                // Atomic file backup; sync on critical saves (add/delete/
                // restore/load-heal), background otherwise (smoothness).
                val writeBackup = {
                    try {
                        val tmp = File(filesDir, "employees_backup.tmp")
                        tmp.writeText(json)
                        tmp.renameTo(File(filesDir, "employees_backup.json"))
                    } catch (_: Throwable) {}
                }
                if (sync) writeBackup() else Thread { writeBackup() }.start()
            }
        }
        // Smoothness: async apply normally; sync commit for staff
        // add/delete/restore so data survives an immediate process kill.
        if (sync) ed.commit() else ed.apply()
    }
    // ---------- Muse account slots (core concept) ----------
    /** Settings / empty-state "Staff data farkau": union backups, then
     *  scan slot WebView data dirs (app_webview_slotN) + slot status
     *  files; a slot with a login session but no staff record gets a
     *  recovered staff card so the session is usable again. */
    private fun recoverStaff() {
        val before = employees.size
        val merged = linkedMapOf<Long, Employee>()
        listOf(parseEmployees(prefs().getString("employees", null)),
            parseEmployees(prefs().getString("employees_backup", null)),
            try { parseEmployees(File(filesDir, "employees_backup.json")
                .takeIf { it.exists() }?.readText()) } catch (_: Throwable) { null }
        ).forEach { list -> list?.forEach { merged[it.id] = it } }
        employees.forEach { merged[it.id] = it }
        employees.clear(); employees.addAll(merged.values)
        val usedSlots = employees.map { it.slotIndex }.toSet()
        var recoveredSlots = 0
        for (slot in 1..10) {
            if (slot in usedSlots) continue
            val dir = File(dataDir, "app_webview_slot$slot")
            val hasSession = dir.exists() &&
                (dir.walkTopDown().take(50).any { it.isFile && it.length() > 0 })
            if (hasSession) {
                employees.add(Employee(System.currentTimeMillis() + slot,
                    tr("Staff Slot $slot", "Staff Slot $slot"),
                    tr("Muse Account (farkaiyeko)", "Muse Account (recovered)"),
                    "", pink, "Ready", now(), "No report yet",
                    slotIndex = slot, loginState = "opened"))
                recoveredSlots++
            }
        }
        staffLoaded = true; employeesDamaged = false
        if (employees.isNotEmpty()) save(sync = true)
        val gained = employees.size - before
        toast(if (gained > 0) tr("$gained staff farkiyo ✓ (jamma ${employees.size})",
                "$gained staff recovered ✓ (${employees.size} total)")
            else tr("Farkaune staff bhettiyena — ahile ${employees.size} staff chha",
                "No staff to recover — ${employees.size} staff now"))
        show(screen, push = false)
    }
    private fun loginLabel(e: Employee): String = when (e.loginState) {
        "logged" -> tr("● Logged in · Slot ${e.slotIndex}", "● Logged in · Slot ${e.slotIndex}") +
            if (e.lastOpened.isNotBlank()) tr(" · khuleko ${e.lastOpened}", " · opened ${e.lastOpened}") else ""
        "opened" -> tr("● Login page khuleko · Slot ${e.slotIndex} — login confirm baki",
            "● Login page opened · Slot ${e.slotIndex} — login not confirmed yet")
        else -> tr("● Login bhako chhaina · Slot ${e.slotIndex} — thichera login gara",
            "● Not logged in · Slot ${e.slotIndex} — tap to log in")
    }
    private fun statusLabel(status: String): String = when (status) {
        "Ready" -> tr("Tayar", "Ready"); "Working" -> tr("Kaam gardai", "Working")
        "Done" -> tr("Sakiyo", "Done"); "Prepared" -> tr("Tayar bhayo", "Prepared")
        "Sent" -> tr("Pathaiyo", "Sent"); "Task prepared" -> tr("Task tayar", "Task prepared")
        else -> status
    }
    private fun reportLabel(report: String): String =
        if (report == "No report yet") tr("Ahile samma report chhaina", "No report yet") else report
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
        if (e.slotIndex !in 1..10) { toast(tr("${e.name} ko login slot chhaina — Muse Account thapera naya slot banaune", "${e.name} has no login slot — add a Muse account to create one")); return }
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
        i.putExtra("clearAndFinish", clearAndFinish); i.putExtra("themeMode", themeMode); i.putExtra("langMode", langMode)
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
    private fun preparedTaskText(e: Employee, instruction: String): String = tr(
        "Hi ${e.name}, timi GoMuse office ko ${e.role} hau.\n" +
            "Timro responsibility: ${e.skill}\n\n" +
            "Task: $instruction\n\n" +
            "Afno responsibility ko part matra gara. Sakepachi report yesto format ma deu:\n" +
            "REPORT — ${e.name} (${e.role}): <ke garyau, result ke bhayo, next step ke chha>",
        "Hi ${e.name}, you are the ${e.role} in the GoMuse office.\n" +
            "Your responsibility: ${e.skill}\n\n" +
            "Task: $instruction\n\n" +
            "Do only your responsibility part. When done, report in this format:\n" +
            "REPORT — ${e.name} (${e.role}): <what you did, the result, next step>")
    private fun copyText(label: String, text: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        toast(tr("Copy bhayo — slot kholera paste gara", "Copied — open the slot and paste"))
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
    /** Mathi matra rounded (bottom nav: tala edge ma tansine full-width bar). */
    private fun roundedTop(color: Int, radius: Int, stroke: Int = 0): GradientDrawable {
        val g = GradientDrawable(); g.shape = GradientDrawable.RECTANGLE
        val r = dp(radius).toFloat()
        g.cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
        g.setColor(color)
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
    // ---------- staff profile photo ----------
    private fun photoFile(id: Long) = File(filesDir, "staff_photo_$id.jpg")
    private fun staffPhoto(e: Employee): Bitmap? {
        photoCache[e.id]?.let { return it }
        val f = photoFile(e.id)
        if (!f.exists()) return null
        return try {
            val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
            BitmapFactory.decodeFile(f.absolutePath, opts)?.also { photoCache[e.id] = it }
        } catch (_: Throwable) { null }
    }
    /** Avatar: profile photo (circle crop) if set, else initial letter. */
    private fun avatarFor(e: Employee, size: Int): View {
        val bmp = staffPhoto(e)
        if (bmp == null) return avatar(e.name, e.color, size)
        val iv = ImageView(this)
        iv.setImageBitmap(bmp); iv.scaleType = ImageView.ScaleType.CENTER_CROP
        iv.layoutParams = lp(size, size)
        iv.clipToOutline = true
        iv.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setOval(0, 0, view.width, view.height)
            }
        }
        return iv
    }
    private fun pickStaffPhoto(e: Employee) {
        photoPickEmpId = e.id
        try {
            val intent = if (Build.VERSION.SDK_INT >= 33) {
                Intent(android.provider.MediaStore.ACTION_PICK_IMAGES).apply { type = "image/*" }
            } else {
                Intent(Intent.ACTION_GET_CONTENT).apply {
                    type = "image/*"; addCategory(Intent.CATEGORY_OPENABLE)
                }
            }
            @Suppress("DEPRECATION") startActivityForResult(intent, 4711)
        } catch (_: Throwable) {
            toast(tr("Photo picker khulena", "Photo picker did not open"))
        }
    }
    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 4711 || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        val empId = photoPickEmpId
        // Decode/downscale/save off main thread (smoothness)
        Thread {
            try {
                val input = contentResolver.openInputStream(uri) ?: return@Thread
                val raw = BitmapFactory.decodeStream(input); input.close()
                if (raw == null) return@Thread
                val side = minOf(raw.width, raw.height)
                val cropped = Bitmap.createBitmap(raw,
                    (raw.width - side) / 2, (raw.height - side) / 2, side, side)
                val scaled = if (side > 512)
                    Bitmap.createScaledBitmap(cropped, 512, 512, true) else cropped
                val tmp = File(filesDir, "staff_photo_$empId.tmp")
                tmp.outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 88, it) }
                tmp.renameTo(photoFile(empId))
                handler.post {
                    photoCache[empId] = scaled
                    toast(tr("Profile photo save bhayo ✓", "Profile photo saved ✓"))
                    show(screen, push = false)
                }
            } catch (_: Throwable) {
                handler.post { toast(tr("Photo save bhayena", "Photo could not be saved")) }
            }
        }.start()
    }
    private fun iconCircle(icon: String, bg: Int, fgColor: Int, size: Int = 52, onClick: () -> Unit): TextView {
        val t = tv(icon, 20f, fgColor, bold = true); t.gravity = Gravity.CENTER
        t.background = circleBg(bg); t.layoutParams = lp(size, size)
        t.isClickable = true; t.setOnClickListener { onClick() }; return t
    }
    /** Manager mascot (Bishal ko chhanau) — rounded-corner image. */
    private fun logoView(size: Int): ImageView {
        val iv = ImageView(this)
        iv.setImageResource(R.drawable.mascot_manager)
        iv.scaleType = ImageView.ScaleType.CENTER_CROP
        iv.layoutParams = lp(size, size)
        iv.clipToOutline = true
        iv.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                val r = dp(16).toFloat()
                outline.setRoundRect(0, 0, view.width, view.height, r)
            }
        }
        return iv
    }
    private fun accentLine(): View {
        val v = View(this); v.background = rounded(accent(), 3); v.layoutParams = lp(52, 5, 2, 6, 0, 8); return v
    }
    private fun screenRoot(main: Boolean): Pair<FrameLayout, LinearLayout> {
        val root = FrameLayout(this)
        root.background = when (themeMode) {
            0 -> bgGrad(Color.rgb(122, 52, 44), Color.rgb(62, 18, 48))
            2 -> rounded(Color.WHITE, 0)   // Minimal Seto: solid white, no gradient
            else -> bgGrad(Color.rgb(196, 232, 222), Color.rgb(214, 240, 232)) }
        // True edge-to-edge (v0.4.1): root background fills the WHOLE
        // display incl. status/cutout area — no dead negative-space band
        // on top. Only the scroll content gets safe top padding (cutout
        // height), and clipToPadding=false lets scrolled content pass
        // through that area instead of being clipped/cut at its edge.
        val scroll = ScrollView(this); scroll.isFillViewport = true
        scroll.clipToPadding = false
        val content = LinearLayout(this); content.orientation = LinearLayout.VERTICAL
        content.gravity = Gravity.TOP   // never centre/blank-shift content
        // Bottom padding = nav height + margin, taki antim card nav
        // mathi purai scroll bhayera dekhiyos (nav le nachhopos).
        val navH = if (main) NAV_WRAP_H else 0
        content.setPadding(dp(20), dp(14), dp(20), dp(20 + navH))
        scroll.addView(content, FrameLayout.LayoutParams(-1, -2))
        // v0.4.4 nav fix (Bishal): floating rounded pill + pachhadi ko
        // background band hatyo. Scroll purai screen bhari chha, nav
        // tala bottom edge mai anchored full-width bar bhayera overlay
        // baschha — raised centre button waripari ko transparent thau
        // bata pachhadi ko content dekhchha, kunai extra band chhaina.
        root.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        val nav = if (main) bottomNav() else null
        if (nav != null) root.addView(nav, FrameLayout.LayoutParams(
            -1, dp(NAV_WRAP_H), Gravity.BOTTOM))
        applyEdgeToEdgeInsets(root) { left, top, right, bottom, ime ->
            content.setPadding(dp(20) + left, dp(14) + top,
                dp(20) + right, dp(20 + navH) + maxOf(bottom, ime))
            // Gesture/cutout sliver nav bhitra nai: bar ko background
            // tala edge samma pugchha, bhitra ko padding matra badchha
            // (bar tala bata uthdaina, pachhadi band bandaina).
            if (nav != null) {
                nav.layoutParams = FrameLayout.LayoutParams(
                    -1, dp(NAV_WRAP_H) + bottom, Gravity.BOTTOM)
                val bar = nav.getChildAt(0)
                bar.layoutParams = FrameLayout.LayoutParams(
                    -1, dp(NAV_BAR_H) + bottom, Gravity.BOTTOM)
                bar.setPadding(left, dp(6), right, dp(10) + bottom)
            }
        }
        // Scroll position preserve (v0.4.2): tab switch / theme / lang /
        // bottom-nav rebuild ma user jaha chha tehi baschha, afai top
        // jadaina. (Purano scrollTo(0,0) nai jump ko karan thiyo.)
        val scrollKey = screen
        scroll.setOnScrollChangeListener { _, _, y, _, _ -> scrollPos[scrollKey] = y }
        content.descendantFocusability = ViewGroup.FOCUS_BEFORE_DESCENDANTS
        scroll.post { scroll.scrollTo(0, scrollPos[scrollKey] ?: 0) }
        return root to content
    }
    private fun bottomNav(): FrameLayout {
        // Wrap transparent chha — pachhadi ko content dekhchha, kunai
        // background band chhaina (v0.4.4).
        val wrap = FrameLayout(this)
        val bar = LinearLayout(this); bar.orientation = LinearLayout.HORIZONTAL
        // Bottom-align cells so every label shares one baseline low in the
        // bar, fully below the raised centre button (never covered by it).
        bar.gravity = Gravity.BOTTOM
        bar.setPadding(0, dp(6), 0, dp(10))
        // Full-width bar, mathi matra halka rounded + top border,
        // tala/left/right screen edge mai tansine (floating pill hoina).
        bar.background = roundedTop(when (themeMode) {
                0 -> Color.rgb(52, 24, 42); 2 -> Color.rgb(245, 245, 245)
                else -> Color.WHITE }, 24,
            if (dark) Color.argb(70, 255, 255, 255) else Color.argb(45, 0, 0, 0))
        bar.elevation = dp(8).toFloat()
        val items = listOf(t("accounts") to "accounts", t("office") to "office",
            t("monitor") to "monitor", t("sessions") to "sessions", t("settings") to "settings")
        val kinds = listOf("accounts", "office", "monitor", "sessions", "settings")
        items.forEachIndexed { i, (label, scr) ->
            val cell = LinearLayout(this); cell.orientation = LinearLayout.VERTICAL
            cell.gravity = Gravity.CENTER; cell.isClickable = true
            cell.setOnClickListener { if (screen != scr) show(scr) }
            val active = screen == scr
            if (i != 2) {
                val icon = NavIconView(this, kinds[i],
                    if (active) (if (minimal) Color.rgb(17,17,17) else coral) else sub())
                icon.layoutParams = lp(26, 26)
                cell.addView(icon)
            } else cell.addView(spacer(26))
            cell.addView(tv(label, 12.5f, if (active) fg() else sub(), bold = active).apply {
                gravity = Gravity.CENTER; isSingleLine = true })
            val dot = View(this); dot.background = circleBg(if (active) accent() else Color.TRANSPARENT)
            dot.layoutParams = lp(6, 6, 0, 3); cell.addView(dot)
            bar.addView(cell, weightLp(1f))
        }
        // Margin chhaina: bar screen ko tala/left/right edge mai baschha,
        // width purai use garchha.
        wrap.addView(bar, FrameLayout.LayoutParams(-1, dp(NAV_BAR_H), Gravity.BOTTOM))
        val centre = FrameLayout(this)
        centre.background = circleBg(primary(), Color.WHITE); centre.isClickable = true
        centre.elevation = dp(10).toFloat()
        centre.setOnClickListener { show("monitor") }
        val centreIcon = NavIconView(this, "monitor", Color.WHITE)
        centreIcon.layoutParams = FrameLayout.LayoutParams(dp(30), dp(30),
            Gravity.CENTER)
        centre.addView(centreIcon)
        // 60dp raised button: bar mathi 24dp uthchha, tala ko bhag bar
        // bhitra baschha; Monitor label nachhopne, content nachhopne
        // (content bottom padding = nav height chha).
        val cLp = FrameLayout.LayoutParams(dp(60), dp(60), Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        wrap.addView(centre, cLp)
        return wrap
    }
    private fun headerRow(title: String, subtitle: String): LinearLayout {
        val l = col(tv(title, 42f, fg(), serif = true), accentLine(),
            tv(subtitle, 12.5f, sub(), bold = true))
        return l
    }
    private fun backHeader(title: String, backTo: String): LinearLayout {
        val back = iconCircle("‹", pill(), fg(), 46) { handleBack() }
        val t = tv(title, 26f, fg(), bold = true); t.layoutParams = lp(-2, -2, 14)
        return row(back, t)
    }

    fun show(scr: String, push: Boolean = true) {
        // 1-step back stack: remember where we came from (refreshing the
        // same screen never pushes, post-action jumps pass push=false).
        if (push && scr != screen && navStack.lastOrNull() != screen) {
            navStack.add(screen)
            if (navStack.size > 30) navStack.removeAt(0)
        }
        screen = scr; msgBox = null; msgScroll = null
        when (scr) {
            "accounts" -> homeScreen()
            "office" -> officeScreen()
            "monitor" -> monitorScreen()
            "sessions" -> sessionsScreen()
            "settings" -> settingsScreen()
            "museTalk" -> museTalkScreen()
            "room" -> roomScreen()
            "agentTalk" -> agentTalkScreen()
            "broadcast" -> broadcastScreen()
            "features" -> featuresScreen()
            "employee" -> employeeScreen()
            "addEmployee" -> employeeFormScreen()
            "relay" -> relayScreen()
            else -> homeScreen()
        }
        // Short interpolated transition (smoothness, 120fps-friendly)
        try {
            val content = findViewById<ViewGroup>(android.R.id.content)
            val child = if (content.childCount > 0) content.getChildAt(0) else null
            child?.apply {
                alpha = 0.55f; translationY = dp(14).toFloat()
                animate().alpha(1f).translationY(0f).setDuration(170)
                    .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
            }
        } catch (_: Throwable) {}
    }

    // ---------- HOME / ACCOUNTS ----------
    private fun homeScreen() {
        val (root, c) = screenRoot(true)
        val top = row(iconCircle("☰", pill(), fg()) { show("settings") },
            View(this).apply { layoutParams = weightLp(1f) },
            iconCircle(if (dark) "♡" else "♥", pill(), fg()) {
                themeMode = (themeMode + 1) % 3; save(); show("accounts")
                toast(themeName())
            })
        c.addView(top)
        val titleRow = row(col(tv(officeName, 46f, fg(), serif = true).apply {
                maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END },
            accentLine(),
            tv(t("subtitle"), 12.5f, sub(), bold = true)).apply { layoutParams = weightLp(1f) },
            logoView(58))
        titleRow.layoutParams = lp(-1, -2, 0, 10)
        c.addView(titleRow)
        // quick actions 2x2
        val actions = listOf("➤" to t("broadcast") to "broadcast", "▭" to "Muse Talk" to "museTalk",
            "◉" to "Agent Talk" to "agentTalk", "✦" to t("features") to "features")
        for (r in 0..1) {
            val rowL = LinearLayout(this); rowL.orientation = LinearLayout.HORIZONTAL
            rowL.layoutParams = lp(-1, -2, 0, 12)
            for (colI in 0..1) {
                val (iconLabel, scr) = actions[r * 2 + colI]
                val chip = row(iconCircle(iconLabel.first, when (themeMode) {
                        0 -> Color.argb(90, 236, 95, 168); 2 -> Color.rgb(232, 232, 232)
                        else -> Color.rgb(210, 240, 232) }, fg(), 40) { show(scr) },
                    tv(iconLabel.second, 16f, fg(), bold = true).apply { layoutParams = lp(-2, -2, 10) })
                chip.background = rounded(pill(), 35); chip.setPadding(dp(10), dp(8), dp(10), dp(8))
                chip.isClickable = true; chip.setOnClickListener { show(scr) }
                val p = weightLp(1f); p.setMargins(if (colI == 0) 0 else dp(10), 0, 0, 0)
                rowL.addView(chip, p)
            }
            c.addView(rowL)
        }
        // Pixel Office card (v0.4.2 redesign): safa card — mascot,
        // office name, staff/logged-in count, staff avatar row,
        // Office khola button. Sano mini floor plan hatyo (khattam
        // dekhintheo); thulo floor plan Office tab bhitra chha.
        val loggedCount = employees.count { it.loginState == "logged" }
        val officeCard = LinearLayout(this); officeCard.orientation = LinearLayout.VERTICAL
        officeCard.background = if (minimal) rounded(Color.rgb(245, 245, 245), 28,
                Color.argb(40, 0, 0, 0))
            else GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(122, 52, 72), Color.rgb(84, 30, 62)))
                .apply { cornerRadius = dp(28).toFloat() }
        officeCard.setPadding(dp(20), dp(18), dp(20), dp(18))
        officeCard.layoutParams = lp(-1, -2, 0, 18)
        val ocTop = LinearLayout(this); ocTop.orientation = LinearLayout.HORIZONTAL
        ocTop.gravity = Gravity.CENTER_VERTICAL
        ocTop.addView(logoView(76))
        val ocText = col(
            tv(officeName, 27f, if (minimal) fg() else Color.WHITE, serif = true)
                .apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END },
            tv("PIXEL OFFICE", 11.5f, if (minimal) sub() else Color.rgb(255, 196, 214), bold = true),
            tv(if (employees.isEmpty())
                    tr("Office khali chha — pahilo Muse account thapa, staff yaha aauchha",
                        "Office is empty — add your first Muse account, staff appear here")
                else tr("${employees.size} AI staff · $loggedCount logged-in · kaam garna tayar",
                    "${employees.size} AI staff · $loggedCount logged in · ready to work"),
                14f, if (minimal) sub() else Color.rgb(255, 232, 238))
                .apply { layoutParams = lp(-1, -2, 0, 5) })
        ocText.layoutParams = lp(-2, -2, 16).apply { weight = 1f; width = 0 }
        ocTop.addView(ocText)
        officeCard.addView(ocTop)
        // Staff avatar row (photo/initial), overlap style + "+N" chip.
        if (employees.isNotEmpty()) {
            val avatarRow = LinearLayout(this); avatarRow.orientation = LinearLayout.HORIZONTAL
            avatarRow.gravity = Gravity.CENTER_VERTICAL
            avatarRow.layoutParams = lp(-1, -2, 0, 14)
            employees.take(6).forEachIndexed { i, e ->
                val av = avatarFor(e, 42)
                val avLp = lp(42, 42); if (i > 0) avLp.setMargins(dp(-10), 0, 0, 0)
                avatarRow.addView(av, avLp)
            }
            if (employees.size > 6) {
                val more = tv("+${employees.size - 6}", 14f, Color.WHITE, bold = true)
                more.gravity = Gravity.CENTER
                more.background = circleBg(if (minimal) Color.rgb(17,17,17) else coral)
                val mLp = lp(42, 42); mLp.setMargins(dp(-10), 0, 0, 0)
                avatarRow.addView(more, mLp)
            }
            val names = tv(employees.take(3).joinToString(", ") { it.name } +
                    if (employees.size > 3) "…" else "",
                13.5f, if (minimal) sub() else Color.rgb(255, 220, 232))
            names.layoutParams = lp(-2, -2, 12)
            avatarRow.addView(names)
            officeCard.addView(avatarRow)
        }
        val ocBtn = tv(t("officeOpen") + "  ›", 15.5f, Color.WHITE, bold = true)
        ocBtn.gravity = Gravity.CENTER
        ocBtn.background = rounded(if (minimal) Color.rgb(17, 17, 17) else coral, 24)
        ocBtn.setPadding(dp(16), dp(12), dp(16), dp(12))
        ocBtn.layoutParams = lp(-1, -2, 0, 16)
        officeCard.addView(ocBtn)
        officeCard.isClickable = true; officeCard.setOnClickListener { show("office") }
        c.addView(officeCard)
        // Unmissable primary action: add a real Muse account slot.
        c.addView(addAccountButton(16))
        c.addView(tv(tr("＋ Muse Account thapa thicha → name/role halne → Muse login page khulchha → " +
                "afno account login garne → tyo account timro AI employee banchha.",
                "Tap ＋ Add Muse Account → enter name/role → Muse login page opens → " +
                "log in with your account → that account becomes your AI employee."),
            12.5f, sub()).apply { layoutParams = lp(-1, -2, 4, 8) })
        // Muse Accounts
        val accHead = row(tv(tr("Muse Account haru", "Muse Accounts"), 27f, fg(), serif = true).apply { layoutParams = weightLp(1f) },
            tv("${employees.size} ${t("cards")}", 12.5f, fg()).apply {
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
            cell.isClickable = true; cell.setOnClickListener { if (accountTab != tab) { accountTab = tab; show("accounts", push = false) } }
            tabs.addView(cell, weightLp(1f))
        }
        tabs.addView(iconCircle("⌕", pill(), fg(), 44) { toast(t("searchSoon")) })
        c.addView(tabs)
        when (accountTab) {
            "Muse" -> {
                if (employees.isEmpty()) {
                    c.addView(infoCard(tr("Ahile Muse account chhaina", "No Muse accounts yet"),
                        tr("Mathi ＋ Muse Account thapa thicha, employee ko name ra role deu, " +
                            "ani afno real Muse account login gara. Harek account ko afnai " +
                            "separate login session slot hunchha (max 10).",
                            "Tap ＋ Add Muse Account above, give the employee a name and role, " +
                            "then log in with your real Muse account. Each account gets its own " +
                            "separate login session slot (max 10).")))
                }
                employees.forEach { e -> c.addView(employeeCard(e)) }
                if (employees.isNotEmpty()) c.addView(addAccountButton(16))
                c.addView(tv(tr("Harek slot = euta real Muse account, afnai separate login session. Max 10 account slot.",
                "Each slot = one real Muse account with its own separate login session. Max 10 account slots."),
                    12.5f, sub()).apply { layoutParams = lp(-1, -2, 4, 10) })
            }
            "Social" -> {
                c.addView(infoCard(tr("Social account haru", "Social accounts"),
                    tr("Social account (Facebook, Instagram, Threads, WhatsApp) employee ko rup ma " +
                        "pachhi ko version ma jodinchha. Ahile Muse account slot ra Agent AI chhalchha — " +
                        "Muse tab bata account thapa, Agent AI tab bata model haru hera.",
                        "Social accounts (Facebook, Instagram, Threads, WhatsApp) will connect as " +
                        "employees in a later version. Muse account slots and Agent AI work now — " +
                        "add an account from the Muse tab, see models in the Agent AI tab.")))
                listOf("Facebook" to Color.rgb(60, 110, 220), "Instagram" to Color.rgb(220, 90, 150),
                    "Threads" to Color.rgb(40, 40, 40), "WhatsApp" to Color.rgb(50, 190, 110)).forEach { (name, colr) ->
                    val cardL = row(avatar(name, colr, 52),
                        col(tv(name, 18f, fg(), bold = true),
                            tv(tr("Pachhi jodinchha · ahile connect bhako chhaina", "Coming later · not connected yet"), 13f, sub())).apply {
                            layoutParams = lp(-2, -2, 14) })
                    cardL.background = rounded(card(), 24); cardL.setPadding(dp(16), dp(12), dp(16), dp(12))
                    cardL.layoutParams = lp(-1, -2, 0, 12); cardL.isClickable = true
                    cardL.setOnClickListener { toast(tr("$name pachhi ko version ma jodinchha", "$name connects in a later version")) }
                    c.addView(cardL)
                }
                c.addView(addAccountButton(16))
            }
            else -> {
                c.addView(infoCard(tr("Agent AI model haru", "Agent AI models"),
                    tr("Muse, Gemini, ChatGPT ra Claude Agent Talk room ma baschhan. " +
                        "Gemini API key halepachi real jawaf aauchha, key nabhaye jhuto jawaf aaudaina.",
                        "Muse, Gemini, ChatGPT and Claude sit in the Agent Talk room. " +
                        "Real replies after a Gemini API key; no fake replies without one.")))
                listOf("Muse" to pink, "Gemini" to Color.rgb(90, 160, 230),
                    "ChatGPT" to Color.rgb(80, 190, 140), "Claude" to orange).forEach { (name, colr) ->
                    val cardL = row(avatar(name, colr, 52),
                        col(tv(name, 18f, fg(), bold = true),
                            tv(tr("Agent Talk member · Gemini key bhaye real, aru pachhi", "Agent Talk member · Gemini real with key, others later"), 13f, sub())).apply {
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
        val cardL = row(avatarFor(e, 56),
            col(tv("${e.name} · ${e.level}", 19f, fg(), bold = true),
                tv(loginLabel(e), 13f, if (e.loginState == "logged") accent() else sub(), bold = true),
                tv(tr("${e.role} · Pachhillo active ${e.lastActive}", "${e.role} · Last active ${e.lastActive}"), 13f, sub()))
                .apply { layoutParams = lp(-2, -2, 14).apply { weight = 1f; width = 0 } },
            iconCircle("▭", pill(), fg(), 44) { openDirectChat(e) },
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
     *  states, GoMuse Office, Broadcast and Monitor. */
    private fun addAccountButton(topMargin: Int = 16): TextView {
        val add = tv(t("addAccount"), 17.5f, Color.WHITE, bold = true)
        add.gravity = Gravity.CENTER; add.background = rounded(primary(), 28)
        add.setPadding(dp(16), dp(16), dp(16), dp(16))
        add.layoutParams = lp(-1, -2, 0, topMargin)
        add.isClickable = true
        add.setOnClickListener { editingId = -1; formColor = 0; show("addEmployee") }
        return add
    }

    // ---------- PIXEL OFFICE (farkiyo v0.4.0, name rename milne) ----------
    private fun photoMap(): Map<Long, Bitmap> =
        employees.mapNotNull { e -> staffPhoto(e)?.let { e.id to it } }.toMap()
    /** Animation rules (v0.4.3): meeting (group/boss-flow pending task)
     *  > login baki > Boss desk > kaam (pending task) > khali interaction. */
    private fun pixelWorkers(): List<PixelWorker> {
        val pending = tasks.filter { it.status == "Prepared" || it.status == "Sent" }
        // Meeting stage animation (v0.4.4): broadcast/staff group msg/
        // report = meeting room; kaam baadne/staff-staff = desk typing
        // (WORK, tala pending bata); report final = Manager/Boss najik
        // (meeting room).
        val meetingStages = setOf("meetBroadcast", "meetStaffMsg",
            "meetReport", "meetFinal")
        val meetingRoomIds = pending.filter { it.roomId >= 0 }
            .groupBy { it.roomId }.filter { (rid, ts) ->
                val room = rooms.firstOrNull { it.id == rid }
                room != null && room.memberIds.size >= 2 &&
                    (ts.any { it.stage.startsWith("boss") || it.stage in meetingStages } ||
                     ts.count { !it.stage.startsWith("meet") } >= 2)
            }.keys
        val meetingIds = rooms.filter { it.id in meetingRoomIds }
            .flatMap { it.memberIds }.toSet()
        val speakerId = pending.firstOrNull { it.roomId in meetingRoomIds }?.employeeId
        return employees.map { e ->
            val latest = tasks.lastOrNull { it.employeeId == e.id }
            val bubble = when {
                latest != null && latest.status != "Done" -> "Task: ${latest.title}"
                latest != null && latest.result.isNotBlank() -> latest.result
                e.report.isNotBlank() && e.report != "No report yet" -> e.report
                else -> ""
            }
            val mode = when {
                e.id in meetingIds -> PixelMode.MEETING
                e.loginState != "logged" -> PixelMode.WAIT
                e.level == "Boss" -> PixelMode.BOSS
                pending.any { it.employeeId == e.id } || e.status == "Working" -> PixelMode.WORK
                else -> PixelMode.IDLE
            }
            PixelWorker(e.id, e.name, e.color, e.loginState == "logged", bubble,
                mode, e.level, speaking = e.id == speakerId)
        }
    }
    private fun pixelLegend(): String {
        val ws = pixelWorkers()
        fun n(m: PixelMode) = ws.count { it.mode == m }
        return tr("💻 Kaam ma ${n(PixelMode.WORK) + n(PixelMode.BOSS)} · " +
            "🤝 Meeting ma ${n(PixelMode.MEETING)} · ☕ Khali ${n(PixelMode.IDLE)} · " +
            "💤 Login baki ${n(PixelMode.WAIT)}",
            "💻 Working ${n(PixelMode.WORK) + n(PixelMode.BOSS)} · " +
            "🤝 In meeting ${n(PixelMode.MEETING)} · ☕ Idle ${n(PixelMode.IDLE)} · " +
            "💤 Login pending ${n(PixelMode.WAIT)}")
    }
    /** Office name rename — Settings bata pani, Pixel Office bata pani. */
    private fun renameOfficeDialog() {
        val input = EditText(this); input.setText(officeName)
        input.hint = tr("Office ko name lekha", "Write the office name"); input.textSize = 16f
        input.maxLines = 1
        input.filters = arrayOf(android.text.InputFilter.LengthFilter(30))
        val wrap = LinearLayout(this); wrap.orientation = LinearLayout.VERTICAL
        wrap.setPadding(dp(22), dp(8), dp(22), 0); wrap.addView(input)
        AlertDialog.Builder(this)
            .setTitle(t("officeName"))
            .setMessage(tr("Pixel Office ko name change gara. Khali chhodyo bhane GoMuse Office nai baschha.",
                "Rename the Pixel Office. Leave empty to keep GoMuse Office."))
            .setView(wrap)
            .setPositiveButton(t("save")) { _, _ ->
                officeName = input.text.toString().trim().take(30).ifBlank { "GoMuse Office" }
                save(); show(screen, push = false)
                toast(tr("Office ko name: $officeName", "Office name: $officeName"))
            }
            .setNegativeButton(t("cancel"), null).show()
    }
    private fun renameStaffDialog(e: Employee) {
        val input = EditText(this); input.setText(e.name); input.textSize = 16f
        input.maxLines = 1
        val wrap = LinearLayout(this); wrap.orientation = LinearLayout.VERTICAL
        wrap.setPadding(dp(22), dp(8), dp(22), 0); wrap.addView(input)
        AlertDialog.Builder(this)
            .setTitle(tr("Staff ko name change gara", "Rename staff"))
            .setView(wrap)
            .setPositiveButton(t("save")) { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) {
                    e.name = name; save(); show(screen, push = false)
                    toast(tr("Name: $name", "Name: $name"))
                }
            }
            .setNegativeButton(t("cancel"), null).show()
    }
    private fun officeScreen() {
        val (root, c) = screenRoot(true)
        // Title = office name + rename pencil (feature nahatau, name matra change)
        val titleRow = row(
            col(tv(officeName, 40f, fg(), serif = true).apply {
                    maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END },
                accentLine(),
                tv(tr("PIXEL OFFICE — WORKER THICHERA SLOT KHOLA, LAMI THICHERA NAME CHANGE",
                    "PIXEL OFFICE — TAP A WORKER TO OPEN SLOT, LONG-PRESS TO RENAME"),
                    11.5f, sub(), bold = true)).apply { layoutParams = weightLp(1f) },
            iconCircle("✎", pill(), fg(), 48) { renameOfficeDialog() })
        c.addView(titleRow)
        // Floor plan: boss / work / lounge / kitchen / meeting / hallway,
        // animated workers = real staff matra.
        if (employees.isEmpty()) {
            // Empty office (v0.4.2): mascot + safa text, khali room
            // floor plan nadekhaune.
            val emptyCard = LinearLayout(this); emptyCard.orientation = LinearLayout.VERTICAL
            emptyCard.gravity = Gravity.CENTER_HORIZONTAL
            emptyCard.background = rounded(card(), 28)
            emptyCard.setPadding(dp(24), dp(28), dp(24), dp(24))
            emptyCard.layoutParams = lp(-1, -2, 0, 16)
            emptyCard.addView(logoView(150))
            emptyCard.addView(tv(tr("Office khali chha", "The office is empty"),
                24f, fg(), bold = true, serif = true).apply {
                gravity = Gravity.CENTER; layoutParams = lp(-1, -2, 0, 16) })
            emptyCard.addView(tv(tr("Manager mascot timro staff parkhiraheko chha. " +
                    "Pahilo Muse account thapa — login garepachi tyo employee " +
                    "Pixel Office ma worker bhayera hidchha.",
                    "The Manager mascot is waiting for your staff. Add your first " +
                    "Muse account — after login, that employee walks in the Pixel Office."),
                14.5f, sub()).apply {
                gravity = Gravity.CENTER; layoutParams = lp(-1, -2, 0, 8) })
            c.addView(emptyCard)
            c.addView(addAccountButton(14))
            val recoverBtn = tv(tr("Staff data farkau (backup / slot scan)",
                    "Recover staff data (backup / slot scan)"),
                15f, fg(), bold = true)
            recoverBtn.gravity = Gravity.CENTER
            recoverBtn.background = rounded(pill(), 24)
            recoverBtn.setPadding(dp(14), dp(13), dp(14), dp(13))
            recoverBtn.layoutParams = lp(-1, -2, 0, 12); recoverBtn.isClickable = true
            recoverBtn.setOnClickListener { recoverStaff() }
            c.addView(recoverBtn)
            setContentView(root); return
        }
        val officeCard = LinearLayout(this); officeCard.orientation = LinearLayout.VERTICAL
        officeCard.background = rounded(card(), 28)
        officeCard.setPadding(dp(12), dp(12), dp(12), dp(12))
        officeCard.layoutParams = lp(-1, -2, 0, 16)
        val pixel = PixelOfficeView(this)
        pixel.workers = pixelWorkers(); pixel.photos = photoMap(); pixel.minimalTheme = minimal; pixel.darkTheme = dark
        pixel.layoutParams = lp(-1, 430)
        pixel.onWorkerTap = { id ->
            employees.firstOrNull { it.id == id }?.let { openSlot(it) }
        }
        pixel.onWorkerLongPress = { id ->
            employees.firstOrNull { it.id == id }?.let { renameStaffDialog(it) }
        }
        officeCard.addView(pixel)
        officeCard.addView(tv(
            if (employees.isEmpty())
                tr("Office khali chha — Muse account add garepachi staff pixel worker bhayera yaha hidchha.",
                    "The office is empty — add a Muse account and staff walk here as pixel workers.")
            else tr("${employees.size} staff · ${employees.count { it.loginState == "logged" }} logged-in · " +
                    "speech bubble ma latest task/report dekhchha.",
                    "${employees.size} staff · ${employees.count { it.loginState == "logged" }} logged-in · " +
                    "speech bubble shows the latest task/report."),
            13f, sub()).apply { layoutParams = lp(-1, -2, 6, 10) })
        officeCard.addView(tv(pixelLegend(), 13.5f, fg(), bold = true)
            .apply { layoutParams = lp(-1, -2, 6, 6) })
        c.addView(officeCard)
        val logged = employees.count { it.loginState == "logged" }
        c.addView(infoCard(t("officeSummary"),
            tr("${employees.size} staff · $logged logged-in · ${employees.size - logged} login baki. " +
                "Harek staff afnai separate Muse login slot ma chha.",
                "${employees.size} staff · $logged logged in · ${employees.size - logged} login pending. " +
                "Each staff member has their own separate Muse login slot.")))
        if (employees.isEmpty()) {
            c.addView(infoCard(t("emptyOffice"),
                tr("Kunai Muse account add bhako chhaina. Pahilo account add gara — " +
                    "login garepachi tyo employee Pixel Office ma worker bhayera aauchha.",
                    "No Muse account added yet. Add your first account — after login, " +
                    "that employee appears as a worker in the Pixel Office.")))
            c.addView(addAccountButton(14))
        } else {
            employees.forEach { e ->
                val latestTask = tasks.lastOrNull { it.employeeId == e.id }
                val statusText = when {
                    latestTask != null -> "Task: ${latestTask.title} · ${statusLabel(latestTask.status)}"
                    e.report.isNotBlank() && e.report != "No report yet" -> "Report: ${e.report}"
                    else -> tr("Status: ${statusLabel(e.status)}", "Status: ${statusLabel(e.status)}")
                }
                val cardL = row(avatarFor(e, 56),
                    col(tv("${e.name} · ${e.level}", 19f, fg(), bold = true).apply {
                            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END },
                        tv("${e.role} · Slot ${e.slotIndex}", 13.5f, sub()).apply {
                            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END },
                        tv(if (e.loginState == "logged") t("loggedIn") else t("loginBaki"),
                            13f, if (e.loginState == "logged") accent() else sub(), bold = true),
                        tv(statusText, 13f, sub()).apply {
                            maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END })
                        .apply { layoutParams = lp(-2, -2, 14).apply { weight = 1f; width = 0 } },
                    iconCircle("▭", pill(), fg(), 44) { openDirectChat(e) },
                    iconCircle("···", pill(), fg(), 44) { selectedId = e.id; show("employee") })
                cardL.background = rounded(card(), 26)
                cardL.setPadding(dp(16), dp(13), dp(16), dp(13))
                cardL.layoutParams = lp(-1, -2, 0, 12); cardL.isClickable = true
                cardL.setOnClickListener { openSlot(e) }
                c.addView(cardL)
            }
            c.addView(addAccountButton(16))
        }
        setContentView(root)
    }
    private fun empName(id: Long) = employees.firstOrNull { it.id == id }?.name ?: "Employee"

    // ---------- MONITOR ----------
    private fun monitorScreen() {
        val (root, c) = screenRoot(true)
        c.addView(headerRow(t("monitor"), tr("YO DEVICE MA JODIYEKA ACCOUNT", "ACCOUNTS LINKED ON THIS DEVICE")))
        val summary = LinearLayout(this); summary.orientation = LinearLayout.VERTICAL
        summary.background = rounded(card(), 28); summary.setPadding(dp(18), dp(16), dp(18), dp(16))
        summary.layoutParams = lp(-1, -2, 0, 18)
        summary.addView(row(tv(t("sessionSummary"), 19f, fg(), bold = true).apply { layoutParams = weightLp(1f) },
            tv(tr("$totalOpens slot khuleko jamma", "$totalOpens slot opens total"), 12f,
                if (minimal) fg() else Color.rgb(255, 205, 228)).apply {
                background = rounded(if (minimal) Color.rgb(238, 238, 238)
                    else Color.argb(80, 236, 95, 168), 16)
                setPadding(dp(10), dp(4), dp(10), dp(4)) }))
        val done = tasks.count { it.status == "Done" }
        val realSlots = employees
        val linked = realSlots.count { it.loginState == "logged" }
        val stats = listOf(t("profiles") to tr("${employees.size} Account", "${employees.size} Accounts"),
            t("sessionData") to tr("$linked/${realSlots.size} jodiyeko", "$linked/${realSlots.size} linked"),
            t("warmTabs") to "${warmSlots.size} Warm", t("totalOpens") to "${totalOpens}×")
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
        chart.addView(tv(t("activity7"), 19f, fg(), bold = true))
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
        prog.addView(tv(tr("REPORT MONITOR — PROGRESS", "REPORT MONITOR — PROGRESS"), 12f, sub(), bold = true))
        prog.addView(tv(t("allSlots"), 21f, fg(), bold = true).apply { layoutParams = lp(-1, -2, 0, 4) })
        prog.addView(tv(tr("Harek slot ko report yaha aauchha. ${realSlots.size} madhye $linked Muse account " +
                "logged in chhan. Sakiyeko task: ${tasks.size} madhye $done.",
                "Reports from every slot appear here. $linked of ${realSlots.size} Muse accounts " +
                "are logged in. Tasks done: $done of ${tasks.size}."), 13.5f, sub())
            .apply { layoutParams = lp(-1, -2, 0, 6) })
        if (employees.isEmpty()) {
            prog.addView(tv(tr("Ahile Muse account chhaina — 0 jodiyeko, 0 warm, 0 khuleko. Pahilo account add gara.", "No Muse accounts yet — 0 linked, 0 warm, 0 opens. Add your first account."),
                14f, fg()).apply { layoutParams = lp(-1, -2, 0, 10) })
            prog.addView(addAccountButton(12))
        }
        employees.forEach { e ->
            val eTasks = tasks.filter { it.employeeId == e.id }
            val line = row(avatarFor(e, 42),
                col(tv("${e.name} · ${statusLabel(e.status)}", 15.5f, fg(), bold = true),
                    tv(loginLabel(e), 12.5f, sub()),
                    tv(reportLabel(e.report), 13f, sub()),
                    tv(if (eTasks.isEmpty()) tr("Kunai task diyeko chhaina", "No tasks assigned") else
                        eTasks.joinToString("\n") { "• ${it.title}" +
                            (if (it.stage.isNotBlank()) " [${it.stage}]" else "") +
                            " — ${statusLabel(it.status)}" }, 13f, sub()))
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
        root.background = if (minimal) rounded(Color.WHITE, 0)
            else if (yellow) bgGrad(Color.rgb(26, 24, 28), Color.rgb(18, 16, 20))
            else if (dark) bgGrad(Color.rgb(110, 46, 52), Color.rgb(58, 16, 50))
            else bgGrad(Color.rgb(196, 232, 222), Color.rgb(214, 240, 232))
        // Edge-to-edge chat: background to the top edge, header gets
        // only cutout-safe top padding, composer rides above keyboard.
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
            val empty = tv(emptyText, 15f, if (minimal) sub() else if (yellow) Color.rgb(220, 214, 200) else sub())
            empty.gravity = Gravity.CENTER; empty.tag = "emptyState"
            empty.setPadding(dp(24), dp(40), dp(24), dp(24))
            box.addView(empty)
        }
        msgs.forEach { addMsgView(it, yellow) }
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
        if (meta != null) colL.addView(tv(meta, 12.5f, if (minimal) sub() else if (yellow) Color.GRAY else sub())
            .apply { setPadding(dp(20), dp(4), dp(20), 0) })
        val composer = LinearLayout(this); composer.orientation = LinearLayout.HORIZONTAL
        composer.gravity = Gravity.CENTER_VERTICAL
        composer.setPadding(dp(16), dp(10), dp(16), dp(16))
        val input = EditText(this); input.hint = hint; input.textSize = 15.5f
        input.setTextColor(if (yellow || !dark) Color.rgb(50, 44, 40) else Color.rgb(255, 240, 238))
        input.setHintTextColor(Color.rgb(150, 140, 138))
        input.background = rounded(if (minimal) Color.rgb(245, 245, 245)
            else if (yellow || !dark) Color.rgb(255, 252, 246)
            else Color.argb(240, 74, 32, 58), 32)
        input.setPadding(dp(20), dp(14), dp(20), dp(14))
        input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        composer.addView(input, weightLp(1f))
        val send = tv(sendLabel, 16f, if (minimal) Color.WHITE
            else if (yellow) Color.rgb(30, 28, 24) else Color.WHITE, bold = true)
        send.gravity = Gravity.CENTER
        send.background = if (minimal) rounded(Color.rgb(17, 17, 17), 32)
            else if (yellow) circleBg(Color.rgb(250, 205, 30)) else rounded(Color.rgb(244, 130, 110), 32)
        send.layoutParams = lp(if (yellow) 58 else 84, 58, 10)
        send.isClickable = true
        send.setOnClickListener {
            val text = input.text.toString().trim()
            if (text.isEmpty()) { toast(t("writeFirst")); return@setOnClickListener }
            input.setText(""); onSend(text)
        }
        composer.addView(send)
        colL.addView(composer)
        root.addView(colL, FrameLayout.LayoutParams(-1, -1))
        val headerPad = header.paddingTop
        applyEdgeToEdgeInsets(root) { left, top, right, bottom, ime ->
            header.setPadding(header.paddingLeft, headerPad + top,
                header.paddingRight, header.paddingBottom)
            composer.setPadding(dp(16) + left, dp(10), dp(16) + right,
                dp(14) + maxOf(bottom, ime))
        }
        return root
    }
    private fun addMsgView(m: Msg, yellow: Boolean = false) {
        val box = msgBox ?: return
        box.findViewWithTag<View>("emptyState")?.let { box.removeView(it) }
        val line = LinearLayout(this); line.orientation = LinearLayout.HORIZONTAL
        line.layoutParams = lp(-1, -2, 0, 12)
        if (m.own) {
            line.gravity = Gravity.END
            val bubble = col(tv(tr("Timi · Leader", "You · Leader"), 13f, Color.rgb(90, 60, 20), bold = true),
                tv(m.text, 15f, Color.rgb(60, 44, 52)).apply { layoutParams = lp(-2, -2, 0, 3) })
            bubble.background = rounded(if (minimal) Color.rgb(238, 238, 238) else Color.rgb(255, 226, 160), 22)
            bubble.setPadding(dp(16), dp(11), dp(16), dp(11))
            bubble.layoutParams = LinearLayout.LayoutParams(dp(270), -2)
            line.addView(bubble)
        } else {
            line.addView(avatar(m.sender, m.color, 44))
            val bubble = col(
                row(tv(m.sender, 14.5f, Color.rgb(50, 44, 40), bold = true).apply { layoutParams = weightLp(1f) },
                    tv(m.time, 12f, Color.rgb(150, 140, 128))),
                tv(m.text, 15f, Color.rgb(80, 72, 66)).apply { layoutParams = lp(-2, -2, 0, 3) })
            bubble.background = rounded(if (minimal) Color.rgb(245, 245, 245) else Color.rgb(255, 252, 246), 22)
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

    // ---------- MUSE TALK RELAY GROUP CHAT (v0.4.0, plan Taha 1) ----------
    private fun roomMembers(room: ChatRoom): List<Employee> =
        room.memberIds.mapNotNull { id -> employees.firstOrNull { it.id == id } }
    private fun openDirectChat(e: Employee) {
        var room = rooms.firstOrNull { it.memberIds == listOf(e.id) }
        if (room == null) {
            room = ChatRoom(System.currentTimeMillis(), e.name,
                mutableListOf(e.id), 1, now())
            rooms.add(room); save()
        }
        selectedRoomId = room.id; recipientId = 0L
        show("room")
    }
    private fun createGroupDialog() {
        if (employees.size < 2) {
            toast(tr("Group ko lagi kamti ma 2 staff chahinchha — pahila arko Muse account thapa",
                "A group needs at least 2 staff — add another Muse account first"))
            return
        }
        val box = LinearLayout(this); box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(22), dp(8), dp(22), 0)
        val nameInput = EditText(this)
        nameInput.hint = tr("Group ko name lekha", "Write the group name"); nameInput.textSize = 16f
        box.addView(nameInput)
        val checks = mutableListOf<Pair<Employee, CheckBox>>()
        employees.forEach { e ->
            val cb = CheckBox(this)
            cb.text = "${e.name} — ${e.role} · Slot ${e.slotIndex}"
            cb.isChecked = true; cb.textSize = 15.5f
            cb.layoutParams = lp(-1, -2, 0, 8); box.addView(cb); checks.add(e to cb)
        }
        AlertDialog.Builder(this)
            .setTitle(tr("Naya group banaune", "Create a new group"))
            .setView(box)
            .setPositiveButton(tr("Group banaune", "Create group")) { _, _ ->
                val members = checks.filter { it.second.isChecked }.map { it.first }
                if (members.size < 2) {
                    toast(tr("Kamti ma 2 member chhana", "Select at least 2 members"))
                    return@setPositiveButton
                }
                val name = nameInput.text.toString().trim()
                    .ifBlank { members.joinToString(" + ") { it.name } }
                val room = ChatRoom(System.currentTimeMillis(), name,
                    members.map { it.id }.toMutableList(), 1, now())
                rooms.add(room)
                roomMsgs.add(RoomMsg(System.currentTimeMillis() + 1, room.id, -2, "GoMuse",
                    tr("Group banyo: ${members.joinToString { it.name }}. Message lekha, " +
                        "app le harek ko lagi prompt tayar garchha.",
                        "Group created: ${members.joinToString { it.name }}. Write a message and " +
                        "the app prepares a prompt for each member."),
                    1, "", now()))
                save(); selectedRoomId = room.id; recipientId = 0L
                show("room")
            }
            .setNegativeButton(t("cancel"), null).show()
    }
    private fun museTalkScreen() {
        val (root, c) = screenRoot(false)
        c.addView(backHeader("Muse Talk", "accounts"))
        c.addView(tv(tr("$officeName · group chat — account haru ek-arka ko jawaf padhera bolchhan " +
                "(relay: prompt copy → slot ma paste/send → jawaf farkau).",
                "$officeName · group chat — accounts read each other's replies and respond " +
                "(relay: copy prompt → paste/send in slot → bring the reply back)."),
            13.5f, sub()).apply { layoutParams = lp(-1, -2, 0, 10) })
        if (employees.isEmpty()) {
            c.addView(infoCard(tr("Ahile Muse account chhaina", "No Muse accounts yet"),
                tr("Group chat ko lagi pahila Muse account add/login gara. " +
                    "Account bhayepachi yaha group banauna ra 1-to-1 chat garna milchha.",
                    "Add/log in a Muse account first for group chat. " +
                    "Then you can create groups and 1-to-1 chats here.")))
            c.addView(addAccountButton(14))
            setContentView(root); return
        }
        val newGroup = tv(tr("＋ Naya group banaune", "＋ Create a new group"), 16f, Color.WHITE, bold = true)
        newGroup.gravity = Gravity.CENTER; newGroup.background = rounded(primary(), 28)
        newGroup.setPadding(dp(16), dp(15), dp(16), dp(15))
        newGroup.layoutParams = lp(-1, -2, 0, 14); newGroup.isClickable = true
        newGroup.setOnClickListener { createGroupDialog() }
        c.addView(newGroup)
        if (rooms.isNotEmpty()) {
            c.addView(tv(tr("Group / Chat haru", "Groups / Chats"), 19f, fg(), bold = true)
                .apply { layoutParams = lp(-1, -2, 0, 20) })
            rooms.reversed().forEach { room ->
                val members = roomMembers(room)
                val last = roomMsgs.lastOrNull { it.roomId == room.id }
                val cardL = col(
                    tv(room.name, 18f, fg(), bold = true).apply {
                        maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END },
                    tv(tr("${members.size} member · Round ${room.round} · ", "${members.size} members · Round ${room.round} · ") +
                        members.joinToString { it.name }, 13f, sub()).apply {
                        maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END },
                    tv(last?.let { "${it.senderName}: ${it.text}" }
                        ?: tr("Ahile message chhaina", "No messages yet"), 13.5f, sub()).apply {
                        maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END
                        layoutParams = lp(-1, -2, 0, 4) })
                cardL.background = rounded(card(), 26)
                cardL.setPadding(dp(18), dp(14), dp(18), dp(14))
                cardL.layoutParams = lp(-1, -2, 0, 12); cardL.isClickable = true
                cardL.setOnClickListener {
                    selectedRoomId = room.id; recipientId = 0L; show("room")
                }
                c.addView(cardL)
            }
        }
        c.addView(tv(tr("1-to-1 chat — staff chhana", "1-to-1 chat — pick a staff member"),
            19f, fg(), bold = true).apply { layoutParams = lp(-1, -2, 0, 22) })
        employees.forEach { e ->
            val cardL = row(avatarFor(e, 50),
                col(tv("${e.name} · ${e.level}", 17.5f, fg(), bold = true),
                    tv("${e.role} · ${loginLabel(e)}", 13f, sub()))
                    .apply { layoutParams = lp(-2, -2, 14).apply { weight = 1f; width = 0 } },
                tv(tr("Chat gara", "Chat"), 14f, Color.WHITE, bold = true).apply {
                    background = rounded(primary(), 22)
                    setPadding(dp(14), dp(9), dp(14), dp(9)) })
            cardL.background = rounded(card(), 26)
            cardL.setPadding(dp(16), dp(12), dp(16), dp(12))
            cardL.layoutParams = lp(-1, -2, 0, 12); cardL.isClickable = true
            cardL.setOnClickListener { openDirectChat(e) }
            c.addView(cardL)
        }
        setContentView(root)
    }
    private fun roomMsgView(m: RoomMsg): View {
        val line = LinearLayout(this); line.orientation = LinearLayout.HORIZONTAL
        line.layoutParams = lp(-1, -2, 0, 12)
        when (m.senderId) {
            -1L -> {  // Bishal
                line.gravity = Gravity.END
                val bubble = col(tv(tr("Timi · Leader · Round ${m.round}", "You · Leader · Round ${m.round}"),
                        12.5f, Color.rgb(90, 60, 20), bold = true),
                    tv(m.text, 15f, Color.rgb(60, 44, 52)).apply { layoutParams = lp(-2, -2, 0, 3) })
                bubble.background = rounded(if (minimal) Color.rgb(238, 238, 238)
                    else Color.rgb(255, 226, 160), 22)
                bubble.setPadding(dp(16), dp(11), dp(16), dp(11))
                bubble.layoutParams = LinearLayout.LayoutParams(dp(280), -2)
                line.addView(bubble)
            }
            -2L -> {  // system
                line.gravity = Gravity.CENTER
                val bubble = tv(m.text, 13.5f, if (minimal) Color.rgb(40, 36, 40) else Color.WHITE, bold = true)
                bubble.gravity = Gravity.CENTER
                bubble.background = rounded(if (minimal) Color.rgb(232, 232, 232)
                    else Color.argb(225, 44, 34, 46), 20)
                bubble.setPadding(dp(16), dp(10), dp(16), dp(10))
                bubble.layoutParams = LinearLayout.LayoutParams(dp(300), -2)
                line.addView(bubble)
            }
            else -> {
                val e = employees.firstOrNull { it.id == m.senderId }
                line.addView(if (e != null) avatarFor(e, 44) else avatar(m.senderName, pink, 44))
                val bubble = col(
                    row(tv("${m.senderName} · Round ${m.round}", 14f, Color.rgb(50, 44, 40), bold = true)
                            .apply { layoutParams = weightLp(1f) },
                        tv(m.time, 12f, Color.rgb(150, 140, 128))),
                    tv(m.text, 15f, Color.rgb(80, 72, 66)).apply { layoutParams = lp(-2, -2, 0, 3) })
                bubble.background = rounded(if (minimal) Color.rgb(245, 245, 245)
                    else Color.rgb(255, 252, 246), 22)
                bubble.setPadding(dp(16), dp(11), dp(16), dp(11))
                val pp = LinearLayout.LayoutParams(0, -2, 1f); pp.setMargins(dp(10), 0, dp(24), 0)
                line.addView(bubble, pp)
            }
        }
        return line
    }
    private fun roomScreen() {
        val room = rooms.firstOrNull { it.id == selectedRoomId }
        if (room == null) { show("museTalk", push = false); return }
        val members = roomMembers(room)
        val root = FrameLayout(this)
        root.background = if (minimal) rounded(Color.WHITE, 0)
            else if (dark) bgGrad(Color.rgb(110, 46, 52), Color.rgb(58, 16, 50))
            else bgGrad(Color.rgb(196, 232, 222), Color.rgb(214, 240, 232))
        val colL = LinearLayout(this); colL.orientation = LinearLayout.VERTICAL
        // Header: back, room name, round, final report
        val header = LinearLayout(this); header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        header.background = rounded(if (minimal) Color.WHITE else Color.rgb(250, 205, 30), 0)
        header.setPadding(dp(14), dp(14), dp(14), dp(14))
        header.addView(tv("‹", 30f, if (minimal) fg() else Color.rgb(30, 28, 24), bold = true).apply {
            isClickable = true; setOnClickListener { handleBack() } })
        header.addView(col(
            tv(room.name, 21f, if (minimal) fg() else Color.rgb(30, 28, 24), bold = true).apply {
                maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END },
            tv("Muse Talk · Round ${room.round} · ${members.size} " +
                tr("member", "members"), 12.5f,
                if (minimal) sub() else Color.rgb(90, 78, 30)))
            .apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                .apply { setMargins(dp(10), 0, 0, 0) } })
        header.addView(tv(tr("🤝 Meeting", "🤝 Meeting"), 13f,
            if (minimal) Color.WHITE else Color.rgb(30, 28, 24), bold = true).apply {
            background = rounded(if (minimal) Color.rgb(17, 17, 17)
                else Color.argb(70, 0, 0, 0), 20)
            setPadding(dp(12), dp(8), dp(12), dp(8)); isClickable = true
            layoutParams = lp(-2, -2, 0, 0, 8)
            setOnClickListener { meetingDialog(room) } })
        val hasReply = roomMsgs.any { it.roomId == room.id && it.senderId > 0 }
        header.addView(tv(tr("Final report", "Final report"), 13f,
            if (minimal) Color.WHITE else Color.rgb(30, 28, 24), bold = true).apply {
            background = rounded(if (minimal) Color.rgb(17, 17, 17)
                else Color.argb(70, 0, 0, 0), 20)
            setPadding(dp(10), dp(8), dp(10), dp(8)); isClickable = true
            maxLines = 1
            alpha = if (hasReply) 1f else 0.35f
            setOnClickListener {
                if (hasReply) finalReportDialog(room)
                else toast(tr("Pahila staff ko jawaf hala — final report tespachi matra",
                    "Add a staff reply first — final report after that"))
            } })
        colL.addView(header)
        // Member chips with login status
        val chipRow = LinearLayout(this); chipRow.orientation = LinearLayout.HORIZONTAL
        chipRow.setPadding(dp(14), dp(10), dp(14), dp(2))
        members.forEach { e ->
            val chip = tv("${if (e.loginState == "logged") "●" else "○"} ${e.name}",
                13.5f, fg(), bold = true)
            chip.background = rounded(card(), 20)
            chip.setPadding(dp(12), dp(7), dp(12), dp(7))
            chip.isClickable = true
            chip.setOnClickListener { openSlot(e) }
            chipRow.addView(chip, lp(-2, -2, 0, 0, 8))
        }
        val chipScroll = HorizontalScrollView(this)
        chipScroll.isHorizontalScrollBarEnabled = false; chipScroll.addView(chipRow)
        colL.addView(chipScroll)
        // Palo / turn indicator
        val repliedThisRound = roomMsgs.filter { it.roomId == room.id && it.round == room.round }
            .map { it.senderId }.toSet()
        val waiting = members.filter { it.id !in repliedThisRound }
        colL.addView(tv(
            if (members.isEmpty()) tr("Member chhaina — staff hataiyeko huna sakchha",
                    "No members — staff may have been removed")
            else if (waiting.isEmpty()) tr("Round ${room.round} sakiyo — final report hera wa naya message lekha",
                    "Round ${room.round} done — see the final report or write a new message")
            else tr("Palo: ${waiting.joinToString { it.name }} ko jawaf baki (Round ${room.round})",
                    "Turn: waiting for ${waiting.joinToString { it.name }} (Round ${room.round})"),
            12.5f, sub()).apply { setPadding(dp(18), dp(6), dp(18), 0) })
        // Boss approve = Done (Manager final report aayepachi)
        val awaitingApproval = tasks.any { it.roomId == room.id &&
            (it.stage == "bossFinal" || it.stage == "meetFinal") && it.status == "Done" } &&
            roomMsgs.none { it.roomId == room.id && it.text.startsWith("BOSS APPROVE") &&
                it.round == room.round }
        if (awaitingApproval) {
            val approve = tv(tr("✓ Boss approve = Done", "✓ Boss approve = Done"),
                15.5f, Color.WHITE, bold = true)
            approve.gravity = Gravity.CENTER; approve.background = rounded(primary(), 26)
            approve.setPadding(dp(16), dp(13), dp(16), dp(13))
            approve.layoutParams = lp(-1, -2, 14, 10, 14)
            approve.isClickable = true
            approve.setOnClickListener {
                roomMsgs.add(RoomMsg(System.currentTimeMillis(), room.id, -2, "GoMuse",
                    "BOSS APPROVE = DONE ✓ — " + tr("kaam sakiyo, Monitor ma Done dekhchha.",
                        "work complete, Monitor shows Done."),
                    room.round, "Done", now()))
                tasks.filter { it.roomId == room.id &&
                    (it.stage.startsWith("boss") || it.stage.startsWith("meet")) }
                    .forEach { it.status = "Done" }
                setMeetingStage(room, 7)
                save(); show("room", push = false)
                toast(tr("Boss approve bhayo — Done ✓ Meeting sakiyo (Stage 7)",
                    "Boss approved — Done ✓ Meeting complete (Stage 7)"))
            }
            colL.addView(approve)
        }
        // Thread
        val scroll = ScrollView(this); scroll.isFillViewport = true
        val box = LinearLayout(this); box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(16), dp(12), dp(16), dp(12))
        val msgs = roomMsgs.filter { it.roomId == room.id }
        if (msgs.isEmpty()) box.addView(tv(
            tr("Ahile message chhaina.\n\nTala message lekha — app le harek member ko lagi " +
                "prompt tayar garchha, timi slot ma paste/send garchhau, jawaf yahi thread ma aauchha.",
                "No messages yet.\n\nWrite below — the app prepares a prompt for each member, " +
                "you paste/send it in their slot, and replies land in this thread."),
            15f, sub()).apply { gravity = Gravity.CENTER; setPadding(dp(20), dp(36), dp(20), dp(36)) })
        // Step guide card (v0.4.3): relay flow safa Roman Nepali ma.
        val guide = LinearLayout(this); guide.orientation = LinearLayout.VERTICAL
        guide.background = rounded(card(), 24); guide.setPadding(dp(18), dp(14), dp(18), dp(14))
        guide.layoutParams = lp(-1, -2, 0, 12)
        guide.addView(tv(tr("Kasari kaam garchha? (Manual relay)",
            "How it works (manual relay)"), 16f, fg(), bold = true))
        guide.addView(tv(tr(
            "1) Tala message lekhera \"Pathauna tayar gara\" thicha\n" +
            "2) Harek staff ko \"Slot khola + copy\" thicha — message copy hunchha, slot khulchha\n" +
            "3) Slot bhitra paste garera afai Send gara\n" +
            "4) Staff ko jawaf copy garera yaha \"Jawaf hala\" ma hala\n\n" +
            "App le afai message pathaudaina (auto-send/scrape chhaina) — timro account safe rakhna. " +
            (if (manualMode) "Manual mode: timro message jastako testai jancha, template thapdaina."
             else "Template mode: role + group context sahit prompt jancha."),
            "1) Write below and tap Prepare\n2) Tap each staff's Open slot + copy\n" +
            "3) Paste and send it yourself in the slot\n4) Copy the reply back via Add reply\n\n" +
            "The app never auto-sends (no auto-send/scraping) — to keep your account safe."),
            13.5f, fg()).apply { layoutParams = lp(-1, -2, 0, 8) })
        box.addView(guide)
        box.addView(meetingCard(room))
        msgs.forEach { box.addView(roomMsgView(it)) }
        // Pending staff cards thread mai: thulo button, status safa.
        val roomTasks = tasks.filter { it.roomId == room.id && it.round == room.round }
        roomTasks.forEach { t ->
            val e = employees.firstOrNull { it.id == t.employeeId } ?: return@forEach
            val statusTxt = when (t.status) {
                "Prepared" -> tr("● Tayar — slot ma pathauna baki", "● Ready — not sent to slot yet")
                "Sent" -> tr("● Pathako — jawaf parkhiraheko", "● Sent — waiting for reply")
                else -> tr("● Jawaf aako ✓", "● Reply received ✓")
            }
            val cardL = LinearLayout(this); cardL.orientation = LinearLayout.VERTICAL
            cardL.background = rounded(card(), 24); cardL.setPadding(dp(16), dp(13), dp(16), dp(13))
            cardL.layoutParams = lp(-1, -2, 0, 12)
            cardL.addView(row(avatarFor(e, 44),
                col(tv(e.name, 17f, fg(), bold = true), tv(statusTxt, 13f, sub()),
                    tv(t.title, 12.5f, sub()).apply { maxLines = 2 })
                    .apply { layoutParams = lp(-2, -2, 12).apply { weight = 1f; width = 0 } }))
            if (t.status != "Done") {
                val btns = LinearLayout(this); btns.orientation = LinearLayout.HORIZONTAL
                btns.layoutParams = lp(-1, -2, 0, 12)
                val openBtn = tv(tr("Slot khola + copy", "Open slot + copy"), 14.5f, Color.WHITE, bold = true)
                openBtn.gravity = Gravity.CENTER; openBtn.background = rounded(primary(), 24)
                openBtn.setPadding(dp(10), dp(13), dp(10), dp(13)); openBtn.isClickable = true
                openBtn.setOnClickListener {
                    copyText("GoMuse message ${e.name}", t.preparedText)
                    if (t.status == "Prepared") { t.status = "Sent"; e.status = "Working"; save() }
                    toast(tr("Message copy bhayo — slot ma paste garera Send gara",
                        "Message copied — paste and send in the slot"))
                    openSlot(e)
                }
                btns.addView(openBtn, weightLp(1f))
                val replyBtn = tv(tr("Jawaf hala", "Add reply"), 14.5f, fg(), bold = true)
                replyBtn.gravity = Gravity.CENTER; replyBtn.background = rounded(pill(), 24)
                replyBtn.setPadding(dp(10), dp(13), dp(10), dp(13)); replyBtn.isClickable = true
                replyBtn.setOnClickListener { pasteReportDialog(t, e) }
                btns.addView(replyBtn, weightLp(1f).apply { setMargins(dp(8), 0, 0, 0) })
                cardL.addView(btns)
            }
            box.addView(cardL)
        }
        scroll.addView(box)
        colL.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
        // Mode toggle: Manual (default, jastako testai) / Template (role+context)
        val modeRow = LinearLayout(this); modeRow.orientation = LinearLayout.HORIZONTAL
        modeRow.gravity = Gravity.CENTER_VERTICAL
        modeRow.setPadding(dp(14), dp(8), dp(14), dp(2))
        modeRow.addView(tv(tr("Mode:", "Mode:"), 13.5f, sub(), bold = true))
        listOf(true to tr("✍ Manual", "✍ Manual"), false to tr("Template", "Template"))
            .forEach { (isManual, label) ->
                val chip = tv(label, 13.5f,
                    if (manualMode == isManual) Color.WHITE else fg(), bold = true)
                chip.background = rounded(if (manualMode == isManual) primary() else card(), 20)
                chip.setPadding(dp(14), dp(8), dp(14), dp(8)); chip.isClickable = true
                chip.setOnClickListener {
                    manualMode = isManual; save(); show("room", push = false)
                    toast(if (isManual) tr("Manual mode: message jastako testai jancha",
                            "Manual mode: your message goes exactly as written")
                        else tr("Template mode: role + context prompt jancha",
                            "Template mode: role + context prompt"))
                }
                modeRow.addView(chip, lp(-2, -2, 8, 0, 0))
            }
        colL.addView(modeRow)
        // Recipient selector: Sabai / one member
        val recRow = LinearLayout(this); recRow.orientation = LinearLayout.HORIZONTAL
        recRow.setPadding(dp(14), dp(6), dp(14), dp(2))
        val recOptions = listOf(0L to tr("Sabai lai", "Everyone")) +
            members.map { it.id to it.name }
        recOptions.forEach { (id, label) ->
            val chip = tv(label, 13.5f,
                if (recipientId == id) Color.WHITE else fg(), bold = true)
            chip.background = rounded(if (recipientId == id) primary() else card(), 20)
            chip.setPadding(dp(13), dp(8), dp(13), dp(8)); chip.isClickable = true
            chip.setOnClickListener { recipientId = id; show("room", push = false) }
            recRow.addView(chip, lp(-2, -2, 0, 0, 8))
        }
        val recScroll = HorizontalScrollView(this)
        recScroll.isHorizontalScrollBarEnabled = false; recScroll.addView(recRow)
        colL.addView(recScroll)
        // Composer
        val composer = LinearLayout(this); composer.orientation = LinearLayout.HORIZONTAL
        composer.gravity = Gravity.CENTER_VERTICAL
        composer.setPadding(dp(14), dp(8), dp(14), dp(16))
        val input = EditText(this)
        input.hint = tr("Group ma message lekha…", "Write a message to the group…")
        input.textSize = 15.5f; input.setTextColor(fg()); input.setHintTextColor(sub())
        input.background = rounded(card(), 30)
        input.setPadding(dp(18), dp(14), dp(18), dp(14))
        input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        composer.addView(input, weightLp(1f))
        val send = tv(tr("Pathauna\ntayar gara", "Prepare\nto send"), 13.5f, Color.WHITE, bold = true)
        send.gravity = Gravity.CENTER; send.background = rounded(primary(), 28)
        send.layoutParams = lp(92, 58, 10); send.isClickable = true
        send.setOnClickListener {
            val text = input.text.toString().trim()
            if (text.isEmpty()) { toast(t("writeFirst")); return@setOnClickListener }
            val targets = if (recipientId == 0L) members
                else members.filter { it.id == recipientId }
            if (targets.isEmpty()) {
                toast(tr("Member chhaina — staff add gara", "No members — add staff first"))
                return@setOnClickListener
            }
            input.setText("")
            startRoomRelay(room, text, targets)
        }
        composer.addView(send)
        colL.addView(composer)
        root.addView(colL, FrameLayout.LayoutParams(-1, -1))
        applyEdgeToEdgeInsets(root) { left, top, right, bottom, ime ->
            header.setPadding(dp(14) + left, dp(14) + top, dp(14) + right, dp(14))
            composer.setPadding(dp(14) + left, dp(8), dp(14) + right,
                dp(14) + maxOf(bottom, ime))
        }
        setContentView(root)
    }
    /** Prompt with group context so accounts read each other's replies. */
    private fun groupPrompt(e: Employee, room: ChatRoom, instruction: String): String {
        val context = roomMsgs.filter { it.roomId == room.id }.takeLast(12)
            .joinToString("\n") { m ->
                val who = when (m.senderId) {
                    -1L -> tr("Leader (Bishal)", "Leader (Bishal)")
                    -2L -> "GoMuse"
                    else -> m.senderName
                }
                "$who: ${m.text}"
            }
        return tr(
            "Hi ${e.name}, timi $officeName ko ${e.role} hau. Timro responsibility: ${e.skill}\n\n" +
            "Yo \"${room.name}\" group chat ho (Round ${room.round}). Member haru: " +
            roomMembers(room).joinToString { "${it.name} (${it.role})" } + ".\n\n" +
            (if (context.isBlank()) "" else "Group ma ahile samma bhako kura:\n$context\n\n") +
            "Leader ko naya message: $instruction\n\n" +
            "Aru member ko bichar padhera, afno responsibility bata jawaf deu. " +
            "Chhoto ra spashta jawaf deu — yo jawaf group thread ma jancha.",
            "Hi ${e.name}, you are the ${e.role} in $officeName. Your responsibility: ${e.skill}\n\n" +
            "This is the \"${room.name}\" group chat (Round ${room.round}). Members: " +
            roomMembers(room).joinToString { "${it.name} (${it.role})" } + ".\n\n" +
            (if (context.isBlank()) "" else "Group discussion so far:\n$context\n\n") +
            "Leader's new message: $instruction\n\n" +
            "Read the other members' views and reply from your responsibility. " +
            "Keep it short and clear — this reply goes into the group thread.")
    }
    private fun startRoomRelay(room: ChatRoom, instruction: String, targets: List<Employee>) {
        // New instruction after a completed round starts the next round.
        val replied = roomMsgs.filter { it.roomId == room.id && it.round == room.round }
            .map { it.senderId }.toSet()
        val members = roomMembers(room)
        if (members.isNotEmpty() && members.all { it.id in replied } &&
            roomMsgs.any { it.roomId == room.id && it.round == room.round && it.senderId == -1L }) {
            room.round += 1
        }
        roomMsgs.add(RoomMsg(System.currentTimeMillis(), room.id, -1, tr("Timi", "You"),
            instruction, room.round, "Sent", now()))
        val created = mutableListOf<TaskItem>()
        targets.forEachIndexed { i, e ->
            val prepared = if (manualMode) instruction else groupPrompt(e, room, instruction)
            val t = TaskItem(System.currentTimeMillis() + 10 + i, e.id, instruction,
                "Prepared", "", prepared, room.id, room.round)
            tasks.add(t); created.add(t); e.status = "Task prepared"
        }
        save()
        relayTaskIds = created.map { it.id }
        relayTitle = instruction
        toast(tr("Tayar bhayo — tala harek staff ko \"Slot khola + copy\" thicha, paste/send gara, jawaf hala",
            "Ready — tap each staff's Open slot + copy below, paste/send, add the reply"))
        show("room", push = false)
    }
    // ---------- OFFICE WORKFLOW 7 stage (v0.4.4, OFFICE_WORKFLOW_PLAN) ----------
    // 1 Boss broadcast sabai lai individual · 2 Staff group msg sabai lai ·
    // 3 Manager kaam baadne · 4 Kaam + staff-staff msg · 5 Manager lai
    // report · 6 Boss result + approve · 7 Sakiyo. Guided manual relay:
    // app tayar garchha, Bishal slot ma paste/send + jawaf hala garchha.
    private val meetStages = listOf(
        "meetBroadcast" to "1 Broadcast", "meetStaffMsg" to "2 Group msg",
        "meetAssign" to "3 Kaam baadne", "meetStaffStaff" to "4 Kaam/Kura",
        "meetReport" to "5 Report", "meetFinal" to "6 Result",
        "meetDone" to "7 Sakiyo")
    private fun meetingStage(room: ChatRoom): Int {
        var stage = 1
        roomMsgs.filter { it.roomId == room.id && it.round == room.round }
            .forEach { m ->
                if (m.text.startsWith("◉ Stage "))
                    m.text.removePrefix("◉ Stage ").takeWhile { it.isDigit() }
                        .toIntOrNull()?.let { stage = maxOf(stage, it) }
            }
        return stage.coerceIn(1, 7)
    }
    private fun setMeetingStage(room: ChatRoom, stage: Int) {
        roomMsgs.add(RoomMsg(System.currentTimeMillis(), room.id, -2, "GoMuse",
            "◉ Stage $stage — ${meetStages[stage - 1].second}", room.round, "", now()))
        save()
    }
    private fun stageStatus(room: ChatRoom, stageKey: String): String {
        val ts = tasks.filter { it.roomId == room.id && it.round == room.round &&
            it.stage == stageKey }
        if (ts.isEmpty()) return tr("Baki", "Pending")
        val done = ts.count { it.status == "Done" }
        return if (done == ts.size) tr("Sakiyo ✓", "Done ✓")
            else tr("Chaliraheko $done/${ts.size}", "In progress $done/${ts.size}")
    }
    private fun meetingCard(room: ChatRoom): LinearLayout {
        val cur = meetingStage(room)
        val cardL = LinearLayout(this); cardL.orientation = LinearLayout.VERTICAL
        cardL.background = rounded(card(), 24); cardL.setPadding(dp(16), dp(14), dp(16), dp(14))
        cardL.layoutParams = lp(-1, -2, 0, 12)
        cardL.addView(tv(tr("🤝 Meeting workflow — Stage $cur/7",
            "🤝 Meeting workflow — Stage $cur/7"), 17f, fg(), bold = true))
        // Stage bar: ahile ko stage highlight, sakiyeko ma ✓
        val bar = LinearLayout(this); bar.orientation = LinearLayout.HORIZONTAL
        bar.setPadding(0, dp(10), 0, dp(4))
        meetStages.forEachIndexed { i, (key, label) ->
            val n = i + 1
            val doneStage = n < cur || stageStatus(room, key).startsWith("Sakiyo") ||
                stageStatus(room, key).startsWith("Done")
            val chip = tv((if (doneStage && n != cur) "✓ " else "") + label, 12.5f,
                if (n == cur) Color.WHITE else fg(), bold = n == cur)
            chip.background = rounded(if (n == cur) primary() else pill(), 18)
            chip.setPadding(dp(11), dp(7), dp(11), dp(7)); chip.isClickable = true
            chip.setOnClickListener { meetingStageAction(room, n) }
            bar.addView(chip, lp(-2, -2, 0, 0, 7))
        }
        val barScroll = HorizontalScrollView(this)
        barScroll.isHorizontalScrollBarEnabled = false; barScroll.addView(bar)
        cardL.addView(barScroll)
        val desc = when (cur) {
            1 -> tr("Boss le meeting ko msg lekha — sabai staff lai individual card tayar hunchha, sabai meeting room ma baschhan.",
                "Boss writes the meeting message — individual cards for every staff, everyone in the meeting room.")
            2 -> tr("Ek staff le group ma msg garna sakchha — msg sabai aru staff lai jancha.",
                "One staff can message the group — it goes to all other staff.")
            3 -> tr("Manager le harek staff lai afno-afno kaam dinchha. Tespachi sabai desk farkera typing.",
                "The Manager gives each staff their own work. Then everyone back to desks, typing.")
            4 -> tr("Staff desk ma kaam garchha. Ek staff le arko lai direct msg garna sakchha (sahayog/prashna).",
                "Staff work at desks. One staff can message another directly (help/question).")
            5 -> tr("Boss le bhane jasari: sabai staff le Manager lai report garchhan. Manager le final result tayar garchha.",
                "As the Boss directed: every staff reports to the Manager, who prepares the final result.")
            6 -> tr("Final result Boss lai. Boss approve = Done. Nabhaye Stage 1 bata naya round.",
                "Final result to the Boss. Boss approve = Done, otherwise a new round from Stage 1.")
            else -> tr("Meeting sakiyo ✓ Sabai desk/lounge farkiye. Thread ma purai record baschha.",
                "Meeting done ✓ Everyone back to desk/lounge. Full record stays in the thread.")
        }
        cardL.addView(tv(desc, 13.5f, sub()).apply { layoutParams = lp(-1, -2, 0, 8) })
        cardL.addView(tv(tr("Status: ", "Status: ") +
            stageStatus(room, meetStages[cur - 1].first), 13f, fg(), bold = true)
            .apply { layoutParams = lp(-1, -2, 0, 6) })
        // Stage anusar button matra (confuse nahos)
        val primaryLabel = when (cur) {
            1 -> tr("📢 Boss broadcast lekha", "📢 Write Boss broadcast")
            2 -> tr("💬 Staff bata group msg", "💬 Group msg from a staff")
            3 -> tr("🧑‍💼 Manager: kaam baada", "🧑‍💼 Manager: divide work")
            4 -> tr("✉️ Staff lai direct msg", "✉️ Direct msg to a staff")
            5 -> tr("📋 Manager lai report suru gara", "📋 Start reports to Manager")
            6 -> tr("🏆 Boss lai result / Approve", "🏆 Result to Boss / Approve")
            else -> tr("🔁 Naya meeting suru gara", "🔁 Start a new meeting")
        }
        val btn = tv(primaryLabel, 15.5f, Color.WHITE, bold = true)
        btn.gravity = Gravity.CENTER; btn.background = rounded(primary(), 26)
        btn.setPadding(dp(16), dp(14), dp(16), dp(14))
        btn.layoutParams = lp(-1, -2, 0, 12); btn.isClickable = true
        btn.setOnClickListener { meetingStageAction(room, cur) }
        cardL.addView(btn)
        if (cur < 7) {
            val next = tv(tr("Agadi badha ▶ Stage ${cur + 1}", "Next ▶ Stage ${cur + 1}"),
                14f, fg(), bold = true)
            next.gravity = Gravity.CENTER; next.background = rounded(pill(), 24)
            next.setPadding(dp(14), dp(11), dp(14), dp(11))
            next.layoutParams = lp(-1, -2, 0, 8); next.isClickable = true
            next.setOnClickListener {
                setMeetingStage(room, cur + 1); show("room", push = false)
            }
            cardL.addView(next)
        }
        return cardL
    }
    private fun meetingDialog(room: ChatRoom) {
        val cur = meetingStage(room)
        val items = meetStages.mapIndexed { i, (key, label) ->
            "$label — ${stageStatus(room, key)}" + if (i + 1 == cur) "  ◀ ahile" else ""
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(tr("🤝 Meeting workflow (Stage $cur/7)", "🤝 Meeting workflow (Stage $cur/7)"))
            .setItems(items) { _, which -> meetingStageAction(room, which + 1) }
            .setNegativeButton(t("close"), null).show()
    }
    private fun meetingStageAction(room: ChatRoom, stage: Int) {
        if (roomMembers(room).isEmpty()) {
            toast(tr("Member chhaina — staff add gara", "No members — add staff first")); return
        }
        when (stage) {
            1 -> meetBroadcastDialog(room)
            2 -> meetStaffMsgDialog(room)
            3 -> meetAssignDialog(room)
            4 -> meetStaffStaffDialog(room)
            5 -> meetReportDialog(room)
            6 -> meetResultAction(room)
            else -> {
                room.round += 1; setMeetingStage(room, 1)
                toast(tr("Naya meeting — Round ${room.round}, Stage 1 Boss broadcast",
                    "New meeting — Round ${room.round}, Stage 1 Boss broadcast"))
                show("room", push = false)
            }
        }
    }
    /** Manual mode: message jastako testai. Template: context sahit. */
    private fun meetPrepared(e: Employee, room: ChatRoom, msg: String, from: String): String =
        if (manualMode) msg else tr(
            "Hi ${e.name}, timi $officeName ko ${e.role} hau. \"${room.name}\" meeting (Round ${room.round}) ma $from ko message:\n\n$msg\n\nAfno responsibility bata jawaf/report deu — jawaf group thread ma jancha.",
            "Hi ${e.name}, you are the ${e.role} in $officeName. In the \"${room.name}\" meeting (Round ${room.round}), message from $from:\n\n$msg\n\nReply/report from your responsibility — it goes into the group thread.")
    private fun createMeetTasks(room: ChatRoom, stageKey: String, stageNum: Int,
            targets: List<Employee>, title: String,
            preparedFor: (Employee) -> String, managerId: Long = -1) {
        targets.forEachIndexed { i, e ->
            tasks.add(TaskItem(System.currentTimeMillis() + 60 + i, e.id, title,
                "Prepared", "", preparedFor(e), room.id, room.round,
                stage = stageKey, bossManagerId = managerId))
            e.status = "Task prepared"
        }
        if (meetingStage(room) < stageNum) setMeetingStage(room, stageNum)
        save(); show("room", push = false)
        toast(tr("Tayar bhayo — tala harek staff ko \"Slot khola + copy\" thicha, paste/send gara, jawaf hala",
            "Ready — tap each staff's Open slot + copy below, paste/send, add the reply"))
    }
    private fun msgInput(hint: String, preset: String = ""): EditText {
        val input = EditText(this); input.hint = hint; input.textSize = 15.5f
        input.minLines = 2; if (preset.isNotBlank()) input.setText(preset)
        input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        input.layoutParams = lp(-1, -2, 0, 12); return input
    }
    private fun pickRadio(members: List<Employee>, preferLevel: String,
            excludeId: Long = -1): Pair<RadioGroup, List<Pair<Employee, RadioButton>>> {
        val group = RadioGroup(this); val radios = mutableListOf<Pair<Employee, RadioButton>>()
        members.filter { it.id != excludeId }.forEach { e ->
            val rb = RadioButton(this)
            rb.text = "${e.name} — ${e.role} · ${e.level}"; rb.textSize = 15f
            rb.isChecked = e.level == preferLevel && radios.none { it.second.isChecked }
            group.addView(rb); radios.add(e to rb)
        }
        if (radios.none { it.second.isChecked }) radios.firstOrNull()?.second?.isChecked = true
        return group to radios
    }
    private fun dialogBox(vararg views: View): ScrollView {
        val box = LinearLayout(this); box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(22), dp(8), dp(22), dp(8))
        views.forEach { box.addView(it) }
        val sv = ScrollView(this); sv.addView(box); return sv
    }
    // Stage 1 — Boss broadcast sabai lai individual
    private fun meetBroadcastDialog(room: ChatRoom) {
        val members = roomMembers(room)
        val input = msgInput(tr("Boss ko broadcast msg lekha (meeting ko bishaya/kaam)…",
            "Write the Boss broadcast (meeting topic/work)…"))
        val note = tv(tr("Yo msg sabai ${members.size} staff lai individual card bhayera jancha. Sabai meeting room animation ma baschhan.",
            "This goes as an individual card to all ${members.size} staff. Everyone sits in the meeting room."),
            13.5f, Color.GRAY)
        AlertDialog.Builder(this)
            .setTitle(tr("Stage 1 — Boss broadcast", "Stage 1 — Boss broadcast"))
            .setView(dialogBox(note, input))
            .setPositiveButton(tr("Sabai lai tayar gara", "Prepare for everyone")) { _, _ ->
                val msg = input.text.toString().trim()
                if (msg.isEmpty()) { toast(t("writeFirst")); return@setPositiveButton }
                roomMsgs.add(RoomMsg(System.currentTimeMillis(), room.id, -1,
                    tr("Boss", "Boss"), "📢 " + msg, room.round, "Sent", now()))
                createMeetTasks(room, "meetBroadcast", 1, members,
                    tr("Boss broadcast: $msg", "Boss broadcast: $msg"),
                    { e -> meetPrepared(e, room, msg, tr("Boss", "Boss")) })
            }
            .setNegativeButton(t("cancel"), null).show()
    }
    // Stage 2 — ek staff ko group msg sabai aru lai
    private fun meetStaffMsgDialog(room: ChatRoom) {
        val members = roomMembers(room)
        val (group, radios) = pickRadio(members, "Staff")
        val input = msgInput(tr("Group msg lekha…", "Write the group message…"))
        AlertDialog.Builder(this)
            .setTitle(tr("Stage 2 — Staff group msg", "Stage 2 — Staff group message"))
            .setView(dialogBox(
                tv(tr("Pathaune staff chhana:", "Pick the sending staff:"), 15f,
                    Color.rgb(40, 36, 40), bold = true), group, input))
            .setPositiveButton(tr("Sabai aru lai tayar gara", "Prepare for all others")) { _, _ ->
                val sender = radios.firstOrNull { it.second.isChecked }?.first
                val msg = input.text.toString().trim()
                if (sender == null || msg.isEmpty()) { toast(t("writeFirst")); return@setPositiveButton }
                roomMsgs.add(RoomMsg(System.currentTimeMillis(), room.id, sender.id,
                    sender.name, "💬 " + msg, room.round, "Sent", now()))
                createMeetTasks(room, "meetStaffMsg", 2,
                    members.filter { it.id != sender.id },
                    tr("${sender.name} ko group msg: $msg", "${sender.name}'s group msg: $msg"),
                    { e -> meetPrepared(e, room, msg, sender.name) })
            }
            .setNegativeButton(t("cancel"), null).show()
    }
    // Stage 3 — Manager le harek staff lai alag kaam
    private fun meetAssignDialog(room: ChatRoom) {
        val members = roomMembers(room)
        val (group, radios) = pickRadio(members, "Manager")
        val workInputs = members.map { e ->
            e to msgInput(tr("${e.name} (${e.role}) ko kaam lekha…",
                "Work for ${e.name} (${e.role})…")).apply { minLines = 1 }
        }
        val views = mutableListOf<View>(
            tv(tr("Manager chhana:", "Pick the Manager:"), 15f,
                Color.rgb(40, 36, 40), bold = true), group,
            tv(tr("Harek staff ko afno kaam lekha (khali chhodyo bhane tyo staff lai kaam jadaina):",
                "Write each staff's own work (leave empty to skip that staff):"),
                13.5f, Color.GRAY).apply { layoutParams = lp(-1, -2, 0, 12) })
        workInputs.forEach { views.add(it.second) }
        AlertDialog.Builder(this)
            .setTitle(tr("Stage 3 — Manager kaam baadne", "Stage 3 — Manager divides work"))
            .setView(dialogBox(*views.toTypedArray()))
            .setPositiveButton(tr("Kaam card tayar gara", "Prepare work cards")) { _, _ ->
                val manager = radios.firstOrNull { it.second.isChecked }?.first
                val assigned = workInputs.filter { (e, inp) ->
                    e.id != manager?.id && inp.text.toString().trim().isNotEmpty() }
                if (manager == null || assigned.isEmpty()) {
                    toast(tr("Manager ra kamti ma euta kaam lekha",
                        "Pick a Manager and write at least one work item"))
                    return@setPositiveButton
                }
                roomMsgs.add(RoomMsg(System.currentTimeMillis(), room.id, manager.id,
                    manager.name, tr("🧑‍💼 Kaam baadiyo:\n", "🧑‍💼 Work divided:\n") +
                    assigned.joinToString("\n") { (e, inp) -> "• ${e.name}: ${inp.text.toString().trim()}" },
                    room.round, "Sent", now()))
                val workById = assigned.associate { it.first.id to it.second.text.toString().trim() }
                createMeetTasks(room, "meetAssign", 3, assigned.map { it.first },
                    tr("Manager ${manager.name} ko kaam", "Work from Manager ${manager.name}"),
                    { e -> meetPrepared(e, room, workById[e.id] ?: "", manager.name) },
                    managerId = manager.id)
            }
            .setNegativeButton(t("cancel"), null).show()
    }
    // Stage 4 — staff -> staff direct msg
    private fun meetStaffStaffDialog(room: ChatRoom) {
        val members = roomMembers(room)
        val (fromGroup, fromRadios) = pickRadio(members, "Staff")
        val (toGroup, toRadios) = pickRadio(members, "Staff")
        val input = msgInput(tr("Msg lekha…", "Write the message…"))
        AlertDialog.Builder(this)
            .setTitle(tr("Stage 4 — Staff lai direct msg", "Stage 4 — Direct staff message"))
            .setView(dialogBox(
                tv(tr("Pathaune staff:", "From staff:"), 15f, Color.rgb(40, 36, 40), bold = true),
                fromGroup,
                tv(tr("Paune staff:", "To staff:"), 15f, Color.rgb(40, 36, 40), bold = true)
                    .apply { layoutParams = lp(-1, -2, 0, 10) },
                toGroup, input))
            .setPositiveButton(tr("Tayar gara", "Prepare")) { _, _ ->
                val from = fromRadios.firstOrNull { it.second.isChecked }?.first
                val to = toRadios.firstOrNull { it.second.isChecked }?.first
                val msg = input.text.toString().trim()
                if (from == null || to == null || msg.isEmpty()) { toast(t("writeFirst")); return@setPositiveButton }
                if (from.id == to.id) {
                    toast(tr("Pathaune ra paune farak staff chhana",
                        "Pick different sender and receiver")); return@setPositiveButton
                }
                roomMsgs.add(RoomMsg(System.currentTimeMillis(), room.id, from.id,
                    from.name, "✉️ → ${to.name}: $msg", room.round, "Sent", now()))
                createMeetTasks(room, "meetStaffStaff", 4, listOf(to),
                    tr("${from.name} → ${to.name}: $msg", "${from.name} → ${to.name}: $msg"),
                    { e -> meetPrepared(e, room, msg, from.name) })
            }
            .setNegativeButton(t("cancel"), null).show()
    }
    // Stage 5 — sabai staff Manager lai report
    private fun meetReportDialog(room: ChatRoom) {
        val members = roomMembers(room)
        val (group, radios) = pickRadio(members, "Manager")
        val input = msgInput(tr("Report magne msg lekha…", "Write the report request…"),
            tr("Timro kaam ko report/result deu: ke garyau, result ke bhayo, baki ke chha. Yo report Manager lai jancha.",
                "Give your work report/result: what you did, the result, what remains. This report goes to the Manager."))
        AlertDialog.Builder(this)
            .setTitle(tr("Stage 5 — Manager lai report", "Stage 5 — Reports to Manager"))
            .setView(dialogBox(
                tv(tr("Manager chhana (report paune):", "Pick the Manager (receives reports):"),
                    15f, Color.rgb(40, 36, 40), bold = true), group, input))
            .setPositiveButton(tr("Report card tayar gara", "Prepare report cards")) { _, _ ->
                val manager = radios.firstOrNull { it.second.isChecked }?.first
                val msg = input.text.toString().trim()
                if (manager == null || msg.isEmpty()) { toast(t("writeFirst")); return@setPositiveButton }
                val staff = members.filter { it.id != manager.id }
                roomMsgs.add(RoomMsg(System.currentTimeMillis(), room.id, -1,
                    tr("Boss", "Boss"),
                    tr("📋 Sabai le Manager ${manager.name} lai report gara.",
                        "📋 Everyone report to Manager ${manager.name}."),
                    room.round, "Sent", now()))
                createMeetTasks(room, "meetReport", 5, staff,
                    tr("Manager ${manager.name} lai report", "Report to Manager ${manager.name}"),
                    { e -> meetPrepared(e, room, msg, tr("Boss", "Boss")) },
                    managerId = manager.id)
            }
            .setNegativeButton(t("cancel"), null).show()
    }
    // Stage 6 — Boss result + approve
    private fun meetResultAction(room: ChatRoom) {
        val finalDone = tasks.any { it.roomId == room.id && it.round == room.round &&
            it.stage == "meetFinal" && it.status == "Done" }
        val finalPending = tasks.any { it.roomId == room.id && it.round == room.round &&
            it.stage == "meetFinal" && it.status != "Done" }
        when {
            finalDone -> {
                setMeetingStage(room, 6); show("room", push = false)
                toast(tr("Mathi \"Boss approve = Done\" thicha",
                    "Tap \"Boss approve = Done\" above"))
            }
            finalPending -> toast(tr("Manager ko final result card tala chha — Slot khola + copy, jawaf hala",
                "Manager's final result card is below — Open slot + copy, add the reply"))
            else -> {
                // Report stage nagari sidhai result: Manager final card banaune
                val members = roomMembers(room)
                val manager = members.firstOrNull { it.level == "Manager" } ?: members.first()
                val thread = roomMsgs.filter { it.roomId == room.id && it.round == room.round }
                    .joinToString("\n") { "${it.senderName}: ${it.text}" }
                val msg = tr("Sabai report padhera Boss ko lagi final result deu: summary, kasle ke garyo, result, baki kaam.\n\nThread:\n$thread",
                    "Read all reports and give the Boss the final result: summary, who did what, result, remaining work.\n\nThread:\n$thread")
                createMeetTasks(room, "meetFinal", 6, listOf(manager),
                    tr("Manager final result Boss lai", "Manager final result to Boss"),
                    { e -> meetPrepared(e, room, msg, tr("Boss", "Boss")) },
                    managerId = manager.id)
            }
        }
    }
    /** Report sakiyepachi Manager final result card afai tayar. */
    private fun handleMeetStage(t: TaskItem) {
        val room = rooms.firstOrNull { it.id == t.roomId } ?: return
        when (t.stage) {
            "meetReport" -> {
                val reps = tasks.filter { it.roomId == room.id &&
                    it.stage == "meetReport" && it.round == room.round }
                if (reps.isNotEmpty() && reps.all { it.status == "Done" }) {
                    val manager = employees.firstOrNull { it.id == t.bossManagerId }
                        ?: roomMembers(room).firstOrNull { it.level == "Manager" } ?: return
                    val all = reps.joinToString("\n") { r ->
                        val e = employees.firstOrNull { it.id == r.employeeId }
                        "${e?.name}: ${r.result}" }
                    roomMsgs.add(RoomMsg(System.currentTimeMillis(), room.id, -2, "GoMuse",
                        tr("Sabai report Manager ${manager.name} lai pugyo — final result card tayar bhayo (Stage 6).",
                            "All reports reached Manager ${manager.name} — final result card ready (Stage 6)."),
                        room.round, "", now()))
                    val msg = tr("Staff haru ko report:\n$all\n\nSabai padhera Boss ko lagi final result deu: summary, kasle ke garyo, result, baki kaam/next step.",
                        "Staff reports:\n$all\n\nRead everything and give the Boss the final result: summary, who did what, result, remaining work/next step.")
                    tasks.add(TaskItem(System.currentTimeMillis() + 70, manager.id,
                        tr("Manager final result Boss lai", "Manager final result to Boss"),
                        "Prepared", "", meetPrepared(manager, room, msg, tr("Boss", "Boss")),
                        room.id, room.round, stage = "meetFinal",
                        bossManagerId = manager.id))
                    setMeetingStage(room, 6); save()
                }
            }
            "meetFinal" -> {
                roomMsgs.add(RoomMsg(System.currentTimeMillis(), room.id, -2, "GoMuse",
                    tr("Manager final result aayo — Boss approve gare Done (Stage 7 sakiyo). Mathi \"Boss approve = Done\" thicha.",
                        "Manager final result received — Boss approval marks Done (Stage 7). Tap \"Boss approve = Done\" above."),
                    room.round, "", now()))
                save()
            }
        }
    }

    // ---------- BOSS -> MANAGER -> STAFF workflow ----------
    private fun bossWorkDialog(room: ChatRoom) {
        val members = roomMembers(room)
        if (members.size < 2) {
            toast(tr("Boss workflow ko lagi Manager + Staff chahinchha (kamti ma 2 member)",
                "Boss workflow needs a Manager + Staff (at least 2 members)"))
            return
        }
        val box = LinearLayout(this); box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(22), dp(8), dp(22), 0)
        box.addView(tv(tr("Boss le kaam lekha, Manager chhana. Manager le kaam baadchha, " +
                "staff haru le garchhan, comment garchhan, Manager final report dinchha, " +
                "Boss approve = Done.",
                "Boss writes the work and picks a Manager. The Manager divides it, staff do it, " +
                "comment on each other, the Manager gives the final report, Boss approves = Done."),
            13.5f, Color.GRAY))
        val workInput = EditText(this)
        workInput.hint = tr("Boss ko kaam lekha…", "Write the Boss task…")
        workInput.textSize = 15.5f; workInput.minLines = 2
        workInput.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        workInput.layoutParams = lp(-1, -2, 0, 12); box.addView(workInput)
        box.addView(tv(tr("Manager chhana:", "Pick the Manager:"), 15f,
            Color.rgb(40, 36, 40), bold = true).apply { layoutParams = lp(-1, -2, 0, 14) })
        val radios = mutableListOf<Pair<Employee, RadioButton>>()
        val group = RadioGroup(this)
        members.forEach { e ->
            val rb = RadioButton(this)
            rb.text = "${e.name} — ${e.role} · ${e.level}"
            rb.textSize = 15f
            rb.isChecked = e.level == "Manager" && radios.none { it.second.isChecked }
            group.addView(rb); radios.add(e to rb)
        }
        if (radios.none { it.second.isChecked }) radios.firstOrNull()?.second?.isChecked = true
        box.addView(group)
        AlertDialog.Builder(this)
            .setTitle(tr("Boss ko kaam", "Boss task"))
            .setView(box)
            .setPositiveButton(tr("Manager lai pathauna tayar gara", "Prepare for Manager")) { _, _ ->
                val work = workInput.text.toString().trim()
                val manager = radios.firstOrNull { it.second.isChecked }?.first
                if (work.isEmpty() || manager == null) {
                    toast(tr("Kaam ra Manager chahinchha", "Work and Manager are required"))
                    return@setPositiveButton
                }
                startBossWork(room, work, manager)
            }
            .setNegativeButton(t("cancel"), null).show()
    }
    private fun startBossWork(room: ChatRoom, work: String, manager: Employee) {
        roomMsgs.add(RoomMsg(System.currentTimeMillis(), room.id, -1, tr("Boss", "Boss"),
            tr("Boss ko kaam: $work\nManager: ${manager.name}",
                "Boss task: $work\nManager: ${manager.name}"),
            room.round, "Sent", now()))
        val staff = roomMembers(room).filter { it.id != manager.id }
        val prompt = tr(
            "Hi ${manager.name}, timi $officeName ko Manager hau (${manager.role}).\n\n" +
            "Boss ko kaam: $work\n\n" +
            "Timro team: " + staff.joinToString { "${it.name} (${it.role}, ${it.level})" } + "\n\n" +
            "Yo kaam role/responsibility anusar baada: kasle ke garne, kram ke, " +
            "deadline/quality ke hunu parchha — spashta list deu. " +
            "Timro baadfaad staff haru lai pathainchha.",
            "Hi ${manager.name}, you are the Manager of $officeName (${manager.role}).\n\n" +
            "Boss task: $work\n\n" +
            "Your team: " + staff.joinToString { "${it.name} (${it.role}, ${it.level})" } + "\n\n" +
            "Divide this work by role/responsibility: who does what, in what order, " +
            "deadline/quality expectations — give a clear list. " +
            "Your division will be sent to the staff.")
        val t = TaskItem(System.currentTimeMillis() + 20, manager.id,
            tr("Boss ko kaam baadne: $work", "Divide Boss task: $work"),
            "Prepared", "", prompt, room.id, room.round,
            stage = "bossDivide", bossWork = work, bossManagerId = manager.id)
        tasks.add(t); manager.status = "Task prepared"; save()
        relayTaskIds = listOf(t.id); relayTitle = work
        toast(tr("Manager prompt tayar — Slot khola + copy, paste/send, baadfaad farkau",
            "Manager prompt ready — Open slot + copy, paste/send, bring the division back"))
        show("relay")
    }
    /** After a boss-stage reply: prepare the next stage automatically. */
    private fun handleBossStage(t: TaskItem, report: String) {
        val room = rooms.firstOrNull { it.id == t.roomId } ?: return
        val manager = employees.firstOrNull { it.id == t.bossManagerId }
        val staff = roomMembers(room).filter { it.id != t.bossManagerId }
        when (t.stage) {
            "bossDivide" -> {
                roomMsgs.add(RoomMsg(System.currentTimeMillis(), room.id, -2, "GoMuse",
                    tr("Manager ko baadfaad aayo — aba staff haru ko task prompt tayar bhayo.",
                        "Manager's division received — staff task prompts are ready."),
                    room.round, "", now()))
                val created = staff.mapIndexed { i, e ->
                    TaskItem(System.currentTimeMillis() + 30 + i, e.id,
                        tr("Boss ko kaam: ${t.bossWork}", "Boss task: ${t.bossWork}"),
                        "Prepared", "", tr(
                            "Hi ${e.name}, timi $officeName ko ${e.role} (${e.level}) hau. " +
                            "Responsibility: ${e.skill}\n\nBoss ko kaam: ${t.bossWork}\n\n" +
                            "Manager (${manager?.name}) ko baadfaad:\n$report\n\n" +
                            "Timro part gara ra report deu: ke garyau, result, next step.",
                            "Hi ${e.name}, you are the ${e.role} (${e.level}) in $officeName. " +
                            "Responsibility: ${e.skill}\n\nBoss task: ${t.bossWork}\n\n" +
                            "Manager (${manager?.name}) division:\n$report\n\n" +
                            "Do your part and report: what you did, result, next step."),
                        room.id, room.round, stage = "bossStaff",
                        bossWork = t.bossWork, bossManagerId = t.bossManagerId)
                }
                tasks.addAll(created); save()
                relayTaskIds = created.map { it.id }; relayTitle = t.bossWork
            }
            "bossStaff" -> {
                val staffTasks = tasks.filter { it.roomId == room.id &&
                    it.stage == "bossStaff" && it.round == room.round }
                if (staffTasks.isNotEmpty() && staffTasks.all { it.status == "Done" }) {
                    val replies = staffTasks.joinToString("\n") { st ->
                        val e = employees.firstOrNull { it.id == st.employeeId }
                        "${e?.name}: ${st.result}"
                    }
                    roomMsgs.add(RoomMsg(System.currentTimeMillis(), room.id, -2, "GoMuse",
                        tr("Staff jawaf sabai aayo — Round 2: staff-staff comment prompt tayar bhayo.",
                            "All staff replies in — Round 2: staff-to-staff comment prompts ready."),
                        room.round, "", now()))
                    val created = staff.mapIndexed { i, e ->
                        TaskItem(System.currentTimeMillis() + 40 + i, e.id,
                            tr("Round 2 comment: ${t.bossWork}", "Round 2 comment: ${t.bossWork}"),
                            "Prepared", "", tr(
                                "Hi ${e.name}, Boss ko kaam: ${t.bossWork}\n\n" +
                                "Staff haru ko jawaf:\n$replies\n\n" +
                                "Aru ko jawaf padhera comment gara: ke ramro chha, ke sudharne, " +
                                "timro part ma ke change garchhau. Chhoto jawaf deu.",
                                "Hi ${e.name}, Boss task: ${t.bossWork}\n\n" +
                                "Staff replies:\n$replies\n\n" +
                                "Read the others and comment: what is good, what to improve, " +
                                "what you will change in your part. Keep it short."),
                            room.id, room.round, stage = "bossComment",
                            bossWork = t.bossWork, bossManagerId = t.bossManagerId)
                    }
                    tasks.addAll(created); save()
                    relayTaskIds = created.map { it.id }; relayTitle = t.bossWork
                }
            }
            "bossComment" -> {
                val commentTasks = tasks.filter { it.roomId == room.id &&
                    it.stage == "bossComment" && it.round == room.round }
                if (commentTasks.isNotEmpty() && commentTasks.all { it.status == "Done" } &&
                    manager != null) {
                    val all = roomMsgs.filter { it.roomId == room.id && it.round == room.round }
                        .joinToString("\n") { "${it.senderName}: ${it.text}" }
                    roomMsgs.add(RoomMsg(System.currentTimeMillis(), room.id, -2, "GoMuse",
                        tr("Comment sakiyo — Manager final report prompt tayar bhayo.",
                            "Comments done — Manager final report prompt ready."),
                        room.round, "", now()))
                    val ft = TaskItem(System.currentTimeMillis() + 50, manager.id,
                        tr("Manager final report: ${t.bossWork}", "Manager final report: ${t.bossWork}"),
                        "Prepared", "", tr(
                            "Hi ${manager.name}, timi Manager hau. Boss ko kaam: ${t.bossWork}\n\n" +
                            "Group thread:\n$all\n\n" +
                            "Sabai padhera Boss ko lagi final report deu: summary, kasle ke garyo, " +
                            "result, baki kaam/next step. Boss approve gare Done hunchha.",
                            "Hi ${manager.name}, you are the Manager. Boss task: ${t.bossWork}\n\n" +
                            "Group thread:\n$all\n\n" +
                            "Read everything and give the Boss a final report: summary, who did what, " +
                            "result, remaining work/next step. Boss approval marks it Done."),
                        room.id, room.round, stage = "bossFinal",
                        bossWork = t.bossWork, bossManagerId = t.bossManagerId)
                    tasks.add(ft); save()
                    relayTaskIds = listOf(ft.id); relayTitle = t.bossWork
                }
            }
            "bossFinal" -> {
                roomMsgs.add(RoomMsg(System.currentTimeMillis(), room.id, -2, "GoMuse",
                    tr("Manager final report aayo — Boss approve gare Done hunchha. " +
                        "Room ma farkera \"Boss approve = Done\" thicha.",
                        "Manager final report received — Boss approval marks it Done. " +
                        "Go back to the room and tap \"Boss approve = Done\"."),
                    room.round, "", now()))
                save()
            }
        }
    }
    private fun finalReportDialog(room: ChatRoom) {
        val msgs = roomMsgs.filter { it.roomId == room.id }
        val report = buildString {
            append("FINAL REPORT — ${room.name} ($officeName)\n")
            msgs.forEach { m ->
                val who = when (m.senderId) {
                    -1L -> tr("Leader", "Leader"); -2L -> "GoMuse"; else -> m.senderName
                }
                append("\n[$who · Round ${m.round}] ${m.text}")
            }
            if (msgs.isEmpty()) append(tr("\nAhile message chhaina.", "\nNo messages yet."))
        }
        AlertDialog.Builder(this)
            .setTitle(tr("Final report — ${room.name}", "Final report — ${room.name}"))
            .setMessage(report)
            .setPositiveButton(tr("Copy gara", "Copy")) { _, _ ->
                copyText("GoMuse final report", report)
            }
            .setNegativeButton(t("close"), null).show()
    }

    // ---------- RELAY: Muse Talk / Broadcast task queue ----------
    /** Divide an instruction by responsibility. Each logged-in slot gets a
     *  prepared task message the user copies and sends himself inside that
     *  Muse account (no automation/scraping — account safety). */
    private fun startRelay(instruction: String, team: List<Employee>, fromMuseTalk: Boolean) {
        if (team.isEmpty()) {
            toast(tr("Pahila Accounts bata Muse account add/login gara", "First add/log in a Muse account from Accounts"))
            if (fromMuseTalk) later(400) { show("accounts", push = false) }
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
            tr("Task tayar bhayo: ", "Tasks prepared: ") + team.joinToString { "${it.name} (${it.role})" } +
            tr(". Relay queue ma Task copy gara → Slot khola → paste/send gara, report farkayepachi yahi group ma aauchha.",
                ". In the relay queue: Copy task → Open slot → paste/send, reports come back to this group."),
            now(), Color.rgb(250, 205, 30)), true)
        relayTaskIds = created.map { it.id }
        relayTitle = instruction
        later(if (fromMuseTalk) 900 else 300) { show("relay") }
    }

    private fun relayScreen() {
        val (root, c) = screenRoot(false)
        c.addView(backHeader(tr("Prompt Relay — palo palo pathau", "Prompt Relay — send one by one"), "museTalk"))
        c.addView(tv("Instruction: \"$relayTitle\"", 16f, fg(), bold = true)
            .apply { layoutParams = lp(-1, -2, 0, 14) })
        c.addView(tv(tr("Harek employee ko lagi: 1) Task copy gara  2) Slot khola (tyo Muse account)  " +
                "3) Paste garera afai send gara  4) Report copy garera yaha Report paste gara. " +
                "App le afai message pathaudaina — timro account safe rakhna.",
                "For each employee: 1) Copy task  2) Open slot (that Muse account)  " +
                "3) Paste and send it yourself  4) Copy the report and Paste report here. " +
                "The app never sends messages itself — to keep your account safe."),
            13.5f, sub()).apply { layoutParams = lp(-1, -2, 0, 8) })
        val queue = tasks.filter { it.id in relayTaskIds }
        if (queue.isEmpty()) c.addView(infoCard(tr("Queue khali chha", "Queue is empty"),
            tr("Muse Talk wa Broadcast bata instruction deu, task queue yaha banchha.",
                "Give an instruction from Muse Talk or Broadcast and the task queue appears here.")))
        queue.forEach { t ->
            val e = employees.firstOrNull { it.id == t.employeeId } ?: return@forEach
            val cardL = LinearLayout(this); cardL.orientation = LinearLayout.VERTICAL
            cardL.background = rounded(card(), 26); cardL.setPadding(dp(18), dp(15), dp(18), dp(15))
            cardL.layoutParams = lp(-1, -2, 0, 14)
            cardL.addView(row(avatarFor(e, 46),
                col(tv("${e.name} — ${e.role}", 17f, fg(), bold = true),
                    tv("Status: ${statusLabel(t.status)} · ${loginLabel(e)}", 13f, sub()))
                    .apply { layoutParams = lp(-2, -2, 12).apply { weight = 1f; width = 0 } }))
            cardL.addView(tv(t.preparedText, 13.5f, sub()).apply { layoutParams = lp(-1, -2, 0, 10) })
            if (t.result.isNotBlank()) cardL.addView(
                tv("Report: ${t.result}", 14f, fg()).apply { layoutParams = lp(-1, -2, 0, 10) })
            val btns = LinearLayout(this); btns.orientation = LinearLayout.HORIZONTAL
            btns.layoutParams = lp(-1, -2, 0, 12)
            fun relayBtn(label: String, primary: Boolean = false, action: () -> Unit): TextView {
                val b = tv(label, 14f, if (primary) Color.WHITE else fg(), bold = true)
                b.gravity = Gravity.CENTER
                b.background = rounded(if (primary) primary() else pill(), 24)
                b.setPadding(dp(10), dp(11), dp(10), dp(11)); b.isClickable = true
                b.setOnClickListener { action() }; return b
            }
            btns.addView(relayBtn(tr("Slot khola + copy", "Open slot + copy"), true) {
                copyText("GoMuse prompt ${e.name}", t.preparedText)
                if (t.status == "Prepared") { t.status = "Sent"; e.status = "Working"; save() }
                openSlot(e)
            }, weightLp(1f))
            btns.addView(relayBtn(t("copyTask")) {
                copyText("GoMuse prompt ${e.name}", t.preparedText)
            }, weightLp(1f).apply { setMargins(dp(8), 0, 0, 0) })
            cardL.addView(btns)
            val btns2 = LinearLayout(this); btns2.orientation = LinearLayout.HORIZONTAL
            btns2.layoutParams = lp(-1, -2, 0, 8)
            btns2.addView(relayBtn(if (t.status == "Prepared") t("markSent") else tr("Pathaiyo ✓", "Sent ✓")) {
                if (t.status == "Prepared") {
                    t.status = "Sent"; e.status = "Working"; save(); show("relay")
                    toast(tr("${e.name} lai task pathayeko mark bhayo", "Marked task as sent to ${e.name}"))
                }
            }, weightLp(1f))
            btns2.addView(relayBtn(tr("Jawaf halne", "Add reply"), true) { pasteReportDialog(t, e) },
                weightLp(1f).apply { setMargins(dp(8), 0, 0, 0) })
            cardL.addView(btns2)
            c.addView(cardL)
        }
        val doneCount = queue.count { it.status == "Done" }
        if (queue.isNotEmpty()) {
            val compile = tv(tr("Final report banaune + copy ($doneCount/${queue.size} sakiyo)", "Build final report + copy ($doneCount/${queue.size} done)"),
                15.5f, Color.WHITE, bold = true)
            compile.gravity = Gravity.CENTER; compile.background = rounded(primary(), 28)
            compile.setPadding(dp(16), dp(15), dp(16), dp(15))
            compile.layoutParams = lp(-1, -2, 0, 18); compile.isClickable = true
            compile.alpha = if (doneCount > 0) 1f else 0.35f
            compile.setOnClickListener {
                if (doneCount == 0) {
                    toast(tr("Pahila kamti ma euta jawaf hala — final report tespachi matra",
                        "Add at least one reply first — final report after that"))
                    return@setOnClickListener
                }
                val lines = queue.joinToString("\n") { t ->
                    val e = employees.firstOrNull { it.id == t.employeeId }
                    "• ${e?.name} (${e?.role}) — ${statusLabel(t.status)}" +
                        if (t.result.isNotBlank()) ": ${t.result}" else ""
                }
                val report = "FINAL REPORT — \"$relayTitle\"\n$lines"
                copyText("GoMuse final report", report)
                val roomId = queue.firstOrNull()?.roomId ?: -1L
                val room = rooms.firstOrNull { it.id == roomId }
                if (room != null) {
                    roomMsgs.add(RoomMsg(System.currentTimeMillis(), room.id, -2,
                        "GoMuse", report, room.round, "Done", now()))
                    save(); selectedRoomId = room.id
                    toast(tr("Final report group thread ma gayo + copy bhayo",
                        "Final report added to the group thread + copied"))
                    show("room", push = false)
                } else {
                    toast(tr("Final report copy bhayo", "Final report copied"))
                    show("museTalk", push = false)
                }
            }
            c.addView(compile)
        }
        setContentView(root)
    }

    private fun pasteReportDialog(t: TaskItem, e: Employee) {
        val input = EditText(this)
        input.hint = tr("${e.name} ko report yaha paste gara…", "Paste ${e.name}'s report here…")
        input.textSize = 15f; input.minLines = 4
        input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        val wrap = LinearLayout(this); wrap.orientation = LinearLayout.VERTICAL
        wrap.setPadding(dp(22), dp(8), dp(22), 0); wrap.addView(input)
        AlertDialog.Builder(this)
            .setTitle(tr("Report paste gara — ${e.name}", "Paste report — ${e.name}"))
            .setView(wrap)
            .setPositiveButton(t("saveReport")) { _, _ ->
                val report = input.text.toString().trim()
                if (report.isEmpty()) { toast(tr("Report khali chha", "Report is empty")); return@setPositiveButton }
                t.result = report; t.status = "Done"
                e.status = "Done"; e.lastActive = now(); e.report = report
                if (t.roomId > 0) {
                    roomMsgs.add(RoomMsg(System.currentTimeMillis(), t.roomId, e.id,
                        e.name, report, t.round, "Done", now()))
                }
                save()
                if (t.stage.startsWith("boss")) handleBossStage(t, report)
                if (t.stage.startsWith("meet")) handleMeetStage(t)
                toast(tr("${e.name} ko jawaf group thread ma gayo", "${e.name}'s reply added to the group thread"))
                if (t.roomId > 0) { selectedRoomId = t.roomId; show("room", push = false) }
                else show("relay", push = false)
            }
            .setNegativeButton(t("cancel"), null).show()
    }

    // ---------- AGENT TALK ----------
    private fun agentTalkScreen() {
        val header = LinearLayout(this); header.orientation = LinearLayout.VERTICAL
        header.setPadding(dp(18), dp(16), dp(18), dp(6))
        val top = row(iconCircle("‹", pill(), fg(), 46) { handleBack() },
            col(tv("Agent Talk", 25f, fg(), bold = true), accentLine()).apply {
                layoutParams = lp(-2, -2, 12).apply { weight = 1f; width = 0 } },
            tv(t("guide"), 14f, fg(), bold = true).apply {
                background = rounded(card(), 20); setPadding(dp(14), dp(8), dp(14), dp(8))
                isClickable = true; setOnClickListener {
                    AlertDialog.Builder(this@MainActivity).setTitle(tr("Agent Talk Guide", "Agent Talk Guide"))
                        .setMessage(tr("Muse, Gemini, ChatGPT ra Claude eutai room ma baschhan, timi leader hau. " +
                                "Task lekha: Muse le responsibility anusar baadchha, harek model le afno part report garchha, " +
                                "ani Muse le final report post garchha.\n\nAPI key nabhaye jhuto jawaf aaudaina. Manage bata Gemini API key halepachi Gemini real auto jawaf dinchha; aru provider pachhi jodinchha.",
                            "Muse, Gemini, ChatGPT and Claude sit in one room and you are the leader. " +
                                "Write a task: Muse divides it by responsibility, each model reports its part, " +
                                "then Muse posts the final report.\n\nNo fake replies without an API key. Add a Gemini API key in Manage and Gemini replies for real; other providers connect later."))
                        .setPositiveButton("OK", null).show() } },
            tv(t("manage"), 14f, fg(), bold = true).apply {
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
        memberBar.addView(tv(tr("   4 · Chhalfal · 1 round", "   4 · Discussion · 1 round"), 15.5f, fg(), bold = true))
        header.addView(memberBar)
        val welcome = tv(tr("Agent Talk ma swagat chha. Muse, Gemini, ChatGPT ra Claude yo room ma " +
                "jamma bhaka chhan, timi leader hau. Bhasha, member, mode ra round ko lagi room bar thicha, " +
                "Manage bata Gemini API key hala, ani pahilo task lekha. Key nabhaye auto chhaldaina.",
                "Welcome to Agent Talk. Muse, Gemini, ChatGPT, and Claude are gathered in " +
                "this room, and you are the leader. Tap the room bar for language, members, mode, and " +
                "rounds, enter a Gemini API key via Manage, then write your first task. Without a key it will not auto-run."),
            15.5f, if (dark) Color.rgb(255, 240, 238) else fg())
        welcome.background = rounded(card(), 26); welcome.setPadding(dp(18), dp(16), dp(18), dp(16))
        welcome.layoutParams = lp(-1, -2, 18, 8, 18)
        val headWrap = col(header, welcome)
        val models = listOf(
            Triple("Muse", pink, tr("leader — ma task baadchhu ra final report lekhchhu", "leader — I divide the task and write the final report")),
            Triple("Gemini", Color.rgb(90, 160, 230), tr("research — ma source ra fact jamma garchhu", "research — I collect sources and facts")),
            Triple("ChatGPT", Color.rgb(80, 190, 140), tr("drafting — ma pahilo version lekhchhu", "drafting — I write the first version")),
            Triple("Claude", orange, tr("review — ma quality ra risk check garchhu", "review — I check quality and risks")))
        val root = chatLayout(headWrap, null, agentMsgs,
            tr("Task lekha…", "Write a task…"), t("send"), false,
            if (prefs().getString("geminiKey", "").isNullOrBlank())
                tr("API key chhaina · Manage bata Gemini key halepachi auto chhalchha",
                    "No API key · add a Gemini key in Manage to auto-run")
            else tr("Gemini connect bhayo · real API jawaf aauchha",
                    "Gemini connected · real API replies"),
            emptyText = tr("Ahile message chhaina — tala pahilo task lekha.", "No messages yet — write your first task below.")) { text ->
            pushMsg(agentMsgs, Msg(tr("Timi", "You"), text, now(), coral, own = true))
            val key = prefs().getString("geminiKey", "") ?: ""
            if (key.isBlank()) {
                later(400) {
                    pushMsg(agentMsgs, Msg("GoMuse",
                        tr("API key halepachi auto chhalchha. Mathi Manage thicha, Gemini API key hala, " +
                            "ani feri task lekha. Ahile ma jhuto/simulated jawaf didina.",
                            "It auto-runs after you add an API key. Tap Manage above, enter a Gemini " +
                            "API key, then write the task again. I will not give fake/simulated replies."),
                        now(), pink))
                }
            } else {
                later(300) {
                    pushMsg(agentMsgs, Msg("Gemini",
                        tr("Sochdai chhu… (real API call)", "Thinking… (real API call)"),
                        now(), Color.rgb(90, 160, 230)))
                }
                Thread {
                    val reply = geminiCall(key, text)
                    handler.post {
                        if (!alive) return@post
                        pushMsg(agentMsgs, Msg("Gemini", reply, now(),
                            Color.rgb(90, 160, 230)))
                    }
                }.start()
            }
        }
        setContentView(root)
    }
    /** Real Gemini API call (background thread). Key stays on device,
     *  is never logged, and is only sent to Google's API endpoint. */
    private fun geminiCall(key: String, task: String): String {
        return try {
            val prompt = tr(
                "Timi GoMuse Agent Talk room ko Gemini member hau (research). " +
                "Leader ko task: $task\nChhoto, spashta jawaf deu Roman Nepali ma. " +
                "Research/fact ma focus gara.",
                "You are Gemini in the GoMuse Agent Talk room (research). " +
                "Leader's task: $task\nReply short and clear, focused on research/facts.")
            val body = JSONObject().put("contents", JSONArray().put(
                JSONObject().put("parts", JSONArray().put(
                    JSONObject().put("text", prompt)))))
            val url = java.net.URL(
                "https://generativelanguage.googleapis.com/v1beta/models/" +
                "gemini-2.0-flash:generateContent")
            val conn = url.openConnection() as java.net.HttpURLConnection
            conn.requestMethod = "POST"
            conn.connectTimeout = 20000; conn.readTimeout = 60000
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("x-goog-api-key", key)
            conn.doOutput = true
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val resp = stream?.bufferedReader()?.readText() ?: ""
            if (code !in 200..299) {
                return tr("Gemini API error (HTTP $code). Key sahi chha ki check gara, " +
                    "ani feri try gara.", "Gemini API error (HTTP $code). Check the key and try again.")
            }
            val text = JSONObject(resp).optJSONArray("candidates")
                ?.optJSONObject(0)?.optJSONObject("content")
                ?.optJSONArray("parts")?.optJSONObject(0)?.optString("text") ?: ""
            text.ifBlank { tr("Gemini le khali jawaf diyo — feri try gara.",
                "Gemini returned an empty reply — try again.") }
        } catch (e: Throwable) {
            tr("Gemini call bhayena (${e.javaClass.simpleName}). Internet check garera feri try gara.",
                "Gemini call failed (${e.javaClass.simpleName}). Check internet and try again.")
        }
    }
    private fun manageDialog() {
        val box = LinearLayout(this); box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(22), dp(10), dp(22), dp(4))
        box.addView(tv(tr("API key — Gemini real chhalchha", "API key — Gemini runs for real"),
            17f, Color.rgb(40, 36, 40), bold = true))
        box.addView(tv(tr("Gemini API key yaha hala. Key yo phone bhitra matra save hunchha, " +
                "kahile log/GitHub/chat ma jadaina, Google ko API lai matra jancha. " +
                "Muse/ChatGPT/Claude pachhi jodinchha — ahile placeholder matra.",
                "Enter your Gemini API key. It is saved only on this phone, never logged or " +
                "sent to GitHub/chat, and only sent to Google's API. " +
                "Muse/ChatGPT/Claude connect later — placeholders for now."),
            13.5f, Color.GRAY).apply { layoutParams = lp(-1, -2, 0, 6, 0, 8) })
        val geminiField = EditText(this)
        geminiField.hint = "Gemini API key"; geminiField.textSize = 14f
        geminiField.inputType = InputType.TYPE_CLASS_TEXT or
            InputType.TYPE_TEXT_VARIATION_PASSWORD
        geminiField.setText(prefs().getString("geminiKey", "") ?: "")
        geminiField.layoutParams = lp(-1, -2, 0, 8); box.addView(geminiField)
        listOf("Muse (Meta Model API)", "ChatGPT (OpenAI)", "Claude (Anthropic)").forEach { name ->
            val f = EditText(this)
            f.hint = tr("$name — pachhi jodinchha", "$name — connects later")
            f.isEnabled = false; f.textSize = 14f
            f.layoutParams = lp(-1, -2, 0, 8); box.addView(f)
        }
        AlertDialog.Builder(this).setView(box)
            .setPositiveButton(t("save")) { _, _ ->
                prefs().edit().putString("geminiKey",
                    geminiField.text.toString().trim()).apply()
                toast(tr("Gemini key save bhayo — aba Agent Talk auto chhalchha",
                    "Gemini key saved — Agent Talk will auto-run now"))
                show("agentTalk", push = false)
            }
            .setNeutralButton(tr("Key hataune", "Remove key")) { _, _ ->
                prefs().edit().remove("geminiKey").apply()
                toast(tr("Gemini key hatayo", "Gemini key removed"))
                show("agentTalk", push = false)
            }
            .setNegativeButton(t("cancel"), null).show()
    }

    // ---------- BROADCAST ----------
    private fun broadcastScreen() {
        val (root, c) = screenRoot(false)
        c.addView(backHeader(t("broadcast"), "accounts"))
        c.addView(tv(tr("Chhaneka Muse account haru lai euta instruction. Harek ko lagi task tayar hunchha — " +
                "copy garera tyo slot ma send gara, report farkau.",
                "One instruction to your selected Muse accounts. A task is prepared for each — " +
                "copy it, send it in that slot, and bring the report back."),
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
            c.addView(infoCard(tr("Ahile Muse account chhaina", "No Muse accounts yet"),
                tr("Broadcast garna pahila Muse account add/login gara.",
                    "Add/log in a Muse account first to broadcast.")))
            c.addView(addAccountButton(14))
        }
        val input = EditText(this); input.hint = tr("Broadcast instruction…", "Broadcast instruction…"); input.textSize = 15.5f
        input.setTextColor(fg()); input.setHintTextColor(sub())
        input.background = rounded(card(), 26); input.setPadding(dp(18), dp(14), dp(18), dp(14))
        input.layoutParams = lp(-1, -2, 0, 16); c.addView(input)
        val results = LinearLayout(this); results.orientation = LinearLayout.VERTICAL
        val send = tv(tr("Broadcast pathau", "Send Broadcast"), 16.5f, Color.WHITE, bold = true)
        send.gravity = Gravity.CENTER; send.background = rounded(primary(), 28)
        send.setPadding(dp(16), dp(15), dp(16), dp(15)); send.layoutParams = lp(-1, -2, 0, 14)
        send.isClickable = true
        send.setOnClickListener {
            val text = input.text.toString().trim()
            val chosen = checks.filter { it.second.isChecked }.map { it.first }
            if (text.isEmpty()) { toast(tr("Pahila broadcast instruction lekha", "Write the broadcast instruction first")); return@setOnClickListener }
            if (chosen.isEmpty()) { toast(tr("Kamti ma euta employee chhana", "Select at least one employee")); return@setOnClickListener }
            results.removeAllViews()
            results.addView(infoCard(tr("Broadcast tayar bhayo", "Broadcast prepared"),
                "\"$text\" → ${chosen.joinToString { it.name }}" +
                tr("\nRelay queue khulchha: copy → slot khola → paste/send → report farkau.",
                    "\nRelay queue opens: copy → open slot → paste/send → bring the report back.")))
            startRelay(text, chosen, fromMuseTalk = false)
        }
        c.addView(send); c.addView(results)
        setContentView(root)
    }

    // ---------- EMPLOYEE DETAIL + ASSIGN TASK ----------
    private fun employeeScreen() {
        val e = employees.firstOrNull { it.id == selectedId }
        if (e == null) { show("accounts", push = false); return }
        val (root, c) = screenRoot(false)
        c.addView(backHeader(e.name, "accounts"))
        val head = row(avatarFor(e, 72).apply { isClickable = true; setOnClickListener { pickStaffPhoto(e) } },
            col(tv(e.name, 24f, fg(), bold = true), tv(e.role, 15f, sub()),
                tv(tr("● ${statusLabel(e.status)} · Pachhillo active ${e.lastActive}", "● ${statusLabel(e.status)} · Last active ${e.lastActive}"), 13.5f, sub()),
                tv(loginLabel(e), 13f, accent(), bold = true))
                .apply { layoutParams = lp(-2, -2, 16) })
        head.background = rounded(card(), 28); head.setPadding(dp(18), dp(16), dp(18), dp(16))
        head.layoutParams = lp(-1, -2, 0, 16); c.addView(head)
        // Login / session actions — the core concept
        val loginBtn = tv(
            if (e.loginState == "logged") tr("Muse session khola (Slot ${e.slotIndex})", "Open Muse session (Slot ${e.slotIndex})")
            else tr("Login gara — Muse page kholne (Slot ${e.slotIndex})", "Log in — open Muse page (Slot ${e.slotIndex})"),
            16f, Color.WHITE, bold = true)
        loginBtn.gravity = Gravity.CENTER; loginBtn.background = rounded(primary(), 28)
        loginBtn.setPadding(dp(16), dp(15), dp(16), dp(15))
        loginBtn.layoutParams = lp(-1, -2, 0, 16); loginBtn.isClickable = true
        loginBtn.setOnClickListener { openSlot(e) }
        c.addView(loginBtn)
        val chatBtn = tv(tr("▭ ${e.name} sanga chat gara (1-to-1)", "▭ Chat with ${e.name} (1-to-1)"),
            15.5f, fg(), bold = true)
        chatBtn.gravity = Gravity.CENTER; chatBtn.background = rounded(card(), 26)
        chatBtn.setPadding(dp(14), dp(13), dp(14), dp(13))
        chatBtn.layoutParams = lp(-1, -2, 0, 10); chatBtn.isClickable = true
        chatBtn.setOnClickListener { openDirectChat(e) }
        c.addView(chatBtn)
        val photoBtn = tv(tr("Profile photo halne / change garne", "Add / change profile photo"),
            15f, fg(), bold = true)
        photoBtn.gravity = Gravity.CENTER; photoBtn.background = rounded(card(), 26)
        photoBtn.setPadding(dp(14), dp(13), dp(14), dp(13))
        photoBtn.layoutParams = lp(-1, -2, 0, 10); photoBtn.isClickable = true
        photoBtn.setOnClickListener { pickStaffPhoto(e) }
        c.addView(photoBtn)
        if (photoFile(e.id).exists()) {
            val removePhoto = tv(tr("Profile photo hataune", "Remove profile photo"),
                14.5f, Color.WHITE, bold = true)
            removePhoto.gravity = Gravity.CENTER
            removePhoto.background = rounded(Color.rgb(190, 60, 70), 26)
            removePhoto.setPadding(dp(14), dp(12), dp(14), dp(12))
            removePhoto.layoutParams = lp(-1, -2, 0, 10); removePhoto.isClickable = true
            removePhoto.setOnClickListener {
                try { photoFile(e.id).delete() } catch (_: Throwable) {}
                photoCache.remove(e.id); show("employee", push = false)
                toast(tr("Profile photo hatayo", "Profile photo removed"))
            }
            c.addView(removePhoto)
        }
        run {
            val clearBtn = tv(tr("Logout / Yo slot ko session safa gara", "Logout / Clear this slot's session"), 14.5f, fg(), bold = true)
            clearBtn.gravity = Gravity.CENTER; clearBtn.background = rounded(card(), 26)
            clearBtn.setPadding(dp(14), dp(12), dp(14), dp(12))
            clearBtn.layoutParams = lp(-1, -2, 0, 10); clearBtn.isClickable = true
            clearBtn.setOnClickListener {
                AlertDialog.Builder(this).setTitle(tr("Session safa garne — ${e.name}?", "Clear session — ${e.name}?"))
                    .setMessage(tr("Slot ${e.slotIndex} ko matra login clear hunchha. Aru account lai kehi hudaina.", "Only Slot ${e.slotIndex}'s login will be cleared. Other accounts are untouched."))
                    .setPositiveButton(tr("Safa gara", "Clear")) { _, _ ->
                        e.loginState = "not"; save(); openSlot(e, clearAndFinish = true)
                    }.setNegativeButton(t("cancel"), null).show()
            }
            c.addView(clearBtn)
        }
        c.addView(infoCard(tr("Skill / Instruction", "Skill / Instruction"), e.skill))
        c.addView(infoCard(tr("Pachhillo report", "Latest report"), reportLabel(e.report)))
        // assign task
        c.addView(tv(tr("${e.name} lai task deu", "Assign a task to ${e.name}"), 18f, fg(), bold = true).apply { layoutParams = lp(-1, -2, 0, 20) })
        val input = EditText(this); input.hint = tr("Task ko title / instruction…", "Task title / instruction…"); input.textSize = 15.5f
        input.setTextColor(fg()); input.setHintTextColor(sub())
        input.background = rounded(card(), 26); input.setPadding(dp(18), dp(14), dp(18), dp(14))
        input.layoutParams = lp(-1, -2, 0, 10); c.addView(input)
        val assign = tv(tr("Task deu", "Assign Task"), 16f, Color.WHITE, bold = true)
        assign.gravity = Gravity.CENTER; assign.background = rounded(primary(), 28)
        assign.setPadding(dp(16), dp(14), dp(16), dp(14)); assign.layoutParams = lp(-1, -2, 0, 12)
        assign.isClickable = true
        assign.setOnClickListener {
            val title = input.text.toString().trim()
            if (title.isEmpty()) { toast(tr("Pahila task lekha", "Write the task first")); return@setOnClickListener }
            val task = TaskItem(System.currentTimeMillis(), e.id, title, "Prepared", "",
                preparedTaskText(e, title))
            tasks.add(task); e.status = "Task prepared"; save()
            relayTaskIds = listOf(task.id); relayTitle = title
            toast(tr("Task tayar bhayo — copy garera ${e.name} ko slot ma send gara", "Task prepared — copy it and send it in ${e.name}'s slot"))
            show("relay")
        }
        c.addView(assign)
        val myTasks = tasks.filter { it.employeeId == e.id }.reversed()
        if (myTasks.isNotEmpty()) {
            c.addView(tv(t("tasks"), 18f, fg(), bold = true).apply { layoutParams = lp(-1, -2, 0, 20) })
            myTasks.forEach { t ->
                c.addView(infoCard("${t.title} — ${statusLabel(t.status)}",
                    if (t.result.isBlank()) tr("${e.name} sakne parkhai ma…", "Waiting for ${e.name} to finish…") else t.result))
            }
        }
        val btnRow = LinearLayout(this); btnRow.orientation = LinearLayout.HORIZONTAL
        btnRow.layoutParams = lp(-1, -2, 0, 22)
        val edit = tv(tr("Employee milau", "Edit Employee"), 15.5f, fg(), bold = true)
        edit.gravity = Gravity.CENTER; edit.background = rounded(card(), 26)
        edit.setPadding(dp(14), dp(14), dp(14), dp(14)); edit.isClickable = true
        edit.setOnClickListener { editingId = e.id; formColor = e.color; show("addEmployee") }
        btnRow.addView(edit, weightLp(1f))
        val remove = tv(t("remove"), 15.5f, Color.WHITE, bold = true)
        remove.gravity = Gravity.CENTER; remove.background = rounded(Color.rgb(190, 60, 70), 26)
        remove.setPadding(dp(14), dp(14), dp(14), dp(14)); remove.isClickable = true
        remove.setOnClickListener {
            AlertDialog.Builder(this).setTitle(tr("${e.name} hataune?", "Remove ${e.name}?"))
                .setMessage(tr("Slot ${e.slotIndex} ko employee ra task haru delete hunchha. " +
                        "Session pani safa garna 'Hataune + session safa' chhana.",
                    "Slot ${e.slotIndex}'s employee and tasks will be deleted. " +
                        "Choose 'Remove + clear session' to clear the session too."))
                .setPositiveButton(t("remove")) { _, _ ->
                    employees.removeAll { it.id == e.id }; tasks.removeAll { it.employeeId == e.id }
                    allowEmptyStaffSave = true
                    try { File(filesDir, "slot_status_${e.id}.json").delete() } catch (_: Exception) {}
                    save(sync = true); allowEmptyStaffSave = false; toast(tr("${e.name} hatayo", "${e.name} removed")); show("accounts", push = false)
                }
                .setNeutralButton(tr("Hataune + session safa", "Remove + clear session")) { _, _ ->
                    val slotEmp = e.copy()
                    employees.removeAll { it.id == e.id }; tasks.removeAll { it.employeeId == e.id }
                    allowEmptyStaffSave = true
                    save(sync = true); allowEmptyStaffSave = false; toast(tr("${e.name} hatayo — session safa hudai chha", "${e.name} removed — session is being cleared"))
                    openSlot(slotEmp, clearAndFinish = true); show("accounts", push = false)
                }
                .setNegativeButton(t("cancel"), null).show()
        }
        val rp = weightLp(1f); rp.setMargins(dp(10), 0, 0, 0); btnRow.addView(remove, rp)
        c.addView(btnRow)
        setContentView(root)
    }

    // ---------- ADD / EDIT EMPLOYEE ----------
    private fun employeeFormScreen() {
        val existing = employees.firstOrNull { it.id == editingId }
        val (root, c) = screenRoot(false)
        c.addView(backHeader(if (existing == null) tr("Muse Account thapa", "Add Muse Account") else tr("Employee milau", "Edit Employee"), "accounts"))
        c.addView(tv(if (existing == null)
            tr("Kasari add garne:\n" +
                "1) Employee ko name ra role halne (tala)\n" +
                "2) \"Thapa + Login gara\" button thichne\n" +
                "3) Muse login page khulchha — afno real Muse account login garne\n" +
                "4) Login sakepachi \"Login bhayo\" thichne\n\n" +
                "Harek account ko afnai separate session slot ma save hunchha (max 10). " +
                "GoMuse le password kahile dekhdaina, store pani gardaina.",
                "How to add:\n" +
                "1) Enter the employee name and role (below)\n" +
                "2) Tap the \"Add + Log in\" button\n" +
                "3) The Muse login page opens — log in with your real Muse account\n" +
                "4) After login, tap \"Logged in\"\n\n" +
                "Each account is saved in its own separate session slot (max 10). " +
                "GoMuse never sees or stores your password.")
            else tr("Employee ko name/role/skill/colour update gara. Login session slot mai rahanchha.",
                "Update the employee name/role/skill/colour. The login session stays in the slot."),
            14.5f, sub()).apply { layoutParams = lp(-1, -2, 0, 12) })
        fun field(label: String, hint: String, value: String): EditText {
            c.addView(tv(label, 15f, fg(), bold = true).apply { layoutParams = lp(-1, -2, 0, 18) })
            val f = EditText(this); f.hint = hint; f.setText(value); f.textSize = 15.5f
            f.setTextColor(fg()); f.setHintTextColor(sub())
            f.background = rounded(card(), 24); f.setPadding(dp(18), dp(14), dp(18), dp(14))
            f.layoutParams = lp(-1, -2, 0, 8); c.addView(f); return f
        }
        val nameF = field(tr("Employee ko name", "Employee name"), tr("Employee ko name lekha", "Write the employee name"), existing?.name ?: "")
        val roleF = field(tr("Role / Jimmebari", "Role / Responsibility"), tr("Employee ko role lekha — jastai Research", "Write the employee role — e.g. Research"), existing?.role ?: "")
        val skillF = field(tr("Skill / Instruction", "Skill / Instruction"), tr("Yo employee le sadhai ke garnu parchha?", "What should this employee always do?"), existing?.skill ?: "")
        c.addView(tv(tr("Avatar ko rang", "Avatar colour"), 15f, fg(), bold = true).apply { layoutParams = lp(-1, -2, 0, 18) })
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
        formLevel = existing?.level ?: "Staff"
        c.addView(tv(tr("Level — Boss / Manager / Staff", "Level — Boss / Manager / Staff"),
            15f, fg(), bold = true).apply { layoutParams = lp(-1, -2, 0, 18) })
        val levelRow = LinearLayout(this); levelRow.orientation = LinearLayout.HORIZONTAL
        levelRow.layoutParams = lp(-1, -2, 0, 10)
        val levelChips = mutableListOf<Pair<String, TextView>>()
        listOf("Boss", "Manager", "Staff").forEach { lvl ->
            val chip = tv(lvl, 15f, if (formLevel == lvl) Color.WHITE else fg(), bold = true)
            chip.gravity = Gravity.CENTER
            chip.background = rounded(if (formLevel == lvl) primary() else pill(), 24)
            chip.setPadding(dp(10), dp(12), dp(10), dp(12)); chip.isClickable = true
            chip.setOnClickListener {
                formLevel = lvl
                levelChips.forEach { (l2, c2) ->
                    c2.setTextColor(if (formLevel == l2) Color.WHITE else fg())
                    c2.background = rounded(if (formLevel == l2) primary() else pill(), 24)
                }
            }
            levelChips.add(lvl to chip)
            val chipLp = weightLp(1f)
            if (lvl != "Boss") chipLp.setMargins(dp(8), 0, 0, 0)
            levelRow.addView(chip, chipLp)
        }
        c.addView(levelRow)
        val saveBtn = tv(if (existing == null) tr("Thapa + Login gara", "Add + Log in") else tr("Change save gara", "Save Changes"), 16.5f, Color.WHITE, bold = true)
        saveBtn.gravity = Gravity.CENTER; saveBtn.background = rounded(primary(), 28)
        saveBtn.setPadding(dp(16), dp(15), dp(16), dp(15)); saveBtn.layoutParams = lp(-1, -2, 0, 24)
        saveBtn.isClickable = true
        saveBtn.setOnClickListener {
            val name = nameF.text.toString().trim()
            val role = roleF.text.toString().trim()
            val skill = skillF.text.toString().trim()
            if (name.isEmpty() || role.isEmpty()) { toast(tr("Name ra role chahinchha", "Name and role are required")); return@setOnClickListener }
            if (existing == null) {
                val slot = freeSlot()
                if (slot == 0) { toast(tr("10 wota account slot full bhayo — euta hataune gara", "All 10 account slots are full — remove one")); return@setOnClickListener }
                val e = Employee(System.currentTimeMillis(), name, role,
                    skill.ifBlank { tr("$role ma team lai sahayog gara.", "Help the team with $role.") }, formColor, "Ready", now(), "No report yet",
                    slotIndex = slot, loginState = "opened", level = formLevel)
                employees.add(e); selectedId = e.id; save(sync = true)
                toastShort(tr("$name slot $slot ma add bhayo — aba login gara", "$name added in slot $slot — now log in"))
                show("accounts", push = false)
                openSlot(e)
            } else {
                existing.name = name; existing.role = role
                existing.skill = skill.ifBlank { existing.skill }; existing.color = formColor
                existing.level = formLevel
                save(); toast(tr("$name update bhayo", "$name updated")); selectedId = existing.id; show("employee", push = false)
            }
        }
        c.addView(saveBtn)
        setContentView(root)
    }

    // ---------- SESSIONS / SETTINGS / FEATURES ----------
    private fun sessionsScreen() {
        val (root, c) = screenRoot(true)
        c.addView(headerRow(t("sessions"), tr("TIMRA ROOM RA BROADCAST", "YOUR ROOMS AND BROADCASTS")))
        if (employees.isEmpty() && tasks.isEmpty()) {
            c.addView(infoCard(tr("Ahile session chhaina", "No sessions yet"),
                tr("Kunai Muse account add bhako chhaina, kunai task pani chhaina. " +
                    "Pahilo account add gara — session haru yaha dekhinchhan.",
                    "No Muse account added yet and no tasks. " +
                    "Add your first account — sessions will appear here.")))
            c.addView(addAccountButton(14))
        }
        val rows = listOf(
            Triple("Muse Talk", tr("${rooms.size} group/chat · ${roomMsgs.size} message · group sahakarya",
                "${rooms.size} groups/chats · ${roomMsgs.size} messages · group collaboration"), "museTalk"),
            Triple("Agent Talk", tr("Muse · Gemini · ChatGPT · Claude · ${agentMsgs.size} message",
                "Muse · Gemini · ChatGPT · Claude · ${agentMsgs.size} messages"), "agentTalk"),
            Triple(t("broadcast"), tr("Chhaneka employee lai euta instruction, euta jamma report",
                "One instruction to selected employees, one collected report"), "broadcast"),
            Triple(officeName, tr("${employees.size} staff · staff thichera slot khola",
                "${employees.size} staff · tap a staff member to open their slot"), "office"))
        rows.forEach { (title, body, scr) ->
            val cardL = col(tv(title, 19f, fg(), bold = true),
                tv(body, 14f, sub()).apply { layoutParams = lp(-1, -2, 0, 5) })
            cardL.background = rounded(card(), 26); cardL.setPadding(dp(18), dp(16), dp(18), dp(16))
            cardL.layoutParams = lp(-1, -2, 0, 14); cardL.isClickable = true
            cardL.setOnClickListener { show(scr) }
            c.addView(cardL)
        }
        if (tasks.isNotEmpty()) {
            c.addView(tv(t("recentTasks"), 18f, fg(), bold = true).apply { layoutParams = lp(-1, -2, 0, 20) })
            tasks.reversed().take(6).forEach { t ->
                c.addView(infoCard("${empName(t.employeeId)} — ${t.title}", "Status: ${statusLabel(t.status)}" +
                    if (t.result.isBlank()) "" else "\n${t.result}"))
            }
        }
        setContentView(root)
    }
    private fun settingsScreen() {
        val (root, c) = screenRoot(true)
        c.addView(headerRow(t("settings"), tr("GOMUSE v${currentVersion()} — MULTI-LOGIN SLOT", "GOMUSE v${currentVersion()} — MULTI-LOGIN SLOTS")))
        // Theme picker: 3 options — Gadha / Halka / Minimal Seto.
        val themeCard = LinearLayout(this); themeCard.orientation = LinearLayout.VERTICAL
        themeCard.background = rounded(card(), 26)
        themeCard.setPadding(dp(18), dp(16), dp(18), dp(16))
        themeCard.layoutParams = lp(-1, -2, 0, 18)
        themeCard.addView(tv(t("themePick"), 17f, fg(), bold = true))
        themeCard.addView(tv(tr("Ahile: ${themeName()}", "Current: ${themeName()}"), 13.5f, sub())
            .apply { layoutParams = lp(-1, -2, 0, 4) })
        val themeChips = LinearLayout(this); themeChips.orientation = LinearLayout.HORIZONTAL
        themeChips.layoutParams = lp(-1, -2, 0, 12)
        listOf("Gadha", "Halka", "Minimal Seto").forEachIndexed { i, label ->
            val chip = tv(label, 14.5f,
                if (themeMode == i) Color.WHITE else fg(), bold = true)
            chip.gravity = Gravity.CENTER; chip.maxLines = 1
            chip.background = rounded(if (themeMode == i) primary() else pill(), 24,
                if (minimal && themeMode != i) Color.argb(60, 0, 0, 0) else 0)
            chip.setPadding(dp(8), dp(12), dp(8), dp(12)); chip.isClickable = true
            chip.setOnClickListener { themeMode = i; save(); show("settings")
                toast(themeName()) }
            val chipLp = weightLp(1f)
            if (i > 0) chipLp.setMargins(dp(8), 0, 0, 0)
            themeChips.addView(chip, chipLp)
        }
        themeCard.addView(themeChips)
        c.addView(themeCard)
        // Office ko name (editable, default GoMuse, max 30 akshar).
        val nameCard = LinearLayout(this); nameCard.orientation = LinearLayout.VERTICAL
        nameCard.background = rounded(card(), 26)
        nameCard.setPadding(dp(18), dp(16), dp(18), dp(16))
        nameCard.layoutParams = lp(-1, -2, 0, 14)
        nameCard.addView(tv(t("officeName"), 17f, fg(), bold = true))
        nameCard.addView(tv(tr("Home ra GoMuse Office ma yahi name dekhchha. " +
                "Khali chhodyo bhane GoMuse Office nai baschha.",
                "This name is shown on Home and in GoMuse Office. " +
                "Leave it empty to keep GoMuse Office."), 13.5f, sub())
            .apply { layoutParams = lp(-1, -2, 0, 4) })
        val nameInput = EditText(this); nameInput.setText(officeName)
        nameInput.hint = tr("Office ko name lekha", "Write the office name"); nameInput.textSize = 16f
        nameInput.setTextColor(fg()); nameInput.setHintTextColor(sub())
        nameInput.background = rounded(pill(), 24,
            if (minimal) Color.argb(60, 0, 0, 0) else 0)
        nameInput.setPadding(dp(16), dp(13), dp(16), dp(13))
        nameInput.maxLines = 1
        nameInput.filters = arrayOf(android.text.InputFilter.LengthFilter(30))
        nameInput.layoutParams = lp(-1, -2, 0, 12)
        nameCard.addView(nameInput)
        val nameSave = tv(t("save"), 15.5f, Color.WHITE, bold = true)
        nameSave.gravity = Gravity.CENTER; nameSave.background = rounded(primary(), 24)
        nameSave.setPadding(dp(14), dp(13), dp(14), dp(13))
        nameSave.layoutParams = lp(-1, -2, 0, 10); nameSave.isClickable = true
        nameSave.setOnClickListener {
            officeName = nameInput.text.toString().trim().take(30).ifBlank { "GoMuse Office" }
            save(); show("settings"); toast(tr("Office ko name: $officeName", "Office name: $officeName"))
        }
        nameCard.addView(nameSave)
        c.addView(nameCard)
        // Bhasha / Language: Roman Nepali (default) / English.
        val langCard = LinearLayout(this); langCard.orientation = LinearLayout.VERTICAL
        langCard.background = rounded(card(), 26)
        langCard.setPadding(dp(18), dp(16), dp(18), dp(16))
        langCard.layoutParams = lp(-1, -2, 0, 14)
        langCard.addView(tv(t("language"), 17f, fg(), bold = true))
        langCard.addView(tv(tr("Sabai thau ko text yahi bhasha ma dekhchha.",
            "All app text is shown in this language."), 13.5f, sub())
            .apply { layoutParams = lp(-1, -2, 0, 4) })
        val langChips = LinearLayout(this); langChips.orientation = LinearLayout.HORIZONTAL
        langChips.layoutParams = lp(-1, -2, 0, 12)
        listOf("Roman Nepali", "English").forEachIndexed { i, label ->
            val chip = tv(label, 14.5f, if (langMode == i) Color.WHITE else fg(), bold = true)
            chip.gravity = Gravity.CENTER; chip.maxLines = 1
            chip.background = rounded(if (langMode == i) primary() else pill(), 24,
                if (minimal && langMode != i) Color.argb(60, 0, 0, 0) else 0)
            chip.setPadding(dp(8), dp(12), dp(8), dp(12)); chip.isClickable = true
            chip.setOnClickListener { langMode = i; Lang.mode = i; save(); show("settings")
                toast(if (i == 0) "Bhasha: Roman Nepali" else "Language: English") }
            val chipLp = weightLp(1f)
            if (i > 0) chipLp.setMargins(dp(8), 0, 0, 0)
            langChips.addView(chip, chipLp)
        }
        langCard.addView(langChips)
        c.addView(langCard)
        c.addView(infoCard(t("fullScreen"),
            tr("App full screen ma chhalchha — mathi/tala bata swipe garda bar dekhchha, " +
                "ani afai lukchha. Home, Office, Monitor, Sessions, Settings, Muse Talk, " +
                "Agent Talk ra login page sabai purai screen ma khulchha.",
                "The app runs full screen — swipe from the top/bottom edge to briefly show the bars, " +
                "then they hide again. Home, Office, Monitor, Sessions, Settings, Muse Talk, " +
                "Agent Talk and the login page all use the complete screen.")))
        c.addView(infoCard(tr("Smoothness / 120fps", "Smoothness / 120fps"),
            tr("App display le dine sabaibhanda mathi refresh rate ma chhalchha — " +
                "120Hz phone ma 120fps samma. Pixel Office animation, scroll ra " +
                "screen transition smooth banaieko chha.",
                "The app runs at the highest refresh rate your display offers — " +
                "up to 120fps on a 120Hz phone. Pixel Office animation, scrolling " +
                "and screen transitions are smoothed.")))
        val realSlots = employees
        c.addView(infoCard(tr("Muse account slot haru", "Muse account slots"),
            tr("${realSlots.size} madhye ${realSlots.count { it.loginState == "logged" }} account logged in · " +
                "${warmSlots.size} warm tab yo session ma · max 10 slot.\n",
                "${realSlots.count { it.loginState == "logged" }} of ${realSlots.size} accounts logged in · " +
                "${warmSlots.size} warm tabs this session · max 10 slots.\n") +
            realSlots.joinToString("\n") { "• Slot ${it.slotIndex} ${it.name} — ${it.loginState}" }
                .ifBlank { tr("Kunai real account add bhako chhaina.", "No real account added yet.") }))
        // App Update (GitHub in-app updater)
        val updateCard = LinearLayout(this); updateCard.orientation = LinearLayout.VERTICAL
        updateCard.background = rounded(card(), 26)
        updateCard.setPadding(dp(18), dp(16), dp(18), dp(16))
        updateCard.layoutParams = lp(-1, -2, 0, 14)
        updateCard.addView(tv(t("appUpdate"), 18f, fg(), bold = true))
        val lastCheck = prefs().getString("updateLastCheck", "") ?: ""
        updateCard.addView(tv(tr("Ahile ko version: v${currentVersion()}\n" +
                "Auto-check: harek app kholda GitHub (arybishal/GoMuse) ma naya " +
                "release check hunchha. Update bhaye card aauchha — \"Update gara\" thiche " +
                "download + install yahi bata hunchha.\n" +
                if (lastCheck.isBlank()) "Pachhillo check: ahile samma chhaina"
                else "Pachhillo check: $lastCheck",
                "Current version: v${currentVersion()}\n" +
                "Auto-check: every app open checks GitHub (arybishal/GoMuse) for a new " +
                "release. If there is an update, a card appears — tap \"Update now\" to " +
                "download + install from here.\n" +
                if (lastCheck.isBlank()) "Last checked: not yet"
                else "Last checked: $lastCheck"),
            13.5f, sub()).apply { layoutParams = lp(-1, -2, 0, 6) })
        val checkBtn = tv(t("checkUpdate"), 15.5f, Color.WHITE, bold = true)
        checkBtn.gravity = Gravity.CENTER; checkBtn.background = rounded(primary(), 26)
        checkBtn.setPadding(dp(14), dp(13), dp(14), dp(13))
        checkBtn.layoutParams = lp(-1, -2, 0, 14); checkBtn.isClickable = true
        checkBtn.setOnClickListener { checkForUpdate(manual = true) }
        updateCard.addView(checkBtn)
        val pending = pendingInstallFile
        if (pending != null && pending.exists()) {
            val installBtn = tv(tr("Download bhako update install gara", "Install the downloaded update"), 15f, fg(), bold = true)
            installBtn.gravity = Gravity.CENTER; installBtn.background = rounded(pill(), 26)
            installBtn.setPadding(dp(14), dp(12), dp(14), dp(12))
            installBtn.layoutParams = lp(-1, -2, 0, 10); installBtn.isClickable = true
            installBtn.setOnClickListener { installOrRequestPermission(pending) }
            updateCard.addView(installBtn)
        }
        c.addView(updateCard)
        c.addView(infoCard(tr("GoMuse bare", "About GoMuse"),
            tr("Ek workspace. Dherai AI sahayogi. Sangai kaam.\n\n" +
                "v${currentVersion()}: harek Muse account afnai isolated slot session ma login hunchha " +
                "(separate process + WebView profile). Timi afai Muse ko page ma login garchhau; " +
                "GoMuse le password dekhdaina/store gardaina, page content padhdaina, afai message " +
                "pathaudaina — task copy garera timi send garchhau, report farkauchhau. " +
                "Yo manual-send bato timro account safe rakhna ho (Muse terms le automated " +
                "data collection rokchha). App ma kunai demo data chhaina — fresh install khali " +
                "office bata suru hunchha, staff timra afnai logged-in account haru matra hun.",
                "One workspace. Multiple AI assistants. Collaborative work.\n\n" +
                "v${currentVersion()}: each Muse account logs in in its own isolated slot session " +
                "(separate process + WebView profile). You log in yourself on Muse's page; " +
                "GoMuse never sees/stores your password, never reads page content, never sends " +
                "messages itself — you copy the task, send it, and bring the report back. " +
                "This manual-send route keeps your account safe (Muse terms prohibit automated " +
                "data collection). The app has no demo data — a fresh install starts with an empty " +
                "office, and staff are only your own logged-in accounts.")))
        val recoverCard = LinearLayout(this); recoverCard.orientation = LinearLayout.VERTICAL
        recoverCard.background = rounded(card(), 26)
        recoverCard.setPadding(dp(18), dp(16), dp(18), dp(16))
        recoverCard.layoutParams = lp(-1, -2, 0, 14)
        recoverCard.addView(tv(tr("Staff data suraksha", "Staff data safety"), 17f, fg(), bold = true))
        recoverCard.addView(tv(tr("Ahile ${employees.size} staff chha. Staff dekhiyena bhane " +
                "backup ra login slot scan garera farkauna milchha — login session " +
                "slot mai baschha, data kahile khali le overwrite hudaina.",
                "${employees.size} staff now. If staff ever go missing, recover them " +
                "from backup and login-slot scan — sessions stay in their slots, " +
                "and data is never overwritten by an empty list."), 13.5f, sub())
            .apply { layoutParams = lp(-1, -2, 0, 4) })
        val recoverBtn2 = tv(tr("Staff data farkau", "Recover staff data"),
            15.5f, Color.WHITE, bold = true)
        recoverBtn2.gravity = Gravity.CENTER
        recoverBtn2.background = rounded(primary(), 24)
        recoverBtn2.setPadding(dp(14), dp(13), dp(14), dp(13))
        recoverBtn2.layoutParams = lp(-1, -2, 0, 12); recoverBtn2.isClickable = true
        recoverBtn2.setOnClickListener { recoverStaff() }
        recoverCard.addView(recoverBtn2)
        c.addView(recoverCard)
        val reset = tv(tr("App data reset gara (login session rahanchhan)", "Reset app data (login sessions stay)"), 15.5f, Color.WHITE, bold = true)
        reset.gravity = Gravity.CENTER; reset.background = rounded(Color.rgb(190, 60, 70), 26)
        reset.setPadding(dp(14), dp(14), dp(14), dp(14)); reset.layoutParams = lp(-1, -2, 0, 18)
        reset.isClickable = true
        reset.setOnClickListener {
            AlertDialog.Builder(this).setTitle(tr("App data reset garne?", "Reset app data?"))
                .setMessage(tr("Employee, task ra stats clear bhayera app khali office ma farkanchha. " +
                        "Theme, bhasha ra office name rahanchha. Slot login session clear hudainan — harek slot bata Logout gara.",
                    "Employees, tasks and stats are cleared and the app returns to an empty office. " +
                        "Theme, language and office name stay. Slot login sessions are not cleared — log out from each slot."))
                .setPositiveButton(tr("Reset gara", "Reset")) { _, _ ->
                    val keepTheme = themeMode; val keepLang = langMode; val keepOffice = officeName
                    prefs().edit().clear().apply(); employees.clear(); tasks.clear()
                    rooms.clear(); roomMsgs.clear(); employeesDamaged = false
                    try { File(filesDir, "employees_backup.json").delete() } catch (_: Exception) {}
                    themeMode = keepTheme; langMode = keepLang; Lang.mode = keepLang
                    officeName = keepOffice; allowEmptyStaffSave = true; save(sync = true)
                    allowEmptyStaffSave = false
                    museMsgs.clear(); agentMsgs.clear(); warmSlots.clear()
                    totalOpens = 0; opensByDay.clear(); navStack.clear(); load(); show("accounts", push = false)
                    toast(tr("App data reset bhayo — khali office", "App data reset — empty office"))
                }.setNegativeButton(t("cancel"), null).show()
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
            if (manual) toast(tr("Update check chaliraheko chha…", "Update check already running…"))
            return
        }
        updateCheckInFlight = true
        if (manual) toast(tr("Update check gardai chhu…", "Checking for updates…"))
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
                        toast(tr("GoMuse up to date chha (v${currentVersion()})", "GoMuse is up to date (v${currentVersion()})"))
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
        box.addView(tv(tr("Update aayo v${info.version}", "Update available v${info.version}"), 21f, fg(), bold = true, serif = true))
        box.addView(tv(tr("Ahile v${currentVersion()} chha. Naya version ma ke chha:",
                "You have v${currentVersion()}. What is new:"),
            13.5f, sub()).apply { layoutParams = lp(-1, -2, 0, 6) })
        // Feature text scrolls inside a capped area so Update/Pachi
        // buttons are ALWAYS visible at the card bottom (v0.3.3 bug:
        // long notes pushed the buttons off-screen).
        val notesScroll = ScrollView(this)
        notesScroll.isVerticalScrollBarEnabled = true
        notesScroll.addView(tv(info.notes, 14.5f, fg()))
        val notesH = minOf(300, 30 + (info.notes.length / 36) * 22)
        notesScroll.layoutParams = lp(-1, notesH, 0, 12)
        box.addView(notesScroll)
        val progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        progress.max = 100; progress.visibility = View.GONE
        progress.layoutParams = lp(-1, -2, 0, 16); box.addView(progress)
        val status = tv("", 13.5f, sub()).apply { layoutParams = lp(-1, -2, 0, 8) }
        box.addView(status)
        val btnRow = LinearLayout(this); btnRow.orientation = LinearLayout.HORIZONTAL
        btnRow.layoutParams = lp(-1, -2, 0, 18)
        val laterBtn = tv(t("later"), 15.5f, fg(), bold = true)
        laterBtn.gravity = Gravity.CENTER; laterBtn.background = rounded(pill(), 26)
        laterBtn.setPadding(dp(14), dp(14), dp(14), dp(14)); laterBtn.isClickable = true
        val updateBtn = tv(t("updateNow"), 15.5f, Color.WHITE, bold = true)
        updateBtn.gravity = Gravity.CENTER; updateBtn.background = rounded(primary(), 26)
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
            status.text = tr("Download hudai chha… 0%", "Downloading… 0%")
            val dest = File(File(cacheDir, "updates"), "GoMuse-v${info.version}.apk")
            Thread {
                val error = UpdateChecker.download(info, dest) { pct ->
                    handler.post {
                        if (pct >= 0) {
                            progress.progress = pct
                            status.text = tr("Download hudai chha… $pct%", "Downloading… $pct%")
                        } else status.text = tr("Download hudai chha…", "Downloading…")
                    }
                }
                handler.post {
                    if (!alive) return@post
                    if (error != null) {
                        status.text = error
                        progress.visibility = View.GONE
                        updateBtn.text = t("retry")
                        updateBtn.isClickable = true; laterBtn.isClickable = true
                    } else {
                        status.text = tr("Download sakiyo — install khulchha", "Download complete — opening installer")
                        dialog.dismiss()
                        installOrRequestPermission(dest)
                    }
                }
            }.start()
        }
        dialog.show()
        try {
            val w = (resources.displayMetrics.widthPixels * 0.92).toInt()
            dialog.window?.setLayout(w, ViewGroup.LayoutParams.WRAP_CONTENT)
        } catch (_: Throwable) {}
    }

    private fun installOrRequestPermission(file: File) {
        pendingInstallFile = file
        if (Build.VERSION.SDK_INT >= 26 && !packageManager.canRequestPackageInstalls()) {
            AlertDialog.Builder(this)
                .setTitle(tr("Install permission chahinchha", "Install permission needed"))
                .setMessage(tr("Update install garna Android le GoMuse lai " +
                        "\"Install unknown apps\" permission magchha. Settings khulchha — " +
                        "GoMuse lai allow gara, ani farke pachi install afai agadi badhchha.",
                    "To install the update, Android needs GoMuse to have the " +
                        "\"Install unknown apps\" permission. Settings will open — " +
                        "allow GoMuse, and the install continues when you return."))
                .setPositiveButton(tr("Settings khola", "Open Settings")) { _, _ ->
                    awaitingInstallPermission = true
                    try {
                        startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:$packageName")))
                    } catch (_: Exception) {
                        awaitingInstallPermission = false
                        toast(tr("Settings khulena — phone Settings → Apps → GoMuse → Install unknown apps allow gara", "Settings did not open — phone Settings → Apps → GoMuse → allow Install unknown apps"))
                    }
                }
                .setNegativeButton(t("later"), null).show()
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
            toast(tr("Install khulena — Settings → App Update bata feri try gara (${e.javaClass.simpleName})", "Installer did not open — try again from Settings → App Update (${e.javaClass.simpleName})"))
        }
    }

    private fun featuresScreen() {
        val (root, c) = screenRoot(false)
        c.addView(backHeader(t("features"), "accounts"))
        val feats = listOf(
            Triple(tr("Muse Account thapa", "Add Muse Accounts"),
                tr("Real Muse account login gara — harek account afnai separate session slot ma employee banchha (max 10).",
                    "Log in real Muse accounts — each account becomes an employee in its own separate session slot (max 10)."), "addEmployee"),
            Triple("Muse Talk",
                tr("Group chat ra 1-to-1 chat — account haru ek-arka ko jawaf padhera bolchhan (relay).",
                    "Group chat and 1-to-1 chat — accounts read each other's replies and respond (relay)."), "museTalk"),
            Triple("Agent Talk",
                tr("Muse, Gemini, ChatGPT ra Claude eutai room ma, responsibility anusar baadiyeko.",
                    "Muse, Gemini, ChatGPT and Claude in one room, divided by responsibility."), "agentTalk"),
            Triple(t("broadcast"),
                tr("Chhaneka employee lai euta instruction, jawaf haru euta report ma jamma.",
                    "One instruction to selected employees, replies collected into one report."), "broadcast"),
            Triple(tr("Pixel Office", "Pixel Office"),
                tr("Pixel floor plan ma staff worker haru hidchhan — worker thichera slot khola, " +
                    "office ko name rename garna milchha.",
                    "Staff walk as pixel workers on the floor plan — tap a worker to open their slot, " +
                    "and the office name can be renamed."), "office"),
            Triple(t("monitor"),
                tr("Session summary, activity ra Sabai Slot ko Progress report.",
                    "Session summary, activity and All Slots Progress reports."), "monitor"))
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
        c.addView(tv(tr("Note: real Muse slot ma timi afai login/send garchhau (account safety). " +
                "Agent Talk ko jawaf simulated hun jaba samma API key connect hudainan.",
                "Note: in real Muse slots you log in/send yourself (account safety). " +
                "Agent Talk replies are simulated until API keys connect."),
            12.5f, sub()).apply { layoutParams = lp(-1, -2, 4, 14) })
        setContentView(root)
    }
}

/** Professional vector-style bottom-nav icon (Canvas path draw, eutai
 *  stroke weight/size, theme-aware colour passed in). v0.4.2. */
class NavIconView(context: Context, private val kind: String,
                  private val color: Int) : View(context) {
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.STROKE
        strokeCap = android.graphics.Paint.Cap.ROUND
        strokeJoin = android.graphics.Paint.Join.ROUND
    }
    private val fill = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.FILL
    }
    override fun onDraw(canvas: android.graphics.Canvas) {
        super.onDraw(canvas)
        val d = resources.displayMetrics.density
        val w = width.toFloat(); val h = height.toFloat()
        val u = minOf(w, h) / 24f          // 24-unit grid
        val ox = (w - 24 * u) / 2; val oy = (h - 24 * u) / 2
        fun x(v: Float) = ox + v * u
        fun y(v: Float) = oy + v * u
        paint.color = color; paint.strokeWidth = 2f * u
        fill.color = color
        val path = android.graphics.Path()
        when (kind) {
            "accounts" -> {  // team: two people
                canvas.drawCircle(x(9f), y(8f), 3.4f * u, paint)
                path.moveTo(x(3.5f), y(20f)); path.cubicTo(x(3.5f), y(15.5f), x(6f), y(14f), x(9f), y(14f))
                path.cubicTo(x(12f), y(14f), x(14.5f), y(15.5f), x(14.5f), y(20f))
                canvas.drawPath(path, paint)
                canvas.drawCircle(x(16.8f), y(9f), 2.7f * u, paint)
                path.reset(); path.moveTo(x(16.2f), y(14.4f))
                path.cubicTo(x(18.8f), y(14.8f), x(20.5f), y(16.6f), x(20.5f), y(20f))
                canvas.drawPath(path, paint)
            }
            "office" -> {  // building
                canvas.drawRoundRect(x(5f), y(4f), x(19f), y(20.5f), 1.6f * u, 1.6f * u, paint)
                path.moveTo(x(9.5f), y(20.5f)); path.lineTo(x(9.5f), y(15.5f))
                path.lineTo(x(14.5f), y(15.5f)); path.lineTo(x(14.5f), y(20.5f))
                canvas.drawPath(path, paint)
                listOf(8.6f to 8f, 12f to 8f, 15.4f to 8f, 8.6f to 11.6f, 15.4f to 11.6f)
                    .forEach { (wx, wy) -> canvas.drawCircle(x(wx), y(wy), 0.95f * u, fill) }
            }
            "monitor" -> {  // pulse / chart
                path.moveTo(x(3f), y(12f)); path.lineTo(x(8f), y(12f))
                path.lineTo(x(10.5f), y(6.5f)); path.lineTo(x(13.5f), y(17.5f))
                path.lineTo(x(16f), y(12f)); path.lineTo(x(21f), y(12f))
                canvas.drawPath(path, paint)
            }
            "sessions" -> {  // chat bubbles / layers
                canvas.drawRoundRect(x(3.5f), y(5f), x(16.5f), y(15f), 3f * u, 3f * u, paint)
                path.moveTo(x(7f), y(15f)); path.lineTo(x(7f), y(19.5f)); path.lineTo(x(11f), y(15f))
                canvas.drawPath(path, paint)
                path.reset(); path.moveTo(x(17.5f), y(9.5f))
                path.cubicTo(x(20f), y(10.2f), x(20.5f), y(12f), x(20.5f), y(14f))
                path.cubicTo(x(20.5f), y(17.5f), x(18f), y(19.5f), x(14.5f), y(19.5f))
                canvas.drawPath(path, paint)
                listOf(7.2f, 10f, 12.8f).forEach { dx ->
                    canvas.drawCircle(x(dx), y(10f), 1f * u, fill) }
            }
            else -> {  // settings gear
                canvas.drawCircle(x(12f), y(12f), 3.2f * u, paint)
                for (a in 0 until 8) {
                    val ang = a * Math.PI / 4
                    val c = kotlin.math.cos(ang).toFloat(); val sn = kotlin.math.sin(ang).toFloat()
                    canvas.drawLine(x(12f + c * 5.6f), y(12f + sn * 5.6f),
                        x(12f + c * 8.2f), y(12f + sn * 8.2f), paint)
                }
            }
        }
    }
}
