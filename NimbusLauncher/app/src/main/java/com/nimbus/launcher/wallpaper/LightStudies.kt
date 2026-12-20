package com.nimbus.launcher.wallpaper

import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Static artwork rendered once in the wallpaper loader. All coordinates are relative to the canvas. */
internal object LightStudies {
    enum class Form(val title: String) {
        BLOOM("Pooled light"), RIDGE("Distant hills"), ORBS("Orbit"), VEIL("Soft light"), RING("Afterglow")
    }
    data class Study(val name: String, val form: Form, val sky: Int, val low: Int, val a: Int, val b: Int, val light: Int)

    // Append only. The stored wallpaper setting is a numeric index.
    val catalog = listOf(
        Study("Lychee", Form.BLOOM, 0x090820, 0x903266, 0x9D57FF, 0xFF5869, 0xFFCC8D),
        Study("Delta", Form.BLOOM, 0x020B14, 0x094C69, 0x04D7C5, 0x2051FF, 0x8CF3FF),
        Study("Clover", Form.BLOOM, 0x060F11, 0x384B2C, 0x14A076, 0xAECA55, 0xFFEAAA),

        Study("Alpine", Form.RIDGE, 0x17325D, 0x131D34, 0x6385AA, 0xFFB589, 0xFFF1BD),
        Study("Sienna", Form.RIDGE, 0x531930, 0x260F25, 0xB35653, 0xF99A5A, 0xFFE5A5),
        Study("Fjord", Form.RIDGE, 0x102D45, 0x031C2A, 0x42748B, 0x9EDACE, 0xEEFFD8),

        Study("Opal", Form.ORBS, 0x090922, 0x2D1552, 0x6358FF, 0xE35ABA, 0xFDBAC6),
        Study("Tide", Form.ORBS, 0x010E20, 0x003446, 0x0B68BE, 0x0AC6AF, 0xD4FFE9),
        Study("Alloy", Form.ORBS, 0x080A0C, 0x252934, 0x465062, 0x949AA7, 0xF4EFE3),

        Study("Silk", Form.VEIL, 0x15102C, 0x431A46, 0x6248C8, 0xFB6D88, 0xFFCEA2),
        Study("Jade", Form.VEIL, 0x00191B, 0x0D3444, 0x109491, 0xAFD56A, 0xF5F9C4),
        Study("Arctic", Form.VEIL, 0x0B1E52, 0x132347, 0x217FF2, 0x67B5F6, 0xE5F8F8),

        Study("Ember", Form.RING, 0x030207, 0x16070A, 0x91102A, 0xF85620, 0xFFD185),
        Study("Iris", Form.RING, 0x06051C, 0x000008, 0x2730A4, 0xA06CFB, 0xE5EEFF),
        Study("Lime", Form.RING, 0x020805, 0x050908, 0x006448, 0xA0D346, 0xFFFBD9)
    )

    class Renderer(private val s: Study, private val width: Int, private val height: Int) {
        private val aspect = height.toFloat() / width
        private val unit = min(aspect, 1f)
        private val feather = .85f / width
        private val ridges = if (s.form == Form.RIDGE) Array(5) { i ->
            FloatArray(width) { col ->
                val x = (col + .5) / width
                val phase = i * 3.8
                (.535 + i * .078 + .049 * sin(x * 4.3 + phase) +
                    .018 * sin(x * 9.7 + phase) + .006 * sin(x * 23.4 + i) +
                    .002 * sin(x * 72 + i) + .001 * sin(x * 152 + phase)).toFloat()
            }
        } else emptyArray()

        /** RGB interpolation with no temporary colour objects. Alpha is set by the final grain pass. */
        private fun blend(c: Int, d: Int, t: Float): Int {
            if (t <= 0f) return c
            if (t >= 1f) return d
            val k = (t * 256f).toInt()
            val rb = (((c and 0xFF00FF) * (256 - k) + (d and 0xFF00FF) * k + 0x800080) ushr 8) and 0xFF00FF
            val g = (((c and 0xFF00) * (256 - k) + (d and 0xFF00) * k + 0x8000) ushr 8) and 0xFF00
            return rb or g
        }
        private fun smooth(t: Float): Float {
            val u = t.coerceIn(0f, 1f)
            return u * u * (3 - 2 * u)
        }
        private fun sq(v: Float) = v * v
        private fun glow(x: Float, y: Float) = sq((1 - sq(x) - sq(y)).coerceAtLeast(0f))

        private fun bloom(x: Float, y: Float, base: Int): Int {
            val left = blend(base, s.a, glow((x - .08f) / .94f, (y - .67f) / .61f))
            val right = blend(left, s.b, glow((x - .96f) / .96f, (y - .73f) / .65f))
            return blend(right, s.light, glow((x - .48f) / .86f, (y - 1.04f) / .39f))
        }

        private fun ridge(col: Int, x: Float, y: Float, sky: Int): Int {
            for (i in ridges.lastIndex downTo 0) {
                val delta = y - ridges[i][col]
                if (delta < 0f) continue
                val haze = (4 - i) * .2f
                val crest = blend(s.low, s.a, .18f + haze)
                val sun = blend(crest, s.b, haze * (.42f + glow((x - .75f) / .55f, 0f)))
                return blend(sun, s.low, smooth(delta * 5f) * .68f + .13f)
            }
            val d = sqrt(sq(x - .74f) + sq((y - .426f) * aspect))
            val haze = blend(sky, s.light, .56f * glow(d / (.48f * unit), 0f))
            return blend(haze, s.light, smooth((.043f * unit - d) / feather))
        }

        private fun orb(base: Int, x: Float, y: Float, radius: Float, tint: Int): Int {
            val d = sqrt(x * x + y * y)
            val edge = radius * unit
            if (d > edge + feather) return blend(base, tint, .17f * glow((d - edge) / (.2f * unit), 0f))
            val rim = sq(sq(d / edge))
            val diffuse = glow((x + edge * .56f) / (edge * 1.4f), (y + edge * .85f) / (edge * 1.4f))
            val reflected = blend(s.low, tint, .12f + .88f * diffuse + rim * .44f)
            val lit = blend(reflected, s.light, (diffuse * .55f + rim * rim * .5f) * (.54f - y / edge * .52f))
            return blend(base, lit, smooth((edge - d) / feather + .5f))
        }

        private fun veil(x: Float, y: Float, base: Int): Int {
            val line = .27f + x * .51f - x * x * .15f
            val fold = .88f - x * .53f + x * x * .12f
            val first = blend(base, s.a, glow((line - y) / .32f, 0f))
            val cross = blend(first, s.b, .85f * glow((fold - y) / .23f, 0f))
            val silk = .52f * glow((line - y) / .092f, (x - .42f) / .79f) +
                .52f * glow((fold - y) / .084f, (x - .66f) / .72f)
            return blend(cross, s.light, silk)
        }

        private fun ring(x: Float, y: Float, base: Int): Int {
            val dx = x - .5f
            val dy = (y - .69f) * aspect
            val edge = (sqrt(dx * dx + dy * dy) / unit - .434f)
            val lit = (.58f - dy / unit * .87f + dx * .41f).coerceIn(.05f, 1f)
            val u = abs(edge) * if (edge < 0f) 3.3f else 1f
            val halo = blend(base, s.a, lit * glow(u / .52f, 0f))
            val core = blend(halo, s.b, lit * glow(u / .19f, 0f))
            return blend(core, s.light, lit * glow(edge / .019f, 0f))
        }

        fun row(index: Int, out: IntArray) {
            val y = (index + .5f) / height
            val base = if (s.form == Form.RIDGE) blend(blend(s.sky, s.a, smooth(y * 2.5f)), s.b, smooth((y - .28f) * 4f))
                else blend(s.sky, s.low, smooth(y))
            var seed = index * 0x1F123BB5 + 13
            for (i in 0 until width) {
                val x = (i + .5f) / width
                val rgb = when (s.form) {
                    Form.BLOOM -> bloom(x, y, base)
                    Form.RIDGE -> ridge(i, x, y, base)
                    Form.ORBS -> {
                        val back = orb(base, x - .87f, (y - .38f) * aspect, .37f, s.a)
                        val front = orb(back, x - .12f, (y - .79f) * aspect, .64f, s.b)
                        orb(front, x - .81f, (y - .85f) * aspect, .18f, s.a)
                    }
                    Form.VEIL -> veil(x, y, base)
                    Form.RING -> ring(x, y, base)
                }
                // A tiny, repeatable film texture to break up gradient banding, including in previews.
                seed = seed * 1664525 + 1013904223
                val grain = (seed ushr 29) - ((seed ushr 19) and 7)
                val r = ((rgb ushr 16) + grain).coerceIn(0, 255)
                val g = (((rgb ushr 8) and 255) + grain).coerceIn(0, 255)
                val b = ((rgb and 255) + grain).coerceIn(0, 255)
                out[i] = (255 shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
    }
}
