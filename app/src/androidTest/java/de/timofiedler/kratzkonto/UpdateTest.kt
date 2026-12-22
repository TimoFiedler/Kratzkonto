package de.timofiedler.kratzkonto

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import de.timofiedler.kratzkonto.kern.Kontobuch
import de.timofiedler.kratzkonto.kern.Modus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Läuft nur mit "-e update ja", direkt nachdem die App über eine benutzte 1.0.0 installiert wurde.
 * Deren eigener GesamtTest hat vorher ein Konto mit fünf Buchungen und Hannas Kontobuch hinterlassen.
 */
@RunWith(AndroidJUnit4::class)
class UpdateTest {
    private val inst = InstrumentationRegistry.getInstrumentation()

    @Test fun kontoAus100UeberlebtDasUpdate() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("update") == "ja")
        val c = inst.targetContext
        val app = c.app
        val g = UiDevice.getInstance(inst)
        val d = app.daten.value
        assertTrue(d.angemeldet)
        assertEquals("Timo", d.meine!!.name); assertEquals("Hanna", d.andere!!.name)
        assertEquals(5, d.gueltige().size)
        assertEquals(1200, d.saldo(d.ich) + d.saldo(d.andere!!.id))
        assertEquals("Farben bleiben", Modus.DUNKEL, app.aussehen.value.modus)

        c.startActivity(c.packageManager.getLaunchIntentForPackage(c.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        assertNotNull(g.wait(Until.findObject(By.res("andere")), 15_000))
        inst.uiAutomation.takeScreenshot().let { b ->
            File(c.getExternalFilesDir(null), "20-nach-update.png").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
        // Hanna hat sich seit dem Update noch nicht gemeldet, also gilt sie als 1.0.0.
        assertFalse(app.daten.value.andereKannMehr)
        g.findObject(By.text("Zeit überweisen")).click()
        assertNotNull("freundlicher Hinweis", g.wait(Until.findObject(By.textContains("noch die alte Version")), 5_000))

        val hanna = Kontobuch(File(c.cacheDir, "hanna.txt"))
        assertEquals(5, hanna.daten.gueltige().size)
        val ende = System.currentTimeMillis() + 30_000
        while (!(app.daten.value.andereKannMehr && hanna.daten.andereKannMehr) && System.currentTimeMillis() < ende) {
            hanna.abholen(); hanna.senden()
            Thread.sleep(300)
        }
        assertTrue("beide wissen jetzt voneinander", app.daten.value.andereKannMehr && hanna.daten.andereKannMehr)
        assertEquals(hanna.daten.pruefsummeVoll(), app.daten.value.pruefsummeVoll())
        app.verlassen()
    }
}
