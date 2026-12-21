package de.timofiedler.kratzkonto

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import de.timofiedler.kratzkonto.kern.Daten
import de.timofiedler.kratzkonto.kern.Dauer
import de.timofiedler.kratzkonto.kern.Ereignis
import de.timofiedler.kratzkonto.kern.Stoppuhr

object Meldungen {
    data class Meldung(val titel: String, val text: String, val kanal: String, val id: Int, val reiter: String = "konto")

    const val ID_DIENST = 1
    private const val ID_UHR = 2

    fun kanaeleAnlegen(c: Context) {
        fun kanal(id: String, wichtig: Int, name: String, text: String) =
            NotificationChannelCompat.Builder(id, wichtig).setName(name).setDescription(text).build()
        NotificationManagerCompat.from(c).createNotificationChannelsCompat(
            listOf(
                kanal("buchung", NotificationManagerCompat.IMPORTANCE_HIGH, "Buchungen", "Neu, geändert oder gelöscht"),
                kanal("juckt", NotificationManagerCompat.IMPORTANCE_HIGH, "Juckreiz", "Wenn der andere Rücken juckt"),
                kanal("uhr", NotificationManagerCompat.IMPORTANCE_LOW, "Stoppuhr", "Läuft gerade"),
                kanal("wecker", NotificationManagerCompat.IMPORTANCE_HIGH, "Zeit ist um", "Ziel erreicht oder Stoppen vergessen"),
                kanal("dienst", NotificationManagerCompat.IMPORTANCE_MIN, "Verbindung", "Hält die Verbindung offen. Kannst du ausblenden."),
            )
        )
    }

    fun text(d: Daten, e: Ereignis): Meldung {
        val anderer = d.andere?.name ?: "Dein Gegenüber"
        fun wer(id: String) = d.personen[id]?.name ?: "Jemand"
        val stand = "Dein Stand: ${Dauer.konto(d.saldo(d.ich))}"
        fun buchung(titel: String, text: String, id: String) = Meldung(titel, text, "buchung", id.hashCode(), "auszug")
        return when (e) {
            is Ereignis.Neu -> buchung(
                "$anderer hat ${Dauer.uhr(e.b.sek)} gebucht",
                (if (e.b.kratzer == d.ich) "Gutschrift für dich." else "Geht von deinem Konto ab.") + " $stand", e.b.id
            )
            is Ereignis.Geaendert -> {
                val was = buildList {
                    if (e.alt.sek != e.neu.sek) add("Dauer ${Dauer.uhr(e.alt.sek)} → ${Dauer.uhr(e.neu.sek)}")
                    if (e.alt.kratzer != e.neu.kratzer) add("gekratzt hat jetzt ${wer(e.neu.kratzer)}")
                    if (e.alt.beginn != e.neu.beginn) add("Uhrzeit angepasst")
                    if (e.alt.notiz != e.neu.notiz) add("Notiz angepasst")
                }
                buchung("$anderer hat eine Buchung geändert", was.joinToString(", ") + ". $stand", e.neu.id)
            }
            is Ereignis.Geloescht -> buchung("$anderer hat ${Dauer.uhr(e.b.sek)} gelöscht", stand, e.b.id)
            is Ereignis.Zurueckgeholt -> buchung("$anderer hat ${Dauer.uhr(e.b.sek)} zurückgeholt", stand, e.b.id)
            is Ereignis.StartGeaendert -> buchung(
                "$anderer hat das Startguthaben geändert",
                "${wer(e.person)}: ${Dauer.konto(e.alt)} → ${Dauer.konto(e.neu)}. $stand", "start" + e.person
            )
            is Ereignis.Beigetreten -> Meldung("${e.p.name} ist dabei", "Euer Konto ist eröffnet.", "buchung", 10)
            is Ereignis.Juckt -> Meldung("${wer(e.person)} juckt’s", e.text, "juckt", 11, "kratzen")
        }
    }

    fun ziel(u: Stoppuhr) = Meldung("${Dauer.satz(u.zielSek)} sind um", "Die Uhr läuft weiter, bis du stoppst.", "wecker", 12, "kratzen")

    fun vergessen(u: Stoppuhr) = Meldung(
        "Kratzt ihr noch?",
        "Die Stoppuhr läuft seit ${Dauer.satz(u.sek(System.currentTimeMillis()))}. Beim Buchen kannst du die Zeit kürzen.",
        "wecker", 13, "kratzen"
    )

    private fun oeffnen(c: Context, reiter: String): PendingIntent = PendingIntent.getActivity(
        c, reiter.hashCode(),
        Intent(c, MainActivity::class.java).putExtra("reiter", reiter)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun bauen(c: Context, kanal: String, reiter: String) = NotificationCompat.Builder(c, kanal)
        .setSmallIcon(R.drawable.ic_kralle)
        .setColor(c.app.aussehen.value.haupt)
        .setContentIntent(oeffnen(c, reiter))

    fun zeigen(c: Context, m: Meldung) = absenden(
        c, m.id,
        bauen(c, m.kanal, m.reiter).setContentTitle(m.titel).setContentText(m.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(m.text))
            .setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true).build()
    )

    fun stoppuhr(c: Context, d: Daten, u: Stoppuhr) {
        if (!u.aktiv) return NotificationManagerCompat.from(c).cancel(ID_UHR)
        val jetzt = System.currentTimeMillis()
        val b = bauen(c, "uhr", "kratzen").setOngoing(true).setOnlyAlertOnce(true)
            .setContentTitle("${d.personen[u.kratzer]?.name ?: "Jemand"} kratzt")
        if (u.laeuft) b.setUsesChronometer(true).setWhen(jetzt - u.ms(jetzt)).setShowWhen(true).setContentText("Zum Stoppen tippen")
        else b.setShowWhen(false).setContentText("Pause bei ${Dauer.uhr(u.sek(jetzt))}")
        absenden(c, ID_UHR, b.build())
    }

    fun dienst(c: Context): Notification = bauen(c, "dienst", "konto")
        .setContentTitle("Kratzkonto ist verbunden")
        .setPriority(NotificationCompat.PRIORITY_MIN).setShowWhen(false).setOngoing(true).build()

    private fun absenden(c: Context, id: Int, n: Notification) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        NotificationManagerCompat.from(c).notify(id, n)
    }
}
