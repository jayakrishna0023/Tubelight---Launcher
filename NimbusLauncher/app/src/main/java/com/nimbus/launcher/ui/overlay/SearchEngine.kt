package com.nimbus.launcher.ui.overlay

import android.content.Intent
import android.provider.Settings
import com.nimbus.launcher.model.AppInfo
import com.nimbus.launcher.util.Glyph

/** Spotlight ranking: prefix > word-prefix > initials > substring > subsequence. */
object SearchEngine {
    fun score(app: AppInfo, q: String): Int {
        val label = app.searchLabel
        if (label == q) return 1000
        if (label.startsWith(q)) return 900 - label.length
        val words = label.split(' ', '-', '_', '.', '&').filter { it.isNotEmpty() }
        if (words.any { it.startsWith(q) }) return 700 - label.length
        if (q.length >= 2) {
            val initials = words.joinToString("") { it.take(1) }
            if (initials.startsWith(q)) return 600
        }
        if (label.contains(q)) return 500 - label.indexOf(q)
        if (q.length >= 3 && app.pkg.lowercase().contains(q)) return 300
        if (q.length >= 2 && isSubsequence(q, label)) return 200 - label.length
        return 0
    }

    private fun isSubsequence(q: String, s: String): Boolean {
        var i = 0
        for (ch in s) { if (i < q.length && ch == q[i]) i++ }
        return i == q.length
    }

    fun searchApps(apps: List<AppInfo>, query: String, limit: Int = 12): List<AppInfo> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        return apps.asSequence().map { it to score(it, q) }.filter { it.second > 0 }
            .sortedByDescending { it.second }.map { it.first }.take(limit).toList()
    }

    class SettingEntry(val title: String, val subtitle: String, val glyph: Glyph, val color: Int, val keywords: List<String>, val intent: () -> Intent)

    private fun s(title: String, sub: String, g: Glyph, color: Long, keys: String, action: String) =
        SettingEntry(title, sub, g, color.toInt(), keys.split(',').map { it.trim() }) { Intent(action) }

    val settings: List<SettingEntry> = listOf(
        s("Wi-Fi", "Settings", Glyph.WIFI, 0xFF007AFF, "wifi,wi-fi,wireless,internet,network", Settings.ACTION_WIFI_SETTINGS),
        s("Bluetooth", "Settings", Glyph.BLUETOOTH, 0xFF007AFF, "bluetooth,bt,headphones,earbuds,pair", Settings.ACTION_BLUETOOTH_SETTINGS),
        s("Mobile Network", "Settings", Glyph.CELL, 0xFF34C759, "mobile,data,sim,network,cellular,4g,5g,apn", Settings.ACTION_NETWORK_OPERATOR_SETTINGS),
        s("Airplane Mode", "Settings", Glyph.PLANE, 0xFFFF9500, "airplane,flight,aeroplane", Settings.ACTION_AIRPLANE_MODE_SETTINGS),
        s("Display & Brightness", "Settings", Glyph.SUN, 0xFF007AFF, "display,brightness,refresh,90hz,screen,dark mode,font", Settings.ACTION_DISPLAY_SETTINGS),
        s("Battery", "Settings", Glyph.BATTERY, 0xFF34C759, "battery,power,charging,saver", Intent.ACTION_POWER_USAGE_SUMMARY),
        s("Battery Saver", "Settings", Glyph.LEAF, 0xFF34C759, "saver,power saving,low power", Settings.ACTION_BATTERY_SAVER_SETTINGS),
        s("Storage", "Settings", Glyph.STORAGE, 0xFF8E8E93, "storage,space,memory,clean,files", Settings.ACTION_INTERNAL_STORAGE_SETTINGS),
        s("Apps", "Settings", Glyph.APPS, 0xFF5856D6, "apps,applications,uninstall,permissions,default", Settings.ACTION_APPLICATION_SETTINGS),
        s("Default Apps", "Settings", Glyph.STAR, 0xFF5856D6, "default,launcher,home app,browser", Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
        s("Sound & Vibration", "Settings", Glyph.SPEAKER, 0xFFFF2D55, "sound,volume,ringtone,vibration,haptic", Settings.ACTION_SOUND_SETTINGS),
        s("Location", "Settings", Glyph.LOCATION, 0xFF007AFF, "location,gps", Settings.ACTION_LOCATION_SOURCE_SETTINGS),
        s("Security & Lock", "Settings", Glyph.LOCK, 0xFFFF3B30, "security,lock,fingerprint,face,password,pin", Settings.ACTION_SECURITY_SETTINGS),
        s("Privacy", "Settings", Glyph.SHIELD, 0xFF007AFF, "privacy,permission manager", Settings.ACTION_PRIVACY_SETTINGS),
        s("Developer Options", "Settings", Glyph.CHIP, 0xFF8E8E93, "developer,usb debugging,adb,animation scale", Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS),
        s("Date & Time", "Settings", Glyph.CLOCK, 0xFF8E8E93, "date,time,timezone,clock", Settings.ACTION_DATE_SETTINGS),
        s("Language & Input", "Settings", Glyph.GLOBE, 0xFF007AFF, "language,keyboard,input,locale", Settings.ACTION_LOCALE_SETTINGS),
        s("Accessibility", "Settings", Glyph.PERSON, 0xFF007AFF, "accessibility,talkback,gestures", Settings.ACTION_ACCESSIBILITY_SETTINGS),
        s("NFC", "Settings", Glyph.SHARE, 0xFF8E8E93, "nfc,tap to pay,contactless", Settings.ACTION_NFC_SETTINGS),
        s("VPN", "Settings", Glyph.SHIELD, 0xFF5856D6, "vpn", Settings.ACTION_VPN_SETTINGS),
        s("Cast", "Settings", Glyph.MIRROR, 0xFF8E8E93, "cast,mirror,screen mirroring,tv", Settings.ACTION_CAST_SETTINGS),
        s("Data Usage", "Settings", Glyph.CELL, 0xFF34C759, "data usage,data saver", Settings.ACTION_DATA_USAGE_SETTINGS),
        s("Night Light", "Settings", Glyph.MOON, 0xFFFF9500, "night light,eye comfort,blue light", Settings.ACTION_NIGHT_DISPLAY_SETTINGS),
        s("About Phone", "Settings", Glyph.INFO, 0xFF8E8E93, "about,phone,model,version,android,build", Settings.ACTION_DEVICE_INFO_SETTINGS),
        s("Notifications", "Settings", Glyph.BELL, 0xFFFF3B30, "notifications,alerts,do not disturb,dnd", Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS)
    )

    fun searchSettings(query: String): List<SettingEntry> {
        val q = query.trim().lowercase()
        if (q.length < 2) return emptyList()
        return settings.filter { e -> e.title.lowercase().contains(q) || e.keywords.any { it.startsWith(q) || (q.length >= 4 && it.contains(q)) } }.take(4)
    }

    fun webUrl(engine: String, q: String): String {
        val e = android.net.Uri.encode(q)
        return when (engine) {
            "bing" -> "https://www.bing.com/search?q=$e"
            "duckduckgo" -> "https://duckduckgo.com/?q=$e"
            "brave" -> "https://search.brave.com/search?q=$e"
            "perplexity" -> "https://www.perplexity.ai/search?q=$e"
            else -> "https://www.google.com/search?q=$e"
        }
    }

    fun engineName(engine: String) = when (engine) {
        "bing" -> "Bing"; "duckduckgo" -> "DuckDuckGo"; "brave" -> "Brave"; "perplexity" -> "Perplexity"; else -> "Google"
    }
}
