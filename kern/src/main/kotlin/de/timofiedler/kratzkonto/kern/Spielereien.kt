package de.timofiedler.kratzkonto.kern

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class Rang(val name: String, val abSek: Long)

data class Stempel(val zeichen: String, val name: String, val wofuer: String, val geschafft: Boolean)

object Spielereien {
    val raenge = listOf(
        Rang("Frischling", 0),
        Rang("Kratzlehrling", 15 * 60),
        Rang("Fingerfertig", 60 * 60),
        Rang("Gesellenstück", 3 * 3600),
        Rang("Bärentatze", 8 * 3600),
        Rang("Meisterhand", 20 * 3600),
        Rang("Rückenministerium", 50 * 3600),
    )

    fun rang(sek: Long) = raenge.last { sek >= it.abSek }
    fun naechster(sek: Long) = raenge.firstOrNull { sek < it.abSek }

    fun stempel(d: Daten, person: String, zone: ZoneId = ZoneId.systemDefault()): List<Stempel> {
        val meine = d.sitzungen().filter { it.kratzer == person }
        fun stunde(b: Buchung) = Instant.ofEpochMilli(b.beginn).atZone(zone).hour
        return listOf(
            Stempel("1.", "Eröffnet", "Einmal gekratzt", meine.isNotEmpty()),
            Stempel("30", "Ausdauer", "30 Minuten am Stück", meine.any { it.sek >= 1800 }),
            Stempel("☾\uFE0E", "Nachtschicht", "Zwischen 23 und 4 Uhr", meine.any { stunde(it) >= 23 || stunde(it) < 4 }),
            Stempel("☀\uFE0E", "Frühdienst", "Zwischen 5 und 8 Uhr", meine.any { stunde(it) in 5..7 }),
            Stempel("7", "Stammkraft", "Sieben Tage in Folge", laengsteSerie(meine, zone) >= 7),
            Stempel("‹1", "Alibi", "Unter einer Minute", meine.any { it.sek < 60 }),
            Stempel("60", "Volle Stunde", "Eine Stunde am Stück", meine.any { it.sek >= 3600 }),
            Stempel("50", "Routine", "Fünfzig Mal gekratzt", meine.size >= 50),
            Stempel("5", "Volle Pranke", "Fünf Krallen bekommen", meine.any { d.krallen(it) == 5 }),
            Stempel("+", "Spendabel", "Zeit verschenkt", d.gueltige().any { !it.gekratzt && it.kratzer != person }),
            Stempel("↔\uFE0E", "Ortskundig", "Fünf verschiedene Stellen", meine.mapNotNull { Ruecken.finden(it.notiz) }.distinct().size >= 5),
            Stempel("×2", "Doppelschicht", "Zweimal an einem Tag", meine.groupBy { Instant.ofEpochMilli(it.beginn).atZone(zone).toLocalDate() }.any { it.value.size >= 2 }),
        )
    }

    fun laengsteSerie(b: List<Buchung>, zone: ZoneId): Int {
        var best = 0
        var lauf = 0
        var vorher: LocalDate? = null
        b.map { Instant.ofEpochMilli(it.beginn).atZone(zone).toLocalDate() }.distinct().sorted().forEach {
            lauf = if (vorher?.plusDays(1) == it) lauf + 1 else 1
            best = maxOf(best, lauf)
            vorher = it
        }
        return best
    }

    val juckreize = listOf(
        "Mein Rücken juckt. Dringend.",
        "Ich möchte etwas abheben.",
        "Nur fünf Minuten. Ehrlich.",
        "Komme nicht selber hin.",
    )

    val stellen = listOf("Schulterblatt", "Ganz oben", "Unten links", "Kopf", "Zum Einschlafen", "Ja, genau da")

    /** Taucht auf, wenn man lange genug auf der Karte herumkratzt. */
    val sprueche = listOf(
        "Hier ist nichts drunter. Weitermachen.",
        "Das zählt leider nicht als Arbeitszeit.",
        "Die Karte dankt. Dein Konto nicht.",
        "Kein Rubbellos.",
        "Bisschen weiter links.",
        "Guthaben wird nicht verzinst.",
        "Du könntest auch einen echten Rücken nehmen.",
    )
}

object Dauer {
    /** 3:07 oder 1:02:09 */
    fun uhr(sek: Long): String {
        val s = kotlin.math.abs(sek)
        val h = s / 3600
        val m = s % 3600 / 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s % 60) else "%d:%02d".format(m, s % 60)
    }

    fun konto(sek: Long) = (if (sek < 0) "−" else "") + uhr(sek)
    fun mitVorzeichen(sek: Long) = (if (sek < 0) "−" else "+") + uhr(sek)

    /** Für Sätze: "5 Minuten", "1 Std. 10 Min." */
    fun satz(sek: Long): String {
        val s = kotlin.math.abs(sek)
        val h = s / 3600
        val m = s % 3600 / 60
        val r = s % 60
        return when {
            h > 0 -> "$h Std." + if (m > 0) " $m Min." else ""
            m == 0L -> if (r == 1L) "1 Sekunde" else "$r Sekunden"
            r == 0L -> if (m == 1L) "1 Minute" else "$m Minuten"
            else -> "$m Min. $r Sek."
        }
    }
}
