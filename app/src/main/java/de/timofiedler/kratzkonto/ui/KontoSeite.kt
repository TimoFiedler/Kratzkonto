package de.timofiedler.kratzkonto.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.timofiedler.kratzkonto.App
import de.timofiedler.kratzkonto.Netz
import de.timofiedler.kratzkonto.R
import de.timofiedler.kratzkonto.kern.Buchung
import de.timofiedler.kratzkonto.kern.Daten
import de.timofiedler.kratzkonto.kern.Dauer
import de.timofiedler.kratzkonto.kern.Einladung
import de.timofiedler.kratzkonto.kern.Spielereien
import de.timofiedler.kratzkonto.kern.Stempel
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
fun KontoSeite(app: App, d: Daten, bearbeiten: (Buchung) -> Unit, zumAuszug: () -> Unit) {
    val netz by app.netz.collectAsState()
    val ich = d.meine ?: return
    val andere = d.andere
    var juckt by remember { mutableStateOf(false) }

    Kratzkarte(
        "${ich.emoji}  ${ich.name}", Dauer.konto(d.saldo(ich.id)), kartenText(d), Modifier.testTag("karte")
    )
    if (netz == Netz.WEG) Text(
        "Keine Verbindung. Buchen geht trotzdem, wird nachgereicht.", style = typo.bodyMedium, color = farben.zweitText
    )
    if (andere == null) EinladungsKasten(app, d) else {
        LiveKasten(d)
        Kasten {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Gesicht(andere, zweit = true)
                Text(andere.name, Modifier.weight(1f), style = typo.titleMedium)
                Text(Dauer.konto(d.saldo(andere.id)), Modifier.testTag("andere"), style = typo.headlineSmall.ziffern)
            }
        }
        Knopf("Mein Rücken juckt", Modifier.fillMaxWidth(), R.drawable.ic_kralle, voll = false) { juckt = true }
    }

    val letzte = d.auszug().take(3)
    if (letzte.isNotEmpty()) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Abschnitt("Zuletzt")
            TextButton(zumAuszug) { Text("Alle ansehen") }
        }
        Kasten(innen = androidx.compose.foundation.layout.PaddingValues(vertical = 4.dp)) {
            letzte.forEach { BuchungsZeile(d, it, mitTag = true) { bearbeiten(it) } }
        }
        Verdienst(d)
    }

    if (juckt && andere != null) AlertDialog(
        onDismissRequest = { juckt = false },
        title = { Text("Was soll ${andere.name} wissen?", style = typo.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Spielereien.juckreize.forEach { t ->
                    Knopf(t, Modifier.fillMaxWidth(), voll = false) {
                        app.tun { jucken(t) }
                        app.hinweis("Ist unterwegs zu ${andere.name}.")
                        juckt = false
                    }
                }
            }
        },
        confirmButton = { TextButton({ juckt = false }) { Text("Geht schon wieder") } },
        containerColor = farben.flaeche
    )
}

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
fun EinladungsKasten(app: App, d: Daten) {
    val c = LocalContext.current
    LaunchedEffect(d.code) { app.einladungAuffrischen() }
    Kasten {
        Text("Jetzt die zweite Person einladen", style = typo.titleLarge)
        Luft(4)
        Text("Schick die Einladung per WhatsApp, Signal oder was ihr sonst nutzt.", color = farben.leise)
        Text(
            d.code, Modifier.fillMaxWidth().padding(vertical = 16.dp).testTag("einladungscode"),
            style = typo.headlineSmall.ziffern, textAlign = TextAlign.Center, color = farben.hauptText
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Knopf("Einladung schicken", Modifier.weight(1f), R.drawable.ic_teilen) { einladungTeilen(c, d) }
            RundKnopf(R.drawable.ic_kopieren, "Einladung kopieren", groesse = 52.dp) {
                (c.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                    .setPrimaryClip(ClipData.newPlainText("Kratzkonto", Einladung.text(d)))
                app.hinweis("Einladung kopiert.")
            }
        }
        Luft(10)
        Text(
            "Wer den Code hat, kann mitlesen und mitbuchen. Also nur an die eine Person schicken.",
            style = typo.bodySmall, color = farben.leise
        )
    }
}

fun einladungTeilen(c: Context, d: Daten) = c.startActivity(
    Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, Einladung.text(d)), null)
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Verdienst(d: Daten) {
    var info by remember { mutableStateOf<Stempel?>(null) }
    val f = farben
    val leute = listOfNotNull(d.meine, d.andere)
    val summe = leute.sumOf { d.gekratzt(it.id) }.coerceAtLeast(1)
    Abschnitt("Wer kratzt wie viel")
    Kasten {
        Row(Modifier.fillMaxWidth().height(14.dp).clip(CircleShape).background(f.flaeche2)) {
            leute.forEachIndexed { i, p ->
                val anteil = d.gekratzt(p.id).toFloat() / summe
                if (anteil > 0) Box(Modifier.weight(anteil).height(14.dp).background(if (i == 0) f.haupt else f.zweit))
            }
        }
        leute.forEachIndexed { i, p ->
            val sek = d.gekratzt(p.id)
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Gesicht(p, 36.dp, zweit = i == 1)
                Column(Modifier.weight(1f)) {
                    Text(Spielereien.rang(sek).name, style = typo.titleMedium)
                    val n = Spielereien.naechster(sek)
                    Text(
                        if (n == null) "Mehr geht nicht" else "Noch ${Dauer.satz(n.abSek - sek)} bis ${n.name}",
                        style = typo.bodySmall, color = f.leise
                    )
                }
                Text(Dauer.uhr(sek), style = typo.titleMedium.ziffern)
            }
        }
    }
    Abschnitt("Deine Stempelkarte")
    FlowRow(
        Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Arrangement.spacedBy(10.dp), maxItemsInEachRow = 3
    ) {
        Spielereien.stempel(d, d.ich).forEachIndexed { i, s ->
            Column(
                Modifier.weight(1f).semantics(true) { contentDescription = "${s.name}: ${s.wofuer}" + if (s.geschafft) ", geschafft" else ", offen" },
                Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally
            ) {
                val farbe = if (s.geschafft) f.zweitText else f.linie
                androidx.compose.material3.Surface(
                    onClick = { info = s }, shape = CircleShape, color = f.flaeche,
                    modifier = Modifier.size(76.dp).rotate(if (s.geschafft) listOf(-9f, 6f, -4f, 11f, -6f, 4f)[i] else 0f)
                        .border(if (s.geschafft) 3.dp else 1.5.dp, farbe, CircleShape)
                ) {
                    Box(contentAlignment = Alignment.Center) { Text(s.zeichen, style = typo.headlineSmall, color = farbe) }
                }
                Text(s.name, style = typo.labelMedium, color = if (s.geschafft) f.schrift else f.leise)
            }
        }
    }
    info?.let { s ->
        AlertDialog(
            { info = null }, { TextButton({ info = null }) { Text("Alles klar") } }, title = { Text(s.name) },
            text = { Text(s.wofuer + if (s.geschafft) ". Hast du." else ". Fehlt dir noch.") }, containerColor = f.flaeche
        )
    }
}
