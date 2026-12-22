package com.nimbus.launcher

import android.app.Application
import android.content.ComponentCallbacks2
import android.content.Context
import com.nimbus.launcher.icons.IconCache
import com.nimbus.launcher.model.LauncherModel
import com.nimbus.launcher.util.Anim
import com.nimbus.launcher.util.Fonts
import com.nimbus.launcher.util.Haptics
import com.nimbus.launcher.util.Palette
import com.nimbus.launcher.util.Prefs
import com.nimbus.launcher.util.systemIsDark
import com.nimbus.launcher.wallpaper.WallpaperStore

class NimbusApp : Application() {
    lateinit var prefs: Prefs
        private set
    lateinit var icons: IconCache
        private set
    lateinit var model: LauncherModel
        private set
    lateinit var wallpapers: WallpaperStore
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        prefs = Prefs(this)
        prefs.keepOldLook()
        icons = IconCache(this)
        model = LauncherModel(this)
        wallpapers = WallpaperStore(this, prefs)
        applyGlobals()
    }

    /** Pushes preferences into process-wide singletons (theme, timing). */
    fun applyGlobals() {
        Palette.dark = isDarkTheme(this)
        // Material You: take the accent from the wallpaper-derived system palette (Android 12+)
        Palette.accent = if (prefs.materialYou) try {
            getColor(if (Palette.dark) android.R.color.system_accent1_300 else android.R.color.system_accent1_600)
        } catch (e: Exception) { prefs.accent } else prefs.accent
        Anim.speed = prefs.animMultiplier
        Anim.reduceMotion = prefs.reduceMotion
        Fonts.choice = prefs.sp.getString("widget_font", "default") ?: "default"
        Haptics.strength = prefs.sp.getString("haptic_strength", "normal") ?: "normal"
    }

    fun isDarkTheme(ctx: Context): Boolean = when (prefs.theme) {
        "dark" -> true
        "light" -> false
        else -> ctx.systemIsDark()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE) icons.trimDisk()
    }

    companion object {
        lateinit var instance: NimbusApp
            private set
    }
}

val Context.nimbus: NimbusApp get() = applicationContext as NimbusApp
