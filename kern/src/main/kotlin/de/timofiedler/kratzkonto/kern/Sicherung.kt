package de.timofiedler.kratzkonto.kern

import java.security.MessageDigest

/** Das komplette Konto als Textdatei. Enthält den Code, gehört also nicht in fremde Hände. */
object Sicherung {
    private const val KOPF = "KRATZKONTO-SICHERUNG"

    class Kaputt(grund: String) : Exception(grund)

    fun schreiben(d: Daten, zeit: Long): String {
        // Den Abgleich betrifft das alles nicht mehr, wenn die Datei irgendwann eingespielt wird.
        val inhalt = Format.zeile(KOPF, 1, zeit) + "\n" + Format.schreiben(
            d.copy(offen = emptySet(), gesehen = emptyList(), seit = "all", juckreiz = null, live = null)
        )
        return inhalt + "\n" + Format.zeile("ENDE", summe(inhalt)) + "\n"
    }

    /** Wirft [Kaputt] mit einer Meldung, die man so anzeigen kann. */
    fun lesen(text: String): Daten {
        val t = text.removePrefix("\uFEFF").replace("\r", "").trimEnd('\n', ' ')
        if (!t.startsWith("$KOPF\t")) throw Kaputt("Das ist keine Sicherung von Kratzkonto.")
        val schluss = t.lastIndexOf('\n')
        val ende = Format.felder(t.substring(schluss + 1))
        if (schluss < 0 || ende.getOrNull(0) != "ENDE" || ende.getOrNull(1) != summe(t.substring(0, schluss)))
            throw Kaputt("Die Datei ist unvollständig oder wurde verändert.")
        val d = try {
            Format.lesen(t.substring(0, schluss).substringAfter('\n'))
        } catch (_: RuntimeException) {
            throw Kaputt("Die Datei lässt sich nicht lesen.")
        }
        if (Code.normal(d.code).length != 16 || d.ich !in d.personen) throw Kaputt("In der Datei steckt kein fertiges Konto.")
        return d
    }

    private fun summe(s: String) =
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).take(8).joinToString("") { "%02x".format(it) }
}
