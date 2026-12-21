package de.timofiedler.kratzkonto

import android.app.NotificationManager
import android.content.Intent
import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import de.timofiedler.kratzkonto.kern.Einladung
import de.timofiedler.kratzkonto.kern.Ereignis
import de.timofiedler.kratzkonto.kern.Kontobuch
import de.timofiedler.kratzkonto.kern.Modus
import de.timofiedler.kratzkonto.kern.PALETTEN
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Timo tippt sich durch die echte Oberfläche, Hanna ist ein zweites Kontobuch im selben Test.
 * Dazwischen läuft ein richtiger ntfy-Server (Argument "server").
 */
@RunWith(AndroidJUnit4::class)
class GesamtTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val c = inst.targetContext
    private val app = c.app
    private val g = UiDevice.getInstance(inst)
    private val server = InstrumentationRegistry.getArguments().getString("server") ?: "http://10.0.2.2:2586"

    private fun finde(s: BySelector, ms: Long = 15_000): UiObject2 {
        val o = g.wait(Until.findObject(s), ms)
        if (o == null) bild("fehler")
        assertNotNull("Nicht gefunden: $s", o)
        return o
    }

    private fun tippe(text: String) = finde(By.text(text)).click()

    /** Von oben nach unten durchwischen, bis der Text zu sehen ist. */
    private fun scrolleZu(text: String) {
        repeat(12) {
            if (g.wait(Until.hasObject(By.text(text)), 800)) return
            val x = g.displayWidth - 12
            g.swipe(x, g.displayHeight * 2 / 3, x, g.displayHeight / 3, 25)
        }
        finde(By.text(text))
    }

    private fun bild(name: String) {
        Thread.sleep(700)
        val b = inst.uiAutomation.takeScreenshot() ?: return
        File(c.getExternalFilesDir(null), "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun warte(was: String, ms: Long = 20_000, bis: () -> Boolean) {
        val ende = System.currentTimeMillis() + ms
        while (!bis()) {
            if (System.currentTimeMillis() > ende) {
                bild("fehler")
                throw AssertionError("Zu lange gewartet: $was")
            }
            Thread.sleep(200)
        }
    }

    private fun starten() = c.startActivity(
        c.packageManager.getLaunchIntentForPackage(c.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )

    @Test fun beitretenPerGeteilterNachricht() {
        app.verlassen()
        val timo = Kontobuch(File(c.cacheDir, "timo.txt").also { it.delete() })
        timo.eroeffnen("Timo", "🐻", 600, 300, server)
        timo.senden()
        c.startActivity(
            Intent(c, MainActivity::class.java).setAction(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, Einladung.text(timo.daten)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        finde(By.text(timo.daten.code))
        finde(By.res("name")).text = "Hanna"
        scrolleZu("Eigenen Server benutzen")
        tippe("Eigenen Server benutzen")
        scrolleZu("Beitreten")
        finde(By.res("server")).text = server
        scrolleZu("Beitreten")
        bild("0-beitreten")
        tippe("Beitreten")
        finde(By.res("andere"))
        assertEquals(300, app.daten.value.saldo(app.daten.value.ich))
        warte("Timo sieht Hanna") { timo.abholen(); timo.daten.andere?.name == "Hanna" }

        // Dasselbe Konto auf einem neuen Handy: Platz übernehmen
        app.verlassen()
        app.beitreten(timo.daten.code, "Hanna", "🦊", server)
        finde(By.textContains("Ich bin Hanna")).click()
        finde(By.res("andere"))
        assertEquals(2, app.daten.value.personen.size)
        app.verlassen()
    }

    @Test fun einmalAllesDurch() {
        app.verlassen()
        starten()
        bild("1-start")
        tippe("Konto eröffnen")
        finde(By.res("name")).text = "Timo"
        scrolleZu("Eigenen Server benutzen")
        tippe("Eigenen Server benutzen")
        scrolleZu("Eröffnen")
        finde(By.res("server")).text = server
        scrolleZu("Eröffnen")
        tippe("Eröffnen")
        finde(By.res("einladungscode"))
        bild("2-einladung")

        // Hanna tritt auf dem "anderen Handy" bei
        val hanna = Kontobuch(File(c.cacheDir, "hanna.txt").also { it.delete() })
        warte("Timos Stand ist hochgeladen") { app.daten.value.offen.isEmpty() }
        hanna.beitreten(app.daten.value.code, "Hanna", "🦊", server)
        hanna.senden(); hanna.abholen(); hanna.senden()
        assertTrue(hanna.daten.angemeldet)
        finde(By.res("andere"))
        val timo = hanna.daten.andere!!.id
        val ich = hanna.daten.ich
        assertEquals(600, hanna.daten.saldo(timo))

        // Stoppuhr: Timo kratzt, pausiert, bucht
        finde(By.res("reiter_kratzen")).click()
        finde(By.res("start")).click()
        Thread.sleep(4000)
        bild("3-stoppuhr")
        g.pressHome()
        Thread.sleep(2000)
        starten()
        finde(By.res("stopp")).click()
        tippe("5 Min.")
        tippe("Schulterblatt")
        bild("4-buchen")
        finde(By.res("buchen")).click()
        warte("Buchung kommt bei Hanna an") { hanna.abholen(); hanna.daten.buchungen.size == 1 }
        assertEquals(900, hanna.daten.saldo(timo))
        assertEquals(300, hanna.daten.saldo(ich))

        // Hanna ändert, während Timos App zu ist: Benachrichtigung
        g.pressHome()
        warte("App im Hintergrund") { !app.sichtbar }
        val b = hanna.daten.auszug().single()
        hanna.aendern(b.id, timo, b.beginn, 180, b.notiz); hanna.senden()
        val nm = c.getSystemService(NotificationManager::class.java)
        fun meldung(teil: String) = nm.activeNotifications.any {
            it.notification.extras.getCharSequence("android.title")?.contains(teil) == true
        }
        warte("Benachrichtigung über Änderung") { meldung("Hanna hat eine Buchung geändert") }
        hanna.jucken("Zwischen den Schulterblättern, bitte."); hanna.senden()
        warte("Benachrichtigung über Juckreiz") { meldung("Hanna juckt") }
        inst.uiAutomation.executeShellCommand("cmd statusbar expand-notifications").close()
        Thread.sleep(2500)
        bild("5-benachrichtigung")
        g.pressBack()

        // Mehr Leben auf dem Konto
        val tag = 86_400_000L
        val jetzt = System.currentTimeMillis()
        hanna.buchen(ich, jetzt - tag, 1920, "Zum Einschlafen")
        hanna.buchen(timo, jetzt - tag - 5_000_000, 45, "")
        hanna.buchen(ich, jetzt - 3 * tag, 700, "Ganz oben")
        hanna.buchen(timo, jetzt - 4 * tag, 2460, "Kopf")
        hanna.senden()
        starten()
        warte("Alles da") { app.daten.value.buchungen.size == 5 }
        finde(By.res("reiter_konto")).click()
        Thread.sleep(5000)
        val karte = finde(By.res("karte"))
        val r = karte.visibleBounds
        repeat(3) { g.swipe(r.left + 80, r.top + 60 + it * 90, r.right - 80, r.top + 130 + it * 90, 12) }
        bild("6-konto")

        // Timo ändert im Auszug: Hanna erfährt es
        finde(By.res("reiter_auszug")).click()
        tippe("Kopf")
        finde(By.desc("Min. mehr")).click()
        finde(By.res("buchen")).also { it.click() }
        val ereignisse = mutableListOf<Ereignis>()
        warte("Hanna erfährt von der Änderung") {
            ereignisse += hanna.abholen()
            ereignisse.any { it is Ereignis.Geaendert && it.neu.sek == 2520L }
        }

        Thread.sleep(4500) // Hinweis verschwinden lassen
        bild("7-auszug")

        // Farben
        finde(By.res("reiter_mehr")).click()
        finde(By.text("Rote Bete"))
        bild("8-farben")
        tippe("Rote Bete")
        warte("Farbe gespeichert") { app.aussehen.value.haupt == PALETTEN.first { it.name == "Rote Bete" }.haupt }
        scrolleZu("Dunkel")
        tippe("Dunkel")
        warte("Dunkel gespeichert") { app.aussehen.value.modus == Modus.DUNKEL }
        bild("9-einstellungen-dunkel")
        finde(By.res("reiter_konto")).click()
        g.swipe(g.displayWidth / 2, g.displayHeight * 3 / 4, g.displayWidth / 2, g.displayHeight / 5, 30)
        bild("10-konto-dunkel")

        // Hanna kratzt gerade
        hanna.stoppuhrMelden(ich, System.currentTimeMillis() - 754_000, 0, true); hanna.senden()
        finde(By.res("reiter_kratzen")).click()
        finde(By.text("Hanna kratzt gerade"))
        bild("11-hanna-kratzt")
        warte("Beide Stände gleich") {
            hanna.abholen(); hanna.senden()
            hanna.daten.pruefsumme() == app.daten.value.pruefsumme() && app.daten.value.offen.isEmpty()
        }
        assertEquals(1200, app.daten.value.saldo(timo) + app.daten.value.saldo(ich))
    }
}
