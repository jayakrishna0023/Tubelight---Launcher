package com.nimbus.launcher.util

import android.graphics.Color

/** iOS system colors, switched between light and dark appearance. */
object Palette {
    var dark = false
    var accent = 0xFF007AFF.toInt()

    val red get() = if (dark) 0xFFFF453A.toInt() else 0xFFFF3B30.toInt()
    val orange get() = if (dark) 0xFFFF9F0A.toInt() else 0xFFFF9500.toInt()
    val yellow get() = if (dark) 0xFFFFD60A.toInt() else 0xFFFFCC00.toInt()
    val green get() = if (dark) 0xFF30D158.toInt() else 0xFF34C759.toInt()
    val mint get() = if (dark) 0xFF63E6E2.toInt() else 0xFF00C7BE.toInt()
    val teal get() = if (dark) 0xFF40C8E0.toInt() else 0xFF30B0C7.toInt()
    val cyan get() = if (dark) 0xFF64D2FF.toInt() else 0xFF32ADE6.toInt()
    val blue get() = if (dark) 0xFF0A84FF.toInt() else 0xFF007AFF.toInt()
    val indigo get() = if (dark) 0xFF5E5CE6.toInt() else 0xFF5856D6.toInt()
    val purple get() = if (dark) 0xFFBF5AF2.toInt() else 0xFFAF52DE.toInt()
    val pink get() = if (dark) 0xFFFF375F.toInt() else 0xFFFF2D55.toInt()
    val gray get() = 0xFF8E8E93.toInt()
    val graphite get() = if (dark) 0xFF636366.toInt() else 0xFF48484A.toInt()

    val groupedBg get() = if (dark) Color.BLACK else 0xFFF2F2F7.toInt()
    val cell get() = if (dark) 0xFF1C1C1E.toInt() else Color.WHITE
    val cellPressed get() = if (dark) 0xFF2C2C2E.toInt() else 0xFFE5E5EA.toInt()
    val text get() = if (dark) Color.WHITE else Color.BLACK
    val text2 get() = if (dark) 0x99EBEBF5.toInt() else 0x993C3C43.toInt()
    val text3 get() = if (dark) 0x4DEBEBF5 else 0x4D3C3C43
    val separator get() = if (dark) 0xFF38383A.toInt() else 0xFFC6C6C8.toInt()
    val fill get() = if (dark) 0xFF2C2C2E.toInt() else 0xFFE9E9EB.toInt()
    val fill2 get() = if (dark) 0xFF3A3A3C.toInt() else 0xFFD1D1D6.toInt()
    val menuBg get() = if (dark) 0xEB252527.toInt() else 0xF2F7F7F9.toInt()
    val menuSeparator get() = if (dark) 0x33FFFFFF else 0x22000000

    val accentChoices: List<Pair<String, Int>>
        get() = listOf(
            "Blue" to 0xFF007AFF.toInt(), "Indigo" to 0xFF5856D6.toInt(), "Purple" to 0xFFAF52DE.toInt(),
            "Pink" to 0xFFFF2D55.toInt(), "Red" to 0xFFFF3B30.toInt(), "Orange" to 0xFFFF9500.toInt(),
            "Yellow" to 0xFFFFCC00.toInt(), "Green" to 0xFF34C759.toInt(), "Teal" to 0xFF30B0C7.toInt(),
            "Graphite" to 0xFF8E8E93.toInt()
        )
}
