package de.timofiedler.kratzkonto

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.res.Configuration
import android.view.View
import android.widget.RemoteViews
import de.timofiedler.kratzkonto.kern.Daten
import de.timofiedler.kratzkonto.kern.Dauer
import de.timofiedler.kratzkonto.kern.Farbsatz
import de.timofiedler.kratzkonto.kern.Modus

/** Beide Kontostände auf dem Startbildschirm. Wird nur neu gezeichnet, wenn sich wirklich etwas geändert hat. */
class Widget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) = zeichnen(c)

    data class Zeile(val name: String, val stand: String)
    data class Stand(val ich: Zeile?, val andere: Zeile?) {
        companion object {
            fun aus(d: Daten) = Stand(
                d.meine?.takeIf { d.angemeldet }?.let { Zeile("${it.emoji} ${it.name}", Dauer.konto(d.saldo(it.id))) },
                d.andere?.takeIf { d.angemeldet }?.let { Zeile("${it.emoji} ${it.name}", Dauer.konto(d.saldo(it.id))) }
            )
        }
    }

    companion object {
        fun zeichnen(c: Context) {
            val m = AppWidgetManager.getInstance(c) ?: return // Geräte ohne Widgets gibt es auch
            val ids = m.getAppWidgetIds(ComponentName(c, Widget::class.java))
            if (ids.isNotEmpty()) m.updateAppWidget(ids, ansicht(c))
        }

        fun ansicht(c: Context): RemoteViews {
            val s = Stand.aus(c.app.daten.value)
            val a = c.app.aussehen.value
            val nacht = c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
            val f = Farbsatz.aus(a, if (a.modus == Modus.SYSTEM) nacht else a.modus != Modus.HELL)
            return RemoteViews(c.packageName, R.layout.widget).apply {
                setInt(R.id.grund, "setColorFilter", f.flaeche)
                setInt(R.id.kreis, "setColorFilter", f.haupt)
                setInt(R.id.kralle, "setColorFilter", f.aufHaupt)
                fun zeile(name: Int, stand: Int, z: Zeile?, farbe: Int) {
                    setTextViewText(name, z?.name ?: "")
                    setTextViewText(stand, z?.stand ?: "")
                    setTextColor(name, f.leise)
                    setTextColor(stand, farbe)
                }
                zeile(R.id.name1, R.id.stand1, s.ich ?: Zeile("Kratzkonto", "0:00"), f.hauptText)
                zeile(R.id.name2, R.id.stand2, s.andere, f.zweitText)
                setViewVisibility(R.id.zweiter, if (s.andere == null) View.GONE else View.VISIBLE)
                setOnClickPendingIntent(R.id.wurzel, Meldungen.oeffnen(c, "konto"))
                setOnClickPendingIntent(R.id.knopf, Meldungen.oeffnen(c, "kratzen"))
            }
        }
    }
}
