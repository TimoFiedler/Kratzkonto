package de.timofiedler.kratzkonto.kern

import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.net.URL

/**
 * Zwei Kontobücher als zwei Handys. Normalerweise läuft dazwischen [MiniNtfy];
 * ist NTFY_URL gesetzt, geht es über einen richtigen ntfy-Server.
 */
class KernTest {
    private var uhr = 1_800_000_000_000L

    private fun buch(): Kontobuch {
        val f = File.createTempFile("konto", ".txt").also { it.delete(); it.deleteOnExit() }
        return Kontobuch(f, { uhr })
    }


    private fun verbinden(server: String): Pair<Kontobuch, Kontobuch> {
        val timo = buch(); val hanna = buch()
        timo.eroeffnen("Timo", "🐻", 600, 300, server)
        timo.raus()
        hanna.beitreten(timo.daten.code.lowercase(), "Hanna", "🦊", server)
        rund(hanna, timo)
        return timo to hanna
    }

    private fun rund(vararg b: Kontobuch): List<Ereignis> {
        val e = mutableListOf<Ereignis>()
        repeat(3) { b.forEach { e += it.abholen(); it.raus() } }
        return e
    }

    /** ntfy.sh schreibt gesammelt in seinen Speicher. Erst danach findet man die Nachricht beim Abholen. */
    private fun Kontobuch.raus() {
        senden()
        Thread.sleep(System.getenv("NTFY_PAUSE")?.toLong() ?: 0)
    }

    private var mini: MiniNtfy? = null

    private fun server(): String =
        System.getenv("NTFY_URL")?.takeIf { it.isNotEmpty() } ?: MiniNtfy().also { mini = it }.url

    @After fun aufraeumen() { mini?.close() }

    @Test fun beispielAusDerAufgabe() {
        val t = buch()
        t.eroeffnen("Timo", "🐻", 600, 300, "x")
        val h = Person("H", "Hanna", "🦊", 1, "g2")
        val d = t.daten.copy(personen = t.daten.personen + ("H" to h))
        val b = Buchung("b", "H", uhr, 300, von = "H", rev = 1, by = "g2")
        val nach = d.copy(buchungen = mapOf("b" to b))
        assertEquals(600, d.saldo(d.ich)); assertEquals(300, d.saldo("H"))
        assertEquals(300, nach.saldo(d.ich)); assertEquals(600, nach.saldo("H"))
    }

    @Test fun codeWirdInNachrichtGefunden() {
        val c = Code.neu()
        assertEquals(19, c.length)
        assertEquals(c, Code.finden("Hey, hier ist mein Code:\n$c\nBis dann, dein Timo"))
        assertEquals(c, Code.finden(c.lowercase().replace("-", "")))
        assertEquals(c, Code.finden(" ${c.replace("-", " ")} "))
        assertEquals(c, Code.finden("kratzkonto://beitreten?code=$c"))
        assertNull(Code.finden("Dies sind vier Wort ohne Code"))
        assertNull(Code.finden("1234-5678"))
    }

    @Test fun verschluesselungHaeltDicht() {
        val c = Code.neu(); val g = Geheim(c)
        val text = "Rücken 🐻\t" + "x".repeat(5000)
        assertEquals(text, Geheim(c.lowercase()).entschluesseln(g.verschluesseln(text)))
        assertNull(Geheim(Code.neu()).entschluesseln(g.verschluesseln(text)))
        val s = g.verschluesseln("hallo").toCharArray()
        s[20] = if (s[20] == 'A') 'B' else 'A'
        assertNull(g.entschluesseln(String(s)))
        assertNull(g.entschluesseln("")); assertNull(g.entschluesseln("%%%"))
    }

    @Test fun formatUeberlebtSonderzeichen() {
        val b = Buchung("1", "a", 1, 2, "Tab\tNeue\nZeile \\t \\ ende\\", true, 9, "b", 3, "g")
        assertEquals(b, Format.lesen(Format.felder(Format.schreiben(b))))
        assertNull(Format.lesen(listOf("B", "1")))
        assertNull(Format.lesen(listOf("Z", "neu")))
    }

    @Test fun bleibtNachNeustartErhalten() {
        val f = File.createTempFile("konto", ".txt").also { it.delete() }
        val a = Kontobuch(f); a.eroeffnen("Timo", "🐻", 600, 300, "x")
        a.buchen(a.daten.ich, uhr, 77, "Test\nZeile")
        assertEquals(a.daten, Kontobuch(f).daten)
        f.writeText("K\tkaputt")
        assertEquals(Daten(), Kontobuch(f).daten)
        assertTrue(File(f.path + ".kaputt").exists())
    }

    @Test fun sync_koppelnBuchenAendernLoeschen() {
        val (t, h) = verbinden(server())
        assertTrue(h.daten.angemeldet)
        assertEquals("Hanna", t.daten.andere!!.name); assertEquals("Timo", h.daten.andere!!.name)
        val ti = t.daten.ich; val ha = h.daten.ich
        assertEquals(600, h.daten.saldo(ti)); assertEquals(300, t.daten.saldo(ha))

        val b = h.buchen(ha, uhr, 300, "Schulterblatt"); h.raus()
        assertEquals(listOf(Ereignis.Neu(b)), t.abholen())
        assertEquals(300, t.daten.saldo(ti)); assertEquals(600, t.daten.saldo(ha))

        t.aendern(b.id, ha, uhr, 120, "war kürzer"); t.raus()
        val e = h.abholen().single() as Ereignis.Geaendert
        assertEquals(300, e.alt.sek); assertEquals(120, e.neu.sek); assertEquals(300, e.neu.urSek)
        assertEquals(480, h.daten.saldo(ti))

        h.loeschen(b.id); h.raus()
        assertTrue(t.abholen().single() is Ereignis.Geloescht)
        assertEquals(600, t.daten.saldo(ti))
        h.loeschen(b.id, false); h.raus()
        assertTrue(t.abholen().single() is Ereignis.Zurueckgeholt)
        t.jucken("Hilfe"); t.raus()
        assertEquals(listOf(Ereignis.Juckt(ti, "Hilfe")), h.abholen())
        t.startguthaben(ha, 900); t.raus()
        assertEquals(listOf(Ereignis.StartGeaendert(ha, 300, 900)), h.abholen())
        assertTrue(rund(t, h).isEmpty())
        assertEquals(t.daten.pruefsumme(), h.daten.pruefsumme())
    }

    @Test fun sync_beideOfflineGeaendert() {
        val (t, h) = verbinden(server())
        val b = t.buchen(t.daten.ich, uhr, 100); rund(t, h)
        t.aendern(b.id, t.daten.ich, uhr, 200, ""); h.aendern(b.id, t.daten.ich, uhr, 300, "")
        t.buchen(t.daten.ich, uhr, 11); h.buchen(h.daten.ich, uhr, 22)
        rund(t, h)
        assertEquals(t.daten.buchungen, h.daten.buchungen)
        assertEquals(3, t.daten.buchungen.size)
        assertTrue(t.daten.offen.isEmpty() && h.daten.offen.isEmpty())
    }

    @Test fun sync_verloreneNachrichtenWerdenNachgeholt() {
        val (t, h) = verbinden(server())
        repeat(400) { t.buchen(t.daten.ich, uhr + it, 60L + it, "Buchung Nummer $it") }
        t.raus()
        // Hanna war zu lange offline: Der Server hat alles schon vergessen.
        val letzte = t.leitung().abholen(h.daten.seit)
        assertTrue("sollte auf mehrere Pakete verteilt sein", letzte.size > 1)
        h.verarbeiten(h.daten.geraet, listOf(letzte.last().copy(text = "")))
        assertEquals(0, h.daten.buchungen.size)
        h.hallo(); h.raus()
        rund(t, h)
        assertEquals(400, h.daten.buchungen.size)
        assertEquals(t.daten.pruefsumme(), h.daten.pruefsumme())
        fun anzahl() = h.leitung().abholen("all").size
        val vorher = anzahl()
        rund(t, h); rund(t, h)
        assertTrue("Handys dürfen sich nicht endlos anschreiben", anzahl() - vorher <= 1)
    }

    @Test fun sync_neuesHandyUebernimmtPlatz() {
        val (t, h) = verbinden(server())
        h.buchen(h.daten.ich, uhr, 60); rund(h, t)
        val neu = buch()
        neu.beitreten(t.daten.code, "Hanna", "🦊", t.daten.server)
        assertTrue(rund(neu, t).isEmpty())
        assertFalse(neu.daten.angemeldet)
        assertEquals(2, neu.daten.personen.size)
        neu.uebernehmen(h.daten.ich)
        assertEquals(360, neu.daten.saldo(neu.daten.ich))
        neu.buchen(neu.daten.ich, uhr, 40); rund(neu, t)
        assertEquals(400, t.daten.saldo(h.daten.ich))
        assertEquals(2, t.daten.personen.size)
    }

    @Test fun sync_alteVerbindungStoertNeuenBeitrittNicht() {
        val (t, h) = verbinden(server())
        val altesGeraet = h.daten.geraet
        val nachzuegler = h.leitung().abholen("all").takeLast(1)
        h.verlassen()
        h.beitreten(t.daten.code, "Hanna", "🦊", t.daten.server)
        h.verarbeiten(altesGeraet, nachzuegler)
        assertEquals("all", h.daten.seit)
        h.abholen()
        assertEquals(2, h.daten.personen.size)
        assertFalse(h.daten.angemeldet)
    }

    @Test fun sync_lauschenBekommtPostSofort() {
        val (t, h) = verbinden(server())
        val l = h.leitung()
        val da = java.util.concurrent.LinkedBlockingQueue<Post>()
        val auf = java.util.concurrent.CountDownLatch(1)
        val faden = Thread { runCatching { l.lauschen(h.daten.seit, { auf.countDown() }, da::add) } }.also { it.start() }
        assertTrue(auf.await(5, java.util.concurrent.TimeUnit.SECONDS))
        t.buchen(t.daten.ich, uhr, 50); t.raus()
        val gefunden = generateSequence { da.poll(3, java.util.concurrent.TimeUnit.SECONDS) }
            .any { h.verarbeiten(h.daten.geraet, listOf(it)).any { e -> e is Ereignis.Neu } }
        assertTrue(gefunden)
        l.trennen(); faden.join(5000)
        assertFalse(faden.isAlive)
    }

    @Test fun sync_serverSiehtNurKauderwelsch() {
        val (t, _) = verbinden(server())
        val roh = URL("${t.daten.server}/${Geheim(t.daten.code).kanal}/json?poll=1&since=all").readText()
        assertTrue(roh.isNotEmpty())
        assertFalse(roh.contains("Timo") || roh.contains("Hanna") || roh.contains(t.daten.code))
    }

    @Test fun ohneNetzBleibtAllesOffen() {
        val t = buch(); t.eroeffnen("Timo", "🐻", 0, 0, "http://127.0.0.1:9")
        t.buchen(t.daten.ich, uhr, 5)
        assertThrows(java.io.IOException::class.java) { t.raus() }
        assertEquals(4, t.daten.offen.size)
    }
}
