package de.timofiedler.kratzkonto

import android.app.NotificationManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import de.timofiedler.kratzkonto.kern.Angebot
import de.timofiedler.kratzkonto.kern.Antwort
import de.timofiedler.kratzkonto.kern.Buchung
import de.timofiedler.kratzkonto.kern.Dauer
import de.timofiedler.kratzkonto.kern.Einladung
import de.timofiedler.kratzkonto.kern.Ereignis
import de.timofiedler.kratzkonto.kern.Gast
import de.timofiedler.kratzkonto.kern.Gastgeber
import de.timofiedler.kratzkonto.kern.Kontobuch
import de.timofiedler.kratzkonto.kern.Kurzcode
import de.timofiedler.kratzkonto.kern.Modus
import de.timofiedler.kratzkonto.kern.PALETTEN
import de.timofiedler.kratzkonto.kern.Punkt
import de.timofiedler.kratzkonto.kern.Ruecken
import java.io.File
import java.util.regex.Pattern
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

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

    /** Was ein gescheiterter Test offen lässt, soll nicht auch noch den nächsten stören. */
    @Before fun aufraeumen() {
        g.executeShellCommand("cmd statusbar collapse")
        g.pressHome()
    }

    private fun finde(s: BySelector, ms: Long = 30_000): UiObject2 {
        val o = g.wait(Until.findObject(s), ms)
        if (o == null) bild("fehler-${System.currentTimeMillis() % 100_000}")
        assertNotNull("Nicht gefunden: $s", o)
        return o
    }

    private fun tippe(text: String) = tippe(By.text(text))

    /** Zwischen Finden und Tippen kann Compose neu zeichnen, dann gilt das Gefundene nicht mehr. */
    private fun tippe(s: BySelector) {
        repeat(3) {
            try { return finde(s).click() } catch (_: StaleObjectException) { Thread.sleep(300) }
        }
        finde(s).click()
    }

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

    private fun warte(was: String, ms: Long = 40_000, bis: () -> Boolean) {
        val ende = System.currentTimeMillis() + ms
        while (!bis()) {
            if (System.currentTimeMillis() > ende) {
                bild("fehler-${System.currentTimeMillis() % 100_000}")
                throw AssertionError("Zu lange gewartet: $was")
            }
            Thread.sleep(200)
        }
    }

    /** So zeichnet der Startbildschirm das Widget auch, nur eben hier in ein Bild. */
    private fun widget(name: String) = inst.runOnMainSync {
        val dichte = c.resources.displayMetrics.density
        val (b, h) = (320 * dichte).toInt() to (76 * dichte).toInt()
        val v = Widget.ansicht(c).apply(c, FrameLayout(c))
        v.measure(View.MeasureSpec.makeMeasureSpec(b, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, b, h)
        val bild = Bitmap.createBitmap(b, h, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) }
        val d = app.daten.value
        assertEquals(Dauer.konto(d.saldo(d.ich)), v.findViewById<TextView>(R.id.stand1).text.toString())
        assertEquals(Dauer.konto(d.saldo(d.andere!!.id)), v.findViewById<TextView>(R.id.stand2).text.toString())
        File(c.getExternalFilesDir(null), "$name.png").outputStream().use { bild.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun starten() = c.startActivity(
        c.packageManager.getLaunchIntentForPackage(c.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )

    /** Liest den QR-Code so zurück, wie ihn eine Kamera sehen würde: aus den Pixeln auf dem Bildschirm. */
    private fun qrVomBildschirm(): String {
        val r = finde(By.res("qr")).visibleBounds
        val b = inst.uiAutomation.takeScreenshot().copy(Bitmap.Config.ARGB_8888, false)
        val px = IntArray(r.width() * r.height()).also { b.getPixels(it, 0, r.width(), r.left, r.top, r.width(), r.height()) }
        return QRCodeReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(r.width(), r.height(), px)))).text
    }

    private fun eigenerServer() {
        scrolleZu("Eigenen Server benutzen")
        tippe("Eigenen Server benutzen")
        g.wait(Until.hasObject(By.res("server")), 3000)
        if (!g.hasObject(By.res("server"))) scrolleZu("Zurück")
        finde(By.res("server")).text = server
    }

    private fun kontobuch(datei: String) = Kontobuch(File(c.cacheDir, datei).also { it.delete() })

    @Test fun beitretenPerGeteilterNachricht() {
        app.verlassen()
        val timo = kontobuch("timo.txt")
        timo.eroeffnen("Timo", "🐻", 600, 300, server)
        timo.senden()
        c.startActivity(
            Intent(c, MainActivity::class.java).setAction(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, Einladung.text(timo.daten, true)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        finde(By.text("Timo lädt dich ein"))
        finde(By.res("name")).text = "Hanna"
        bild("01-wer-bist-du")
        scrolleZu("Beitreten")
        tippe("Beitreten")
        finde(By.res("andere"))
        assertEquals(300, app.daten.value.saldo(app.daten.value.ich))
        warte("Timo sieht Hanna") { timo.abholen(); timo.daten.andere?.name == "Hanna" }

        // Dasselbe Konto auf einem neuen Handy: Platz übernehmen
        app.verlassen()
        timo.allesNochmal(); timo.senden()
        c.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse("kratzkonto://beitreten?" + Einladung.link(timo.daten).substringAfter('#').let { "code=$it" }))
                .setPackage(c.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        tippe("Konto holen")
        tippe(By.textContains("Ich bin Hanna"))
        finde(By.res("andere"))
        assertEquals(2, app.daten.value.personen.size)
        assertEquals("Hanna", app.daten.value.meine!!.name)
        app.verlassen()
    }

    @Test fun kurzcodeInBeideRichtungen() {
        app.verlassen()
        // Dieses Handy hat schon ein leeres Konto und lädt ein: QR-Code und Ziffern müssen stimmen.
        app.eroeffnen("Hanna", "🦊", 0, 0, server)
        starten()
        tippe(By.res("einladen"))
        assertEquals(Einladung.link(app.daten.value), qrVomBildschirm())
        warte("Ziffern sind bereit") { app.kurz.value?.verbunden == true }
        bild("02-einladung")
        val ziffern = Kurzcode.lesen(finde(By.res("kurzcode")).text)!!
        val da = Gast(server, ziffern).holen() as Gast.Ergebnis.Da
        assertEquals(Angebot(app.daten.value.code, server, "Hanna"), da.angebot)
        finde(By.text("Ziffern sind benutzt"))
        assertEquals(Gast.Ergebnis.Vergeben, Gast(server, ziffern).holen())
        tippe("Neue Ziffern")
        warte("neue Ziffern") { app.kurz.value?.let { it.verbunden && it.ziffern != ziffern } == true }
        val neue = app.kurz.value!!.ziffern
        g.pressBack()
        warte("Einladung ist zu") { app.kurz.value == null }
        assertEquals(Gast.Ergebnis.KeineAntwort, Gast(server, neue).holen(2000))

        // Und jetzt andersherum: Das leere Konto weicht der Einladung von Timo.
        val timo = kontobuch("timo.txt")
        timo.eroeffnen("Timo", "🐻", 600, 300, server); timo.senden()
        val wirt = Gastgeber(server, Einladung.link(timo.daten))
        thread(isDaemon = true) { runCatching { wirt.bedienen({}) {} } }
        tippe("Ich habe selbst eine Einladung")
        eigenerServer()
        repeat(4) { if (!g.hasObject(By.res("ziffern"))) g.swipe(g.displayWidth - 12, g.displayHeight / 3, g.displayWidth - 12, g.displayHeight * 2 / 3, 25) }
        val falsch = if (wirt.ziffern == "111111") "222222" else "111111"
        finde(By.res("ziffern")).text = falsch
        tippe("Verbinden")
        bild("03-ziffern-eintippen")
        finde(By.textStartsWith("Da meldet sich niemand"), 40_000)
        finde(By.res("ziffern")).text = wirt.ziffern
        tippe("Verbinden")
        finde(By.text("Timo lädt dich ein"))
        finde(By.textContains("wird dabei ersetzt"))
        assertEquals("Name ist schon ausgefüllt", "Hanna", finde(By.res("name")).text)
        scrolleZu("Beitreten")
        tippe("Beitreten")
        finde(By.res("andere"))
        assertEquals(timo.daten.code, app.daten.value.code)
        wirt.trennen()
        app.verlassen()
    }

    @Test fun sicherungHinUndZurueck() {
        app.verlassen()
        app.eroeffnen("Timo", "🐻", 600, 300, server)
        val hanna = kontobuch("hanna2.txt")
        warte("Timos Stand ist hochgeladen") { app.daten.value.offen.isEmpty() }
        hanna.beitreten(app.daten.value.code, "Hanna", "🦊", server)
        hanna.senden(); hanna.abholen(); hanna.senden()
        starten()
        finde(By.res("andere"))
        app.tun { buchen(app.daten.value.ich, System.currentTimeMillis(), 90, "gesichert") }
        tippe(By.res("reiter_mehr"))
        scrolleZu("Sicherung speichern")
        bild("04-sicherung")
        tippe("Sicherung speichern")
        finde(By.text(Pattern.compile("save|speichern", Pattern.CASE_INSENSITIVE)).pkg(Pattern.compile(".*documentsui"))).click()
        finde(By.text("Sicherung gespeichert."))
        val vorher = app.daten.value
        app.verlassen()
        tippe("Sicherung wiederherstellen")
        tippe(By.textStartsWith("Kratzkonto-"))
        tippe(By.textContains("Ich bin Timo"))
        warte("Konto ist wieder da") { app.daten.value.angemeldet }
        assertEquals(vorher.buchungen, app.daten.value.buchungen)
        assertEquals(vorher.saldo(vorher.ich), app.daten.value.saldo(app.daten.value.ich))
        app.verlassen()
    }

    @Test fun einmalAllesDurch() {
        app.verlassen()
        starten()
        finde(By.text("Konto eröffnen"))
        bild("1-start")
        tippe("Konto eröffnen")
        finde(By.res("name")).text = "Timo"
        eigenerServer()
        scrolleZu("Eröffnen")
        tippe("Eröffnen")
        finde(By.res("einladen"))
        bild("2-konto-leer")

        // Hanna tritt auf dem "anderen Handy" bei
        val hanna = kontobuch("hanna.txt")
        warte("Timos Stand ist hochgeladen") { app.daten.value.offen.isEmpty() }
        hanna.beitreten(app.daten.value.code, "Hanna", "🦊", server)
        hanna.senden(); hanna.abholen(); hanna.senden()
        assertTrue(hanna.daten.angemeldet)
        finde(By.res("andere"))
        val timo = hanna.daten.andere!!.id
        val ich = hanna.daten.ich
        assertEquals(600, hanna.daten.saldo(timo))

        // Stoppuhr: Timo kratzt, pausiert, bucht
        tippe(By.res("reiter_kratzen"))
        tippe(By.res("start"))
        Thread.sleep(4000)
        bild("3-stoppuhr")
        g.pressHome()
        Thread.sleep(2000)
        // Pause, weiter und Stopp direkt aus der Benachrichtigung
        val nm = c.getSystemService(NotificationManager::class.java)
        fun knopf(titel: String, text: String) = nm.activeNotifications.map { it.notification }
            .firstOrNull { it.extras.getCharSequence("android.title")?.contains(titel) == true }
            ?.actions?.firstOrNull { it.title == text }?.actionIntent
        warte("Knopf Pause") { knopf("Timo kratzt", "Pause") != null }
        knopf("Timo kratzt", "Pause")!!.send()
        warte("Stoppuhr steht") { !app.uhr.value.laeuft && app.uhr.value.aktiv }
        warte("Knopf Weiter") { knopf("Timo kratzt", "Weiter") != null }
        knopf("Timo kratzt", "Weiter")!!.send()
        warte("Stoppuhr läuft wieder") { app.uhr.value.laeuft }
        g.executeShellCommand("cmd statusbar expand-notifications")
        val stopp = By.text(Pattern.compile("Stopp", Pattern.CASE_INSENSITIVE))
        // Steht etwas anderes weiter oben in der Leiste, muss man die Meldung einmal aufklappen. Zweimal wäre zu viel.
        if (!g.wait(Until.hasObject(stopp), 3000)) {
            bild("3a-zugeklappt")
            val m = finde(By.textContains("Timo kratzt")).visibleBounds
            g.swipe(m.centerX(), m.centerY(), m.centerX(), m.centerY() + 500, 40)
        }
        finde(stopp)
        bild("3b-stoppuhr-meldung")
        tippe(stopp)
        finde(By.text("Stimmt die Zeit?"))
        assertTrue(!app.uhr.value.laeuft)
        tippe("5 Min.")
        tippe("Schulterblatt")
        bild("4-buchen")
        tippe(By.res("buchen"))
        warte("Buchung kommt bei Hanna an") { hanna.abholen(); hanna.daten.buchungen.size == 1 }
        assertEquals(900, hanna.daten.saldo(timo))
        assertEquals(300, hanna.daten.saldo(ich))

        // Hanna ändert, während Timos App zu ist: Benachrichtigung
        g.pressHome()
        warte("App im Hintergrund") { !app.sichtbar }
        val b = hanna.daten.auszug().single()
        hanna.aendern(b.id, timo, b.beginn, 180, b.notiz); hanna.senden()
        fun meldung(teil: String) = nm.activeNotifications.any {
            it.notification.extras.getCharSequence("android.title")?.contains(teil) == true
        }
        warte("Benachrichtigung über Änderung") { meldung("Hanna hat eine Buchung geändert") }
        hanna.jucken("Linkes Schulterblatt. Ich möchte etwas abheben.", Punkt(300, 450)); hanna.senden()
        warte("Benachrichtigung über Juckreiz") { meldung("Hanna juckt") }
        g.executeShellCommand("cmd statusbar expand-notifications")
        finde(By.textContains("Hanna juckt"))
        Thread.sleep(4000)
        bild("5-benachrichtigung")
        g.pressBack()

        // Hanna juckt es: Karte mit der Stelle, erst vertrösten, dann doch kratzen
        knopf("Hanna juckt", "Komme gleich")!!.send()
        val antworten = mutableListOf<Ereignis>()
        warte("Hanna weiß, dass Timo kommt") { antworten += hanna.abholen(); Ereignis.Geantwortet(timo, Antwort.GLEICH) in antworten }
        starten()
        tippe(By.res("reiter_konto"))
        finde(By.text("Du hast gesagt, du kommst gleich."))
        bild("5b-hanna-juckts")
        tippe("Kratzen starten")
        warte("Stoppuhr läuft für Timo") { app.uhr.value.laeuft && app.uhr.value.kratzer == timo }
        warte("Hanna weiß, dass es losgeht") { antworten += hanna.abholen(); Ereignis.Geantwortet(timo, Antwort.START) in antworten }
        tippe(By.res("stopp"))
        finde(By.text("Stimmt die Zeit?"))
        assertEquals("Stelle ist vorgeschlagen", "Linkes Schulterblatt", finde(By.res("notiz")).text)
        g.pressBack()
        scrolleZu("Verwerfen")
        tippe("Verwerfen")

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
        tippe(By.res("reiter_konto"))
        Thread.sleep(5000)
        val karte = finde(By.res("karte"))
        val r = karte.visibleBounds
        repeat(3) { g.swipe(r.left + 80, r.top + 60 + it * 90, r.right - 80, r.top + 130 + it * 90, 12) }
        bild("6-konto")

        // Timo ändert im Auszug: Hanna erfährt es
        tippe(By.res("reiter_auszug"))
        scrolleZu("Kopf")
        tippe("Kopf")
        tippe(By.desc("Min. mehr"))
        finde(By.res("buchen")).also { it.click() }
        val ereignisse = mutableListOf<Ereignis>()
        warte("Hanna erfährt von der Änderung") {
            ereignisse += hanna.abholen()
            ereignisse.any { it is Ereignis.Geaendert && it.neu.sek == 2520L }
        }

        // Timo überweist, bewertet und ruft um Hilfe
        tippe(By.res("reiter_konto"))
        scrolleZu("Zeit überweisen")
        tippe("Zeit überweisen")
        tippe("Bestechung")
        bild("7b-ueberweisen")
        scrolleZu("Überweisen")
        tippe(By.res("ueberweisen"))
        warte("Überweisung kommt an") {
            ereignisse += hanna.abholen()
            ereignisse.any { it is Ereignis.Neu && it.b.art == Buchung.UEBERWEISUNG && it.b.sek == 300L && it.b.notiz == "Bestechung" }
        }
        tippe(By.res("reiter_auszug"))
        tippe("Zum Einschlafen")
        tippe(By.res("kralle4"))
        warte("Bewertung kommt an") { ereignisse += hanna.abholen(); ereignisse.any { it is Ereignis.Bewertet && it.krallen == 4 } }
        bild("7c-bewerten")
        g.pressBack()
        tippe(By.res("reiter_konto"))
        scrolleZu("Mein Rücken juckt")
        tippe("Mein Rücken juckt")
        val ruecken = finde(By.res("ruecken")).visibleBounds
        g.click(ruecken.left + ruecken.width() * 7 / 10, ruecken.top + ruecken.height() * 45 / 100)
        finde(By.text("Rechtes Schulterblatt"))
        bild("7d-rueckenkarte")
        scrolleZu("Hanna rufen")
        tippe(By.res("rufen"))
        warte("Hilferuf kommt mit Stelle an") {
            ereignisse += hanna.abholen()
            ereignisse.any { it is Ereignis.Juckt && it.punkt?.let(Ruecken::stelle) == "Rechtes Schulterblatt" }
        }

        Thread.sleep(4500) // Hinweis verschwinden lassen
        tippe(By.res("reiter_auszug"))
        bild("7-auszug")
        tippe("Auswertung")
        finde(By.res("woche"))
        bild("7e-auswertung")
        scrolleZu("Spendabel")
        bild("7f-stempelkarte")
        widget("12-widget-hell")

        // Farben
        tippe(By.res("reiter_mehr"))
        finde(By.text("Rote Bete"))
        bild("8-farben")
        tippe("Rote Bete")
        warte("Farbe gespeichert") { app.aussehen.value.haupt == PALETTEN.first { it.name == "Rote Bete" }.haupt }
        scrolleZu("Dunkel")
        tippe("Dunkel")
        warte("Dunkel gespeichert") { app.aussehen.value.modus == Modus.DUNKEL }
        bild("9-einstellungen-dunkel")
        tippe(By.res("reiter_konto"))
        g.swipe(g.displayWidth / 2, g.displayHeight * 3 / 4, g.displayWidth / 2, g.displayHeight / 5, 30)
        bild("10-konto-dunkel")

        widget("13-widget-dunkel")
        tippe(By.res("reiter_auszug"))
        Thread.sleep(1500)
        tippe("Auswertung")
        finde(By.res("woche"))
        bild("10b-auswertung-dunkel")

        // Hanna kratzt gerade
        hanna.stoppuhrMelden(ich, System.currentTimeMillis() - 754_000, 0, true); hanna.senden()
        tippe(By.res("reiter_kratzen"))
        finde(By.text("Hanna kratzt gerade"))
        bild("11-hanna-kratzt")
        warte("Beide Stände gleich") {
            hanna.abholen(); hanna.senden()
            hanna.daten.pruefsumme() == app.daten.value.pruefsumme() && app.daten.value.offen.isEmpty()
        }
        assertEquals(1200, app.daten.value.saldo(timo) + app.daten.value.saldo(ich))
    }
}
