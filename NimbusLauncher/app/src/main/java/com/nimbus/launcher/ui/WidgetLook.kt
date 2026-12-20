package com.nimbus.launcher.ui

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** Colour arithmetic for readable text (WCAG contrast). Plain ints, no Android types. */
object Contrast {
    /** Smallest contrast of normal text against its card. */
    const val TEXT = 4.5
    const val WHITE = 0xFFFFFFFF.toInt()
    const val BLACK = 0xFF000000.toInt()
    const val DARK = 0xFF15151A.toInt()

    private fun channel(v: Int): Double { val s = v / 255.0; return if (s <= 0.04045) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4) }

    fun luminance(c: Int) = 0.2126 * channel((c shr 16) and 0xFF) + 0.7152 * channel((c shr 8) and 0xFF) + 0.0722 * channel(c and 0xFF)

    /** 1 (same) to 21 (black on white). Transparency is ignored: flatten with [over] first. */
    fun ratio(a: Int, b: Int): Double {
        val x = luminance(a); val y = luminance(b)
        return (max(x, y) + 0.05) / (min(x, y) + 0.05)
    }

    fun worst(c: Int, cards: IntArray): Double = cards.minOfOrNull { ratio(c, it) } ?: 21.0

    private inline fun each(f: (Int) -> Int) = BLACK or (f(16) shl 16) or (f(8) shl 8) or f(0)

    /** [a] to [b], opaque. */
    fun mix(a: Int, b: Int, t: Float) = each { s -> (((a ushr s) and 0xFF) * (1 - t) + ((b ushr s) and 0xFF) * t).roundToInt().coerceIn(0, 255) }

    /** What a see-through [top] looks like on an opaque [under]. */
    fun over(top: Int, under: Int) = mix(under, top, (top ushr 24) / 255f)

    /** Text colour for a card that shows all of [cards]: white or near black, pure black when nothing softer is enough. */
    fun ink(cards: IntArray): Int {
        val white = worst(WHITE, cards); val dark = worst(DARK, cards)
        val best = if (white >= dark) WHITE else DARK
        return if (max(white, dark) >= TEXT) best else if (worst(BLACK, cards) > white) BLACK else WHITE
    }

    /** Colour of a symbol on a filled button (symbols need less contrast than text). */
    fun symbol(fill: Int): Int = if (ratio(WHITE, fill) >= 3.0) WHITE else ink(intArrayOf(fill))

    /** Quieter text: as close to the card as [min] contrast allows. */
    fun soft(ink: Int, cards: IntArray, min: Double = TEXT + 0.5): Int {
        val card = cards.minByOrNull { ratio(ink, it) } ?: return ink
        for (i in 9 downTo 1) { val c = mix(ink, card, i * 0.05f); if (worst(c, cards) >= min) return c }
        return ink
    }

    /** [c], moved towards black or white only as far as it takes to be readable on [cards]. */
    fun readable(c: Int, cards: IntArray, min: Double = TEXT): Int {
        if (worst(c, cards) >= min) return c or BLACK
        val to = ink(cards)
        for (i in 1..9) { val m = mix(c, to, i * 0.1f); if (worst(m, cards) >= min) return m }
        return to
    }

    /** True for colours that mean something (red, accent), false for white, grey and black. */
    fun colourful(c: Int): Boolean {
        val r = (c shr 16) and 0xFF; val g = (c shr 8) and 0xFF; val b = c and 0xFF
        return max(r, max(g, b)) - min(r, min(g, b)) > 60
    }

    /** Turns a colour around the colour wheel, keeping how light it is. */
    fun turn(c: Int, degrees: Float): Int {
        val r = ((c shr 16) and 0xFF) / 255f; val g = ((c shr 8) and 0xFF) / 255f; val b = (c and 0xFF) / 255f
        val hi = max(r, max(g, b)); val lo = min(r, min(g, b)); val d = hi - lo
        val h = when { d == 0f -> 0f; hi == r -> ((g - b) / d + 6f) % 6f; hi == g -> (b - r) / d + 2f; else -> (r - g) / d + 4f } * 60f
        val h2 = ((h + degrees) % 360f + 360f) % 360f / 60f
        val x = d * (1 - abs(h2 % 2f - 1))
        val (r2, g2, b2) = when (h2.toInt()) {
            0 -> Triple(d, x, 0f); 1 -> Triple(x, d, 0f); 2 -> Triple(0f, d, x); 3 -> Triple(0f, x, d); 4 -> Triple(x, 0f, d); else -> Triple(d, 0f, x)
        }
        fun v(f: Float) = ((f + lo) * 255f).roundToInt().coerceIn(0, 255)
        return BLACK or (v(r2) shl 16) or (v(g2) shl 8) or v(b2)
    }
}

/** Background of Tubelight's widgets and the text colours that go with it. */
class WidgetLook(
    /** Main colour; see-through only for Frosted. */
    val fill: Int,
    /** Second gradient colour (Vivid), else the same as [fill]. */
    val fill2: Int,
    /** Halo and rim (Glow), else 0. */
    val glow: Int,
    /** Every colour text can end up on. */
    val cards: IntArray
) {
    val ink = Contrast.ink(cards)
    val ink2 = Contrast.soft(ink, cards)

    companion object {
        /** id, name, what it looks like */
        val ALL = listOf(
            Triple("glass", "Liquid glass", "See-through, with the wallpaper blurred behind"),
            Triple("material", "Material You", "Calm surface with a hint of your accent colour"),
            Triple("tonal", "Tonal", "A deeper surface in your accent's tone"),
            Triple("frosted", "Frosted", "Milky glass that keeps text easy to read"),
            Triple("solid", "Solid", "Plain light or dark card"),
            Triple("accent", "Accent", "Filled with your accent colour"),
            Triple("vivid", "Vivid", "A bright two-colour blend"),
            Triple("glow", "Glow", "Dark or light card with a soft accent glow"),
            Triple("none", "None", "No card, straight on the wallpaper")
        )

        fun isKnown(id: String) = ALL.any { it.first == id }

        /** Colours of a look, or null when the wallpaper decides (Liquid glass and None). */
        fun of(id: String, dark: Boolean, accent: Int): WidgetLook? {
            fun flat(c: Int) = WidgetLook(c, c, 0, intArrayOf(c))
            return when (id) {
                "material" -> flat(Contrast.mix(if (dark) 0xFF211F26.toInt() else 0xFFF3EDF7.toInt(), accent, 0.12f))
                "tonal" -> flat(Contrast.mix(if (dark) 0xFF1B1C26.toInt() else 0xFFECEBF5.toInt(), accent, if (dark) 0.18f else 0.22f))
                "solid" -> flat(if (dark) 0xFF1C1C1E.toInt() else Contrast.WHITE)
                "frosted" -> {
                    // Any wallpaper can be behind it: check the lightest and the darkest
                    val tint = if (dark) 0xC71A1A20.toInt() else 0xC7F6F6FA.toInt()
                    WidgetLook(tint, tint, 0, intArrayOf(Contrast.over(tint, Contrast.WHITE), Contrast.over(tint, Contrast.BLACK)))
                }
                "accent" -> { val (a) = carry(intArrayOf(accent or Contrast.BLACK)); flat(a) }
                "vivid" -> {
                    val (a, b) = carry(intArrayOf(accent or Contrast.BLACK, Contrast.turn(accent, 42f)))
                    WidgetLook(a, b, 0, blend(a, b))
                }
                "glow" -> {
                    val base = Contrast.mix(if (dark) 0xFF0E0F15.toInt() else 0xFFF8F8FC.toInt(), accent, 0.05f)
                    // As bright as the text on top allows
                    var a = if (dark) 0x70 else 0x5C
                    while (a > 0x18 && Contrast.worst(Contrast.ink(intArrayOf(base)), intArrayOf(Contrast.over((a shl 24) or (accent and 0xFFFFFF), base))) < 5.5) a -= 8
                    val halo = (a shl 24) or (accent and 0xFFFFFF)
                    WidgetLook(base, base, halo, intArrayOf(base, Contrast.over(halo, base)))
                }
                else -> null
            }
        }

        /** Colours between two gradient ends (the middle can be darker than both). */
        private fun blend(a: Int, b: Int) = IntArray(9) { Contrast.mix(a, b, it / 8f) }

        /** Bright colours keep their shade and get dark text; deeper ones are darkened a little until white text is readable. */
        private fun carry(stops: IntArray): IntArray {
            fun cards(s: IntArray) = if (s.size > 1) blend(s[0], s[1]) else s
            if (Contrast.worst(Contrast.DARK, cards(stops)) >= 6.0) return stops
            var s = stops
            var i = 0
            while (Contrast.worst(Contrast.WHITE, cards(s)) < Contrast.TEXT && i++ < 24) s = IntArray(stops.size) { k -> Contrast.mix(stops[k], Contrast.BLACK, i * 0.035f) }
            return s
        }
    }
}
