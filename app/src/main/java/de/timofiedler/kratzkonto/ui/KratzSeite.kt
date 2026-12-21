package de.timofiedler.kratzkonto.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.timofiedler.kratzkonto.App
import de.timofiedler.kratzkonto.R
import de.timofiedler.kratzkonto.kern.Daten
import de.timofiedler.kratzkonto.kern.Dauer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun KratzSeite(app: App, d: Daten, stoppen: () -> Unit) {
    val u by app.uhr.collectAsState()
    val f = farben
    val ansicht = LocalView.current
    var jetzt by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(u) {
        jetzt = System.currentTimeMillis()
        while (u.laeuft) {
            withFrameMillis { }
            jetzt = System.currentTimeMillis()
        }
    }
    DisposableEffect(u.laeuft) {
        ansicht.keepScreenOn = u.laeuft
        onDispose { ansicht.keepScreenOn = false }
    }
    val sek = u.sek(jetzt)
    val erreicht = u.zielSek > 0 && sek >= u.zielSek
    val c = LocalContext.current
    LaunchedEffect(erreicht) {
        if (erreicht && u.laeuft && sek - u.zielSek < 3) vibrieren(c)
    }

    val kratzer = u.kratzer.takeIf { it in d.personen } ?: d.ich
    val andere = d.andere
    if (andere == null) {
        Text("Allein kratzen gilt nicht", style = typo.headlineMedium)
        Text("Lad zuerst die zweite Person ein, dann läuft hier die Stoppuhr.", color = f.leise, style = typo.bodyLarge)
        EinladungsKasten(app, d)
        return
    }
    LiveKasten(d)
    Text("Wer kratzt?", style = typo.titleLarge)
    WerKratzt(d, kratzer) { app.uhrEinstellen(kratzer = it) }

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.widthIn(max = 380.dp).fillMaxWidth().aspectRatio(1f), Alignment.Center) {
            Zifferblatt(u.ms(jetzt), u.zielSek)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val text = Dauer.uhr(sek)
                Text(
                    text, Modifier.testTag("uhr").semantics { contentDescription = Dauer.satz(sek) },
                    style = typo.displayLarge.ziffern.copy(
                        fontSize = if (text.length > 5) 58.sp else 84.sp, lineHeight = 88.sp
                    ),
                    color = if (erreicht) f.zweitText else f.schrift, maxLines = 1
                )
                Text(
                    when {
                        erreicht -> "${Dauer.satz(u.zielSek)} geschafft"
                        u.zielSek > 0 -> "Noch ${Dauer.uhr(u.zielSek - sek)}"
                        u.laeuft -> "Läuft"
                        u.aktiv -> "Pause"
                        else -> "Bereit"
                    }, style = typo.titleMedium, color = f.leise
                )
            }
        }
        Strichliste((sek / 60).toInt())
    }

    if (!u.aktiv) {
        Knopf("Los geht’s", Modifier.fillMaxWidth().testTag("start"), R.drawable.ic_start) { app.uhrStart(kratzer) }
        Text("Bescheid geben nach", style = typo.titleSmall)
        Schalter(listOf(0L to "Offen", 300L to "5 Min.", 600L to "10 Min.", 900L to "15 Min."), u.zielSek) {
            app.uhrEinstellen(ziel = it)
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (u.laeuft) Knopf("Pause", Modifier.weight(1f), R.drawable.ic_pause, voll = false) { app.uhrPause() }
            else Knopf("Weiter", Modifier.weight(1f), R.drawable.ic_start, voll = false) { app.uhrStart(kratzer) }
            Knopf("Stopp", Modifier.weight(1f).testTag("stopp"), R.drawable.ic_haken) {
                if (u.laeuft) app.uhrPause()
                stoppen()
            }
        }
        val nehmer = if (kratzer == d.ich) andere else d.meine
        Text(
            "Beim Buchen: ${d.personen[kratzer]?.name} +${Dauer.uhr(sek)}, ${nehmer?.name} −${Dauer.uhr(sek)}",
            style = typo.bodyMedium.ziffern, color = f.leise
        )
        if (!u.laeuft) TextButton({ app.uhrZurueck() }) { Text("Verwerfen") }
    }
}

/** Sechzig Striche, einer je Sekunde. Mit Ziel füllt sich der Kreis stattdessen bis zur gewünschten Zeit. */
@Composable
private fun Zifferblatt(ms: Long, zielSek: Long) {
    val f = farben
    Canvas(Modifier.fillMaxSize()) {
        val anteil = if (zielSek > 0) (ms / (zielSek * 1000f)).coerceAtMost(1f) else (ms % 60_000) / 60_000f
        val r = size.minDimension / 2 - 6.dp.toPx()
        for (i in 0 until 60) {
            val w = i / 60f * 2 * PI.toFloat() - PI.toFloat() / 2
            val an = ms > 0 && i / 60f <= anteil
            val lang = (if (i % 5 == 0) 22.dp else 15.dp).toPx()
            val richtung = Offset(cos(w), sin(w))
            drawLine(
                if (an) f.hauptText else f.linie, center + richtung * (r - lang), center + richtung * r,
                (if (an) 5.dp else 3.dp).toPx(), StrokeCap.Round
            )
        }
    }
}

/** Für jede volle Minute ein Strich, jeder fünfte quer. Wie im Wirtshaus. */
@Composable
private fun Strichliste(minuten: Int) {
    val f = farben
    val gezeigt = minuten.coerceAtMost(30)
    Canvas(
        Modifier.fillMaxWidth().height(34.dp).semantics { contentDescription = "$minuten volle Minuten" }
    ) {
        val s = 9.dp.toPx()
        val gruppe = s * 3 + 18.dp.toPx()
        val gruppen = (gezeigt + 4) / 5
        var x = (size.width - gruppen * gruppe + 18.dp.toPx()) / 2
        for (g in 0 until gruppen) {
            val n = minOf(5, gezeigt - g * 5)
            for (i in 0 until minOf(n, 4)) {
                val wackel = ((g * 7 + i * 5) % 3 - 1) * 1.5.dp.toPx()
                drawLine(
                    f.zweitText, Offset(x + i * s + wackel, 5.dp.toPx()), Offset(x + i * s, size.height - 4.dp.toPx()),
                    3.dp.toPx(), StrokeCap.Round
                )
            }
            if (n == 5) drawLine(
                f.zweitText, Offset(x - 6.dp.toPx(), size.height - 9.dp.toPx()), Offset(x + 3 * s + 6.dp.toPx(), 9.dp.toPx()),
                3.dp.toPx(), StrokeCap.Round
            )
            x += gruppe
        }
    }
}

private fun vibrieren(c: android.content.Context) {
    val v = c.getSystemService(android.os.Vibrator::class.java) ?: return
    v.vibrate(android.os.VibrationEffect.createWaveform(longArrayOf(0, 180, 120, 180, 120, 420), -1))
}
