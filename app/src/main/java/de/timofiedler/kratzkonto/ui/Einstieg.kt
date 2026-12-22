package de.timofiedler.kratzkonto.ui

import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.client.android.Intents
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import de.timofiedler.kratzkonto.App
import de.timofiedler.kratzkonto.Netz
import de.timofiedler.kratzkonto.R
import de.timofiedler.kratzkonto.ScanSeite
import de.timofiedler.kratzkonto.kern.Angebot
import de.timofiedler.kratzkonto.kern.Daten
import de.timofiedler.kratzkonto.kern.Einladung
import de.timofiedler.kratzkonto.kern.Gast
import de.timofiedler.kratzkonto.kern.Kurzcode
import de.timofiedler.kratzkonto.kern.Sicherung
import de.timofiedler.kratzkonto.liesHoechstens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    var server by rememberSaveable { mutableStateOf(Daten.STANDARD_SERVER) }
    val eingang by app.eingang.collectAsState()
    LaunchedEffect(eingang) { if (eingang != null) schritt = "einladung" }
    BackHandler(schritt == "neu") { schritt = "start" }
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
            Knopf("Einladung annehmen", Modifier.fillMaxWidth(), voll = false) { schritt = "einladung" }
            Wiederherstellen(app)
        }
        "neu" -> NeuesKonto(name, { name = it }, emoji, { emoji = it }, server, { server = it }, { schritt = "start" }) { a, b ->
            app.eroeffnen(name, emoji, a, b, server.trimEnd('/'))
        }
        else -> Beitritt(app, null) { schritt = "start" }
    }
}

private val angebotMerken = listSaver<Angebot?, String>(
    { a -> if (a == null) emptyList() else listOf(a.code, a.server, a.name, a.umzug.toString()) },
    { if (it.isEmpty()) null else Angebot(it[0], it[1], it[2], it[3].toBoolean()) }
)

/** Erst die Einladung holen, dann sagen, wer man ist. [leeres] ist das eigene Konto, falls schon eins ohne zweite Person da ist. */
@Composable
fun Beitritt(app: App, leeres: Daten?, abbrechen: () -> Unit) {
    var angebot by rememberSaveable(stateSaver = angebotMerken) { mutableStateOf<Angebot?>(null) }
    val eingang by app.eingang.collectAsState()
    LaunchedEffect(eingang) {
        eingang?.let {
            angebot = it
            app.eingang.value = null
        }
    }
    val a = angebot
    BackHandler { if (a == null) abbrechen() else angebot = null }
    if (a == null) EinladungHolen(app, leeres, { angebot = it }, abbrechen) else Seite {
        var name by rememberSaveable { mutableStateOf(leeres?.meine?.name.orEmpty()) }
        var emoji by rememberSaveable { mutableStateOf(leeres?.meine?.emoji ?: GESICHTER.random()) }
        Text(
            when {
                a.umzug -> "Konto auf dieses Handy holen"
                a.name.isEmpty() -> "Einladung gefunden"
                else -> "${a.name} lädt dich ein"
            }, style = typo.headlineMedium
        )
        Text(
            if (a.umzug) "Das Konto hat schon zwei Leute. Gleich kannst du sagen, wer davon du bist. Der Platz zieht dann hierher um."
            else "Fehlt nur noch, wer du bist.", style = typo.bodyLarge, color = farben.leise
        )
        if (a.server != Daten.STANDARD_SERVER) Text("Läuft über ${a.server.substringAfter("://")}.", style = typo.bodySmall, color = farben.leise)
        if (leeres != null) Text("Dein leeres Konto auf diesem Handy wird dabei ersetzt.", color = farben.zweitText)
        if (!a.umzug) WerBistDu(name, { name = it }, emoji) { emoji = it }
        Knopf(if (a.umzug) "Konto holen" else "Beitreten", Modifier.fillMaxWidth(), an = a.umzug || name.isNotBlank()) {
            app.beitreten(a.code, if (a.umzug) "" else name, if (a.umzug) "" else emoji, a.server)
        }
        TextButton({ angebot = null }) { Text("Zurück") }
    }
}

@Composable
private fun EinladungHolen(app: App, leeres: Daten?, gefunden: (Angebot) -> Unit, zurueck: () -> Unit) = Seite {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    var ziffern by rememberSaveable { mutableStateOf("") }
    var lang by rememberSaveable { mutableStateOf("") }
    var langAuf by rememberSaveable { mutableStateOf(false) }
    var server by rememberSaveable { mutableStateOf(Daten.STANDARD_SERVER) }
    var fehler by rememberSaveable { mutableStateOf("") }
    var laedt by remember { mutableStateOf(false) }

    fun nimm(a: Angebot?, sonst: String) {
        when {
            a == null -> fehler = sonst
            a.code == leeres?.code -> fehler = "Das ist deine eigene Einladung."
            else -> gefunden(a)
        }
    }
    fun ziffernPruefen() {
        val z = Kurzcode.lesen(ziffern) ?: return
        if (laedt || !serverOk(server)) return
        laedt = true
        fehler = ""
        scope.launch {
            try {
                when (val e = app.einloesen(server.trimEnd('/'), z)) {
                    null -> fehler = "Keine Verbindung zum Server. Bist du online?"
                    Gast.Ergebnis.KeineAntwort -> fehler = "Da meldet sich niemand. Stimmen die Ziffern, und ist die Einladung auf dem anderen Handy noch offen?"
                    Gast.Ergebnis.Vergeben -> fehler = "Die Ziffern hat schon ein anderes Handy benutzt. Lass dir neue zeigen."
                    is Gast.Ergebnis.Da -> nimm(e.angebot, "")
                }
            } finally {
                laedt = false
            }
        }
    }
    val scanner = rememberLauncherForActivityResult(ScanContract()) { r ->
        val text = r.contents
        if (text != null) nimm(Einladung.lesen(text), "Das war ein QR-Code, aber keine Einladung.")
        else if (r.originalIntent?.hasExtra(Intents.Scan.MISSING_CAMERA_PERMISSION) == true)
            fehler = "Ohne Kamera geht Scannen nicht. Nimm die Ziffern, die stehen direkt darunter."
    }

    Text("Einladung annehmen", style = typo.headlineMedium)
    Text("Auf dem anderen Handy „Einladen“ antippen, beim Handywechsel unter Mehr „Neues Handy verbinden“. Dann hier scannen oder die sechs Ziffern abtippen.", color = farben.leise)
    if (c.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY))
        Knopf("QR-Code scannen", Modifier.fillMaxWidth(), R.drawable.ic_scannen, an = !laedt) {
            fehler = ""
            scanner.launch(
                ScanOptions().setCaptureActivity(ScanSeite::class.java).setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                    .setPrompt("QR-Code auf dem anderen Handy ins Bild halten").setBeepEnabled(false).setOrientationLocked(true)
            )
        }
    Kasten {
        Feld(
            ziffern, "Sechs Ziffern", Modifier.testTag("ziffern"),
            tasten = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done)
        ) { neu ->
            fehler = ""
            ziffern = neu.filter { it in '0'..'9' || it == ' ' }.take(7)
        }
        Luft(12)
        Knopf(if (laedt) "Moment" else "Verbinden", Modifier.fillMaxWidth(), an = !laedt && Kurzcode.lesen(ziffern) != null) { ziffernPruefen() }
        if (laedt) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp), color = farben.hauptText, trackColor = farben.flaeche2)
    }
    if (fehler.isNotEmpty()) Text(fehler, color = farben.zweitText)
    Knopf("Aus Zwischenablage einfügen", Modifier.fillMaxWidth(), R.drawable.ic_kopieren, voll = false, an = !laedt) {
        val text = (c.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
            .primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(c)?.toString().orEmpty()
        nimm(Einladung.lesen(text), "In der Zwischenablage ist keine Einladung.")
    }
    if (langAuf) {
        Feld(lang, "Link oder langer Code", Modifier.testTag("code"), zeilen = 4) {
            fehler = ""
            lang = it
        }
        Knopf("Weiter", Modifier.fillMaxWidth(), voll = false, an = lang.isNotBlank() && serverOk(server)) {
            val a = Einladung.lesen(lang)
            // Steht im Text kein Server, gilt der von unten.
            nimm(if (a?.server == Daten.STANDARD_SERVER) a.copy(server = server.trimEnd('/')) else a,
                "Der Code hat 16 Zeichen, zum Beispiel 7KQ2-M9XA-44TD-B0RF.")
        }
    } else TextButton({ langAuf = true }) { Text("Link oder langen Code eintippen") }
    ServerWahl(server) { server = it }
    if (leeres != null) Wiederherstellen(app)
    TextButton(zurueck) { Text("Zurück") }
}

@Composable
private fun Wiederherstellen(app: App) {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    var fehler by rememberSaveable { mutableStateOf("") }
    val datei = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            fehler = try {
                val text = withContext(Dispatchers.IO) {
                    c.contentResolver.openInputStream(uri)!!.use { String(it.liesHoechstens(8 * 1024 * 1024)) }
                }
                app.wiederherstellen(Sicherung.lesen(text))
                ""
            } catch (e: Sicherung.Kaputt) {
                e.message.orEmpty()
            } catch (_: Exception) {
                "Die Datei lässt sich nicht öffnen."
            }
        }
    }
    TextButton({
        fehler = ""
        try { datei.launch(arrayOf("*/*")) } catch (_: ActivityNotFoundException) { fehler = "Kein Dateimanager gefunden." }
    }) { Text("Sicherung wiederherstellen") }
    if (fehler.isNotEmpty()) Text(fehler, color = farben.zweitText)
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
                "Zu diesem Konto gehören schon zwei Leute. Such dich aus und mach weiter, wo du aufgehört hast.",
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
                else "Dauert es länger als ein paar Sekunden, muss die App auf dem anderen Handy einmal geöffnet werden. Sonst stimmt vielleicht die Einladung nicht.",
                style = typo.bodyLarge, color = farben.leise
            )
        }
        TextButton({ app.verlassen() }) { Text("Abbrechen") }
    }
}
