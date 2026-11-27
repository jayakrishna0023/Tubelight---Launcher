package com.nimbus.launcher.ui.overlay

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.provider.AlarmClock
import com.nimbus.launcher.util.Exec
import com.nimbus.launcher.util.Glyph
import com.nimbus.launcher.util.safeStart
import com.nimbus.launcher.util.toast
import java.util.Locale

/**
 * Do things straight from Search (like Siri / Kvaesitso actions):
 * "timer 10 min", "5 min timer", "alarm 6:30 am", "wake me at 7", "torch", "flashlight off".
 * Nothing runs until you tap the result.
 */
object QuickCommands {
    class Command(val title: String, val subtitle: String, val glyph: Glyph, val color: Int, val run: (Context) -> Unit)

    private val TIMER1 = Regex("^(?:set\\s+)?(?:a\\s+)?timer\\s+(?:for\\s+)?(\\d+)\\s*(s|sec|secs|seconds?|m|min|mins|minutes?|h|hr|hrs|hours?)$")
    private val TIMER2 = Regex("^(\\d+)\\s*(s|sec|secs|seconds?|m|min|mins|minutes?|h|hr|hrs|hours?)\\s+timer$")
    private val ALARM = Regex("^(?:set\\s+)?(?:an\\s+)?(?:alarm|wake me(?: up)?)\\s*(?:at|for)?\\s*(\\d{1,2})(?:[:.](\\d{2}))?\\s*(am|pm)?$")

    fun match(q: String): Command? {
        val s = q.trim().lowercase(Locale.ROOT)
        (TIMER1.find(s) ?: TIMER2.find(s))?.let { m ->
            val n = m.groupValues[1].toIntOrNull() ?: return null
            val unit = m.groupValues[2]
            val secs = when { unit.startsWith("h") -> n * 3600; unit.startsWith("m") -> n * 60; else -> n }
            if (secs <= 0 || secs > 24 * 3600) return null
            val label = when { unit.startsWith("h") -> "$n hr"; unit.startsWith("m") -> "$n min"; else -> "$n sec" }
            return Command("Start a $label timer", "Clock · tap to start", Glyph.TIMER, 0xFFFF9500.toInt()) { c ->
                if (!c.safeStart(Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, secs)
                        .putExtra(AlarmClock.EXTRA_MESSAGE, "Tubelight timer").putExtra(AlarmClock.EXTRA_SKIP_UI, true))) c.toast("No clock app found")
                else c.toast("Timer started: $label")
            }
        }
        ALARM.find(s)?.let { m ->
            var h = m.groupValues[1].toIntOrNull() ?: return null
            val min = m.groupValues[2].toIntOrNull() ?: 0
            val ap = m.groupValues[3]
            if (h > 23 || min > 59) return null
            if (ap == "pm" && h < 12) h += 12
            if (ap == "am" && h == 12) h = 0
            val shown = String.format(Locale.US, "%d:%02d %s", if (h % 12 == 0) 12 else h % 12, min, if (h < 12) "AM" else "PM")
            return Command("Set an alarm for $shown", "Clock · tap to set", Glyph.CLOCK, 0xFFFF9500.toInt()) { c ->
                if (!c.safeStart(Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, h).putExtra(AlarmClock.EXTRA_MINUTES, min)
                        .putExtra(AlarmClock.EXTRA_SKIP_UI, true))) c.toast("No clock app found")
                else c.toast("Alarm set for $shown")
            }
        }
        if (s in setOf("torch", "flashlight", "torch on", "flashlight on", "torch off", "flashlight off", "flash light", "light")) {
            val wantOff = s.endsWith("off")
            return Command(if (wantOff) "Turn the flashlight off" else "Toggle the flashlight", "Tap to switch", Glyph.FLASHLIGHT, 0xFF0A84FF.toInt()) { c -> torch(c, if (wantOff) false else null) }
        }
        return null
    }

    @Volatile private var torchOn = false
    @Volatile private var registered = false

    private fun torch(c: Context, on: Boolean?) {
        val cam = c.getSystemService(CameraManager::class.java) ?: return
        val id = try {
            cam.cameraIdList.firstOrNull {
                val ch = cam.getCameraCharacteristics(it)
                ch.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true && ch.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            }
        } catch (e: Exception) { null } ?: run { c.toast("No flashlight found"); return }
        if (!registered) {
            registered = true
            try { cam.registerTorchCallback(object : CameraManager.TorchCallback() {
                override fun onTorchModeChanged(cameraId: String, enabled: Boolean) { if (cameraId == id) torchOn = enabled }
            }, Exec.main) } catch (_: Exception) {}
        }
        val target = on ?: !torchOn
        try { cam.setTorchMode(id, target); torchOn = target } catch (e: Exception) { c.toast("Flashlight is busy") }
    }
}
