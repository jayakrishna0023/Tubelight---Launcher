package com.nimbus.launcher.model

import com.nimbus.launcher.util.Glyph

/**
 * The only Tubelight actions that can be placed on the Home Screen. Anything else found in a saved
 * layout or an imported backup is dropped when it loads.
 */
object HomeActions {
    class Def(val id: String, val title: String, val glyph: Glyph, val color: Int, val sub: String)

    val all: List<Def> = listOf(
        Def("paylog", "Pay & Log", Glyph.QR, 0xFF34C759.toInt(), "Note what you paid and why"),
        Def("money", "Money History", Glyph.LIST, 0xFF00A884.toInt(), "Payments you logged"),
        Def("scanpay", "Scan & Pay", Glyph.SCREENSHOT, 0xFF007AFF.toInt(), "Opens your payment app"),
        Def("spotlight", "Search", Glyph.SEARCH, 0xFF636366.toInt(), "Apps, contacts and the web"),
        Def("torch", "Torch", Glyph.FLASHLIGHT, 0xFFFF9500.toInt(), "On and off"),
        Def("camera", "Camera", Glyph.CAMERA, 0xFF48484A.toInt(), "Your camera app"),
        Def("lock", "Lock", Glyph.LOCK, 0xFF5856D6.toInt(), "Turns the screen off"),
        Def("focus", "Focus", Glyph.LEAF, 0xFF30B0C7.toInt(), "Focus Mode on and off"),
        Def("control", "Control Center", Glyph.GRID, 0xFF5E5CE6.toInt(), "Tubelight's quick controls"),
        Def("notifications", "Notifications", Glyph.BELL, 0xFFFF3B30.toInt(), "Opens the phone's panel"),
        Def("library", "App Library", Glyph.APPS, 0xFF5856D6.toInt(), "All your apps"),
        Def("pie", "Favourites", Glyph.STAR, 0xFFFF9500.toInt(), "Pie menu of favourite apps"),
        Def("voice", "Voice Search", Glyph.MIC, 0xFFAF52DE.toInt(), "Say an app or a search"),
        Def("care", "Device Care", Glyph.HEART, 0xFF34C759.toInt(), "Memory, storage and battery"),
        Def("settings", "Settings", Glyph.GEAR, 0xFF8E8E93.toInt(), "Tubelight settings")
    )
    private val byId = all.associateBy { it.id }

    fun get(id: String): Def? = byId[id]
    fun known(id: String) = id in byId
}
