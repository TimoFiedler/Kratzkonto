package de.timofiedler.kratzkonto.kern

import org.junit.Assert.*
import org.junit.Test
import java.time.ZoneOffset

class DrumherumTest {
    @Test fun jedeFarbeBleibtLesbar() {
        for (h in 0..350 step 10) for (s in listOf(0f, .5f, 1f)) for (l in listOf(.05f, .3f, .5f, .7f, .95f))
            for (t in listOf(0f, 1f)) for (m in Modus.entries) for (dunkel in listOf(true, false)) {
                if (m == Modus.SCHWARZ && !dunkel) continue
                val c = Ton.farbe(h.toFloat(), s, l)
                val f = Farbsatz.aus(Aussehen(c, c, t, m), dunkel)
                val wo = "h=$h s=$s l=$l t=$t $m dunkel=$dunkel"
                for (g in listOf(f.grund, f.flaeche, f.flaeche2)) {
                    assertTrue("Schrift $wo", Ton.kontrast(f.schrift, g) >= 7)
                    assertTrue("leise $wo", Ton.kontrast(f.leise, g) >= 4.4)
                    assertTrue("haupt $wo", Ton.kontrast(f.hauptText, g) >= 4.4)
                }
                assertTrue("auf $wo", Ton.kontrast(f.aufHaupt, f.haupt) >= 3.9)
            }
    }

    @Test fun farbeHinUndZurueck() {
        PALETTEN.forEach {
            val (h, s, l) = Ton.hsl(it.haupt)
            val z = Ton.farbe(h, s, l)
            for (v in listOf(0, 8, 16)) assertTrue(kotlin.math.abs((z shr v and 255) - (it.haupt shr v and 255)) <= 1)
        }
        val a = Aussehen(1, 2, .3f, Modus.DUNKEL)
        assertEquals(a, Aussehen.aus(a.alsText()))
        assertEquals(Aussehen(), Aussehen.aus("quatsch"))
    }

    @Test fun stoppuhr() {
        var u = Stoppuhr("t").start(1000)
        assertEquals(5, u.sek(6500))
        u = u.pause(6500)
        assertEquals(5500, u.ms(99999))
        u = Stoppuhr.aus(u.start(10_000).alsText())
        assertEquals(1000, u.begonnen)
        assertEquals(7500, u.ms(12_000))
        assertEquals("rückwärts gestellte Uhr", 5500, u.ms(3000))
        assertFalse(u.zurueck().aktiv)
        assertEquals("t", u.zurueck().kratzer)
        assertEquals(Stoppuhr(), Stoppuhr.aus(null))
    }

    @Test fun zeiten() {
        assertEquals("0:05", Dauer.uhr(5))
        assertEquals("1:02:09", Dauer.uhr(3729))
        assertEquals("−5:00", Dauer.konto(-300))
        assertEquals("+0:30", Dauer.mitVorzeichen(30))
        assertEquals("5 Minuten", Dauer.satz(300))
        assertEquals("1 Std. 10 Min.", Dauer.satz(4200))
    }

    @Test fun stempelUndRaenge() {
        fun b(i: Int, stunde: Int, sek: Long) =
            Buchung("$i", "a", i * 86_400_000L + stunde * 3_600_000L, sek, von = "a", rev = 1, by = "g")
        val d = Daten(buchungen = (0..6).map { b(it, 23, 1800) }.associateBy { it.id })
        val s = Spielereien.stempel(d, "a", ZoneOffset.UTC).associate { it.name to it.geschafft }
        assertEquals(setOf("Eröffnet", "Stammkraft", "Nachtschicht", "Ausdauer"), s.filterValues { it }.keys)
        assertTrue(Spielereien.stempel(d, "b", ZoneOffset.UTC).none { it.geschafft })
        assertEquals("Frischling", Spielereien.rang(0).name)
        assertNull(Spielereien.naechster(999_999))
    }

    @Test fun einladungHinUndZurueck() {
        val d = Daten(code = Code.neu(), server = "https://ntfy.beispiel.de")
        assertEquals(Angebot(d.code, d.server), Einladung.lesen(Einladung.text(d, false)))
        val s = d.copy(server = Daten.STANDARD_SERVER)
        assertEquals(Angebot(d.code), Einladung.lesen(Einladung.text(s, false)))
        assertNull(Einladung.lesen("Komm doch mal vorbei"))

        val name = "Ti&mo #1 Ü=?+"
        val p = Person("a", name, "🐻", 1, "g")
        val mit = d.copy(ich = "a", personen = mapOf("a" to p))
        val link = Einladung.link(mit)
        assertTrue(link, link.startsWith("https://timofiedler.github.io/Kratzkonto/#${d.code}&server=https://ntfy.beispiel.de&n="))
        assertEquals("nur ein #, sonst landet etwas beim Webserver", 1, link.count { it == '#' })
        assertEquals(Angebot(d.code, d.server, name), Einladung.lesen(Einladung.text(mit, true)))
        assertFalse("server" in Einladung.link(mit.copy(server = Daten.STANDARD_SERVER)))

        val voll = mit.copy(personen = mit.personen + ("b" to p.copy(id = "b")))
        assertTrue(Einladung.lesen(Einladung.link(voll))!!.umzug)
        // So kommt es aus dem Browser zurück
        assertEquals(
            Angebot(d.code, d.server, "Timo"),
            Einladung.lesen("kratzkonto://beitreten?code=${d.code}&server=${d.server}&n=Timo")
        )
        assertEquals("kaputte Kodierung", Angebot(d.code), Einladung.lesen("#${d.code}&n=%zz"))
        // Auch 1.0.0 muss mit dem neuen Link etwas anfangen können
        assertEquals(d.code, de.timofiedler.kratzkonto.alt.Code.finden(link))
        assertEquals(d.server, de.timofiedler.kratzkonto.alt.Einladung.server(link))
    }

    @Test fun stellenAufDemRuecken() {
        for (x in 0..1000 step 10) for (y in 0..1000 step 10) {
            val s = Ruecken.stelle(Punkt(x, y))
            assertEquals("Jede Stelle findet sich in der Notiz wieder", s, Ruecken.finden("Bitte $s, danke"))
        }
        assertEquals("Linkes Schulterblatt", Ruecken.stelle(Punkt(300, 450)))
        assertEquals("Rechtes Schulterblatt", Ruecken.stelle(Punkt(700, 450)))
        assertNull(Ruecken.finden("Zum Einschlafen"))
    }

    @Test fun auswertung() {
        val zone = ZoneOffset.UTC
        val heute = java.time.LocalDate.of(2026, 12, 22)
        fun b(id: String, vorTagen: Long, wer: String, sek: Long, notiz: String = "", art: String = "") = Buchung(
            id, wer, heute.minusDays(vorTagen).atTime(12, 0).toInstant(zone).toEpochMilli(), sek, notiz, von = wer, rev = 1, by = "g", art = art
        )
        val liste = listOf(
            b("1", 0, "a", 100, "Kopf"), b("2", 0, "b", 50, "Schulterblatt"), b("3", 6, "a", 700, "am Kopf"),
            b("4", 7, "a", 900, "Nacken"), b("5", 1, "a", 5000, "Danke", Buchung.UEBERWEISUNG)
        )
        val d = Daten(
            buchungen = liste.associateBy { it.id },
            bewertungen = listOf(Bewertung("1", 5, "b", 1, "g"), Bewertung("3", 2, "b", 1, "g")).associateBy { it.buchung }
        )
        val w = Auswertung.woche(d, heute, zone)
        assertEquals(7, w.size); assertEquals(heute, w.last().tag)
        assertEquals(mapOf("a" to 100L, "b" to 50L), w.last().sek)
        assertEquals(mapOf("a" to 700L), w.first().sek)
        assertTrue("Überweisung ist kein Kratzen", w[5].sek.isEmpty())
        assertEquals("4", Auswertung.laengste(d)!!.id)
        assertEquals("Kopf", Auswertung.lieblingsstelle(d, "b"))
        assertEquals("Schulterblatt", Auswertung.lieblingsstelle(d, "a"))
        assertEquals(3.5, Auswertung.krallen(d, "a")!!, .001)
        assertNull(Auswertung.krallen(d, "b"))
        assertEquals(1700, d.gekratzt("a"))
        assertNull(Auswertung.laengste(Daten())); assertNull(Auswertung.lieblingsstelle(Daten(), "a"))
        val stempel = Spielereien.stempel(d, "a", zone).filter { it.geschafft }.map { it.name }
        assertTrue("Volle Pranke" in stempel)
        assertTrue("Spendabel" in Spielereien.stempel(d, "b", zone).filter { it.geschafft }.map { it.name })
        assertEquals(12, Spielereien.stempel(d, "a", zone).size)
    }

    @Test fun versionen() {
        assertEquals("1.2.0", Version.ausAntwort("""{"id":1,"tag_name": "v1.2.0","name":"x"}"""))
        assertNull(Version.ausAntwort("""{"message":"rate limit"}"""))
        assertTrue(Version.neuer("1.2.0", "1.1.9")); assertTrue(Version.neuer("1.10.0", "1.9.0")); assertTrue(Version.neuer("2.0.0", "1.9.9"))
        assertFalse(Version.neuer("1.1.0", "1.1.0")); assertFalse(Version.neuer("1.0.9", "1.1.0"))
    }
}
