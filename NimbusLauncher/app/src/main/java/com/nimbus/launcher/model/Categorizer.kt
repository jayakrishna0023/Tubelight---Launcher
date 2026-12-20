package com.nimbus.launcher.model

import android.content.pm.ApplicationInfo

/** Groups apps into App Library categories (Play Store category first, then name heuristics tuned for India). */
object Categorizer {
    const val SOCIAL = "Social"
    const val PAYMENTS = "Payments"
    const val PRODUCTIVITY = "Productivity & Finance"
    const val UTILITIES = "Utilities"
    const val ENTERTAINMENT = "Entertainment"
    const val CREATIVITY = "Creativity"
    const val INFO = "Information & Reading"
    const val SHOPPING = "Shopping"
    const val FOOD = "Food & Groceries"
    const val TRAVEL = "Travel"
    const val HEALTH = "Health & Fitness"
    const val EDUCATION = "Education"
    const val GAMES = "Games"
    const val OTHER = "Other"

    val order = listOf(SOCIAL, PAYMENTS, FOOD, UTILITIES, PRODUCTIVITY, ENTERTAINMENT, CREATIVITY, SHOPPING, TRAVEL, INFO, HEALTH, EDUCATION, GAMES, OTHER)

    private val rules: List<Pair<String, List<String>>> = listOf(
        GAMES to listOf("game", "bgmi", "pubg", "freefire", "free fire", "candy", "clash", "ludo", "chess", "subway", "temple run", "minecraft", "roblox", "carrom", "8ball", "asphalt", "callofduty", "codm"),
        SOCIAL to listOf("whatsapp", "telegram", "instagram", "facebook", "twitter", "x.android", "snapchat", "messenger", "discord", "signal", "linkedin", "reddit", "threads", "sharechat", "moj", "josh", "truecaller", "dialer", "contacts", "messaging", "mms", "sms", "phone", "skype", "meet", "zoom", "teams", "pinterest", "tumblr", "quora"),
        PRODUCTIVITY to listOf("pay", "upi", "bank", "wallet", "finance", "money", "paytm", "phonepe", "gpay", "bhim", "stock", "zerodha", "kite", "groww", "upstox", "trade", "invest", "sbi", "hdfc", "icici", "axis", "kotak", "cred", "office", "word", "excel", "powerpoint", "docs", "sheets", "slides", "drive", "notion", "evernote", "keep", "onenote", "todo", "tasks", "calendar", "mail", "gmail", "outlook", "pdf", "scanner", "adobe", "dropbox", "slack", "asana", "trello"),
        SHOPPING to listOf("shop", "amazon", "flipkart", "myntra", "meesho", "ajio", "nykaa", "zomato", "swiggy", "food", "blinkit", "zepto", "bigbasket", "instamart", "dunzo", "jiomart", "tatacliq", "snapdeal", "dominos", "pizza", "mcdonald", "kfc", "ebay", "lenskart", "firstcry", "purplle"),
        ENTERTAINMENT to listOf("music", "spotify", "video", "netflix", "primevideo", "prime video", "hotstar", "jiocinema", "jio cinema", "youtube", "mxplayer", "mx player", "player", "wynk", "gaana", "jiosaavn", "saavn", "movie", "zee5", "sonyliv", "sony liv", "voot", "audible", "podcast", "radio", "fm", "twitch", "tv"),
        CREATIVITY to listOf("camera", "photo", "gallery", "editor", "snapseed", "lightroom", "picsart", "canva", "capcut", "inshot", "vsco", "remini", "studio", "draw", "sketch", "paint", "video editor", "kinemaster", "screen recorder"),
        TRAVEL to listOf("map", "uber", "ola", "rapido", "irctc", "rail", "travel", "makemytrip", "goibibo", "redbus", "ixigo", "train", "flight", "airline", "indigo", "airbnb", "booking", "oyo", "trip", "cab", "metro", "fastag", "navigation", "waze"),
        HEALTH to listOf("fit", "health", "step", "run", "noise", "boat", "fitness", "heart", "pharm", "1mg", "netmeds", "practo", "cult", "yoga", "workout", "sleep", "meditation", "calm", "headspace", "strava", "hearing", "watch", "wear", "band"),
        INFO to listOf("news", "read", "book", "kindle", "inshorts", "dailyhunt", "times", "hindu", "express", "magzter", "pocket", "medium", "wikipedia", "weather", "cricbuzz", "espn", "sports"),
        EDUCATION to listOf("edu", "learn", "course", "byju", "unacademy", "duolingo", "classroom", "study", "vedantu", "physics", "khan", "coursera", "udemy", "toppr", "brainly", "dictionary", "translate", "photomath"),
        UTILITIES to listOf("settings", "calculator", "clock", "file", "manager", "cleaner", "vpn", "browser", "chrome", "firefox", "opera", "brave", "edge", "keyboard", "gboard", "launcher", "compass", "recorder", "notes", "security", "torch", "flash", "nimbus", "device care", "care", "store", "market", "assistant", "google", "lens", "authenticator", "backup", "phone manager", "theme", "wallpaper", "tool", "utility", "share", "nearby", "remote", "smart", "home", "find my", "clone", "transfer")
    )

    fun categorize(app: AppInfo): String {
        if (PayApps.isPayment(app.pkg, app.label)) return PAYMENTS
        if (FoodApps.isFood(app.pkg, app.label)) return FOOD
        val pkg = app.pkg.lowercase()
        val label = app.searchLabel
        if (pkg.startsWith("com.coloros.") || pkg.startsWith("com.oplus.") || pkg.startsWith("com.heytap.") ||
            pkg.startsWith("com.realme.") || pkg.startsWith("com.oppo.") || pkg == "com.android.settings"
        ) {
            if (label.contains("camera") || label.contains("photo") || label.contains("gallery")) return CREATIVITY
            if (label.contains("music") || label.contains("video")) return ENTERTAINMENT
            if (label.contains("game")) return GAMES
            if (label.contains("message") || label.contains("phone") || label.contains("contact")) return SOCIAL
            return UTILITIES
        }
        when (app.category) {
            ApplicationInfo.CATEGORY_GAME -> return GAMES
            ApplicationInfo.CATEGORY_SOCIAL -> return SOCIAL
            ApplicationInfo.CATEGORY_AUDIO, ApplicationInfo.CATEGORY_VIDEO -> return ENTERTAINMENT
            ApplicationInfo.CATEGORY_IMAGE -> return CREATIVITY
            ApplicationInfo.CATEGORY_NEWS -> return INFO
            ApplicationInfo.CATEGORY_MAPS -> return TRAVEL
            ApplicationInfo.CATEGORY_PRODUCTIVITY -> return PRODUCTIVITY
            ApplicationInfo.CATEGORY_ACCESSIBILITY -> return UTILITIES
        }
        for ((cat, words) in rules.sortedBy { if (it.first == PRODUCTIVITY) 0 else 1 }) {
            for (w in words) if (label.contains(w) || pkg.contains(w.replace(" ", ""))) return cat
        }
        return if (app.isSystem) UTILITIES else OTHER
    }

    fun folderNameFor(a: AppInfo?, b: AppInfo?): String {
        val ca = a?.let { categorize(it) }
        val cb = b?.let { categorize(it) }
        val c = if (ca == cb) ca else ca ?: cb
        return when (c) {
            null, OTHER -> "Folder"
            PRODUCTIVITY -> "Productivity"
            SHOPPING -> "Shopping"
            INFO -> "Reading"
            HEALTH -> "Health"
            else -> c
        }
    }
}

/** Your own choices of group for apps (hold an app in App Pages), kept as app key -> group name. */
object AppGroups {
    const val PREF = "app_groups"
    const val MAX_NAME = 24

    fun parse(json: String?): Map<String, String> = try {
        val o = org.json.JSONObject(json ?: "{}")
        val out = LinkedHashMap<String, String>()
        for (k in o.keys()) cleanName(o.optString(k, ""))?.let { out[k] = it }
        out
    } catch (e: Exception) { emptyMap() }

    /** [group] null = back to automatic. */
    fun changed(json: String?, key: String, group: String?): String {
        val all = LinkedHashMap(parse(json))
        val name = group?.let { cleanName(it) }
        if (name == null) all.remove(key) else all[key] = name
        val o = org.json.JSONObject()
        for ((k, v) in all) o.put(k, v)
        return o.toString()
    }

    /** One line without control characters, or null when nothing is left. */
    fun cleanName(s: String): String? = s.map { if (it.isISOControl()) ' ' else it }.joinToString("").trim().replace(Regex("\\s+"), " ").take(MAX_NAME).trim().ifEmpty { null }

    /** Names to offer: the built-in groups, then your own in alphabetical order. */
    fun names(overrides: Map<String, String>): List<String> = Categorizer.order + overrides.values.distinct().filter { it !in Categorizer.order }.sortedBy { it.lowercase() }

    /**
     * Sorts [items] into groups. The order never changes by itself: built-in groups in their fixed order, then your own by
     * name, "Other" last; inside a group the items keep the order they came in. Empty groups are left out.
     */
    fun <T> group(items: List<T>, key: (T) -> String, automatic: (T) -> String, overrides: Map<String, String>): LinkedHashMap<String, List<T>> {
        val by = items.groupBy { overrides[key(it)] ?: automatic(it).ifEmpty { Categorizer.OTHER } }
        val out = LinkedHashMap<String, List<T>>()
        val own = by.keys.filter { it !in Categorizer.order }.sortedBy { it.lowercase() }
        for (g in Categorizer.order - Categorizer.OTHER + own + Categorizer.OTHER) by[g]?.let { out[g] = it }
        return out
    }
}
