package de.timofiedler.kratzkonto.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import de.timofiedler.kratzkonto.App
import de.timofiedler.kratzkonto.Netz
import de.timofiedler.kratzkonto.R
import de.timofiedler.kratzkonto.kern.Buchung
import de.timofiedler.kratzkonto.kern.Daten
import de.timofiedler.kratzkonto.kern.Dauer
import kotlinx.coroutines.delay

@Composable
fun jetztSekuendlich(an: Boolean = true): Long {
    var t by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(an) {
        while (an) {
            t = System.currentTimeMillis()
            delay(1000 - t % 1000)
        }
    }
    return t
}

@Composable
fun KontoSeite(
    app: App, d: Daten, bearbeiten: (Buchung) -> Unit, annehmen: () -> Unit, zurUhr: () -> Unit, zumAuszug: () -> Unit,
) {
    val netz by app.netz.collectAsState()
    val ich = d.meine ?: return
    val andere = d.andere
    var juckt by rememberSaveable { mutableStateOf(false) }
    var ueberweisen by rememberSaveable { mutableStateOf(false) }

    Kratzkarte(
        "${ich.emoji}  ${ich.name}", Dauer.konto(d.saldo(ich.id)), kartenText(d), Modifier.testTag("karte")
    )
    if (netz == Netz.WEG) Text(
        "Keine Verbindung. Buchen geht trotzdem, wird nachgereicht.", style = typo.bodyMedium, color = farben.zweitText
    )
    if (andere == null) EinladungsKasten(app, annehmen) else {
        JuckreizKasten(app, d, zurUhr)
        LiveKasten(d)
        Kasten {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Gesicht(andere, zweit = true)
                Text(andere.name, Modifier.weight(1f), style = typo.titleMedium)
                Text(Dauer.konto(d.saldo(andere.id)), Modifier.testTag("andere"), style = typo.headlineSmall.ziffern)
            }
            Luft(12)
            Knopf("Zeit überweisen", Modifier.fillMaxWidth(), R.drawable.ic_ueberweisen, voll = false) {
                if (d.andereKannMehr) ueberweisen = true else app.hinweis(zuAlt(d))
            }
        }
        Knopf("Mein Rücken juckt", Modifier.fillMaxWidth(), R.drawable.ic_kralle, voll = false) { juckt = true }
    }

    if (d.andereKannMehr) d.sitzungen().filter { it.kratzer != d.ich }.maxByOrNull { it.beginn }
        ?.takeIf { d.krallen(it) == 0 && System.currentTimeMillis() - it.beginn < 24 * 3600_000L }
        ?.let { Kasten { Bewerten(app, d, it) } }

    val letzte = d.auszug().take(3)
    if (letzte.isNotEmpty()) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Abschnitt("Zuletzt")
            TextButton(zumAuszug) { Text("Alle ansehen") }
        }
        Kasten(innen = androidx.compose.foundation.layout.PaddingValues(vertical = 4.dp)) {
            letzte.forEach { BuchungsZeile(d, it, mitTag = true) { bearbeiten(it) } }
        }
    }

    if (juckt && andere != null) JuckreizBlatt(app, andere.name) { juckt = false }
    if (ueberweisen && andere != null) UeberweisungsBlatt(app, d, andere) { ueberweisen = false }
}

/** Warum etwas noch nicht geht, solange das andere Handy 1.0.0 hat. */
fun zuAlt(d: Daten) = "${d.andere?.name} hat noch die alte Version. Nach dem Update dort geht das hier auch."

private fun kartenText(d: Daten): String {
    val s = d.saldo(d.ich)
    val wer = d.andere?.name ?: return "Fehlt nur noch der andere Rücken"
    return when {
        s < 0 -> "Im Dispo. $wer hat was gut."
        s == 0L -> "Leer gekratzt. Jetzt bist du dran."
        s < 60 -> "Reicht noch für einmal kurz jucken"
        s < 3600 -> "So lange darfst du dich kratzen lassen"
        else -> "Du könntest dir einen freien Abend gönnen"
    }
}

@Composable
fun LiveKasten(d: Daten) {
    val l = d.live ?: return
    val jetzt = jetztSekuendlich(l.laeuft)
    if (!l.laeuft || jetzt - l.gemeldet > 3 * 3600_000L) return
    val sek = (l.bisher + (jetzt - l.seit).coerceAtLeast(0)) / 1000
    val f = farben
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(f.zweit).padding(16.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text("${d.personen[l.kratzer]?.name ?: "Jemand"} kratzt gerade", style = typo.titleMedium, color = f.aufZweit)
            Text("Stoppuhr läuft bei ${d.andere?.name}", style = typo.bodySmall, color = f.aufZweit)
        }
        Text(Dauer.uhr(sek), style = typo.headlineSmall.ziffern, color = f.aufZweit)
    }
}

@Composable
fun EinladungsKasten(app: App, annehmen: (() -> Unit)? = null) {
    var offen by rememberSaveable { mutableStateOf(false) }
    val d by app.daten.collectAsState()
    Kasten {
        Text("Jetzt die zweite Person einladen", style = typo.titleLarge)
        Luft(4)
        Text("QR-Code zeigen, sechs Ziffern vorlesen oder einen Link schicken.", color = farben.leise)
        Luft(14)
        Knopf("Einladen", Modifier.fillMaxWidth().testTag("einladen"), R.drawable.ic_teilen) { offen = true }
        if (annehmen != null) TextButton(annehmen) { Text("Ich habe selbst eine Einladung") }
    }
    if (offen) EinladungsBlatt(app, d) { offen = false }
}
