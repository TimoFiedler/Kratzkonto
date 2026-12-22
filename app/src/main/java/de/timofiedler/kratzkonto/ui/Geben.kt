package de.timofiedler.kratzkonto.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.timofiedler.kratzkonto.App
import de.timofiedler.kratzkonto.R
import de.timofiedler.kratzkonto.kern.Buchung
import de.timofiedler.kratzkonto.kern.Daten
import de.timofiedler.kratzkonto.kern.Dauer
import de.timofiedler.kratzkonto.kern.Person

/** Minuten verschenken. Ins Minus rutschen ist auch hier erlaubt. */
@Composable
fun UeberweisungsBlatt(app: App, d: Daten, an: Person, schliessen: () -> Unit) = Blatt("Zeit an ${an.name} überweisen", schliessen) {
    var sek by rememberSaveable { mutableLongStateOf(300) }
    var zweck by rememberSaveable { mutableStateOf("") }
    DauerWahl(sek) { sek = it }
    Feld(zweck, "Verwendungszweck", Modifier.testTag("zweck")) { zweck = it.take(200) }
    Marken(listOf("Fürs Abwaschen", "Einfach so", "Schulden", "Bestechung"), zweck) { zweck = if (zweck == it) "" else it }
    Text(
        "Dein Stand danach: ${Dauer.konto(d.saldo(d.ich) - sek)}. Zählt nicht als gekratzt.",
        style = typo.titleSmall.ziffern, color = farben.leise
    )
    Knopf("Überweisen", Modifier.fillMaxWidth().testTag("ueberweisen"), R.drawable.ic_ueberweisen) {
        app.tun { ueberweisen(sek, zweck) }
        app.hinweis("${Dauer.uhr(sek)} an ${an.name} überwiesen.")
        schliessen()
    }
}

/** Eins bis fünf Krallen als Anzeige. */
@Composable
fun Krallen(wert: Int, groesse: Dp, m: Modifier = Modifier) = Row(m.semantics(true) { contentDescription = "$wert von 5 Krallen" }) {
    val f = farben
    repeat(5) { i ->
        Icon(painterResource(R.drawable.ic_kralle), null, Modifier.size(groesse), tint = if (i < wert) f.zweitText else f.linie)
    }
}

/** Nur für die Person, die gekratzt wurde. */
@Composable
fun Bewerten(app: App, d: Daten, b: Buchung) = Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
    val f = farben
    val wert = d.krallen(b)
    var gesperrt by remember { mutableStateOf(false) }
    Text("Wie hat ${d.personen[b.kratzer]?.name} gekratzt?", style = typo.titleMedium)
    Text("${Dauer.satz(b.sek)}, ${tagText(b.tag())} um ${uhrzeit(b.beginn)}", style = typo.bodySmall, color = f.leise)
    Row {
        for (i in 1..5) Box(
            Modifier.size(52.dp).clip(CircleShape).testTag("kralle$i").clickable(onClickLabel = "$i von 5 Krallen") {
                if (d.andereKannMehr) app.tun { bewerten(b.id, i) } else gesperrt = true
            }, Alignment.Center
        ) { Icon(painterResource(R.drawable.ic_kralle), "$i von 5 Krallen", Modifier.size(34.dp), tint = if (i <= wert) f.zweitText else f.linie) }
    }
    // Kein Hinweis unten am Rand, der läge hinter dem Blatt.
    if (gesperrt && !d.andereKannMehr) Text(zuAlt(d), style = typo.bodySmall, color = f.zweitText)
}
