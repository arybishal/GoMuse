package app.himuse.office

/**
 * GoMuse bhasha (v0.3.3): Roman Nepali DEFAULT, English option.
 * Settings -> "Bhasha / Language" bata chhana; choice prefs ma save
 * hunchha ("langMode": 0 Roman Nepali, 1 English) ra turuntai apply
 * hunchha. Slot login screen le pani yahi mode padhchha (intent extra).
 * Proper nouns (GoMuse, Muse, Slot, employee names) jasto chha testai.
 */
object Lang {
    var mode: Int = 0   // 0 = Roman Nepali (default), 1 = English
    val isEnglish get() = mode == 1

    /** Inline dui-bhasha text: tr("Roman Nepali", "English"). */
    fun tr(roman: String, english: String): String = if (mode == 1) english else roman

    // String table: key -> (Roman Nepali, English)
    private val table: Map<String, Pair<String, String>> = mapOf(
        "accounts" to ("Accounts" to "Accounts"),
        "office" to ("Office" to "Office"),
        "monitor" to ("Monitor" to "Monitor"),
        "sessions" to ("Sessions" to "Sessions"),
        "settings" to ("Settings" to "Settings"),
        "broadcast" to ("Broadcast" to "Broadcast"),
        "features" to ("Features" to "Features"),
        "addAccount" to ("＋  Muse Account thapa" to "＋  Add Muse Account"),
        "officeOpen" to ("Office khola" to "Open Office"),
        "subtitle" to ("TIMRO VIRTUAL AI OFFICE" to "YOUR VIRTUAL AI OFFICE"),
        "cards" to ("card" to "cards"),
        "loggedIn" to ("● Logged in" to "● Logged in"),
        "loginBaki" to ("○ Login baki" to "○ Login pending"),
        "save" to ("Save gara" to "Save"),
        "cancel" to ("Radda gara" to "Cancel"),
        "close" to ("Banda gara" to "Close"),
        "remove" to ("Hataune" to "Remove"),
        "later" to ("Pachi" to "Later"),
        "updateNow" to ("Update gara" to "Update now"),
        "checkUpdate" to ("Update check gara" to "Check for update"),
        "appUpdate" to ("App Update" to "App Update"),
        "themePick" to ("Theme chhana" to "Choose theme"),
        "officeName" to ("Office ko name" to "Office name"),
        "language" to ("Bhasha / Language" to "Language / Bhasha"),
        "fullScreen" to ("Full screen" to "Full screen"),
        "tasks" to ("Task haru" to "Tasks"),
        "recentTasks" to ("Bharkhar ka task" to "Recent tasks"),
        "send" to ("Pathau" to "Send"),
        "copyTask" to ("Task copy gara" to "Copy task"),
        "openSlot" to ("Slot khola" to "Open slot"),
        "markSent" to ("Pathaye bhanera mark gara" to "Mark sent"),
        "pasteReport" to ("Report paste gara" to "Paste report"),
        "saveReport" to ("Report save gara" to "Save report"),
        "guide" to ("Guide" to "Guide"),
        "manage" to ("Manage" to "Manage"),
        "searchSoon" to ("Employee khojne — pachhi aauchha" to "Search employees — coming later"),
        "writeFirst" to ("Pahila kehi lekha" to "Write something first"),
        "emptyOffice" to ("Office khali chha" to "Office is empty"),
        "officeSummary" to ("Office summary" to "Office summary"),
        "sessionSummary" to ("Session summary" to "Session summary"),
        "allSlots" to ("Sabai Slot ko Progress" to "All Slots Progress"),
        "activity7" to ("7 Din ko Session Activity" to "7-Day Session Activity"),
        "profiles" to ("Profile haru" to "Profiles"),
        "sessionData" to ("Session data" to "Session data"),
        "warmTabs" to ("Warm Tab haru" to "Warm Tabs"),
        "totalOpens" to ("Jamma Khuleko" to "Total Opens"),
        "loginBhayo" to ("✓ Login bhayo" to "✓ Logged in"),
        "browser" to ("Browser" to "Browser"),
        "logout" to ("Logout" to "Logout"),
        "back" to ("‹ Pachhadi" to "‹ Back"),
        "reload" to ("⟳ Feri" to "⟳ Reload"),
        "retry" to ("Feri try gara" to "Retry")
    )

    fun t(key: String): String {
        val pair = table[key] ?: return key
        return if (mode == 1) pair.second else pair.first
    }
}

/** Chhoto helper: t("key") table bata, tr(roman, english) inline. */
fun t(key: String): String = Lang.t(key)
fun tr(roman: String, english: String): String = Lang.tr(roman, english)
