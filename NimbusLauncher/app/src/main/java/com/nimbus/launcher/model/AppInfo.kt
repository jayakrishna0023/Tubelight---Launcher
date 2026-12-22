package com.nimbus.launcher.model

import android.content.ComponentName
import android.content.pm.LauncherActivityInfo
import android.os.UserHandle

class AppInfo(
    val key: String,
    val component: ComponentName,
    val user: UserHandle,
    val userSerial: Long,
    val label: String,
    val firstInstall: Long,
    val lastUpdate: Long,
    val category: Int,
    val isSystem: Boolean,
    val info: LauncherActivityInfo
) {
    val pkg: String get() = component.packageName
    val isWork: Boolean = user != android.os.Process.myUserHandle() // not "serial 0": a phone can have several people
    /** Lower-cased label for fast search. */
    val searchLabel: String = label.lowercase()
    var libraryCategory: String = ""
}
