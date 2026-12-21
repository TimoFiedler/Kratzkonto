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
        val t = Einladung.text(d)
        assertEquals(d.code, Code.finden(t))
        assertEquals(d.server, Einladung.server(t))
        val s = Einladung.text(d.copy(server = Daten.STANDARD_SERVER))
        assertEquals(d.code, Code.finden(s))
        assertNull(Einladung.server(s))
    }
}
