package com.nimbus.launcher.util

import android.app.WallpaperManager
import android.content.Context
import android.graphics.BitmapFactory
import java.util.Calendar

/**
 * Daily wallpaper (inspired by Olauncher): Bing's photo of the day as your Home Screen wallpaper,
 * changed once a day when you open Home. Off until you turn it on in Settings › Wallpaper.
 */
object DailyWallpaper {
    private const val ON = "daily_wall"
    private const val LAST = "daily_wall_day"
    @Volatile private var busy = false

    private fun sp(ctx: Context) = ctx.getSharedPreferences("nimbus_prefs", Context.MODE_PRIVATE)
    fun enabled(ctx: Context) = sp(ctx).getBoolean(ON, false)
    fun setEnabled(ctx: Context, on: Boolean) { sp(ctx).edit().putBoolean(ON, on).apply(); if (on) apply(ctx) {} }

    private fun today() = Calendar.getInstance().let { it.get(Calendar.YEAR) * 1000 + it.get(Calendar.DAY_OF_YEAR) }

    /** Called when Home opens: changes the wallpaper at most once a day. */
    fun tick(ctx: Context) {
        if (enabled(ctx) && sp(ctx).getInt(LAST, 0) != today()) apply(ctx) {}
    }

    fun apply(ctx: Context, done: (Boolean) -> Unit) {
        if (busy) return
        busy = true
        Exec.io.execute {
            val ok = try {
                fun get(url: String) = (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
                    connectTimeout = 10000; readTimeout = 15000; setRequestProperty("User-Agent", "TubelightLauncher (Android)")
                }
                val js = get("https://www.bing.com/HPImageArchive.aspx?format=js&idx=0&n=1&mkt=en-IN").inputStream.bufferedReader().use { it.readText() }
                val base = org.json.JSONObject(js).getJSONArray("images").getJSONObject(0).getString("urlbase")
                val bmp = get("https://www.bing.com${base}_1080x1920.jpg").inputStream.use { BitmapFactory.decodeStream(it) } ?: throw java.io.IOException("no image")
                WallpaperManager.getInstance(ctx).setBitmap(bmp, null, true, WallpaperManager.FLAG_SYSTEM)
                sp(ctx).edit().putInt(LAST, today()).apply()
                true
            } catch (e: Exception) { android.util.Log.w("TubelightWallpaper", "Daily wallpaper failed", e); false }
            busy = false
            Exec.main.post { done(ok) }
        }
    }
}
