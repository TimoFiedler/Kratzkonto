package de.timofiedler.kratzkonto.kern

import java.security.MessageDigest

/** Alles, was zwischen den Handys abgeglichen wird. Höhere [rev] gewinnt, bei Gleichstand entscheidet [by]. */
interface Eintrag {
    val schluessel: String
    val rev: Long
    val by: String
}

data class Person(
    val id: String,
    val name: String,
    val emoji: String,
    override val rev: Long,
    override val by: String,
) : Eintrag {
    override val schluessel get() = "P:$id"
}

/** Startguthaben. person = "*" gilt für alle, die keinen eigenen Wert haben. */
data class Startwert(
    val person: String,
    val sek: Long,
    val von: String,
    override val rev: Long,
    override val by: String,
) : Eintrag {
    override val schluessel get() = "S:$person"
}

data class Buchung(
    val id: String,
    /** Wer gekratzt hat, bekommt die Zeit gutgeschrieben. */
    val kratzer: String,
    val beginn: Long,
    val sek: Long,
    val notiz: String = "",
    val geloescht: Boolean = false,
    /** Dauer beim ersten Buchen, damit man sieht, was geändert wurde. */
    val urSek: Long = sek,
    /** Wer die letzte Änderung gemacht hat. */
    val von: String,
    override val rev: Long,
    override val by: String,
) : Eintrag {
    override val schluessel get() = "B:$id"
    val bearbeitet get() = rev > 1
}

/** Läuft beim anderen gerade die Stoppuhr? Wird nur angezeigt, nie gebucht. */
data class Live(val kratzer: String, val seit: Long, val bisher: Long, val laeuft: Boolean, val gemeldet: Long)

data class Daten(
    val code: String = "",
    val server: String = STANDARD_SERVER,
    val geraet: String = "",
    val ich: String = "",
    val wunschName: String = "",
    val wunschEmoji: String = "",
    /** Code eingegeben, aber noch nichts vom anderen Handy gehört (oder Konto schon voll). */
    val wartet: Boolean = false,
    val personen: Map<String, Person> = emptyMap(),
    val start: Map<String, Startwert> = emptyMap(),
    val buchungen: Map<String, Buchung> = emptyMap(),
    val offen: Set<String> = emptySet(),
    val hallo: Boolean = false,
    val seit: String = "all",
    /** Zuletzt gelesene Nachrichten: ntfy stellt welche aus derselben Sekunde gern doppelt zu. */
    val gesehen: List<String> = emptyList(),
    val letzterAbruf: Long = 0,
    val versuche: Int = 0,
    val live: Live? = null,
) {
    val angemeldet get() = code.isNotEmpty() && !wartet
    val meine get() = personen[ich]
    val andere get() = personen.values.firstOrNull { it.id != ich }

    fun startVon(p: String) = (start[p] ?: start["*"])?.sek ?: 0L

    fun saldo(p: String): Long =
        startVon(p) + gueltige().sumOf { if (it.kratzer == p) it.sek else -it.sek }

    fun gekratzt(p: String): Long = gueltige().filter { it.kratzer == p }.sumOf { it.sek }

    fun gueltige() = buchungen.values.filter { !it.geloescht }

    fun auszug() = gueltige().sortedByDescending { it.beginn }

    fun alle(): List<Eintrag> = personen.values + start.values + buchungen.values

    /** Gleiche Prüfsumme auf beiden Handys = beide Konten sind auf demselben Stand. */
    fun pruefsumme(): String {
        val text = alle().map { "${it.schluessel}|${it.rev}|${it.by}" }.sorted().joinToString("\n")
        return MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).take(6)
            .joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val STANDARD_SERVER = "https://ntfy.sh"
        const val MAX_SEK = 24 * 3600L
    }
}

sealed interface Ereignis {
    data class Neu(val b: Buchung) : Ereignis
    data class Geaendert(val alt: Buchung, val neu: Buchung) : Ereignis
    data class Geloescht(val b: Buchung) : Ereignis
    data class Zurueckgeholt(val b: Buchung) : Ereignis
    data class StartGeaendert(val person: String, val alt: Long, val neu: Long) : Ereignis
    data class Beigetreten(val p: Person) : Ereignis
    data class Juckt(val person: String, val text: String) : Ereignis
}
