package com.nimbus.launcher

import android.app.Activity
import android.content.pm.LauncherApps
import android.os.Bundle
import android.os.UserManager
import android.widget.FrameLayout
import com.nimbus.launcher.model.Ids
import com.nimbus.launcher.model.ShortcutItem
import com.nimbus.launcher.ui.overlay.IosAlert
import com.nimbus.launcher.util.toast

/** Handles "Add to Home screen" requests from apps (e.g. Chrome bookmarks, WhatsApp chats). */
class AddItemActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        nimbus.applyGlobals()
        setContentView(FrameLayout(this))
        val la = getSystemService(LauncherApps::class.java)
        val req = try { la.getPinItemRequest(intent) } catch (e: Exception) { null }
        if (nimbus.prefs.lockLayout) { toast("Home layout is locked"); finish(); return }
        if (req == null || req.requestType != LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT ||
            req.shortcutInfo == null || !runCatching { req.isValid }.getOrDefault(false)) { finish(); return }
        val si = req.shortcutInfo!!
        val label = (si.shortLabel ?: si.longLabel ?: "Shortcut").toString().take(80)
            .replace(Regex("[\\p{Cc}\\p{Cf}]"), "").ifBlank { "Shortcut" }
        val serial = getSystemService(UserManager::class.java).getSerialNumberForUser(si.userHandle)
        if (serial < 0) { finish(); return }
        val item = ShortcutItem(Ids.next(), si.`package`, si.id, serial, label)
        IosAlert.show(this, "Add to Home Screen", "“$label”\nFrom ${si.`package`}", listOf(
            IosAlert.Button("Cancel", IosAlert.CANCEL) { finish() },
            IosAlert.Button("Add") {
                val model = nimbus.model
                fun accept() {
                    if (isDestroyed || isFinishing) return
                    val existing = model.layout.allItems().filterIsInstance<ShortcutItem>().any { it.cacheKey == item.cacheKey }
                    when {
                        existing -> toast("Already pinned to Home")
                        nimbus.prefs.lockLayout -> toast("Home layout is locked")
                        model.visibleApps.none { it.pkg == item.pkg && it.userSerial == serial } -> toast("App unavailable")
                        runCatching { req.isValid && req.accept() }.getOrDefault(false) -> {
                            model.addShortcut(item)
                            toast("Added to Home Screen")
                        }
                        else -> toast("Shortcut unavailable")
                    }
                    finish()
                }
                if (model.loaded) accept() else model.load { accept() }
            }
        ))
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { finish() }
}
