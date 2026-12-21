package de.timofiedler.kratzkonto

import de.timofiedler.kratzkonto.kern.Aussehen
import android.app.Application
import android.content.Context
import androidx.core.content.edit
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import de.timofiedler.kratzkonto.kern.Daten
import de.timofiedler.kratzkonto.kern.Ereignis
import de.timofiedler.kratzkonto.kern.Kontobuch
import de.timofiedler.kratzkonto.kern.Stoppuhr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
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
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

enum class Netz { UNBEKANNT, DA, WEG }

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
    val eingang = MutableStateFlow<String?>(null)

    /** Reiter, der als Nächstes gezeigt werden soll (z. B. nach Tipp auf eine Benachrichtigung). */
    val sprung = MutableStateFlow<String?>(null)

    private val lauscher = MutableStateFlow(emptySet<String>())
    @Volatile var sichtbar = false
        private set

    override fun onCreate() {
        super.onCreate()
        buch = Kontobuch(File(filesDir, "konto.txt")) { daten.value = it }
        daten.value = buch.daten
        uhr.value = Stoppuhr.aus(prefs.getString("uhr", null))
        aussehen.value = Aussehen.aus(prefs.getString("aussehen", null))
        sofort.value = prefs.getBoolean("sofort", true)
        Meldungen.kanaeleAnlegen(this)
        if (daten.value.code.isNotEmpty()) hintergrundEinrichten()
        scope.launch {
            combine(lauscher, daten) { l, d -> if (l.isEmpty() || d.code.isEmpty()) "" else d.code + d.server }
                .distinctUntilChanged()
                .collectLatest { if (it.isNotEmpty()) lauschen() }
        }
    }

    // ---- Abgleich ----

    private suspend fun lauschen() {
        var pause = 2_000L
        while (true) {
            currentCoroutineContext().ensureActive()
            if (abgleichen()) {
                val d = buch.daten
                val leitung = buch.leitung()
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
                                melden(buch.verarbeiten(d.code, listOf(post)))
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

    fun lauschen(wer: String, an: Boolean) {
        if (wer == "app") sichtbar = an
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
        zettel.trySend(text)
    }

    // ---- Konto ----

    fun eroeffnen(name: String, emoji: String, ich: Long, andere: Long, server: String) {
        buch.eroeffnen(name, emoji, ich, andere, server)
        hintergrundEinrichten()
        anstossen()
    }

    fun beitreten(code: String, name: String, emoji: String, server: String) {
        buch.beitreten(code, name, emoji, server)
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

val Context.app get() = applicationContext as App
