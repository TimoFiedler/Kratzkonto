package de.timofiedler.kratzkonto.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import de.timofiedler.kratzkonto.App
import de.timofiedler.kratzkonto.R
import de.timofiedler.kratzkonto.kern.Daten
import de.timofiedler.kratzkonto.kern.Dauer
import de.timofiedler.kratzkonto.kern.Spielereien
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** Was im Blatt bearbeitet wird: "uhr" = Stoppuhr buchen, "neu" = nachtragen, sonst die ID einer Buchung. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun BuchungsBlatt(app: App, d: Daten, was: String, schliessen: () -> Unit) {
    val alt = d.buchungen[was]
    val uhr = remember(was) { app.uhr.value }
    val gemessen = remember(was) { uhr.sek(System.currentTimeMillis()).coerceAtLeast(1) }
    var kratzer by rememberSaveable(was) {
        mutableStateOf(alt?.kratzer ?: uhr.kratzer.takeIf { was == "uhr" && it in d.personen } ?: d.ich)
    }
    var sek by rememberSaveable(was) { mutableLongStateOf(alt?.sek ?: if (was == "uhr") gemessen else 300) }
    var beginn by rememberSaveable(was) {
        mutableLongStateOf(alt?.beginn ?: if (was == "uhr") uhr.begonnen else System.currentTimeMillis())
    }
    var notiz by rememberSaveable(was) { mutableStateOf(alt?.notiz ?: "") }
    val c = LocalContext.current
    val zone = ZoneId.systemDefault()
    val zeit = Instant.ofEpochMilli(beginn).atZone(zone)
    fun setzeZeit(tag: LocalDate, t: LocalTime) {
        beginn = tag.atTime(t).atZone(zone).toInstant().toEpochMilli().coerceAtMost(System.currentTimeMillis())
    }

    ModalBottomSheet(
        schliessen, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = farben.flaeche
    ) {
        Column(
            Modifier.semantics { testTagsAsResourceId = true }.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 20.dp)
                .navigationBarsPadding().imePadding(),
            Arrangement.spacedBy(16.dp)
        ) {
            Text(
                when (was) { "uhr" -> "Stimmt die Zeit?"; "neu" -> "Zeit nachtragen"; else -> "Buchung ändern" },
                style = typo.headlineSmall
            )
            if (was == "uhr" && gemessen > 45 * 60) Text(
                "Das war lang. Falls du das Stoppen vergessen hast, kürz die Zeit einfach.", color = farben.leise
            )
            DauerWahl(sek) { sek = it }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Gekratzt hat", style = typo.titleSmall)
                WerKratzt(d, kratzer) { kratzer = it }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Knopf(tagText(zeit.toLocalDate()), Modifier.weight(1.4f), voll = false) {
                    DatePickerDialog(c, { _, j, m, t -> setzeZeit(LocalDate.of(j, m + 1, t), zeit.toLocalTime()) },
                        zeit.year, zeit.monthValue - 1, zeit.dayOfMonth
                    ).apply { datePicker.maxDate = System.currentTimeMillis() }.show()
                }
                Knopf(uhrzeit(beginn), Modifier.weight(1f), voll = false) {
                    TimePickerDialog(c, { _, h, m -> setzeZeit(zeit.toLocalDate(), LocalTime.of(h, m)) },
                        zeit.hour, zeit.minute, true
                    ).show()
                }
            }
            Feld(notiz, "Notiz", Modifier.testTag("notiz")) { notiz = it.take(200) }
            Marken(Spielereien.stellen, notiz) { notiz = if (notiz == it) "" else it }
            val nehmer = d.personen.keys.firstOrNull { it != kratzer }
            Text(
                "${d.personen[kratzer]?.name} +${Dauer.uhr(sek)}, ${d.personen[nehmer]?.name} −${Dauer.uhr(sek)}",
                style = typo.titleSmall.ziffern, color = farben.leise
            )
            Knopf(if (alt == null) "Buchen" else "Speichern", Modifier.fillMaxWidth().testTag("buchen"), R.drawable.ic_haken) {
                if (alt == null) app.tun { buchen(kratzer, beginn, sek, notiz) }
                else app.tun { aendern(alt.id, kratzer, beginn, sek, notiz) }
                if (was == "uhr") app.uhrZurueck()
                schliessen()
            }
            if (alt != null) {
                Text("${d.andere?.name ?: "Die andere Person"} bekommt bei jeder Änderung Bescheid.", style = typo.bodySmall, color = farben.leise)
                TextButton({
                    app.tun { loeschen(alt.id) }
                    app.hinweis("Gelöscht. Zurückholen geht unten im Auszug.")
                    schliessen()
                }) { Text("Buchung löschen", color = farben.zweitText) }
            }
        }
    }
}
