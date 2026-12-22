package de.timofiedler.kratzkonto.kern

import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import de.timofiedler.kratzkonto.alt.Ereignis as AltesEreignis
import de.timofiedler.kratzkonto.alt.Kontobuch as AltesBuch

/** Alles, was mit 1.1.0 dazugekommen ist, und das Zusammenspiel mit dem echten Kern von 1.0.0. */
class NeuesTest {
    private var uhr = 1_800_000_000_000L
    private var mini: MiniNtfy? = null
    private val server by lazy {
        System.getenv("NTFY_URL")?.takeIf { it.isNotEmpty() } ?: MiniNtfy().also { mini = it }.url
    }

    @After fun aufraeumen() { mini?.close() }

    private fun datei() = File.createTempFile("konto", ".txt").also { it.delete(); it.deleteOnExit() }
    private fun buch(f: File = datei()) = Kontobuch(f, { uhr })
    private fun warte() = Thread.sleep(System.getenv("NTFY_PAUSE")?.toLong() ?: 0)
    private fun Kontobuch.raus() { senden(); warte() }
    private fun AltesBuch.raus() { senden(); warte() }

    private fun rund(vararg b: Kontobuch): List<Ereignis> {
        val e = mutableListOf<Ereignis>()
        repeat(4) { b.forEach { e += it.abholen(); it.raus() } }
        return e
    }

    private fun paar(): Pair<Kontobuch, Kontobuch> {
        val t = buch(); val h = buch()
        t.eroeffnen("Timo", "🐻", 600, 300, server); t.raus()
        h.beitreten(t.daten.code, "Hanna", "🦊", server)
        rund(h, t)
        return t to h
    }

    // ---- Überweisen, bewerten, jucken ----

    @Test fun sync_ueberweisen() {
        val (t, h) = paar()
        assertTrue("beide wissen, was der andere kann", t.daten.andereKannMehr && h.daten.andereKannMehr)
        val b = t.ueberweisen(120, " Für den Abwasch ")!!; t.raus()
        assertEquals(listOf(Ereignis.Neu(b)), h.abholen())
        assertEquals("Für den Abwasch", h.daten.buchungen[b.id]!!.notiz)
        assertEquals(480, h.daten.saldo(t.daten.ich)); assertEquals(420, h.daten.saldo(h.daten.ich))
        assertEquals("zählt nicht als gekratzt", 0, h.daten.gekratzt(h.daten.ich))
        h.aendern(b.id, h.daten.ich, b.beginn, 60, "halb"); h.raus()
        assertTrue(t.abholen().single() is Ereignis.Geaendert)
        assertEquals(Buchung.UEBERWEISUNG, t.daten.buchungen[b.id]!!.art)
        assertEquals(540, t.daten.saldo(t.daten.ich))
        t.loeschen(b.id); rund(t, h)
        assertEquals(600, h.daten.saldo(t.daten.ich))
    }

    @Test fun alleineLaesstSichNichtsUeberweisen() {
        val t = buch(); t.eroeffnen("Timo", "🐻", 0, 0, "x")
        assertNull(t.ueberweisen(60, "")); assertTrue(t.daten.leer)
    }

    @Test fun sync_bewerten() {
        val (t, h) = paar()
        val b = h.buchen(h.daten.ich, uhr, 300); rund(h, t)
        h.bewerten(b.id, 5)
        assertTrue("sich selbst bewerten gilt nicht", h.daten.bewertungen.isEmpty())
        t.bewerten(b.id, 4); t.raus()
        assertEquals(listOf(Ereignis.Bewertet(b, 4)), h.abholen())
        // Gleichzeitig ändern und bewerten: Beides bleibt.
        t.bewerten(b.id, 9); h.aendern(b.id, h.daten.ich, uhr, 200, "")
        val e = rund(t, h)
        assertTrue(e.any { it is Ereignis.Bewertet && it.krallen == 5 }); assertTrue(e.any { it is Ereignis.Geaendert })
        assertEquals(5, h.daten.krallen(b)); assertEquals(200, t.daten.buchungen[b.id]!!.sek)
        assertEquals(t.daten.pruefsummeVoll(), h.daten.pruefsummeVoll())
        t.bewerten(b.id, 5)
        assertTrue("gleiche Note verschickt nichts", t.daten.offen.isEmpty())
        h.aendern(b.id, t.daten.ich, uhr, 200, ""); rund(h, t)
        assertEquals("Kratzer getauscht, Krallen weg", 0, t.daten.krallen(t.daten.buchungen[b.id]!!))
        val geschenk = t.ueberweisen(60, "")!!; rund(t, h)
        h.bewerten(geschenk.id, 3); assertNull(h.daten.bewertungen[geschenk.id])
    }

    @Test fun sync_juckenMitPunktUndAntwort() {
        val (t, h) = paar()
        t.jucken("Linkes Schulterblatt", Punkt(300, 450)); t.raus()
        assertEquals(listOf(Ereignis.Juckt(t.daten.ich, "Linkes Schulterblatt", Punkt(300, 450))), h.abholen())
        assertEquals(Punkt(300, 450), h.daten.juckreiz!!.punkt)
        h.antworten(Antwort.GLEICH); h.raus()
        assertEquals(Juckreiz.Stand.GLEICH, h.daten.juckreiz!!.stand)
        assertEquals(listOf(Ereignis.Geantwortet(h.daten.ich, Antwort.GLEICH)), t.abholen())
        t.antworten(Antwort.START)
        assertFalse("auf den eigenen Hilferuf antwortet man nicht", t.zuSenden)
        assertTrue(h.daten.juckreiz!!.frisch(uhr)); assertFalse(h.daten.juckreiz!!.frisch(uhr + 3 * 3600_000L))
        t.jucken("alt"); uhr += 5 * 3600_000L; t.raus()
        assertTrue("alte Hilferufe interessieren keinen mehr", h.abholen().isEmpty())
    }

    @Test fun neueFelderUeberlebenDenNeustart() {
        val (t, h) = paar()
        val f = datei()
        val b = h.buchen(h.daten.ich, uhr, 60); rund(h, t)
        t.ueberweisen(30, "x"); t.bewerten(b.id, 3); t.jucken("da", Punkt(1, 2))
        f.writeText(Format.schreiben(t.daten))
        assertEquals(t.daten, Kontobuch(f).daten)
        t.jucken("irgendwo")
        assertEquals(t.daten, Format.lesen(Format.schreiben(t.daten)))
    }

    // ---- Kurzcode ----

    private fun wirt(einladung: String, ziffern: String = Kurzcode.neu()): Triple<Gastgeber, CountDownLatch, Thread> {
        val g = Gastgeber(server, einladung, ziffern)
        val auf = CountDownLatch(1); val weg = CountDownLatch(1)
        val t = thread(isDaemon = true) { runCatching { g.bedienen({ auf.countDown() }, { weg.countDown() }) } }
        assertTrue(auf.await(10, TimeUnit.SECONDS))
        return Triple(g, weg, t)
    }

    private val angebot = Angebot(Code.neu(), "https://ntfy.beispiel.de", "Timo")
    private val link = "https://x/#${angebot.code}&server=${angebot.server}&n=Timo"

    @Test fun sync_kurzcodeUebergibtDieEinladung() {
        val (g, weg, t) = wirt(link)
        assertEquals(Gast.Ergebnis.Da(angebot), Gast(server, g.ziffern).holen())
        assertTrue(weg.await(5, TimeUnit.SECONDS))
        // Das zweite Gerät mit denselben Ziffern geht leer aus.
        assertEquals(Gast.Ergebnis.Vergeben, Gast(server, g.ziffern).holen())
        g.trennen(); t.join(60_000)
        assertFalse(t.isAlive)
    }

    @Test fun sync_kurzcodeFalschOderAbgelaufen() {
        val (g, weg, _) = wirt(link)
        val falsch = Kurzcode.neu().let { if (it == g.ziffern) "000000" else it }
        assertEquals(Gast.Ergebnis.KeineAntwort, Gast(server, falsch).holen(1500))
        assertEquals(1, weg.count)
        g.trennen()
        assertEquals("Einladung ist zu", Gast.Ergebnis.KeineAntwort, Gast(server, g.ziffern).holen(1500))
    }

    @Test fun sync_serverSiehtBeimKurzcodeNichts() {
        val (g, _, _) = wirt(link)
        Gast(server, g.ziffern).holen(); warte()
        val roh = Leitung(server, Kurzcode.kanal(g.ziffern)).abholen("all").joinToString("\n") { it.text }
        assertTrue(roh.lines().size >= 2)
        for (s in listOf(angebot.code, Code.normal(angebot.code), g.ziffern, "Timo")) {
            assertFalse(roh.contains(s))
            assertFalse(roh.contains(Kurzcode.b64(s.toByteArray()).dropLast(2)))
        }
        g.trennen()
    }

    @Test fun kurzcodeLaesstSichNichtsUnterschieben() {
        val g = Gastgeber("http://127.0.0.1:9", link, "123456")
        assertNull(g.antworten("")); assertNull(g.antworten("H123"))
        assertNull(g.antworten("H" + "A".repeat(Kurzcode.SCHLUESSEL_LAENGE)))
        val gast = Kurzcode.Seite("123456")
        val a = g.antworten("H" + gast.oeffentlich)!!
        assertEquals("doppelt zugestellt, gleiche Antwort", a, g.antworten("H" + gast.oeffentlich))
        val rest = a.drop(1 + Kurzcode.MARKE_LAENGE)
        val wirtKey = rest.take(Kurzcode.SCHLUESSEL_LAENGE); val geheim = rest.drop(Kurzcode.SCHLUESSEL_LAENGE)
        assertEquals(link, gast.entschluesseln(geheim, wirtKey))
        val fremder = Kurzcode.Seite("123456")
        assertThrows(java.security.GeneralSecurityException::class.java) { fremder.entschluesseln(geheim, wirtKey) }
        // Der falsche Kurzcode passt selbst mit dem richtigen Schlüsselpaar nicht.
        assertTrue(g.antworten("H" + fremder.oeffentlich)!!.startsWith("N"))
        repeat(10) { g.antworten("H" + fremder.oeffentlich) }
        assertNull("irgendwann ist Ruhe", g.antworten("H" + fremder.oeffentlich))
    }

    @Test fun kurzcodeLaeuftAb() {
        val g = Gastgeber("http://127.0.0.1:9", link, "123456", uhr + Kurzcode.GILT_MS) { uhr }
        uhr += Kurzcode.GILT_MS
        assertNull(g.antworten("H" + Kurzcode.Seite("123456").oeffentlich))
        uhr--
        assertNotNull(g.antworten("H" + Kurzcode.Seite("123456").oeffentlich))
    }

    @Test fun kurzcodeSchreibweisen() {
        repeat(200) { assertEquals(6, Kurzcode.neu().length) }
        assertEquals("012345", Kurzcode.lesen(" 012 345 ")); assertEquals("012 345", Kurzcode.huebsch("012345"))
        assertNull(Kurzcode.lesen("12345")); assertNull(Kurzcode.lesen("12a456")); assertNull(Kurzcode.lesen("٠١٢٣٤٥"))
    }

    @Test fun kurzcodeOhneNetzMeldetSich() {
        assertThrows(IOException::class.java) { Gast("http://127.0.0.1:9", "123456").holen(2000) }
    }

    // ---- Sicherung ----

    @Test fun sync_sicherungWiederherstellen() {
        val (t, h) = paar()
        val b = t.buchen(t.daten.ich, uhr, 100, "Tab\tund\nZeile"); rund(t, h)
        val text = Sicherung.schreiben(t.daten, uhr)
        // Danach ging das Leben weiter
        h.aendern(b.id, t.daten.ich, uhr, 150, "geändert"); h.buchen(h.daten.ich, uhr, 40); rund(h, t)

        val neu = buch()
        neu.wiederherstellen(Sicherung.lesen(text.replace("\n", "\r\n")))
        assertFalse("erst sagen, wer man ist", neu.daten.angemeldet); assertNotEquals(t.daten.geraet, neu.daten.geraet)
        neu.uebernehmen(t.daten.ich)
        assertEquals("schon vor dem Abgleich benutzbar", 700, neu.daten.saldo(neu.daten.ich))
        val e = rund(neu, h)
        assertTrue("die alte Sicherung macht auf dem anderen Handy nichts kaputt: $e", e.none { it is Ereignis.Geaendert && it.neu.sek == 100L })
        assertEquals(h.daten.buchungen, neu.daten.buchungen); assertEquals(150, h.daten.buchungen[b.id]!!.sek)
        assertEquals(h.daten.pruefsummeVoll(), neu.daten.pruefsummeVoll())
        assertTrue(neu.daten.andereKannMehr)
    }

    @Test fun sync_beideHandysWegBeideSpielenDieselbeSicherungEin() {
        val (t, h) = paar()
        t.buchen(t.daten.ich, uhr, 100); rund(t, h)
        val text = Sicherung.schreiben(t.daten, uhr)
        val a = buch(); val b = buch()
        a.wiederherstellen(Sicherung.lesen(text)); b.wiederherstellen(Sicherung.lesen(text))
        rund(a, b)
        a.uebernehmen(t.daten.ich); b.uebernehmen(h.daten.ich)
        rund(a, b)
        assertEquals("Timo", a.daten.meine!!.name); assertEquals("Hanna", b.daten.meine!!.name)
        assertTrue(a.daten.andereKannMehr && b.daten.andereKannMehr)
        a.ueberweisen(60, ""); rund(a, b)
        assertEquals(640, b.daten.saldo(t.daten.ich))
    }

    @Test fun sicherungOhneZweitePersonGehtDirektWeiter() {
        val t = buch(); t.eroeffnen("Timo", "🐻", 600, 300, "x")
        val neu = buch(); neu.wiederherstellen(Sicherung.lesen(Sicherung.schreiben(t.daten, uhr)))
        assertTrue(neu.daten.angemeldet); assertEquals("Timo", neu.daten.meine!!.name)
    }

    @Test fun sync_umzugWartetAufBeideLeute() {
        val (t, _) = paar()
        val neu = buch(); neu.beitreten(t.daten.code, "", "", "http://127.0.0.1:9")
        val nurTimo = Geheim(t.daten.code).verschluesseln(Format.zeile("K1", "fremd", "0", 1) + "\n" + Format.schreiben(t.daten.meine!!))
        neu.verarbeiten(neu.daten.geraet, listOf(Post("x", nurTimo)))
        assertEquals("keine dritte Person erfinden", 1, neu.daten.personen.size); assertFalse(neu.daten.angemeldet)
    }

    @Test fun kaputteSicherungFaelltAuf() {
        val t = buch(); t.eroeffnen("Timo", "🐻", 600, 300, "x"); t.buchen(t.daten.ich, uhr, 5)
        val gut = Sicherung.schreiben(t.daten, uhr)
        assertEquals(t.daten.pruefsummeVoll(), Sicherung.lesen(gut).pruefsummeVoll())
        for (schlecht in listOf("", "Einkaufszettel", gut.dropLast(30), gut.replace("Timo", "Tim"), gut.lines().first()))
            assertThrows(Sicherung.Kaputt::class.java) { Sicherung.lesen(schlecht) }
        val leer = Sicherung.schreiben(Daten(), uhr)
        assertThrows(Sicherung.Kaputt::class.java) { Sicherung.lesen(leer) }
    }

    // ---- 1.0.0 ----

    /** Vom Kern aus dem Tag v1.0.0 geschrieben und seitdem unverändert. */
    private fun datei100() = datei().also { f ->
        javaClass.getResourceAsStream("/konto-1.0.0.txt")!!.use { i -> f.outputStream().use(i::copyTo) }
    }

    @Test fun dateiVon100WirdGelesen() {
        val f = datei100(); val alt = de.timofiedler.kratzkonto.alt.Format.lesen(f.readText())
        val b = buch(f); val d = b.daten
        assertTrue(d.angemeldet)
        assertEquals("Timo", d.meine!!.name); assertEquals("Hanna", d.andere!!.name)
        assertEquals(4, d.buchungen.size); assertEquals(3, d.gueltige().size)
        assertEquals(alt.pruefsumme(), d.pruefsumme())
        assertEquals(alt.saldo(alt.ich), d.saldo(d.ich)); assertEquals(alt.gekratzt(alt.ich), d.gekratzt(d.ich))
        assertEquals(alt.offen, d.offen); assertEquals(alt.gesehen, d.gesehen); assertEquals(alt.seit, d.seit)
        assertEquals("Links\tunten\nund \\ quer", d.auszug().first { "quer" in it.notiz }.notiz)
        assertTrue("sagt dem anderen Handy Bescheid", d.hallo); assertFalse(d.andereKannMehr)
        b.buchen(d.ich, uhr, 10)
        assertEquals(b.daten, buch(f).daten)
    }

    @Test fun sync_altGegenNeuUndDannBeideNeu() {
        val fAlt = datei()
        val h = AltesBuch(fAlt, { uhr }); val fNeu = datei()
        val tAlt = AltesBuch(fNeu, { uhr })
        fun altRund() = repeat(3) { h.abholen(); h.raus(); tAlt.abholen(); tAlt.raus() }
        tAlt.eroeffnen("Timo", "🐻", 600, 300, server); tAlt.raus()
        h.beitreten(tAlt.daten.code, "Hanna", "🦊", server); altRund()
        tAlt.buchen(tAlt.daten.ich, uhr, 60, "vorher"); altRund()

        // Nur Timo aktualisiert.
        val t = buch(fNeu)
        fun rund(): List<AltesEreignis> {
            val e = mutableListOf<AltesEreignis>()
            repeat(4) { t.abholen(); t.raus(); e += h.abholen(); h.raus() }
            return e
        }
        assertTrue("das Update selbst löst keine Meldung aus", rund().isEmpty())
        assertFalse(t.daten.andereKannMehr)
        val b = h.buchen(h.daten.ich, uhr, 200, "von alt"); rund()
        t.aendern(b.id, h.daten.ich, uhr, 210, "von neu")
        assertTrue(rund().single() is AltesEreignis.Geaendert)
        t.jucken("Nacken", Punkt(500, 250))
        assertEquals(AltesEreignis.Juckt(t.daten.ich, "Nacken"), rund().single())
        assertEquals(h.daten.pruefsumme(), t.daten.pruefsumme())
        assertEquals(h.daten.saldo(t.daten.ich), t.daten.saldo(t.daten.ich))

        // Die Oberfläche sperrt das hier. Falls es trotzdem passiert, muss der Kontostand stimmen.
        val u = t.ueberweisen(30, "Geschenk")!!; t.bewerten(b.id, 5); rund()
        assertEquals(h.daten.saldo(t.daten.ich), t.daten.saldo(t.daten.ich))
        h.aendern(u.id, h.daten.ich, uhr, 45, "von alt geändert"); rund()
        assertEquals("Überweisung bleibt Überweisung", Buchung.UEBERWEISUNG, t.daten.buchungen[u.id]!!.art)
        fun anzahl() = t.leitung().abholen("all").size
        val vorher = anzahl(); rund(); rund()
        assertTrue("kein endloses Hin und Her", anzahl() - vorher <= 1)

        // Jetzt zieht Hanna nach.
        val neu = buch(fAlt)
        val e = rund(neu, t)
        assertTrue(t.daten.andereKannMehr && neu.daten.andereKannMehr)
        assertEquals(t.daten.buchungen, neu.daten.buchungen); assertEquals(t.daten.bewertungen, neu.daten.bewertungen)
        assertEquals(t.daten.pruefsummeVoll(), neu.daten.pruefsummeVoll())
        assertTrue("nur die Bewertung war ihr neu: $e", e.all { it is Ereignis.Bewertet })
        val danach = anzahl(); rund(neu, t); rund(neu, t)
        assertTrue(anzahl() - danach <= 1)
    }

    @Test fun sync_altTrittNeuBeiUndUmgekehrt() {
        val t = buch(); t.eroeffnen("Timo", "🐻", 600, 300, server); t.raus()
        val h = AltesBuch(datei(), { uhr })
        h.beitreten(t.daten.code, "Hanna", "🦊", server)
        repeat(3) { h.abholen(); h.raus(); t.abholen(); t.raus() }
        assertEquals("Hanna", t.daten.andere!!.name); assertFalse(t.daten.andereKannMehr)

        val a = AltesBuch(datei(), { uhr }); a.eroeffnen("Alt", "🐻", 600, 300, server); a.raus()
        val n = buch(); n.beitreten(a.daten.code, "Neu", "🦊", server)
        repeat(3) { n.abholen(); n.raus(); a.abholen(); a.raus() }
        assertEquals("Neu", a.daten.andere!!.name); assertEquals(a.daten.pruefsumme(), n.daten.pruefsumme())
    }

    @Test fun sync_umzugAufNeuesHandyKenntDieStufe() {
        val (t, h) = paar()
        val neu = buch(); neu.beitreten(t.daten.code, "", "", server)
        rund(neu, t); assertFalse(neu.daten.angemeldet)
        neu.uebernehmen(h.daten.ich); rund(neu, t)
        assertTrue(neu.daten.angemeldet && neu.daten.andereKannMehr && t.daten.andereKannMehr)
        assertEquals("Hanna", neu.daten.meine!!.name)
    }

    /** 1.1.0 hat einen anderen Schlüssel als 1.0.0, also muss die alte App runter. Die Handys retten sich gegenseitig das Konto. */
    @Test fun nacheinanderUmsteigenOhneVerlust() {
        val m = MiniNtfy().also { mini = it }; val server = m.url
        val t = AltesBuch(datei(), { uhr }); val h = AltesBuch(datei(), { uhr })
        t.eroeffnen("Timo", "🐻", 600, 300, server); t.senden()
        h.beitreten(t.daten.code, "Hanna", "🦊", server)
        fun alt() = repeat(3) { h.abholen(); h.senden(); t.abholen(); t.senden() }
        alt()
        repeat(120) { n -> (if (n % 2 == 0) t else h).let { it.buchen(it.daten.ich, uhr - n * 3_600_000L, 60L + n, "Schulterblatt, Nummer $n") } }
        alt()
        val soll = h.daten
        assertEquals(120, soll.buchungen.size); assertEquals(t.daten.pruefsumme(), soll.pruefsumme())
        m.vergessen(); assertTrue(h.leitung().abholen("all").isEmpty())

        // Timo löscht 1.0.0, installiert 1.1.0 und tippt den alten Code ein. Einen Namen fragt die App dabei auch.
        val t2 = buch(); t2.beitreten(soll.code, "Timo", "🐻", server)
        repeat(4) { t2.abholen(); t2.senden(); h.abholen(); h.senden() }
        assertFalse("erst sagen, wer man ist", t2.daten.angemeldet); assertEquals(2, t2.daten.personen.size)
        t2.uebernehmen(soll.andere!!.id)
        repeat(3) { t2.abholen(); t2.senden(); h.abholen(); h.senden() }
        assertEquals(soll.pruefsumme(), t2.daten.pruefsumme()); assertEquals(soll.pruefsumme(), h.daten.pruefsumme())
        m.vergessen()

        // Danach Hanna, diesmal über "Neues Handy verbinden".
        val h2 = buch(); h2.beitreten(soll.code, "", "", server); rund(h2, t2)
        h2.uebernehmen(soll.ich); rund(h2, t2)
        assertEquals(soll.pruefsumme(), h2.daten.pruefsumme()); assertEquals(soll.pruefsumme(), t2.daten.pruefsumme())
        assertEquals(soll.saldo(soll.ich), h2.daten.saldo(h2.daten.ich))
        assertTrue(h2.daten.andereKannMehr && t2.daten.andereKannMehr)
    }

    /** Liegt auf dem Server nur noch eine Umbenennung, sieht das Konto kurz so aus, als wäre ein Platz frei. */
    @Test fun umsteigenMitResten() {
        val m = MiniNtfy().also { mini = it }; val server = m.url
        val t = AltesBuch(datei(), { uhr }); val h = AltesBuch(datei(), { uhr })
        t.eroeffnen("Timo", "🐻", 600, 300, server); t.senden()
        h.beitreten(t.daten.code, "Hanna", "🦊", server)
        fun alt() = repeat(4) { h.abholen(); h.senden(); t.abholen(); t.senden() }
        alt(); t.buchen(t.daten.ich, uhr, 60, "Kopf"); alt(); m.vergessen()
        h.profil("Hanna B.", "🐝"); h.senden()
        assertEquals("nur die Umbenennung", 1, h.leitung().abholen("all").size)

        val t2 = buch(); t2.beitreten(h.daten.code, "Timo", "🐻", server)
        repeat(4) { t2.abholen(); t2.senden(); h.abholen(); h.senden() }
        assertFalse(t2.daten.angemeldet)
        assertEquals(setOf("Timo", "Hanna B."), t2.daten.personen.values.map { it.name }.toSet())
        t2.uebernehmen(h.daten.andere!!.id)
        repeat(3) { t2.abholen(); t2.senden(); h.abholen(); h.senden() }
        assertEquals(h.daten.pruefsumme(), t2.daten.pruefsumme()); assertEquals(1, t2.daten.buchungen.size)
    }
}
