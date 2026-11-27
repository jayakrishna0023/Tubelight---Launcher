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
        if (req == null || req.requestType != LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT || req.shortcutInfo == null) { finish(); return }
        val si = req.shortcutInfo!!
        val label = (si.shortLabel ?: si.longLabel ?: "Shortcut").toString()
        IosAlert.show(this, "Add to Home Screen", "“$label” will be added to your Home Screen.", listOf(
            IosAlert.Button("Cancel", IosAlert.CANCEL) { finish() },
            IosAlert.Button("Add") {
                if (req.accept()) {
                    val serial = getSystemService(UserManager::class.java).getSerialNumberForUser(si.userHandle)
                    val item = ShortcutItem(Ids.next(), si.`package`, si.id, serial, label)
                    val model = nimbus.model
                    if (model.loaded) model.addShortcut(item) else model.load { model.addShortcut(item) }
                    toast("Added to Home Screen")
                }
                finish()
            }
        ))
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { finish() }
}
