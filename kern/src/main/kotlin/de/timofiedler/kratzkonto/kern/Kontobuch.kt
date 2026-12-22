package de.timofiedler.kratzkonto.kern

import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * Hält das Konto, speichert jede Änderung sofort und gleicht mit dem anderen Handy ab.
 *
 * Geändert wird immer zuerst lokal. Was noch nicht verschickt ist, steht in [Daten.offen] und geht raus,
 * sobald Netz da ist. Passt die mitgeschickte Prüfsumme danach nicht, schicken sich beide ihren
 * kompletten Stand. So ist es egal, wer wie lange offline war.
 */
class Kontobuch(
    private val datei: File,
    private val jetzt: () -> Long = System::currentTimeMillis,
    private val geaendert: (Daten) -> Unit = {},
) {
    private val schloss = Any()
    private val sendeschloss = Any()
    private val eilig = ArrayDeque<String>()

    @Volatile var daten: Daten = laden()
        private set

    private fun laden(): Daten = try {
        if (datei.exists()) Format.lesen(datei.readText()).let {
            // Frisch von einer älteren Version aktualisiert: dem anderen Handy sagen, was wir jetzt können.
            if (it.code.isNotEmpty() && it.stufe < Daten.STUFE) it.copy(stufe = Daten.STUFE, hallo = true) else it
        } else Daten()
    } catch (e: RuntimeException) {
        // Kaputte Datei nicht überschreiben, vielleicht ist noch was zu retten.
        datei.copyTo(File(datei.path + ".kaputt"), overwrite = true)
        Daten()
    }

    private fun setzen(neu: Daten) {
        if (neu == daten) return
        daten = neu
        val tmp = File(datei.path + ".neu")
        FileOutputStream(tmp).use {
            it.write(Format.schreiben(neu).toByteArray())
            it.fd.sync() // Sonst kann nach einem Absturz eine leere Datei übrig bleiben
        }
        if (!tmp.renameTo(datei)) throw IOException("Konto konnte nicht gespeichert werden")
        geaendert(neu)
    }

    private inline fun <T> gesperrt(f: () -> T): T = synchronized(schloss) { f() }

    private fun ablegen(e: Eintrag) = setzen(einsetzen(daten, e).let { it.copy(offen = it.offen + e.schluessel, versuche = 0) })

    private fun einsetzen(d: Daten, e: Eintrag): Daten = when (e) {
        is Person -> d.copy(personen = d.personen + (e.id to e))
        is Startwert -> d.copy(start = d.start + (e.person to e))
        is Buchung -> d.copy(buchungen = d.buchungen + (e.id to e))
        is Bewertung -> d.copy(bewertungen = d.bewertungen + (e.buchung to e))
        else -> d
    }

    // ---- Konto eröffnen und beitreten ----

    fun eroeffnen(name: String, emoji: String, startIch: Long, startAndere: Long, server: String) = gesperrt {
        val geraet = Geheim.id()
        val ich = Geheim.id()
        val p = Person(ich, name.trim(), emoji, 1, geraet)
        val s = listOf(Startwert(ich, startIch, ich, 1, geraet), Startwert("*", startAndere, ich, 1, geraet))
        setzen(
            Daten(
                code = Code.neu(), server = server, geraet = geraet, ich = ich,
                personen = mapOf(ich to p), start = s.associateBy { it.person },
                offen = (s.map { it.schluessel } + p.schluessel).toSet(),
            )
        )
    }

    fun beitreten(code: String, name: String, emoji: String, server: String) = gesperrt {
        eilig.clear()
        setzen(
            Daten(
                code = Code.huebsch(code), server = server, geraet = Geheim.id(), wunschName = name.trim(),
                wunschEmoji = emoji, wartet = true, hallo = true,
            )
        )
    }

    /** Neues Handy: Das Konto hat schon zwei Leute, und eine davon bin ich. */
    fun uebernehmen(person: String) = gesperrt {
        if (person in daten.personen) setzen(daten.copy(ich = person, wartet = false, hallo = true))
    }

    /**
     * Sicherung einspielen. Zählt als neues Gerät, alles Weitere klärt der normale Abgleich.
     * Bei zwei Leuten muss man danach sagen, wer man ist: Vielleicht spielen gerade beide dieselbe Datei ein.
     */
    fun wiederherstellen(d: Daten) = gesperrt {
        eilig.clear()
        setzen(
            d.copy(
                geraet = Geheim.id(), ich = if (d.personen.size > 1) "" else d.ich, wartet = d.personen.size > 1, wunschName = "", hallo = true, seit = "all", gesehen = emptyList(), letzterAbruf = 0,
                versuche = 0, live = null, juckreiz = null, stufe = Daten.STUFE, stufen = emptyMap(),
                offen = d.alle().map { it.schluessel }.toSet()
            )
        )
    }

    fun verlassen() = gesperrt {
        eilig.clear()
        setzen(Daten())
    }

    // ---- Buchen ----

    fun buchen(kratzer: String, beginn: Long, sek: Long, notiz: String = ""): Buchung = gesperrt {
        val s = sek.coerceIn(1, Daten.MAX_SEK)
        Buchung(Geheim.id(), kratzer, beginn, s, notiz.trim().take(200), false, s, daten.ich, 1, daten.geraet)
            .also(::ablegen)
    }

    /** Zeit verschenken. Der Kontostand rechnet wie beim Kratzen, darum stimmt er auch mit 1.0.0 überein. */
    fun ueberweisen(sek: Long, zweck: String): Buchung? = gesperrt {
        val an = daten.andere ?: return@gesperrt null
        val s = sek.coerceIn(1, Daten.MAX_SEK)
        Buchung(
            Geheim.id(), an.id, jetzt(), s, zweck.trim().take(200), false, s, daten.ich, 1, daten.geraet,
            Buchung.UEBERWEISUNG
        ).also(::ablegen)
    }

    /** Bewerten darf nur, wer gekratzt wurde. */
    fun bewerten(id: String, krallen: Int) = gesperrt {
        val b = daten.buchungen[id] ?: return@gesperrt
        if (!b.gekratzt || b.geloescht || b.kratzer == daten.ich) return@gesperrt
        val alt = daten.bewertungen[id]
        val k = krallen.coerceIn(1, 5)
        if (alt?.krallen != k) ablegen(Bewertung(id, k, daten.ich, (alt?.rev ?: 0) + 1, daten.geraet))
    }

    fun aendern(id: String, kratzer: String, beginn: Long, sek: Long, notiz: String) = gesperrt {
        val alt = daten.buchungen[id] ?: return@gesperrt
        val neu = alt.copy(
            kratzer = kratzer, beginn = beginn, sek = sek.coerceIn(1, Daten.MAX_SEK), notiz = notiz.trim().take(200)
        )
        if (neu != alt) ablegen(neu.copy(rev = alt.rev + 1, by = daten.geraet, von = daten.ich))
    }

    fun loeschen(id: String, weg: Boolean = true) = gesperrt {
        val alt = daten.buchungen[id] ?: return@gesperrt
        if (alt.geloescht != weg)
            ablegen(alt.copy(geloescht = weg, rev = alt.rev + 1, by = daten.geraet, von = daten.ich))
    }

    fun profil(name: String, emoji: String) = gesperrt {
        val alt = daten.meine ?: return@gesperrt
        val neu = alt.copy(name = name.trim().take(24), emoji = emoji)
        if (neu != alt && neu.name.isNotEmpty()) ablegen(neu.copy(rev = alt.rev + 1, by = daten.geraet))
    }

    fun startguthaben(person: String, sek: Long) = gesperrt {
        if (daten.startVon(person) == sek) return@gesperrt
        val rev = (daten.start[person]?.rev ?: 0) + 1
        ablegen(Startwert(person, sek.coerceIn(-Daten.MAX_SEK, Daten.MAX_SEK), daten.ich, rev, daten.geraet))
    }

    // ---- Kurzlebiges: landet nicht im Konto ----

    fun stoppuhrMelden(kratzer: String, seit: Long, bisher: Long, laeuft: Boolean) = gesperrt {
        eilig.removeAll { it.startsWith("L\t") }
        eilig += Format.zeile("L", kratzer, seit, bisher, if (laeuft) 1 else 0, jetzt())
    }

    fun jucken(text: String, punkt: Punkt? = null) = gesperrt {
        eilig.removeAll { it.startsWith("J\t") }
        eilig += if (punkt == null) Format.zeile("J", daten.ich, text, jetzt())
        else Format.zeile("J", daten.ich, text, jetzt(), punkt.x, punkt.y)
        setzen(daten.copy(juckreiz = Juckreiz(daten.ich, text, punkt, jetzt())))
    }

    /** Auf den Hilferuf vom anderen Handy reagieren. */
    fun antworten(a: Antwort) = gesperrt {
        val j = daten.juckreiz?.takeIf { it.person != daten.ich } ?: return@gesperrt
        eilig.removeAll { it.startsWith("A\t") }
        eilig += Format.zeile("A", daten.ich, a, jetzt())
        setzen(daten.copy(juckreiz = j.copy(stand = if (a == Antwort.GLEICH) Juckreiz.Stand.GLEICH else Juckreiz.Stand.ERLEDIGT)))
    }

    /** Ist gekratzt und gebucht, dann muss auch die Stelle nicht mehr vorgeschlagen werden. */
    fun juckreizVergessen() = gesperrt { setzen(daten.copy(juckreiz = null)) }

    // ---- Abgleich ----

    fun hallo() = gesperrt { if (daten.code.isNotEmpty()) setzen(daten.copy(hallo = true, versuche = 0)) }

    fun allesNochmal() = gesperrt { setzen(daten.copy(offen = daten.alle().map { it.schluessel }.toSet())) }

    val zuSenden get() = gesperrt { daten.code.isNotEmpty() && (daten.offen.isNotEmpty() || daten.hallo || eilig.isNotEmpty()) }

    fun leitung(d: Daten = daten) = Leitung(d.server.trimEnd('/'), Geheim(d.code).kanal)

    /** Schickt alles Offene. Wirft IOException, wenn kein Netz da ist; dann bleibt es einfach offen. */
    fun senden() = synchronized(sendeschloss) {
        while (zuSenden) {
            val stand = daten
            val geheim = Geheim(stand.code)
            val leitung = leitung(stand)
            val schnell = gesperrt { eilig.toList() }
            val eintraege = stand.alle().filter { it.schluessel in stand.offen }
            val pakete = packen(geheim, stand, schnell + eintraege.map(Format::schreiben))
            pakete.forEach(leitung::senden)
            gesperrt {
                eilig.removeAll(schnell.toSet())
                if (daten.geraet == stand.geraet) {
                    // Was sich während des Sendens nochmal geändert hat, bleibt offen.
                    val raus = eintraege.filter { e -> daten.alle().any { it == e } }.map { it.schluessel }.toSet()
                    val waisen = stand.offen - eintraege.map { it.schluessel }.toSet()
                    setzen(daten.copy(offen = daten.offen - raus - waisen, hallo = daten.hallo && !stand.hallo))
                }
            }
        }
    }

    private fun packen(g: Geheim, d: Daten, zeilen: List<String>): List<String> {
        val summe = d.pruefsumme()
        val voll = d.pruefsummeVoll()
        fun paket(z: List<String>, letztes: Boolean): List<String> {
            // Ab Feld 4 neu in 1.1.0, ältere Versionen lesen nur die ersten vier.
            val kopf = Format.zeile(
                "K1", d.geraet, summe, if (letztes) 1 else 0,
                Daten.STUFE, voll, if (d.wartet) "" else d.ich, d.stufen[d.andere?.id] ?: 0
            )
            val s = g.verschluesseln((listOf(kopf) + z).joinToString("\n"))
            if (s.length <= MAX_PAKET || z.size < 2) return listOf(s)
            val halb = z.size / 2
            return paket(z.take(halb), false) + paket(z.drop(halb), letztes)
        }
        return paket(zeilen, true)
    }

    fun abholen(): List<Ereignis> {
        val stand = daten
        if (stand.code.isEmpty()) return emptyList()
        return verarbeiten(stand.geraet, leitung(stand).abholen(stand.seit))
    }

    /**
     * Mischt Nachrichten ein und meldet, was die andere Person getan hat. [geraet] ist bei jedem Beitritt neu:
     * Eine alte Verbindung kann so nicht mehr in ein inzwischen neu eingerichtetes Konto schreiben.
     */
    fun verarbeiten(geraet: String, allePost: List<Post>): List<Ereignis> = gesperrt {
        if (daten.geraet != geraet || daten.code.isEmpty()) return@gesperrt emptyList()
        val post = allePost.filter { it.id !in daten.gesehen }
        val geheim = Geheim(daten.code)
        val ereignisse = mutableListOf<Ereignis>()
        val leise = daten.wartet
        var d = daten
        var gleich: ((Daten) -> Boolean)? = null
        for (p in post) {
            val zeilen = geheim.entschluesseln(p.text)?.lines() ?: continue
            val kopf = Format.felder(zeilen[0])
            if (kopf.size < 4 || kopf[0] != "K1" || kopf[1] == d.geraet) continue
            val stufe = kopf.getOrNull(4)?.toIntOrNull() ?: 1
            val wer = kopf.getOrNull(6).orEmpty()
            if (stufe > 1 && wer.isNotEmpty() && wer != d.ich) {
                if (d.stufen[wer] != stufe) d = d.copy(stufen = (d.stufen + (wer to stufe)).entries.toList().takeLast(6).associate { it.toPair() })
                // Das andere Handy weiß noch nicht, was wir können. Einmal antworten reicht.
                if (!d.wartet && (kopf.getOrNull(7)?.toIntOrNull() ?: 0) < Daten.STUFE) d = d.copy(hallo = true)
            }
            for (z in zeilen.drop(1)) {
                val f = Format.felder(z)
                when (f[0]) {
                    "L" -> runCatching { Live(f[1], f[2].toLong(), f[3].toLong(), f[4] == "1", f[5].toLong()) }
                        .getOrNull()?.let { d = d.copy(live = it) }
                    "J" -> if (!leise && f.size > 3 && jetzt() - (f[3].toLongOrNull() ?: 0) < Juckreiz.HALTBAR) {
                        val j = Juckreiz(f[1], f[2].take(120), Format.punkt(f, 4), minOf(jetzt(), f[3].toLong()))
                        d = d.copy(juckreiz = j)
                        ereignisse += Ereignis.Juckt(j.person, j.text, j.punkt)
                    }
                    "A" -> if (!leise && f.size > 3 && jetzt() - (f[3].toLongOrNull() ?: 0) < Juckreiz.HALTBAR)
                        Antwort.entries.firstOrNull { it.name == f[2] }?.let { ereignisse += Ereignis.Geantwortet(f[1], it) }
                    else -> Format.lesen(f)?.let { e -> d = mischen(d, e, ereignisse) }
                }
            }
            if (kopf[3] == "1") {
                val voll = kopf.getOrNull(5).orEmpty()
                gleich = if (voll.isNotEmpty()) { x -> x.pruefsummeVoll() == voll } else { x -> x.pruefsumme() == kopf[2] }
            }
        }
        d = d.copy(
            seit = post.lastOrNull()?.id ?: d.seit, letzterAbruf = jetzt(),
            gesehen = (d.gesehen + post.map { it.id }).takeLast(100)
        )
        // Ohne Wunschnamen zieht nur jemand um. Dann warten, bis beide Leute geladen sind.
        // Und erst die Prüfsumme sagt, ob der zweite Platz frei ist oder nur noch nicht alles angekommen.
        if (d.wartet && d.personen.size == 1 && d.wunschName.isNotEmpty() && gleich?.invoke(d) == true) {
            val ich = Person(Geheim.id(), d.wunschName, d.wunschEmoji, 1, d.geraet)
            d = d.copy(ich = ich.id, wartet = false, personen = d.personen + (ich.id to ich), offen = d.offen + ich.schluessel)
        } else if (!d.wartet && gleich != null) {
            d = when {
                gleich(d) -> d.copy(versuche = 0)
                d.versuche < MAX_VERSUCHE ->
                    d.copy(versuche = d.versuche + 1, offen = d.alle().map { it.schluessel }.toSet())
                else -> d
            }
        }
        setzen(d)
        if (leise) emptyList() else ereignisse
    }

    private fun mischen(d: Daten, roh: Eintrag, ereignisse: MutableList<Ereignis>): Daten {
        // 1.0.0 lässt die Art weg. Einmal Überweisung bleibt Überweisung, egal wer sie danach bearbeitet.
        val neu = if (roh is Buchung && roh.art.isEmpty()) roh.copy(art = d.buchungen[roh.id]?.art.orEmpty()) else roh
        val alt: Eintrag? = when (neu) {
            is Person -> d.personen[neu.id]
            is Startwert -> d.start[neu.person]
            is Buchung -> d.buchungen[neu.id]
            is Bewertung -> d.bewertungen[neu.buchung]
            else -> return d
        }
        if (neu is Person && alt == null && d.personen.size >= 2) return d // Es gibt nur zwei Plätze.
        if (neu is Buchung && alt is Buchung && alt.art.isEmpty() && neu.art.isNotEmpty() && neu.rev == alt.rev && neu.by == alt.by)
            return einsetzen(d, neu) // Gleicher Stand, uns fehlte nur die Art.
        if (alt != null && (neu.rev < alt.rev || neu.rev == alt.rev && neu.by <= alt.by)) return d
        when (neu) {
            is Person -> if (alt == null) ereignisse += Ereignis.Beigetreten(neu)
            is Startwert -> if (neu.von != d.ich && d.startVon(neu.person) != neu.sek)
                ereignisse += Ereignis.StartGeaendert(neu.person, d.startVon(neu.person), neu.sek)
            is Bewertung -> if (neu.von != d.ich) d.buchungen[neu.buchung]?.let {
                if ((alt as Bewertung?)?.krallen != neu.krallen && !it.geloescht) ereignisse += Ereignis.Bewertet(it, neu.krallen)
            }
            is Buchung -> if (neu.von != d.ich) {
                val a = alt as Buchung?
                when {
                    a == null -> if (!neu.geloescht) ereignisse += Ereignis.Neu(neu)
                    neu.geloescht && !a.geloescht -> ereignisse += Ereignis.Geloescht(neu)
                    !neu.geloescht && a.geloescht -> ereignisse += Ereignis.Zurueckgeholt(neu)
                    !neu.geloescht -> ereignisse += Ereignis.Geaendert(a, neu)
                }
            }
        }
        return einsetzen(d, neu).let { it.copy(offen = it.offen - neu.schluessel) }
    }

    private companion object {
        const val MAX_PAKET = 3900 // ntfy macht ab 4096 Bytes einen Dateianhang daraus
        const val MAX_VERSUCHE = 4
    }
}
