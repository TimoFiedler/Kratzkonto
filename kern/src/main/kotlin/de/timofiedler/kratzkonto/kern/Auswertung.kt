package de.timofiedler.kratzkonto.kern

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Der Rücken von hinten gesehen, links ist also auch in echt links. */
object Ruecken {
    private const val MITTE = 500

    fun stelle(p: Punkt): String {
        val links = p.x < MITTE
        val abstand = kotlin.math.abs(p.x - MITTE)
        return when {
            p.y < 190 -> "Kopf"
            p.y < 290 && abstand < 140 -> "Nacken"
            p.y < 370 && abstand >= 140 -> if (links) "Linke Schulter" else "Rechte Schulter"
            p.y >= 480 && abstand > 345 -> if (links) "Linker Arm" else "Rechter Arm"
            p.y < 580 -> if (abstand < 70) "Zwischen den Schulterblättern" else if (links) "Linkes Schulterblatt" else "Rechtes Schulterblatt"
            p.y < 780 -> if (abstand < 90) "Rückenmitte" else if (links) "Linke Seite" else "Rechte Seite"
            else -> if (abstand < 90) "Kreuz" else if (links) "Unten links" else "Unten rechts"
        }
    }

    /** Längere Namen zuerst, sonst würde "Schulterblatt" alles schlucken. */
    private val bekannt = listOf(
        "Zwischen den Schulterblättern", "Linkes Schulterblatt", "Rechtes Schulterblatt", "Linke Schulter", "Rechte Schulter",
        "Rückenmitte", "Linke Seite", "Rechte Seite", "Unten links", "Unten rechts", "Schulterblatt", "Ganz oben", "Linker Arm", "Rechter Arm", "Nacken",
        "Kreuz", "Kopf",
    ).sortedByDescending { it.length }

    /** Sucht in einer Notiz nach einer Stelle, die es auf dem Rücken gibt. */
    fun finden(notiz: String): String? = bekannt.firstOrNull { notiz.contains(it, ignoreCase = true) }
}

object Auswertung {
    data class Tag(val tag: LocalDate, val sek: Map<String, Long>)

    fun Buchung.tag(zone: ZoneId): LocalDate = Instant.ofEpochMilli(beginn).atZone(zone).toLocalDate()

    /** Die letzten sieben Tage, der heutige steht hinten. */
    fun woche(d: Daten, heute: LocalDate, zone: ZoneId): List<Tag> {
        val nachTag = d.sitzungen().groupBy { it.tag(zone) }
        return (6L downTo 0L).map { heute.minusDays(it) }.map { t ->
            Tag(t, nachTag[t].orEmpty().groupBy { it.kratzer }.mapValues { (_, b) -> b.sumOf { it.sek } })
        }
    }

    fun laengste(d: Daten) = d.sitzungen().maxWithOrNull(compareBy({ it.sek }, { it.beginn }))

    /** Wo [person] am häufigsten gekratzt wird. Bei Gleichstand zählt die Stelle, die zuletzt dran war. */
    fun lieblingsstelle(d: Daten, person: String): String? = d.sitzungen().filter { it.kratzer != person }
        .mapNotNull { b -> Ruecken.finden(b.notiz)?.let { it to b.beginn } }
        .groupBy({ it.first }, { it.second })
        .maxWithOrNull(compareBy({ it.value.size }, { it.value.max() }))?.key

    /** Durchschnitt der Krallen, die [person] fürs Kratzen bekommen hat. */
    fun krallen(d: Daten, person: String): Double? =
        d.sitzungen().filter { it.kratzer == person }.map(d::krallen).filter { it > 0 }.takeIf { it.isNotEmpty() }?.average()
}

object Version {
    private val TAG = Regex("\"tag_name\"\\s*:\\s*\"v?(\\d+\\.\\d+\\.\\d+)\"")

    /** Liest die Versionsnummer aus der Antwort der GitHub-API. */
    fun ausAntwort(json: String) = TAG.find(json)?.groupValues?.get(1)

    fun neuer(neu: String, alt: String): Boolean {
        fun zahlen(s: String) = s.split('.').map { it.toIntOrNull() ?: 0 }
        val (a, b) = zahlen(neu) to zahlen(alt)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }
}
