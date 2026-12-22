package de.timofiedler.kratzkonto

import de.timofiedler.kratzkonto.kern.Aussehen
import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.widget.Toast
import androidx.core.content.edit
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import de.timofiedler.kratzkonto.kern.Angebot
import de.timofiedler.kratzkonto.kern.Antwort
import de.timofiedler.kratzkonto.kern.Daten
import de.timofiedler.kratzkonto.kern.Einladung
import de.timofiedler.kratzkonto.kern.Ereignis
import de.timofiedler.kratzkonto.kern.Gast
import de.timofiedler.kratzkonto.kern.Gastgeber
import de.timofiedler.kratzkonto.kern.Kontobuch
import de.timofiedler.kratzkonto.kern.Kurzcode
import de.timofiedler.kratzkonto.kern.Stoppuhr
import de.timofiedler.kratzkonto.kern.Version
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

enum class Netz { UNBEKANNT, DA, WEG }

/** Die sechs Ziffern, solange die Einladung auf dem Bildschirm ist. */
data class KurzStand(val ziffern: String, val bis: Long, val verbunden: Boolean = false, val eingeloest: Boolean = false)

class App : Application() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val abgleich = Mutex()
    private val prefs by lazy { getSharedPreferences("einstellungen", MODE_PRIVATE) }

    lateinit var buch: Kontobuch
        private set
    val daten = MutableStateFlow(Daten())
    val netz = MutableStateFlow(Netz.UNBEKANNT)
    val uhr = MutableStateFlow(Stoppuhr())
    val aussehen = MutableStateFlow(Aussehen())
    val sofort = MutableStateFlow(true)

    /** Meldungen, solange die App offen ist. Sonst gehen sie in die Benachrichtigungsleiste. */
    private val zettel = Channel<String>(Channel.BUFFERED)
    val hinweise = zettel.receiveAsFlow()

    /** Einladung aus einem Link oder einer geteilten Nachricht. */
    val eingang = MutableStateFlow<Angebot?>(null)

    val kurz = MutableStateFlow<KurzStand?>(null)

    /** Versionsnummer, falls es auf GitHub etwas Neueres gibt. */
    val neueVersion = MutableStateFlow<String?>(null)

    /** Reiter, der als Nächstes gezeigt werden soll, z. B. nach Tipp auf eine Benachrichtigung. "uhr" öffnet das Buchen. */
    val sprung = MutableStateFlow<String?>(null)

    private val lauscher = MutableStateFlow(emptySet<String>())
    private val vorne = MutableStateFlow(false)
    val sichtbar get() = vorne.value

    override fun onCreate() {
        super.onCreate()
        buch = Kontobuch(File(filesDir, "konto.txt")) { daten.value = it }
        daten.value = buch.daten
        uhr.value = Stoppuhr.aus(prefs.getString("uhr", null))
        aussehen.value = Aussehen.aus(prefs.getString("aussehen", null))
        sofort.value = prefs.getBoolean("sofort", true)
        neueVersion.value = prefs.getString("neueVersion", null)?.takeIf { Version.neuer(it, BuildConfig.VERSION_NAME) }
        Meldungen.kanaeleAnlegen(this)
        if (daten.value.code.isNotEmpty()) hintergrundEinrichten()
        scope.launch {
            combine(lauscher, daten) { l, d -> if (l.isEmpty() || d.code.isEmpty()) "" else d.geraet }
                .distinctUntilChanged()
                .collectLatest { if (it.isNotEmpty()) lauschen() }
        }
        scope.launch {
            combine(daten.map { Widget.Stand.aus(it) }, aussehen) { s, a -> s to a }.distinctUntilChanged()
                .collect { Widget.zeichnen(this@App) }
        }
    }

    override fun onConfigurationChanged(neu: Configuration) {
        super.onConfigurationChanged(neu)
        Widget.zeichnen(this) // hell und dunkel
    }

    // ---- Abgleich ----

    private suspend fun lauschen() {
        var pause = 2_000L
        while (true) {
            currentCoroutineContext().ensureActive()
            if (abgleichen()) {
                val d = buch.daten
                val leitung = buch.leitung(d)
                try {
                    coroutineScope {
                        val wache = launch { try { awaitCancellation() } finally { leitung.trennen() } }
                        // ntfy.sh speichert leicht verzögert. Was genau zwischen Abholen und Lauschen kam, fehlt sonst.
                        val nachlese = launch {
                            for (sek in listOf(4, 15)) {
                                delay(sek * 1000L)
                                abgleichen()
                            }
                        }
                        launch {
                            leitung.lauschen(d.seit, { pause = 2_000L; netz.value = Netz.DA }) { post ->
                                melden(buch.verarbeiten(d.geraet, listOf(post)))
                                if (buch.zuSenden) anstossen()
                            }
                        }.join()
                        nachlese.cancel()
                        wache.cancel()
                    }
                } catch (_: IOException) {
                    netz.value = Netz.WEG
                }
            }
            delay(pause)
            pause = (pause * 2).coerceAtMost(5 * 60_000L)
        }
    }

    /** Holt Neues ab und schickt Offenes raus. false = kein Netz oder Server nicht erreichbar. */
    suspend fun abgleichen(): Boolean = abgleich.withLock {
        val d = buch.daten
        if (d.code.isEmpty()) return true
        try {
            // Der Server hebt Nachrichten zwölf Stunden auf. Nach längerer Pause lieber nachfragen.
            if (System.currentTimeMillis() - d.letzterAbruf > 10 * 3600_000L) buch.hallo()
            melden(buch.abholen())
            buch.senden()
            netz.value = Netz.DA
            true
        } catch (_: IOException) {
            netz.value = Netz.WEG
            if (buch.zuSenden) nachholen()
            false
        }
    }

    fun anstossen() {
        scope.launch { abgleichen() }
    }

    /** Für Knöpfe in Benachrichtigungen: Android gibt uns dort nur ein paar Sekunden. */
    fun kurzAbgleichen(fertig: () -> Unit) {
        val senden = scope.launch { abgleichen() }
        scope.launch {
            withTimeoutOrNull(8_000) { senden.join() }
            fertig()
        }
    }

    fun lauschen(wer: String, an: Boolean) {
        if (wer == "app") vorne.value = an
        lauscher.update { if (an) it + wer else it - wer }
    }

    private val mitNetz = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** Sobald wieder Netz da ist, schickt WorkManager den Rest, auch bei geschlossener App. */
    private fun nachholen() {
        WorkManager.getInstance(this).enqueueUniqueWork(
            "nachholen", ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<PostWorker>().setConstraints(mitNetz).setInitialDelay(20, TimeUnit.SECONDS).build()
        )
    }

    fun hintergrundEinrichten() {
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "abgleich", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<PostWorker>(15, TimeUnit.MINUTES).setConstraints(mitNetz).build()
        )
    }

    private fun melden(e: List<Ereignis>) {
        val d = buch.daten
        e.forEach {
            val m = Meldungen.text(d, it)
            if (sichtbar) zettel.trySend("${m.titel}. ${m.text}") else Meldungen.zeigen(this, m)
        }
    }

    fun hinweis(text: String) {
        // Vor dem ersten Konto gibt es noch keine Leiste, in der Hinweise auftauchen könnten.
        if (daten.value.angemeldet) zettel.trySend(text) else Toast.makeText(this, text, Toast.LENGTH_LONG).show()
    }

    // ---- Konto ----

    fun eroeffnen(name: String, emoji: String, ich: Long, andere: Long, server: String) {
        buch.eroeffnen(name, emoji, ich, andere, server)
        hintergrundEinrichten()
        anstossen()
    }

    fun beitreten(code: String, name: String, emoji: String, server: String) {
        buch.beitreten(code, name, emoji, server)
        zuletztAufgefrischt = 0
        hintergrundEinrichten()
        anstossen()
    }

    /** Lokal ändern, dann rausschicken. */
    fun tun(was: Kontobuch.() -> Unit) {
        buch.was()
        anstossen()
    }

    private var zuletztAufgefrischt = 0L

    /** Beim Einladen den kompletten Stand noch mal hochladen, damit der andere ihn sofort findet. */
    fun einladungAuffrischen() {
        val jetzt = System.currentTimeMillis()
        if (jetzt - zuletztAufgefrischt < 10 * 60_000L) return
        zuletztAufgefrischt = jetzt
        tun { allesNochmal() }
    }

    private var einladungJob: Job? = null
    private var einladungSchluss: Job? = null

    /**
     * Solange die Einladung offen ist, gelten sechs Ziffern, alle zehn Minuten neue.
     * Beim Drehen vom Bildschirm geht sie kurz zu und wieder auf, das soll die Ziffern nicht wechseln.
     */
    fun einladungOffen(an: Boolean) {
        einladungSchluss?.cancel()
        if (!an) einladungSchluss = scope.launch(Dispatchers.Main) {
            delay(1_500)
            einladungJob?.cancel()
            kurz.value = null
        } else if (einladungJob?.isActive != true) neueZiffern()
    }

    fun neueZiffern() {
        einladungJob?.cancel()
        kurz.value = null
        einladungJob = scope.launch {
            while (true) {
                vorne.first { it } // Im Hintergrund laufen die alten Ziffern aus, neue gibt es erst wieder beim Hinsehen.
                zehnMinutenBedienen()
            }
        }
    }

    private suspend fun zehnMinutenBedienen() {
        val d = buch.daten
        if (d.code.isEmpty()) return awaitCancellation()
        val bis = System.currentTimeMillis() + Kurzcode.GILT_MS
        val g = Gastgeber(d.server, Einladung.link(d), bis = bis)
        fun stand(f: (KurzStand) -> KurzStand) = kurz.update { if (it?.ziffern == g.ziffern) f(it) else it }
        kurz.value = KurzStand(g.ziffern, bis)
        withTimeoutOrNull(Kurzcode.GILT_MS) {
            launch { try { awaitCancellation() } finally { g.trennen() } }
            while (true) {
                try {
                    withContext(Dispatchers.IO) {
                        g.bedienen({ stand { it.copy(verbunden = true) } }) { stand { it.copy(eingeloest = true) } }
                    }
                } catch (_: IOException) {
                    // gleich noch mal
                }
                ensureActive()
                stand { it.copy(verbunden = false) }
                delay(3_000)
            }
        }
    }

    /** Ziffern gegen die Einladung tauschen. null = Server nicht erreichbar. */
    suspend fun einloesen(server: String, ziffern: String): Gast.Ergebnis? = coroutineScope {
        val gast = Gast(server, ziffern)
        val wache = launch { try { awaitCancellation() } finally { gast.abbrechen() } }
        try {
            withContext(Dispatchers.IO) { gast.holen() }
        } catch (_: IOException) {
            null
        } finally {
            wache.cancel()
        }
    }

    private val seitenpruefung = Mutex()
    private var seiteZuletztDa = 0L

    /** Ist die Einladungsseite gerade da? Sonst geht der alte Text mit dem Code raus. */
    suspend fun seiteErreichbar(): Boolean = seitenpruefung.withLock {
        if (System.currentTimeMillis() - seiteZuletztDa in 0..3600_000L) return@withLock true
        val da = withContext(Dispatchers.IO) { Abruf.text(Einladung.SEITE, 4_000)?.contains("kratzkonto://") == true }
        if (da) seiteZuletztDa = System.currentTimeMillis()
        da
    }

    /** Einmal am Tag bei GitHub nachsehen, nach einem Fehlschlag frühestens nach vier Stunden wieder. */
    suspend fun versionPruefen() {
        val jetzt = System.currentTimeMillis()
        if (prefs.getLong("versionAb", 0) - jetzt in 1..TAG_MS) return
        prefs.edit { putLong("versionAb", jetzt + TAG_MS / 6) }
        val v = withContext(Dispatchers.IO) { Abruf.text(Abruf.NEUESTE, 10_000) }?.let(Version::ausAntwort) ?: return
        prefs.edit { putLong("versionAb", jetzt + TAG_MS); putString("neueVersion", v) }
        neueVersion.value = v.takeIf { Version.neuer(it, BuildConfig.VERSION_NAME) }
    }

    fun nachVersionSehen() {
        scope.launch { versionPruefen() }
    }

    fun wiederherstellen(d: Daten) {
        buch.wiederherstellen(d)
        hintergrundEinrichten()
        anstossen()
    }

    /** Abbrechen, bevor das Konto geladen ist. */
    fun verlassen() {
        PostDienst.stoppen(this)
        WorkManager.getInstance(this).cancelAllWork()
        uhrSetzen(Stoppuhr())
        buch.verlassen()
        netz.value = Netz.UNBEKANNT
        zuletztAufgefrischt = 0
    }

    // ---- Stoppuhr ----

    private fun uhrSetzen(u: Stoppuhr) {
        val vorher = uhr.value
        uhr.value = u
        prefs.edit { putString("uhr", u.alsText()) }
        Meldungen.stoppuhr(this, buch.daten, u)
        if (u.laeuft != vorher.laeuft || u.zielSek != vorher.zielSek) erinnern(u)
    }

    private fun live(u: Stoppuhr, laeuft: Boolean) {
        if (buch.daten.andere != null) tun { stoppuhrMelden(u.kratzer, u.seit, u.bisherMs, laeuft) }
    }

    fun uhrStart(kratzer: String) {
        uhrSetzen(uhr.value.copy(kratzer = kratzer).start(System.currentTimeMillis()))
        live(uhr.value, true)
    }

    fun uhrPause() {
        uhrSetzen(uhr.value.pause(System.currentTimeMillis()))
        live(uhr.value, false)
    }

    fun uhrZurueck() {
        val lief = uhr.value.laeuft
        uhrSetzen(uhr.value.zurueck())
        if (lief) live(uhr.value, false)
    }

    /** Aus der Benachrichtigung oder von der Rückenkarte. Eine laufende Uhr bleibt, wie sie ist. */
    fun kratzenStarten() {
        buch.antworten(Antwort.START)
        Meldungen.juckreizWeg(this)
        if (uhr.value.aktiv) anstossen() else uhrStart(buch.daten.ich)
    }

    fun antworten(a: Antwort) {
        tun { antworten(a) }
        Meldungen.juckreizWeg(this)
    }

    fun uhrEinstellen(kratzer: String = uhr.value.kratzer, ziel: Long = uhr.value.zielSek) =
        uhrSetzen(uhr.value.copy(kratzer = kratzer, zielSek = ziel))

    private fun erinnern(u: Stoppuhr) {
        val wm = WorkManager.getInstance(this)
        wm.cancelUniqueWork("ziel")
        wm.cancelUniqueWork("vergessen")
        if (!u.laeuft) return
        val schon = u.sek(System.currentTimeMillis())
        if (u.zielSek > schon) wm.enqueueUniqueWork(
            "ziel", ExistingWorkPolicy.REPLACE, ErinnerungsWorker.auftrag("ziel", u.zielSek - schon)
        )
        val spaet = maxOf(45 * 60L, u.zielSek + 15 * 60L)
        if (spaet > schon) wm.enqueueUniqueWork(
            "vergessen", ExistingWorkPolicy.REPLACE, ErinnerungsWorker.auftrag("vergessen", spaet - schon)
        )
    }

    // ---- Einstellungen ----

    fun aussehenSetzen(a: Aussehen) {
        aussehen.value = a
        prefs.edit { putString("aussehen", a.alsText()) }
    }

    fun sofortSetzen(an: Boolean) {
        sofort.value = an
        prefs.edit { putBoolean("sofort", an) }
        dienstPruefen()
    }

    /** Nur aus dem Vordergrund aufrufen, sonst lässt Android den Dienst nicht starten. */
    fun dienstPruefen() {
        if (sofort.value && daten.value.angemeldet) PostDienst.starten(this) else PostDienst.stoppen(this)
    }
}

private const val TAG_MS = 24 * 3600_000L

val Context.app get() = applicationContext as App
