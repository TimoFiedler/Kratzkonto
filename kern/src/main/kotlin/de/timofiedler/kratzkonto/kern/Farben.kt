package de.timofiedler.kratzkonto.kern

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

enum class Modus(val text: String) { SYSTEM("Wie Handy"), HELL("Hell"), DUNKEL("Dunkel"), SCHWARZ("Schwarz") }

/** Was sich in den Einstellungen verstellen lässt. Farben als ARGB. */
data class Aussehen(
    val haupt: Int = PALETTEN[0].haupt,
    val zweit: Int = PALETTEN[0].zweit,
    val toenung: Float = 0.6f,
    val modus: Modus = Modus.SYSTEM,
) {
    fun alsText() = "$haupt|$zweit|$toenung|${modus.name}"

    companion object {
        fun aus(s: String?) = runCatching {
            val f = s!!.split('|')
            Aussehen(f[0].toInt(), f[1].toInt(), f[2].toFloat(), Modus.valueOf(f[3]))
        }.getOrDefault(Aussehen())
    }
}

data class Palette(val name: String, val haupt: Int, val zweit: Int)

private fun f(rgb: Int) = rgb or (0xFF shl 24)

val PALETTEN = listOf(
    Palette("Kiefer", f(0x1F6B4E), f(0xE07A3F)),
    Palette("Sparbuch", f(0xC2342B), f(0x2C5F7C)),
    Palette("Tinte", f(0x2A4B9B), f(0xE3A21A)),
    Palette("Rote Bete", f(0x9A2456), f(0x3E8E7E)),
    Palette("Senf", f(0xC98A00), f(0x5B4A8A)),
    Palette("Lagune", f(0x007E8A), f(0xE2607A)),
    Palette("Heidekraut", f(0x7B4FA3), f(0x6E9B3B)),
    Palette("Schiefer", f(0x46525E), f(0xC96B3C)),
)

/** Farbrechnung ohne Android, damit sie sich normal testen lässt. */
object Ton {
    fun hsl(c: Int): FloatArray {
        val r = (c shr 16 and 255) / 255f
        val g = (c shr 8 and 255) / 255f
        val b = (c and 255) / 255f
        val hi = max(r, max(g, b))
        val lo = min(r, min(g, b))
        val l = (hi + lo) / 2
        if (hi == lo) return floatArrayOf(0f, 0f, l)
        val d = hi - lo
        val s = d / (1 - abs(2 * l - 1))
        val h = when (hi) {
            r -> (g - b) / d + if (g < b) 6 else 0
            g -> (b - r) / d + 2
            else -> (r - g) / d + 4
        } * 60
        return floatArrayOf(h, s.coerceIn(0f, 1f), l)
    }

    fun farbe(h: Float, s: Float, l: Float): Int {
        val c = (1 - abs(2 * l - 1)) * s
        val x = c * (1 - abs(h / 60 % 2 - 1))
        val m = l - c / 2
        val (r, g, b) = when ((h / 60).toInt() % 6) {
            0 -> Triple(c, x, 0f)
            1 -> Triple(x, c, 0f)
            2 -> Triple(0f, c, x)
            3 -> Triple(0f, x, c)
            4 -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        fun k(v: Float) = ((v + m) * 255).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (k(r) shl 16) or (k(g) shl 8) or k(b)
    }

    private fun helligkeit(c: Int): Double {
        fun k(v: Int): Double {
            val x = v / 255.0
            return if (x <= 0.03928) x / 12.92 else ((x + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * k(c shr 16 and 255) + 0.7152 * k(c shr 8 and 255) + 0.0722 * k(c and 255)
    }

    fun kontrast(a: Int, b: Int): Double {
        val x = helligkeit(a)
        val y = helligkeit(b)
        return (max(x, y) + 0.05) / (min(x, y) + 0.05)
    }

    /** Schiebt die Farbe so weit ins Helle oder Dunkle, bis man sie auf dem Grund lesen kann. */
    fun lesbar(c: Int, grund: Int, ziel: Double = 4.5): Int {
        val (h, s, l0) = hsl(c)
        val richtung = if (helligkeit(grund) > 0.18) -0.01f else 0.01f
        var l = l0
        while (kontrast(farbe(h, s, l), grund) < ziel && l in 0.01f..0.99f) l += richtung
        return farbe(h, s, l.coerceIn(0f, 1f))
    }

    fun schriftAuf(c: Int): Int {
        val hell = 0xFFFFFFFF.toInt()
        val (h, s, _) = hsl(c)
        val dunkel = farbe(h, s * 0.5f, 0.08f)
        return if (kontrast(hell, c) >= 4.5 || kontrast(hell, c) >= kontrast(dunkel, c)) hell else dunkel
    }
}

/** Alle Flächen und Schriften der App, abgeleitet aus zwei Farben. */
data class Farbsatz(
    val grund: Int, val flaeche: Int, val flaeche2: Int, val linie: Int, val schrift: Int, val leise: Int,
    val haupt: Int, val aufHaupt: Int, val zweit: Int, val aufZweit: Int, val hauptText: Int, val zweitText: Int,
    val dunkel: Boolean,
) {
    companion object {
        fun aus(a: Aussehen, dunkel: Boolean): Farbsatz {
            val (h, s0, _) = Ton.hsl(a.haupt)
            val t = a.toenung * min(1f, s0 * 2)
            val schwarz = a.modus == Modus.SCHWARZ
            fun g(s: Float, l: Float) = Ton.farbe(h, (s * t).coerceIn(0f, 1f), l)
            val grund = if (schwarz) g(0f, 0f) else if (dunkel) g(.32f, .085f) else g(.55f, .955f)
            val flaeche = if (schwarz) g(.25f, .07f) else if (dunkel) g(.28f, .13f) else g(.7f, .988f)
            val flaeche2 = if (dunkel) g(.26f, .19f) else g(.45f, .905f)
            return Farbsatz(
                grund = grund, flaeche = flaeche, flaeche2 = flaeche2,
                linie = if (dunkel) g(.2f, .28f) else g(.3f, .82f),
                schrift = if (dunkel) g(.3f, .94f) else g(.5f, .11f),
                leise = Ton.lesbar(if (dunkel) g(.15f, .66f) else g(.25f, .4f), flaeche2),
                haupt = a.haupt, aufHaupt = Ton.schriftAuf(a.haupt),
                zweit = a.zweit, aufZweit = Ton.schriftAuf(a.zweit),
                hauptText = Ton.lesbar(a.haupt, flaeche2), zweitText = Ton.lesbar(a.zweit, flaeche2),
                dunkel = dunkel,
            )
        }
    }
}
