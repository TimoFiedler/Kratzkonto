package de.timofiedler.kratzkonto.ui

import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.timofiedler.kratzkonto.App
import de.timofiedler.kratzkonto.Netz
import de.timofiedler.kratzkonto.R
import de.timofiedler.kratzkonto.kern.Code
import de.timofiedler.kratzkonto.kern.Daten
import de.timofiedler.kratzkonto.kern.Einladung

val GESICHTER = listOf("🐻", "🦊", "🐱", "🦥", "🐨", "🦔", "🐙", "🦖", "🐸", "🦉", "🐝", "🌵")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GesichtWahl(wert: String, wahl: (String) -> Unit) = FlowRow(
    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)
) {
    val f = farben
    GESICHTER.forEach { g ->
        Box(
            Modifier.size(48.dp).clip(CircleShape).background(if (g == wert) f.haupt else f.flaeche2)
                .clickable { wahl(g) }.semantics { selected = g == wert }, Alignment.Center
        ) { Text(g, fontSize = 23.sp) }
    }
}

@Composable
private fun Seite(inhalt: @Composable () -> Unit) = Column(
    Modifier.fillMaxSize().systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
    Arrangement.spacedBy(16.dp)
) { inhalt() }

@Composable
fun Einstieg(app: App) {
    var schritt by rememberSaveable { mutableStateOf("start") }
    var name by rememberSaveable { mutableStateOf("") }
    var emoji by rememberSaveable { mutableStateOf(GESICHTER.random()) }
    var code by rememberSaveable { mutableStateOf("") }
    var server by rememberSaveable { mutableStateOf(Daten.STANDARD_SERVER) }
    val eingang by app.eingang.collectAsState()
    LaunchedEffect(eingang) {
        eingang?.let {
            code = Code.finden(it) ?: ""
            server = Einladung.server(it) ?: Daten.STANDARD_SERVER
            schritt = "code"
            app.eingang.value = null
        }
    }
    BackHandler(schritt != "start") { schritt = "start" }
    when (schritt) {
        "start" -> Seite {
            Luft(24)
            Kratzkarte("Kratzkonto", "0:00", "Noch niemand", Modifier)
            Luft(8)
            Text("Rücken kratzen, sauber abgerechnet.", style = typo.headlineMedium)
            Text(
                "Wer kratzt, bekommt die Minuten gutgeschrieben. Wer genießt, zahlt. Zwei Handys, ein Konto, kein Streit.",
                style = typo.bodyLarge, color = farben.leise
            )
            Luft(8)
            Knopf("Konto eröffnen", Modifier.fillMaxWidth()) { schritt = "neu" }
            Knopf("Ich habe einen Code", Modifier.fillMaxWidth(), voll = false) { schritt = "code" }
        }
        "neu" -> NeuesKonto(name, { name = it }, emoji, { emoji = it }, server, { server = it }, { schritt = "start" }) { a, b ->
            app.eroeffnen(name, emoji, a, b, server.trimEnd('/'))
        }
        else -> Seite {
            val c = LocalContext.current
            var fehler by rememberSaveable { mutableStateOf("") }
            Text("Konto beitreten", style = typo.headlineMedium)
            Text("Der Code steht in der Einladung. Du kannst auch die ganze Nachricht einfügen.", color = farben.leise)
            Feld(code, "Code", Modifier.testTag("code"), zeilen = 4) { neu ->
                fehler = ""
                Einladung.server(neu)?.let { server = it }
                code = if (neu.length > 24) Code.finden(neu) ?: neu else neu
            }
            if (code.isEmpty()) Knopf("Aus Zwischenablage einfügen", Modifier.fillMaxWidth(), R.drawable.ic_kopieren, false) {
                val text = (c.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                    .primaryClip?.getItemAt(0)?.coerceToText(c)?.toString().orEmpty()
                val gefunden = Code.finden(text)
                if (gefunden == null) fehler = "In der Zwischenablage ist kein Code."
                else {
                    code = gefunden
                    server = Einladung.server(text) ?: server
                }
            }
            if (fehler.isNotEmpty()) Text(fehler, color = farben.zweitText)
            WerBistDu(name, { name = it }, emoji) { emoji = it }
            ServerWahl(server) { server = it }
            Knopf("Beitreten", Modifier.fillMaxWidth(), an = name.isNotBlank() && code.isNotBlank() && serverOk(server)) {
                val gefunden = Code.finden(code)
                if (gefunden == null) fehler = "Der Code hat 16 Zeichen, zum Beispiel 7KQ2-M9XA-44TD-B0RF."
                else app.beitreten(gefunden, name, emoji, server.trimEnd('/'))
            }
            TextButton({ schritt = "start" }) { Text("Zurück") }
        }
    }
}

@Composable
private fun WerBistDu(name: String, setName: (String) -> Unit, emoji: String, setEmoji: (String) -> Unit) {
    Feld(name, "Dein Name", Modifier.testTag("name")) { setName(it.take(24)) }
    GesichtWahl(emoji, setEmoji)
}

private fun serverOk(s: String) = Regex("https?://[A-Za-z0-9.:/_-]+").matches(s)

@Composable
private fun ServerWahl(server: String, setzen: (String) -> Unit) {
    var auf by rememberSaveable { mutableStateOf(false) }
    if (!auf) TextButton({ auf = true }) { Text("Eigenen Server benutzen") }
    AnimatedVisibility(auf || server != Daten.STANDARD_SERVER) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Feld(server, "ntfy-Server", Modifier.testTag("server")) { setzen(it.trim()) }
            Text("Voreingestellt ist ntfy.sh. Dort landet nur verschlüsselter Text.", style = typo.bodySmall, color = farben.leise)
        }
    }
}

@Composable
private fun NeuesKonto(
    name: String, setName: (String) -> Unit, emoji: String, setEmoji: (String) -> Unit,
    server: String, setServer: (String) -> Unit, zurueck: () -> Unit, fertig: (Long, Long) -> Unit,
) = Seite {
    var meins by rememberSaveable { mutableLongStateOf(10) }
    var deins by rememberSaveable { mutableLongStateOf(10) }
    Text("Konto eröffnen", style = typo.headlineMedium)
    WerBistDu(name, setName, emoji, setEmoji)
    Abschnitt("Startguthaben")
    Text("Damit ihr nicht beide bei null anfangt. Lässt sich später ändern.", color = farben.leise)
    MinutenZeile("Du", meins) { meins = it }
    MinutenZeile("Die andere Person", deins) { deins = it }
    ServerWahl(server, setServer)
    Knopf("Eröffnen", Modifier.fillMaxWidth(), an = name.isNotBlank() && serverOk(server)) { fertig(meins * 60, deins * 60) }
    TextButton(zurueck) { Text("Zurück") }
}

@Composable
fun MinutenZeile(name: String, min: Long, setzen: (Long) -> Unit) = Row(
    Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically
) {
    Text(name, Modifier.weight(1f), style = typo.titleMedium)
    RundKnopf(R.drawable.ic_minus, "$name: eine Minute weniger") { setzen((min - 1).coerceAtLeast(-600)) }
    Text("$min Min.", style = typo.titleMedium.ziffern)
    RundKnopf(R.drawable.ic_plus, "$name: eine Minute mehr") { setzen((min + 1).coerceAtMost(600)) }
}

/** Code ist eingegeben, aber das Konto noch nicht geladen, oder es sind schon zwei Leute drin. */
@Composable
fun Warten(app: App, d: Daten) {
    val netz by app.netz.collectAsState()
    Seite {
        Luft(40)
        if (d.personen.size >= 2) {
            Text("Wer bist du?", style = typo.headlineMedium)
            Text(
                "Das Konto hat schon zwei Leute. Wenn du nur das Handy gewechselt hast, such dich aus und mach weiter.",
                style = typo.bodyLarge, color = farben.leise
            )
            d.personen.values.sortedBy { it.name }.forEach { p ->
                Knopf("${p.emoji}  Ich bin ${p.name}", Modifier.fillMaxWidth(), voll = false) {
                    app.tun { uebernehmen(p.id) }
                }
            }
        } else {
            CircularProgressIndicator(color = farben.hauptText)
            Text("Konto wird gesucht", style = typo.headlineMedium)
            Text(
                if (netz == Netz.WEG) "Gerade keine Verbindung. Es geht weiter, sobald du wieder Netz hast."
                else "Dauert es länger als ein paar Sekunden, muss die App auf dem anderen Handy einmal geöffnet werden. Sonst stimmt vielleicht der Code nicht.",
                style = typo.bodyLarge, color = farben.leise
            )
            Text(d.code, style = typo.titleLarge)
        }
        TextButton({ app.verlassen() }) { Text("Abbrechen") }
    }
}
