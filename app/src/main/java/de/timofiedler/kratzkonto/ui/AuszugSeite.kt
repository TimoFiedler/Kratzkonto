package de.timofiedler.kratzkonto.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.timofiedler.kratzkonto.App
import de.timofiedler.kratzkonto.R
import de.timofiedler.kratzkonto.kern.Buchung
import de.timofiedler.kratzkonto.kern.Daten
import de.timofiedler.kratzkonto.kern.Dauer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val TAG = DateTimeFormatter.ofPattern("EEEE, d. MMMM", Locale.GERMAN)
private val TAG_JAHR = DateTimeFormatter.ofPattern("d. MMMM yyyy", Locale.GERMAN)
private val UHRZEIT = DateTimeFormatter.ofPattern("HH:mm")

fun Buchung.tag(): LocalDate = Instant.ofEpochMilli(beginn).atZone(ZoneId.systemDefault()).toLocalDate()

fun tagText(t: LocalDate): String {
    val heute = LocalDate.now()
    return when {
        t == heute -> "Heute"
        t == heute.minusDays(1) -> "Gestern"
        t.year == heute.year -> t.format(TAG)
        else -> t.format(TAG_JAHR)
    }
}

fun uhrzeit(ms: Long): String = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(UHRZEIT)

@Composable
fun AuszugSeite(app: App, d: Daten, rand: PaddingValues, nachtragen: () -> Unit, bearbeiten: (Buchung) -> Unit) {
    var geloeschte by rememberSaveable { mutableStateOf(false) }
    var auswertung by rememberSaveable { mutableStateOf(false) }
    val gruppen = remember(d.buchungen) { d.auszug().groupBy { it.tag() }.toList() }
    val weg = remember(d.buchungen) { d.buchungen.values.filter { it.geloescht }.sortedByDescending { it.beginn } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = rand, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Kontoauszug", style = typo.headlineMedium)
                if (d.andere != null && !auswertung) RundKnopf(R.drawable.ic_plus, "Zeit nachtragen", klick = nachtragen)
            }
        }
        item { Schalter(listOf(false to "Buchungen", true to "Auswertung"), auswertung) { auswertung = it } }
        if (auswertung) {
            item { Column(verticalArrangement = Arrangement.spacedBy(14.dp)) { AuswertungTeil(d) } }
            return@LazyColumn
        }
        if (gruppen.isEmpty()) item {
            Kasten {
                Text("Noch keine Buchungen", style = typo.titleMedium)
                Text(
                    if (d.andere == null) "Sobald ihr zu zweit seid, kann es losgehen."
                    else "Starte die Stoppuhr oder trag oben rechts eine Zeit nach.", color = farben.leise
                )
            }
        }
        items(gruppen, key = { it.first.toString() }) { (tag, liste) ->
            Column(Modifier.animateItem(), Arrangement.spacedBy(6.dp)) {
                Text(tagText(tag), Modifier.padding(top = 8.dp), style = typo.titleSmall, color = farben.leise)
                Kasten(innen = PaddingValues(vertical = 4.dp)) { liste.forEach { BuchungsZeile(d, it) { bearbeiten(it) } } }
            }
        }
        if (weg.isNotEmpty()) {
            item {
                TextButton({ geloeschte = !geloeschte }) {
                    Text(if (geloeschte) "Gelöschte ausblenden" else "Gelöschte anzeigen (${weg.size})")
                }
            }
            if (geloeschte) items(weg, key = { it.id }) { b ->
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "${Dauer.uhr(b.sek)} ${if (b.gekratzt) "von" else "an"} ${d.personen[b.kratzer]?.name}", style = typo.bodyLarge,
                            color = farben.leise, textDecoration = TextDecoration.LineThrough
                        )
                        Text("Gelöscht von ${d.personen[b.von]?.name}", style = typo.bodySmall, color = farben.leise)
                    }
                    TextButton({ app.tun { loeschen(b.id, false) } }) { Text("Zurückholen") }
                }
            }
        }
    }
}

@Composable
fun BuchungsZeile(d: Daten, b: Buchung, mitTag: Boolean = false, klick: () -> Unit) {
    val f = farben
    val plus = b.kratzer == d.ich
    Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = "Bearbeiten", onClick = klick).heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically
    ) {
        // Bei Überweisungen steht vorne, wer gibt. Beim Kratzen, wer kratzt.
        val andere = d.andere?.name ?: "Jemand"
        if (b.gekratzt) Gesicht(d.personen[b.kratzer], 38.dp, zweit = !plus)
        else Gesicht(d.personen.values.firstOrNull { it.id != b.kratzer }, 38.dp, zweit = plus)
        Column(Modifier.weight(1f)) {
            Text(
                b.notiz.ifEmpty {
                    when {
                        !b.gekratzt -> if (plus) "$andere überweist dir" else "Du überweist $andere"
                        plus -> "Du hast gekratzt"
                        else -> "${d.personen[b.kratzer]?.name} hat gekratzt"
                    }
                },
                style = typo.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            val zusatz = when {
                !b.bearbeitet -> ""
                b.sek != b.urSek -> ", vorher ${Dauer.uhr(b.urSek)}"
                else -> ", bearbeitet"
            }
            Text(
                (if (mitTag) tagText(b.tag()) + ", " else "") + uhrzeit(b.beginn) + (if (b.gekratzt) "" else ", Überweisung") + zusatz,
                style = typo.bodySmall, color = f.leise
            )
            val krallen = d.krallen(b)
            if (krallen > 0) Krallen(krallen, 14.dp, Modifier.padding(top = 3.dp))
        }
        Text(
            Dauer.mitVorzeichen(if (plus) b.sek else -b.sek), style = typo.titleLarge.ziffern,
            color = if (plus) f.hauptText else f.zweitText
        )
    }
}
