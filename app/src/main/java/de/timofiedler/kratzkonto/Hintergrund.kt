package de.timofiedler.kratzkonto

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import de.timofiedler.kratzkonto.kern.Antwort
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

/** Schaut alle 15 Minuten nach, auch wenn die Sofort-Meldungen aus sind. */
class PostWorker(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result {
        val app = applicationContext.app
        val geklappt = app.abgleichen()
        app.versionPruefen()
        return if (geklappt) Result.success() else Result.retry()
    }
}

/** Meldet sich, wenn die gewünschte Zeit um ist oder die Stoppuhr verdächtig lange läuft. */
class ErinnerungsWorker(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result {
        val app = applicationContext.app
        val u = app.uhr.value
        if (!u.laeuft) return Result.success()
        if (inputData.getString("was") == "ziel") {
            if (!app.sichtbar) Meldungen.zeigen(app, Meldungen.ziel(u))
        } else Meldungen.zeigen(app, Meldungen.vergessen(u))
        return Result.success()
    }

    companion object {
        fun auftrag(was: String, inSek: Long): OneTimeWorkRequest =
            OneTimeWorkRequestBuilder<ErinnerungsWorker>()
                .setInitialDelay(inSek, TimeUnit.SECONDS)
                .setInputData(workDataOf("was" to was))
                .build()
    }
}

/** Hält die Verbindung offen, damit Änderungen sofort ankommen statt erst nach einer Viertelstunde. */
class PostDienst : Service() {
    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        val typ = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        try {
            ServiceCompat.startForeground(this, Meldungen.ID_DIENST, Meldungen.dienst(this), typ)
        } catch (_: IllegalStateException) {
            // Android erlaubt den Start gerade nicht. Der PostWorker läuft trotzdem.
            stopSelf()
            return START_NOT_STICKY
        }
        if (!app.sofort.value || !app.daten.value.angemeldet) {
            stopSelf()
            return START_NOT_STICKY
        }
        app.lauschen("dienst", true)
        return START_STICKY
    }

    override fun onDestroy() {
        app.lauschen("dienst", false)
        super.onDestroy()
    }

    companion object {
        fun starten(c: Context) {
            try {
                ContextCompat.startForegroundService(c, Intent(c, PostDienst::class.java))
            } catch (_: IllegalStateException) {
                // siehe oben
            }
        }

        fun stoppen(c: Context) {
            c.stopService(Intent(c, PostDienst::class.java))
        }
    }
}

/** Knöpfe in den Benachrichtigungen, für die man die App nicht öffnen muss. */
class KnopfEmpfaenger : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val app = c.app
        when (i.action) {
            PAUSE -> if (app.uhr.value.laeuft) app.uhrPause()
            WEITER -> if (app.uhr.value.aktiv && !app.uhr.value.laeuft) app.uhrStart(app.uhr.value.kratzer)
            GLEICH -> app.antworten(Antwort.GLEICH)
            SPAETER -> app.antworten(Antwort.SPAETER)
            else -> return
        }
        val rest = goAsync()
        app.kurzAbgleichen { rest.finish() }
    }

    companion object {
        const val PAUSE = "pause"
        const val WEITER = "weiter"
        const val GLEICH = "gleich"
        const val SPAETER = "spaeter"
    }
}

/** Kleine Abrufe neben dem Abgleich. Es geht nie etwas über das Konto mit. */
object Abruf {
    const val NEUESTE = "https://api.github.com/repos/TimoFiedler/Kratzkonto/releases/latest"

    fun text(url: String, zeitlimit: Int): String? = try {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = zeitlimit
            c.readTimeout = zeitlimit
            c.setRequestProperty("User-Agent", "Kratzkonto")
            if (c.responseCode == 200) c.inputStream.use { String(it.liesHoechstens(512 * 1024)) } else null
        } finally {
            c.disconnect()
        }
    } catch (_: IOException) {
        null
    }
}

/** Liest höchstens [max] Bytes. InputStream.readNBytes gibt es erst ab Android 13. */
fun java.io.InputStream.liesHoechstens(max: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(8192)
    while (out.size() < max) {
        val n = read(buf, 0, minOf(buf.size, max - out.size()))
        if (n < 0) break
        out.write(buf, 0, n)
    }
    return out.toByteArray()
}

class StartEmpfaenger : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != Intent.ACTION_BOOT_COMPLETED && i.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val app = c.app
        if (app.sofort.value && app.daten.value.angemeldet) PostDienst.starten(app)
        Meldungen.stoppuhr(app, app.daten.value, app.uhr.value)
    }
}
