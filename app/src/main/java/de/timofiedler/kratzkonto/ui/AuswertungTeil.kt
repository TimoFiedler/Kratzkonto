package de.timofiedler.kratzkonto.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.timofiedler.kratzkonto.kern.Auswertung
import de.timofiedler.kratzkonto.kern.Daten
import de.timofiedler.kratzkonto.kern.Dauer
import de.timofiedler.kratzkonto.kern.Spielereien
import de.timofiedler.kratzkonto.kern.Stempel
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/** Der zweite Bereich im Auszug. */
@Composable
fun AuswertungTeil(d: Daten) {
    if (d.sitzungen().isEmpty()) return Kasten {
        Text("Noch nichts auszuwerten", style = typo.titleMedium)
        Text("Nach dem ersten Kratzen steht hier, wer sich wirklich Mühe gibt.", color = farben.leise)
    }
    Woche(d)
    Eckdaten(d)
    Raenge(d)
    Stempelkarte(d)
}

/** Sieben Tage, je Person ein Balken. Antippen zeigt die genauen Zeiten. */
@Composable
private fun Woche(d: Daten) {
    val f = farben
    val heute = LocalDate.now()
    val tage = remember(d.buchungen, heute) { Auswertung.woche(d, heute, ZoneId.systemDefault()) }
    var gewaehlt by rememberSaveable { mutableIntStateOf(6) }
    val leute = listOfNotNull(d.meine, d.andere)
    val hoechste = tage.maxOf { t -> t.sek.values.maxOrNull() ?: 0 }.coerceAtLeast(60)
    Abschnitt("Letzte 7 Tage")
    Kasten {
        leute.forEachIndexed { i, p ->
            Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Box(Modifier.size(12.dp).clip(RoundedCornerShape(3.dp)).background(if (i == 0) f.haupt else f.zweit))
                Text(p.name, Modifier.weight(1f), style = typo.titleSmall)
                Text(Dauer.uhr(tage.sumOf { it.sek[p.id] ?: 0 }), style = typo.titleSmall.ziffern)
            }
        }
        Luft(10)
        Row(Modifier.fillMaxWidth().testTag("woche"), Arrangement.SpaceBetween) {
            tage.forEachIndexed { i, t ->
                val an = i == gewaehlt
                val text = leute.joinToString(", ") { "${it.name} ${Dauer.satz(t.sek[it.id] ?: 0)}" }
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(if (an) f.flaeche2 else f.flaeche)
                        .clickable { gewaehlt = i }.clearAndSetSemantics { contentDescription = "${tagText(t.tag)}: $text" }
                        .padding(vertical = 8.dp),
                    Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally
                ) {
                    Row(Modifier.height(130.dp), Arrangement.spacedBy(2.dp), Alignment.Bottom) {
                        leute.forEachIndexed { j, p ->
                            val sek = t.sek[p.id] ?: 0
                            val balken = Modifier.width(12.dp).clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                            // Wer gar nicht gekratzt hat, bekommt nur einen Strich auf der Grundlinie.
                            if (sek == 0L) Box(balken.height(2.dp).background(f.linie))
                            else Box(balken.fillMaxHeight((sek.toFloat() / hoechste).coerceIn(.03f, 1f)).background(if (j == 0) f.haupt else f.zweit))
                        }
                    }
                    Text(
                        t.tag.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.GERMAN).take(2),
                        style = typo.labelMedium, color = if (an) f.schrift else f.leise, textAlign = TextAlign.Center
                    )
                }
            }
        }
        val t = tage[gewaehlt]
        Luft(10)
        Text(
            tagText(t.tag) + ": " + if (t.sek.isEmpty()) "Ruhetag" else leute.joinToString(", ") { "${it.name} ${Dauer.uhr(t.sek[it.id] ?: 0)}" },
            style = typo.bodyMedium.ziffern, color = f.leise
        )
    }
}

@Composable
private fun Eckdaten(d: Daten) {
    val f = farben
    Abschnitt("Bestleistungen")
    Kasten {
        @Composable
        fun zeile(titel: String, wert: String, zusatz: String) = Row(
            Modifier.fillMaxWidth().padding(vertical = 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(titel, style = typo.titleSmall)
                Text(zusatz, style = typo.bodySmall, color = f.leise)
            }
            Text(wert, Modifier.weight(1f), style = typo.titleMedium.ziffern, textAlign = TextAlign.End)
        }
        Auswertung.laengste(d)?.let { zeile("Längste Sitzung", Dauer.uhr(it.sek), "${d.personen[it.kratzer]?.name}, ${tagText(it.tag())}") }
        listOfNotNull(d.meine, d.andere).forEach { p ->
            Auswertung.lieblingsstelle(d, p.id)?.let { zeile("Lieblingsstelle", it, "von ${p.name}") }
        }
        listOfNotNull(d.meine, d.andere).forEach { p ->
            Auswertung.krallen(d, p.id)?.let { zeile("Krallen im Schnitt", "%.1f".format(Locale.GERMAN, it), "für ${p.name}") }
        }
    }
}

@Composable
private fun Raenge(d: Daten) {
    val f = farben
    val leute = listOfNotNull(d.meine, d.andere)
    val summe = leute.sumOf { d.gekratzt(it.id) }.coerceAtLeast(1)
    Abschnitt("Ränge")
    Kasten {
        Row(Modifier.fillMaxWidth().height(14.dp).clip(CircleShape).background(f.flaeche2), Arrangement.spacedBy(2.dp)) {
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
}

private val SCHIEF = listOf(-9f, 6f, -4f, 11f, -6f, 4f, 8f)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Stempelkarte(d: Daten) {
    var info by remember { mutableStateOf<Stempel?>(null) }
    val f = farben
    val stempel = remember(d.buchungen, d.bewertungen) { Spielereien.stempel(d, d.ich) }
    Abschnitt("Deine Stempelkarte")
    Text("${stempel.count { it.geschafft }} von ${stempel.size} gesammelt. Antippen sagt, wofür es den Stempel gibt.", color = f.leise)
    FlowRow(
        Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Arrangement.spacedBy(14.dp), maxItemsInEachRow = 3
    ) {
        stempel.forEachIndexed { i, s ->
            Column(
                Modifier.weight(1f).semantics(true) { contentDescription = "${s.name}: ${s.wofuer}" + if (s.geschafft) ", geschafft" else ", offen" },
                Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally
            ) {
                val farbe = if (s.geschafft) f.zweitText else f.linie
                Surface(
                    onClick = { info = s }, shape = CircleShape, color = f.flaeche,
                    modifier = Modifier.size(76.dp).rotate(if (s.geschafft) SCHIEF[i % SCHIEF.size] else 0f)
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
