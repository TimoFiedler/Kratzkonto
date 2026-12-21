package de.timofiedler.kratzkonto.kern

/** Rechnet mit der Uhrzeit statt mit einem Zähler. Läuft also weiter, auch wenn Android die App beendet. */
data class Stoppuhr(
    val kratzer: String = "",
    val begonnen: Long = 0,
    val seit: Long = 0,
    val bisherMs: Long = 0,
    val laeuft: Boolean = false,
    val zielSek: Long = 0,
) {
    val aktiv get() = begonnen > 0

    fun ms(jetzt: Long) = bisherMs + if (laeuft) (jetzt - seit).coerceAtLeast(0) else 0
    fun sek(jetzt: Long) = ms(jetzt) / 1000

    fun start(jetzt: Long) =
        if (laeuft) this else copy(begonnen = if (aktiv) begonnen else jetzt, seit = jetzt, laeuft = true)

    fun pause(jetzt: Long) = copy(bisherMs = ms(jetzt), laeuft = false)
    fun zurueck() = copy(begonnen = 0, seit = 0, bisherMs = 0, laeuft = false)

    fun alsText() = listOf(kratzer, begonnen, seit, bisherMs, laeuft, zielSek).joinToString("|")

    companion object {
        fun aus(s: String?): Stoppuhr = runCatching {
            val f = s!!.split('|')
            Stoppuhr(f[0], f[1].toLong(), f[2].toLong(), f[3].toLong(), f[4].toBoolean(), f[5].toLong())
        }.getOrDefault(Stoppuhr())
    }
}
