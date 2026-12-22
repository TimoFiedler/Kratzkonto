package de.timofiedler.kratzkonto.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.timofiedler.kratzkonto.kern.Daten
import de.timofiedler.kratzkonto.kern.Dauer
import de.timofiedler.kratzkonto.kern.Person

val typo @Composable get() = MaterialTheme.typography

@Composable
fun Zeichen(@DrawableRes id: Int, text: String?, m: Modifier = Modifier, groesse: Dp = 24.dp) =
    Icon(painterResource(id), text, m.size(groesse))

@Composable
fun Knopf(
    text: String, m: Modifier = Modifier, @DrawableRes icon: Int? = null, voll: Boolean = true, an: Boolean = true,
    klick: () -> Unit,
) {
    val f = farben
    Surface(
        onClick = klick, enabled = an, modifier = m.heightIn(min = 52.dp), shape = RoundedCornerShape(14.dp),
        color = if (!an) f.flaeche2 else if (voll) f.haupt else f.flaeche,
        contentColor = if (!an) f.leise else if (voll) f.aufHaupt else f.schrift,
        border = if (voll) null else BorderStroke(1.dp, f.linie),
    ) {
        Row(
            Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
            Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), Alignment.CenterVertically
        ) {
            if (icon != null) Zeichen(icon, null, groesse = 20.dp)
            Text(text, style = typo.labelLarge, textAlign = TextAlign.Center)
        }
    }
}

@Composable
fun RundKnopf(@DrawableRes icon: Int, text: String, m: Modifier = Modifier, groesse: Dp = 48.dp, klick: () -> Unit) {
    val f = farben
    Surface(onClick = klick, modifier = m.size(groesse), shape = CircleShape, color = f.flaeche2, contentColor = f.schrift) {
        Box(contentAlignment = Alignment.Center) { Zeichen(icon, text, groesse = 22.dp) }
    }
}

@Composable
fun Kasten(m: Modifier = Modifier, innen: PaddingValues = PaddingValues(16.dp), inhalt: @Composable ColumnScope.() -> Unit) {
    val f = farben
    Surface(m.fillMaxWidth(), RoundedCornerShape(16.dp), f.flaeche, f.schrift, border = BorderStroke(1.dp, f.linie)) {
        Column(Modifier.padding(innen), content = inhalt)
    }
}

@Composable
fun Abschnitt(titel: String, m: Modifier = Modifier) =
    Text(titel, m.padding(top = 12.dp, bottom = 2.dp), style = typo.titleLarge)

@Composable
fun Gesicht(p: Person?, groesse: Dp = 40.dp, zweit: Boolean = false) {
    val f = farben
    Box(
        Modifier.size(groesse).clip(CircleShape).background(if (zweit) f.zweit else f.haupt), Alignment.Center
    ) { Text(p?.emoji ?: "?", fontSize = (groesse.value * .5f).sp, color = f.aufHaupt) }
}

/** Auswahl aus zwei bis vier Möglichkeiten nebeneinander. */
@Composable
fun <T> Schalter(werte: List<Pair<T, String>>, gewaehlt: T, m: Modifier = Modifier, wahl: (T) -> Unit) {
    val f = farben
    Row(m.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(f.flaeche2).padding(4.dp), Arrangement.spacedBy(4.dp)) {
        werte.forEach { (w, text) ->
            val an = w == gewaehlt
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(11.dp)).background(if (an) f.haupt else f.flaeche2)
                    .selectable(an, role = Role.RadioButton) { wahl(w) }.heightIn(min = 44.dp).padding(horizontal = 6.dp),
                Alignment.Center
            ) { Text(text, style = typo.labelLarge, color = if (an) f.aufHaupt else f.schrift, maxLines = 1) }
        }
    }
}

@Composable
fun WerKratzt(d: Daten, kratzer: String, wahl: (String) -> Unit) = Schalter(
    listOfNotNull(d.meine, d.andere).map { it.id to "${it.emoji} ${it.name}" }, kratzer, wahl = wahl
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Marken(texte: List<String>, gewaehlt: String?, wahl: (String) -> Unit) = FlowRow(
    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)
) {
    val f = farben
    texte.forEach { t ->
        val an = t == gewaehlt
        Text(
            t, Modifier.clip(RoundedCornerShape(10.dp)).background(if (an) f.haupt else f.flaeche2)
                .clickable { wahl(t) }.padding(horizontal = 13.dp, vertical = 11.dp),
            style = typo.labelMedium, color = if (an) f.aufHaupt else f.schrift
        )
    }
}

@Composable
fun Feld(
    wert: String, name: String, m: Modifier = Modifier, zeilen: Int = 1, tasten: KeyboardOptions = KeyboardOptions.Default,
    aendern: (String) -> Unit,
) = OutlinedTextField(
    wert, aendern, m.fillMaxWidth(), label = { Text(name) }, singleLine = zeilen == 1, maxLines = zeilen,
    shape = RoundedCornerShape(12.dp), textStyle = typo.bodyLarge, keyboardOptions = tasten
)

/** Dauer einstellen. Halten ist nicht nötig, die großen Schritte kommen über die Marken. */
@Composable
fun DauerWahl(sek: Long, mindestens: Long = 1, aendern: (Long) -> Unit) {
    fun setze(v: Long) = aendern(v.coerceIn(mindestens, Daten.MAX_SEK))
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
        Text(
            Dauer.konto(sek), style = typo.displayLarge.ziffern,
            modifier = Modifier.semantics { contentDescription = "Dauer ${Dauer.satz(sek)}" }
        )
        Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            Stufe("Min.", { setze(sek - 60) }, { setze(sek + 60) })
            Stufe("10 Sek.", { setze(sek - 10) }, { setze(sek + 10) })
        }
        Marken(listOf("5 Min.", "10 Min.", "15 Min.", "30 Min."), null) { setze(it.substringBefore(' ').toLong() * 60) }
    }
}

@Composable
private fun Stufe(name: String, runter: () -> Unit, rauf: () -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    RundKnopf(de.timofiedler.kratzkonto.R.drawable.ic_minus, "$name weniger", klick = runter)
    Text(name, Modifier.width(62.dp), style = typo.labelMedium, textAlign = TextAlign.Center)
    RundKnopf(de.timofiedler.kratzkonto.R.drawable.ic_plus, "$name mehr", klick = rauf)
}

/** Blatt von unten. Eigenes Fenster, deshalb müssen die Kennungen für die Tests hier noch mal an. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun Blatt(titel: String, schliessen: () -> Unit, inhalt: @Composable ColumnScope.() -> Unit) = ModalBottomSheet(
    schliessen, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = farben.flaeche
) {
    Column(
        Modifier.semantics { testTagsAsResourceId = true }.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
            .padding(bottom = 20.dp).navigationBarsPadding().imePadding(),
        Arrangement.spacedBy(16.dp)
    ) {
        Text(titel, style = typo.headlineSmall)
        inhalt()
    }
}

@Composable
fun Luft(h: Int) = Spacer(Modifier.height(h.dp))
