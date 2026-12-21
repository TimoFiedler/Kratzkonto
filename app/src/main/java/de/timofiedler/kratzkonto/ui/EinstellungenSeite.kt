package de.timofiedler.kratzkonto.ui

import de.timofiedler.kratzkonto.kern.Modus
import de.timofiedler.kratzkonto.kern.PALETTEN
import de.timofiedler.kratzkonto.kern.Ton
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.timofiedler.kratzkonto.App
import de.timofiedler.kratzkonto.BuildConfig
import de.timofiedler.kratzkonto.Netz
import de.timofiedler.kratzkonto.R
import de.timofiedler.kratzkonto.kern.Daten

@Composable
fun EinstellungenSeite(app: App, d: Daten) {
    val c = LocalContext.current
    Text("Einstellungen", style = typo.headlineMedium)

    Abschnitt("Farben")
    FarbKasten(app)

    Abschnitt("Du")
    Kasten {
        var name by rememberSaveable(d.meine?.name) { mutableStateOf(d.meine?.name.orEmpty()) }
        var emoji by rememberSaveable(d.meine?.emoji) { mutableStateOf(d.meine?.emoji.orEmpty()) }
        Feld(name, "Dein Name") { name = it.take(24) }
        Luft(12)
        GesichtWahl(emoji) { emoji = it }
        if (name.isNotBlank() && (name.trim() != d.meine?.name || emoji != d.meine?.emoji)) {
            Luft(12)
            Knopf("Übernehmen", Modifier.fillMaxWidth()) { app.tun { profil(name, emoji) } }
        }
    }

    Abschnitt("Startguthaben")
    Kasten {
        val ids = listOf(d.ich, d.andere?.id ?: "*")
        var a by remember(d.start) { mutableLongStateOf(d.startVon(ids[0]) / 60) }
        var b by remember(d.start) { mutableLongStateOf(d.startVon(ids[1]) / 60) }
        MinutenZeile(d.meine?.name ?: "Du", a) { a = it }
        Luft(10)
        MinutenZeile(d.andere?.name ?: "Die andere Person", b) { b = it }
        val anders = a != d.startVon(ids[0]) / 60 || b != d.startVon(ids[1]) / 60
        if (anders) {
            Luft(12)
            Knopf("Übernehmen", Modifier.fillMaxWidth()) {
                app.tun {
                    if (a != d.startVon(ids[0]) / 60) startguthaben(ids[0], a * 60)
                    if (b != d.startVon(ids[1]) / 60) startguthaben(ids[1], b * 60)
                }
            }
        }
        Luft(8)
        Text("Verschiebt den Kontostand von Anfang an. Die Buchungen bleiben, wie sie sind.", style = typo.bodySmall, color = farben.leise)
    }

    Abschnitt("Benachrichtigungen")
    Kasten {
        val sofort by app.sofort.collectAsState()
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Sofort Bescheid bekommen", style = typo.titleMedium)
                Text(
                    "Hält die Verbindung offen, dafür verlangt Android einen kleinen Eintrag in der Leiste. Ausgeschaltet schaut die App etwa alle 15 Minuten nach.",
                    style = typo.bodySmall, color = farben.leise
                )
            }
            Switch(sofort, { app.sofortSetzen(it) }, Modifier.semantics { contentDescription = "Sofort Bescheid bekommen" })
        }
        TextButton({
            c.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName))
        }) { Text("Töne und Kanäle in Android einstellen") }
    }

    Abschnitt("Verbindung")
    Kasten {
        val netz by app.netz.collectAsState()
        val stand = when {
            netz == Netz.WEG -> "Keine Verbindung"
            d.offen.isNotEmpty() -> "Wird übertragen"
            netz == Netz.DA -> "Alles übertragen"
            else -> "Verbinde"
        }
        Text(stand, style = typo.titleMedium)
        Text(
            (if (d.letzterAbruf > 0) "Zuletzt abgeglichen um ${uhrzeit(d.letzterAbruf)} über " else "Server: ") + d.server.substringAfter("://"),
            style = typo.bodySmall, color = farben.leise
        )
        Luft(12)
        Text("Euer Code", style = typo.titleSmall)
        Text(d.code, style = typo.titleLarge.ziffern, color = farben.hauptText)
        Text("Brauchst du, wenn jemand von euch das Handy wechselt.", style = typo.bodySmall, color = farben.leise)
        Luft(12)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Knopf("Abgleichen", Modifier.weight(1f), voll = false) { app.tun { hallo() } }
            Knopf("Code schicken", Modifier.weight(1f), voll = false) {
                app.einladungAuffrischen()
                einladungTeilen(c, d)
            }
        }
    }

    Abschnitt("Schluss machen")
    Kasten {
        var sicher by remember { mutableStateOf(false) }
        Text("Nur mit der App. Das Konto verschwindet von diesem Handy, das andere behält alles.", color = farben.leise)
        TextButton({ sicher = true }) { Text("Konto von diesem Handy entfernen", color = farben.zweitText) }
        if (sicher) AlertDialog(
            { sicher = false },
            { TextButton({ sicher = false; app.verlassen() }) { Text("Entfernen", color = farben.zweitText) } },
            dismissButton = { TextButton({ sicher = false }) { Text("Behalten") } },
            title = { Text("Konto entfernen?", style = typo.titleLarge) },
            text = {
                Text(
                    if (d.andere == null) "Es gibt noch kein zweites Handy. Das Konto ist danach endgültig weg."
                    else "Notier dir vorher den Code ${d.code}. Damit kommst du später wieder rein, solange das andere Handy das Konto noch hat."
                )
            },
            containerColor = farben.flaeche
        )
    }
    TextButton({ c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/TimoFiedler/Kratzkonto"))) }) {
        Text("Version ${BuildConfig.VERSION_NAME}, Quellcode auf GitHub")
    }
}

@Composable
private fun FarbKasten(app: App) = Kasten {
    val a by app.aussehen.collectAsState()
    val f = farben
    PALETTEN.chunked(4).forEach { reihe ->
        Row(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
            reihe.forEach { p ->
                val an = a.haupt == p.haupt && a.zweit == p.zweit
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                        .clickable { app.aussehenSetzen(a.copy(haupt = p.haupt, zweit = p.zweit)) }.padding(vertical = 4.dp),
                    Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally
                ) {
                    Box(
                        Modifier.size(52.dp).border(if (an) 3.dp else 0.dp, if (an) f.schrift else f.flaeche, CircleShape)
                            .padding(5.dp).clip(CircleShape)
                            .background(Brush.verticalGradient(0f to Color(p.haupt), .68f to Color(p.haupt), .68f to Color(p.zweit), 1f to Color(p.zweit)))
                    )
                    Text(p.name, style = typo.labelSmall, maxLines = 1)
                }
            }
        }
    }
    FarbRegler("Hauptfarbe", a.haupt) { app.aussehenSetzen(a.copy(haupt = it)) }
    FarbRegler("Zweitfarbe", a.zweit) { app.aussehenSetzen(a.copy(zweit = it)) }
    Text("Tönung vom Hintergrund", style = typo.titleSmall)
    Slider(
        a.toenung, { app.aussehenSetzen(a.copy(toenung = it)) },
        Modifier.semantics { contentDescription = "Tönung vom Hintergrund" },
        colors = SliderDefaults.colors(thumbColor = f.hauptText, activeTrackColor = f.hauptText, inactiveTrackColor = f.flaeche2)
    )
    Luft(4)
    Schalter(Modus.entries.map { it to it.text }, a.modus) { app.aussehenSetzen(a.copy(modus = it)) }
}

/** Farbton und Helligkeit. Die Sättigung bleibt kräftig genug, damit nichts matschig wird. */
@Composable
private fun FarbRegler(name: String, farbe: Int, setzen: (Int) -> Unit) {
    // Eigener Zustand: Beim Zurückrechnen aus RGB würde der Regler sonst leicht springen.
    var ton by remember { mutableStateOf(Ton.hsl(farbe)) }
    if (Ton.farbe(ton[0], ton[1], ton[2]) != farbe) ton = Ton.hsl(farbe)
    fun neu(h: Float, l: Float) {
        ton = floatArrayOf(h, ton[1].coerceAtLeast(.45f), l)
        val c = Ton.farbe(ton[0], ton[1], ton[2])
        setzen(c)
    }
    Row(Modifier.padding(top = 4.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Box(Modifier.size(22.dp).clip(CircleShape).background(Color(farbe)))
        Text(name, style = typo.titleSmall)
    }
    Verlauf((0..12).map { Color(Ton.farbe(it * 30f % 360, .7f, .5f)) }, ton[0] / 360f, "$name, Farbton") { neu(it * 359f, ton[2]) }
    Verlauf(listOf(.2f, .45f, .7f).map { Color(Ton.farbe(ton[0], ton[1], it)) }, (ton[2] - .2f) / .5f, "$name, Helligkeit") {
        neu(ton[0], .2f + it * .5f)
    }
}

@Composable
private fun Verlauf(farbreihe: List<Color>, wert: Float, name: String, setzen: (Float) -> Unit) =
    Box(Modifier.fillMaxWidth().height(44.dp), Alignment.Center) {
        Box(Modifier.fillMaxWidth().height(14.dp).clip(CircleShape).background(Brush.horizontalGradient(farbreihe)))
        Slider(
            wert.coerceIn(0f, 1f), setzen, Modifier.semantics { contentDescription = name },
            colors = SliderDefaults.colors(
                thumbColor = farben.schrift, activeTrackColor = Color.Transparent, inactiveTrackColor = Color.Transparent
            )
        )
    }
