package com.nimbus.launcher.util

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import java.io.File
import java.util.Locale

/** Read-only device statistics for widgets and Device Care. */
object SystemInfo {
    data class Mem(val total: Long, val avail: Long, val lowMemory: Boolean, val threshold: Long) {
        val used get() = total - avail
        val usedFraction get() = if (total == 0L) 0f else used.toFloat() / total
    }

    data class Storage(val total: Long, val free: Long) {
        val used get() = total - free
        val usedFraction get() = if (total == 0L) 0f else used.toFloat() / total
    }

    data class Battery(
        val level: Int, val charging: Boolean, val plugged: String, val tempC: Float,
        val voltageMv: Int, val health: String, val technology: String, val cycles: Int
    )

    @Volatile var lastBattery: Battery? = null

    fun memory(ctx: Context): Mem {
        val am = ctx.getSystemService(ActivityManager::class.java)
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        return Mem(mi.totalMem, mi.availMem, mi.lowMemory, mi.threshold)
    }

    fun storage(): Storage = try {
        val st = StatFs(Environment.getDataDirectory().path)
        Storage(st.totalBytes, st.availableBytes)
    } catch (e: Exception) {
        Storage(0, 0)
    }

    fun battery(ctx: Context, intent: Intent? = null): Battery {
        val i = intent ?: ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) level * 100 / scale else 0
        val status = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val plugged = when (i?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) {
            BatteryManager.BATTERY_PLUGGED_AC -> "AC charger"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
            else -> "On battery"
        }
        val temp = (i?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
        val volt = i?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val health = when (i?.getIntExtra(BatteryManager.EXTRA_HEALTH, 0) ?: 0) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheating"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over voltage"
            BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
            BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "Failure"
            else -> "Unknown"
        }
        val tech = i?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY) ?: "Li-ion"
        val cycles = if (Build.VERSION.SDK_INT >= 34) i?.getIntExtra(BatteryManager.EXTRA_CYCLE_COUNT, -1) ?: -1 else -1
        return Battery(pct, charging, plugged, temp, volt, health, tech, cycles).also { lastBattery = it }
    }

    fun cpuCores(): Int = Runtime.getRuntime().availableProcessors()

    /** Current frequency of each core in MHz (may be unavailable on some ROMs). */
    fun cpuFreqsMhz(): List<Int> {
        val out = ArrayList<Int>()
        for (i in 0 until cpuCores()) {
            val f = File("/sys/devices/system/cpu/cpu$i/cpufreq/scaling_cur_freq")
            val v = try { f.readText().trim().toInt() / 1000 } catch (e: Exception) { -1 }
            out += v
        }
        return out
    }

    fun maxCpuFreqMhz(): Int {
        var best = -1
        for (i in 0 until cpuCores()) {
            val f = File("/sys/devices/system/cpu/cpu$i/cpufreq/cpuinfo_max_freq")
            val v = try { f.readText().trim().toInt() / 1000 } catch (e: Exception) { -1 }
            if (v > best) best = v
        }
        return best
    }

    fun uptime(): String {
        val s = SystemClock.elapsedRealtime() / 1000
        val d = s / 86400
        val h = (s % 86400) / 3600
        val m = (s % 3600) / 60
        return if (d > 0) "${d}d ${h}h ${m}m" else "${h}h ${m}m"
    }

    fun socName(): String {
        val soc = (Build.SOC_MANUFACTURER + " " + Build.SOC_MODEL).trim()
        val friendly = when {
            Build.SOC_MODEL.equals("MT6877", true) || Build.SOC_MODEL.contains("6877") -> "MediaTek Dimensity 920 / 900 (MT6877)"
            else -> soc
        }
        return if (friendly.isBlank() || friendly.contains("unknown", true)) Build.HARDWARE else friendly
    }

    fun isNarzo50Pro(): Boolean {
        val m = (Build.MANUFACTURER + " " + Build.MODEL + " " + Build.DEVICE).lowercase(Locale.US)
        return m.contains("rmx3395") || m.contains("rmx3396") || m.contains("narzo 50 pro")
    }

    fun formatBytes(b: Long): String {
        if (b <= 0) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var v = b.toDouble()
        var u = 0
        while (v >= 1024 && u < units.size - 1) { v /= 1024; u++ }
        return if (v >= 100 || u == 0) String.format(Locale.US, "%.0f %s", v, units[u])
        else String.format(Locale.US, "%.1f %s", v, units[u])
    }
}
