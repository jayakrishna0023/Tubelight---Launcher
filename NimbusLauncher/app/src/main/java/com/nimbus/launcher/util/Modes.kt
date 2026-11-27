package com.nimbus.launcher.util

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.provider.Settings
import java.util.Calendar

/**
 * Focus-style modes (Normal, Sleep, Work, Drive) and the Automatic Bedtime routine.
 *
 * A mode changes Do Not Disturb, the ringer and (for Sleep) the screen brightness, and remembers what
 * they were so Normal puts everything back. Automatic Bedtime uses two inexact alarms a day: no
 * polling, no wake locks, no background service.
 */
object Modes {
    const val NORMAL = "normal"
    const val SLEEP = "sleep"
    const val WORK = "work"
    const val DRIVE = "drive"
    val ALL = listOf(NORMAL, SLEEP, WORK, DRIVE)

    private const val K_MODE = "mode_current"
    private const val K_SAVED = "mode_saved"
    private const val K_AUTO = "mode_auto_bedtime"
    private const val K_START = "mode_bed_start"
    private const val K_END = "mode_bed_end"
    private const val K_WINDOW = "mode_auto_window"
    private const val K_SINCE = "mode_since"

    private val listeners = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()
    fun addListener(l: () -> Unit) { listeners.add(l) }
    fun removeListener(l: () -> Unit) { listeners.remove(l) }

    private fun sp(ctx: Context) = ctx.getSharedPreferences("nimbus_prefs", Context.MODE_PRIVATE)

    fun current(ctx: Context): String = sp(ctx).getString(K_MODE, NORMAL) ?: NORMAL
    fun since(ctx: Context): Long = sp(ctx).getLong(K_SINCE, 0L)
    fun autoBedtime(ctx: Context) = sp(ctx).getBoolean(K_AUTO, false)
    fun bedStart(ctx: Context) = sp(ctx).getInt(K_START, 23)
    fun bedEnd(ctx: Context) = sp(ctx).getInt(K_END, 7)

    fun setAutoBedtime(ctx: Context, on: Boolean) {
        sp(ctx).edit().putBoolean(K_AUTO, on).putString(K_WINDOW, "").apply()
        schedule(ctx)
        tick(ctx)
    }

    fun setBedtime(ctx: Context, start: Int, end: Int) {
        sp(ctx).edit().putInt(K_START, start).putInt(K_END, end).putString(K_WINDOW, "").apply()
        schedule(ctx)
        tick(ctx)
    }

    fun title(mode: String) = when (mode) {
        SLEEP -> "Sleep"; WORK -> "Work"; DRIVE -> "Driving"; else -> "Personal"
    }

    fun glyph(mode: String) = when (mode) {
        SLEEP -> Glyph.MOON; WORK -> Glyph.BRIEFCASE; DRIVE -> Glyph.CAR; else -> Glyph.PERSON
    }

    fun color(mode: String) = when (mode) {
        SLEEP -> Palette.indigo; WORK -> Palette.teal; DRIVE -> Palette.orange; else -> Palette.blue
    }

    fun describe(mode: String) = when (mode) {
        SLEEP -> "Silenced · dim screen"
        WORK -> "Priority only · vibrate"
        DRIVE -> "Ringer on · Maps"
        else -> "Everything as usual"
    }

    fun hourLabel(h: Int): String = when {
        h == 0 -> "12 AM"; h < 12 -> "$h AM"; h == 12 -> "12 PM"; else -> "${h - 12} PM"
    }

    /** Whether [mode] can do everything it wants (Do Not Disturb access). */
    fun needsDndAccess(ctx: Context, mode: String) = mode != DRIVE && !SysActions.dndAccess(ctx)

    /**
     * Switches to [mode]. Returns false when nothing could be changed. Safe to call from a receiver.
     */
    fun apply(ctx: Context, mode: String, fromAutomation: Boolean = false): Boolean {
        val prev = current(ctx)
        if (prev == mode) return true
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val am = ctx.getSystemService(AudioManager::class.java)
        val cr = ctx.contentResolver
        val dnd = SysActions.dndAccess(ctx)
        val write = SysActions.canWriteSettings(ctx)

        // Leaving Normal: remember how things were
        if (prev == NORMAL) {
            val b = try { Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS) } catch (e: Exception) { -1 }
            val bm = try { Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE) } catch (e: Exception) { -1 }
            sp(ctx).edit().putString(K_SAVED, "${nm.currentInterruptionFilter},${am.ringerMode},$b,$bm").apply()
        }

        try {
            when (mode) {
                NORMAL -> {
                    val s = (sp(ctx).getString(K_SAVED, "") ?: "").split(',').mapNotNull { it.toIntOrNull() }
                    if (dnd) nm.setInterruptionFilter(s.getOrNull(0)?.takeIf { it > 0 } ?: NotificationManager.INTERRUPTION_FILTER_ALL)
                    val ring = s.getOrNull(1) ?: AudioManager.RINGER_MODE_NORMAL
                    if (ring != AudioManager.RINGER_MODE_SILENT || dnd) safeRinger(am, ring)
                    if (write && prev == SLEEP) {
                        s.getOrNull(2)?.takeIf { it >= 0 }?.let { Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, it) }
                        s.getOrNull(3)?.takeIf { it >= 0 }?.let { Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, it) }
                    }
                }
                SLEEP -> {
                    if (dnd) nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
                    safeRinger(am, AudioManager.RINGER_MODE_VIBRATE)
                    if (write) {
                        Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                        Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, (maxBrightness() * 0.06f).toInt().coerceAtLeast(4))
                    }
                }
                WORK -> {
                    if (dnd) nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
                    safeRinger(am, AudioManager.RINGER_MODE_VIBRATE)
                }
                DRIVE -> {
                    if (dnd) nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
                    safeRinger(am, AudioManager.RINGER_MODE_NORMAL)
                    if (write && prev == SLEEP) {
                        Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC)
                    }
                    if (!fromAutomation) {
                        val maps = ctx.packageManager.getLaunchIntentForPackage("com.google.android.apps.maps")
                        if (maps != null) ctx.safeStart(maps.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
            }
        } catch (_: Exception) {}

        sp(ctx).edit().putString(K_MODE, mode).putLong(K_SINCE, System.currentTimeMillis()).apply()
        for (l in listeners) try { l() } catch (_: Exception) {}
        return true
    }

    private fun safeRinger(am: AudioManager, mode: Int) {
        try { am.ringerMode = mode } catch (_: SecurityException) {}
    }

    private fun maxBrightness(): Int {
        val res = android.content.res.Resources.getSystem()
        val id = res.getIdentifier("config_screenBrightnessSettingMaximum", "integer", "android")
        return if (id != 0) try { res.getInteger(id) } catch (e: Exception) { 255 } else 255
    }

    // ------------------------------------------------------------- automatic bedtime

    /** Start of the bedtime window that contains [now], or null when [now] is outside it. */
    private fun windowStart(ctx: Context, now: Calendar): Calendar? {
        val start = bedStart(ctx); val end = bedEnd(ctx)
        if (start == end) return null
        val h = now.get(Calendar.HOUR_OF_DAY)
        val inside = if (start < end) h in start until end else h >= start || h < end
        if (!inside) return null
        return (now.clone() as Calendar).apply {
            if (start > end && h < end) add(Calendar.DAY_OF_YEAR, -1)
            set(Calendar.HOUR_OF_DAY, start); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
    }

    /**
     * Puts the phone into Sleep at bedtime and back to Personal in the morning. If you leave Sleep
     * yourself in the middle of the night, it doesn't switch it back on until the next bedtime.
     */
    fun tick(ctx: Context) {
        val sp = sp(ctx)
        val handled = sp.getString(K_WINDOW, "") ?: ""
        if (!autoBedtime(ctx)) {
            if (handled.isNotEmpty()) sp.edit().putString(K_WINDOW, "").apply()
            return
        }
        val ws = windowStart(ctx, Calendar.getInstance())
        if (ws != null) {
            val id = ws.timeInMillis.toString()
            if (handled != id) {
                sp.edit().putString(K_WINDOW, id).apply()
                if (current(ctx) == NORMAL) apply(ctx, SLEEP, fromAutomation = true)
            }
        } else if (handled.isNotEmpty()) {
            sp.edit().putString(K_WINDOW, "").apply()
            if (current(ctx) == SLEEP) apply(ctx, NORMAL, fromAutomation = true)
        }
    }

    /** Sets one inexact alarm for the next bedtime boundary (or cancels it). */
    fun schedule(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(ctx, 7, Intent(ctx, ModeAlarmReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        am.cancel(pi)
        if (!autoBedtime(ctx)) return
        val now = Calendar.getInstance()
        fun next(hour: Int) = (now.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 5); set(Calendar.MILLISECOND, 0)
            if (!after(now)) add(Calendar.DAY_OF_YEAR, 1)
        }.timeInMillis
        val t = minOf(next(bedStart(ctx)), next(bedEnd(ctx)))
        try { am.setWindow(AlarmManager.RTC_WAKEUP, t, 5 * 60_000L, pi) } catch (_: Exception) {}
    }
}

/** Fires at bedtime and wake-up time (inexact, at most two a day). */
class ModeAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Modes.tick(context)
        Modes.schedule(context)
    }
}
