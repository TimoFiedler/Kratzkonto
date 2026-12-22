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
    /** Leer = gekratzt, [UEBERWEISUNG] = verschenkt. Version 1.0.0 kennt das Feld nicht und schickt es nicht mit. */
    val art: String = "",
) : Eintrag {
    override val schluessel get() = "B:$id"
    val bearbeitet get() = rev > 1
    val gekratzt get() = art.isEmpty()

    companion object {
        const val UEBERWEISUNG = "U"
    }
}

/** 1 bis 5 Krallen. Eigener Datensatz, damit Bewerten und Ändern sich nicht gegenseitig überschreiben. */
data class Bewertung(
    val buchung: String,
    val krallen: Int,
    val von: String,
    override val rev: Long,
    override val by: String,
) : Eintrag {
    override val schluessel get() = "W:$buchung"
}

/** Wo es juckt, von 0 bis 1000 auf dem gezeichneten Rücken. */
data class Punkt(val x: Int, val y: Int)

/** Der letzte Hilferuf, eigener oder fremder. Gehört nicht zum Konto. */
data class Juckreiz(val person: String, val text: String, val punkt: Punkt?, val zeit: Long, val stand: Stand = Stand.OFFEN) {
    enum class Stand { OFFEN, GLEICH, ERLEDIGT }

    fun frisch(jetzt: Long) = jetzt - zeit in -HALTBAR..HALTBAR

    companion object {
        const val HALTBAR = 2 * 3600_000L
    }
}

enum class Antwort { START, GLEICH, SPAETER }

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
    val bewertungen: Map<String, Bewertung> = emptyMap(),
    /** Mit welcher [STUFE] diese Datei zuletzt geschrieben wurde. */
    val stufe: Int = STUFE,
    /** Was die Handys der einzelnen Personen können, soweit sie es schon gesagt haben. */
    val stufen: Map<String, Int> = emptyMap(),
    val juckreiz: Juckreiz? = null,
) {
    val angemeldet get() = code.isNotEmpty() && !wartet
    val meine get() = personen[ich]
    val andere get() = personen.values.firstOrNull { it.id != ich }

    /** Hat das andere Handy mindestens 1.1.0? Vorher gibt es kein Überweisen und kein Bewerten. */
    val andereKannMehr get() = (stufen[andere?.id] ?: 1) >= 2

    /** Noch niemand dabei und nichts gebucht: Das Konto kann weg, wenn stattdessen eine Einladung kommt. */
    val leer get() = !wartet && andere == null && buchungen.isEmpty()

    fun startVon(p: String) = (start[p] ?: start["*"])?.sek ?: 0L

    fun saldo(p: String): Long =
        startVon(p) + gueltige().sumOf { if (it.kratzer == p) it.sek else -it.sek }

    fun gekratzt(p: String): Long = sitzungen().filter { it.kratzer == p }.sumOf { it.sek }

    fun gueltige() = buchungen.values.filter { !it.geloescht }

    /** Echtes Kratzen, ohne Überweisungen. */
    fun sitzungen() = gueltige().filter { it.gekratzt }

    /** Zählt nur von der gekratzten Person. Wird der Kratzer nachträglich getauscht, verfällt die Bewertung. */
    fun krallen(b: Buchung) = bewertungen[b.id]?.takeIf { it.von != b.kratzer }?.krallen ?: 0

    fun auszug() = gueltige().sortedByDescending { it.beginn }

    private fun stamm(): List<Eintrag> = personen.values + start.values + buchungen.values
    fun alle(): List<Eintrag> = stamm() + bewertungen.values

    private fun summe(zeilen: List<String>) =
        MessageDigest.getInstance("SHA-256").digest(zeilen.sorted().joinToString("\n").toByteArray()).take(6)
            .joinToString("") { "%02x".format(it) }

    /**
     * Gleiche Prüfsumme auf beiden Handys = beide Konten sind auf demselben Stand.
     * Diese hier rechnet wie 1.0.0 und darf sich deshalb nie ändern.
     */
    fun pruefsumme() = summe(stamm().map { "${it.schluessel}|${it.rev}|${it.by}" })

    /** Dasselbe mit allem, was 1.0.0 nicht kennt. Gilt nur zwischen zwei neuen Handys. */
    fun pruefsummeVoll() =
        summe(alle().map { "${it.schluessel}|${it.rev}|${it.by}|${(it as? Buchung)?.art.orEmpty()}" })

    companion object {
        const val STANDARD_SERVER = "https://ntfy.sh"
        const val MAX_SEK = 24 * 3600L

        /** Was diese App kann, steht in jeder Nachricht. 1.0.0 schickt nichts und gilt als 1. */
        const val STUFE = 2
    }
}

sealed interface Ereignis {
    data class Neu(val b: Buchung) : Ereignis
    data class Geaendert(val alt: Buchung, val neu: Buchung) : Ereignis
    data class Geloescht(val b: Buchung) : Ereignis
    data class Zurueckgeholt(val b: Buchung) : Ereignis
    data class StartGeaendert(val person: String, val alt: Long, val neu: Long) : Ereignis
    data class Beigetreten(val p: Person) : Ereignis
    data class Juckt(val person: String, val text: String, val punkt: Punkt? = null) : Ereignis
    data class Geantwortet(val person: String, val antwort: Antwort) : Ereignis
    data class Bewertet(val b: Buchung, val krallen: Int) : Ereignis
}
