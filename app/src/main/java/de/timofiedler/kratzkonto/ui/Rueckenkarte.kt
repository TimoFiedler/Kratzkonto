package de.timofiedler.kratzkonto.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.timofiedler.kratzkonto.App
import de.timofiedler.kratzkonto.R
import de.timofiedler.kratzkonto.kern.Antwort
import de.timofiedler.kratzkonto.kern.Daten
import de.timofiedler.kratzkonto.kern.Juckreiz
import de.timofiedler.kratzkonto.kern.Punkt
import de.timofiedler.kratzkonto.kern.Ruecken
import de.timofiedler.kratzkonto.kern.Spielereien

/** Ein Rücken von hinten. Mit [tippen] kann man eine Stelle setzen, sonst pulsiert sie nur. */
@Composable
fun Rueckenkarte(punkt: Punkt?, m: Modifier = Modifier, tippen: ((Punkt) -> Unit)? = null) {
    val f = farben
    val aktuell by rememberUpdatedState(tippen)
    val puls by if (punkt != null) rememberInfiniteTransition(label = "puls")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "puls")
    else rememberUpdatedState(0f)
    Canvas(
        m.aspectRatio(.84f).semantics {
            contentDescription = if (punkt == null) "Rücken von hinten" else "Rücken von hinten, markiert: ${Ruecken.stelle(punkt)}"
        }.then(
            if (tippen == null) Modifier else Modifier.pointerInput(Unit) {
                detectTapGestures { o ->
                    aktuell?.invoke(
                        Punkt((o.x / size.width * 1000).toInt().coerceIn(0, 1000), (o.y / size.height * 1000).toInt().coerceIn(0, 1000))
                    )
                }
            }
        )
    ) {
        val strich = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val koerper = koerper()
        drawPath(koerper, f.flaeche2)
        // Hosenbund in der Zweitfarbe, sonst wirkt es etwas zu privat
        clipPath(koerper) { drawRect(f.zweit, p(.19f, .925f), Size(size.width * .62f, size.height)) }
        drawPath(koerper, f.leise, style = strich)
        val kopf = Size(size.width * .2f, size.height * .19f)
        drawOval(f.flaeche2, p(.4f, .01f), kopf)
        drawOval(f.leise, p(.4f, .01f), kopf, style = strich)
        // Wirbelsäule und Schulterblätter zur Orientierung
        for (i in 0..13) drawLine(f.linie, p(.5f, .27f + i * .046f), p(.5f, .285f + i * .046f), 4.dp.toPx(), StrokeCap.Round)
        for (s in listOf(-1, 1)) {
            fun x(v: Float) = .5f + s * v
            val blatt = zeichne {
                nach(x(.09f), .37f)
                bogen(x(.12f), .47f, x(.15f), .55f, x(.21f), .55f)
                bogen(x(.26f), .55f, x(.27f), .47f, x(.27f), .42f)
            }
            drawPath(blatt, f.linie, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            val arm = zeichne { nach(x(.315f), .50f); strich(x(.30f), .57f) }
            drawPath(arm, f.linie, style = strich)
        }
        if (punkt != null) {
            val o = p(punkt.x / 1000f, punkt.y / 1000f)
            drawCircle(f.zweitText.copy(alpha = (1 - puls) * .8f), 11.dp.toPx() + 22.dp.toPx() * puls, o, style = Stroke(3.dp.toPx()))
            drawCircle(f.flaeche, 14.dp.toPx(), o)
            drawCircle(f.zweitText, 11.dp.toPx(), o)
        }
    }
}

private fun DrawScope.p(x: Float, y: Float) = Offset(x * size.width, y * size.height)

/** Zeichnet in Anteilen von Breite und Höhe. */
private class Stift(private val g: Size) {
    val pfad = Path()
    fun nach(x: Float, y: Float) = pfad.moveTo(x * g.width, y * g.height)
    fun strich(x: Float, y: Float) = pfad.lineTo(x * g.width, y * g.height)
    fun bogen(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) =
        pfad.cubicTo(x1 * g.width, y1 * g.height, x2 * g.width, y2 * g.height, x3 * g.width, y3 * g.height)
}

private fun DrawScope.zeichne(f: Stift.() -> Unit) = Stift(size).apply(f).pfad

private fun DrawScope.koerper() = zeichne {
    nach(.44f, .17f)
    bogen(.44f, .25f, .40f, .265f, .27f, .285f)
    bogen(.13f, .305f, .085f, .36f, .075f, .47f)
    bogen(.065f, .62f, .04f, .80f, .035f, 1.02f)
    strich(.13f, 1.02f)
    bogen(.14f, .84f, .165f, .70f, .20f, .57f)
    bogen(.215f, .67f, .235f, .73f, .235f, .80f)
    bogen(.235f, .87f, .215f, .93f, .21f, 1.02f)
    strich(.79f, 1.02f)
    bogen(.785f, .93f, .765f, .87f, .765f, .80f)
    bogen(.765f, .73f, .785f, .67f, .80f, .57f)
    bogen(.835f, .70f, .86f, .84f, .87f, 1.02f)
    strich(.965f, 1.02f)
    bogen(.96f, .80f, .935f, .62f, .925f, .47f)
    bogen(.915f, .36f, .87f, .305f, .73f, .285f)
    bogen(.60f, .265f, .56f, .25f, .56f, .17f)
    pfad.close()
}

/** "Mein Rücken juckt": Stelle antippen, Spruch aussuchen, abschicken. */
@Composable
fun JuckreizBlatt(app: App, andere: String, schliessen: () -> Unit) = Blatt("Wo juckt es?", schliessen) {
    var x by rememberSaveable { mutableIntStateOf(-1) }
    var y by rememberSaveable { mutableIntStateOf(-1) }
    var spruch by rememberSaveable { mutableStateOf(Spielereien.juckreize.first()) }
    val punkt = if (x < 0) null else Punkt(x, y)
    val stelle = punkt?.let(Ruecken::stelle)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Rueckenkarte(punkt, Modifier.widthIn(max = 280.dp).fillMaxWidth().testTag("ruecken")) { x = it.x; y = it.y }
        Luft(16)
        Text(stelle ?: "Tipp auf die Stelle", style = typo.titleMedium, color = if (stelle == null) farben.leise else farben.schrift)
    }
    Marken(Spielereien.juckreize, spruch) { spruch = it }
    Knopf("$andere rufen", Modifier.fillMaxWidth().testTag("rufen"), R.drawable.ic_kralle) {
        // Die Stelle steht auch im Text, denn 1.0.0 kann mit dem Punkt nichts anfangen.
        app.tun { jucken(if (stelle == null) spruch else "$stelle. $spruch", punkt) }
        app.hinweis("Ist unterwegs zu $andere.")
        schliessen()
    }
}

/** Der andere Rücken juckt. Bleibt zwei Stunden stehen oder bis man reagiert. */
@Composable
fun JuckreizKasten(app: App, d: Daten, zurUhr: () -> Unit) {
    val j = d.juckreiz?.takeIf { it.person != d.ich && it.stand != Juckreiz.Stand.ERLEDIGT && it.frisch(System.currentTimeMillis()) } ?: return
    val name = d.personen[j.person]?.name ?: return
    fun antworten(a: Antwort) {
        app.antworten(a)
        if (!d.andereKannMehr) app.hinweis("$name hat noch die alte Version und bekommt die Antwort nicht. Ruf kurz rüber.")
    }
    Kasten {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            if (j.punkt != null) Rueckenkarte(j.punkt, Modifier.width(118.dp))
            Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                Text("$name juckt’s", style = typo.titleLarge)
                Text(j.text, color = farben.leise)
                Text("Um ${uhrzeit(j.zeit)}", style = typo.bodySmall, color = farben.leise)
            }
        }
        Luft(12)
        Knopf("Kratzen starten", Modifier.fillMaxWidth(), R.drawable.ic_start) {
            app.kratzenStarten()
            zurUhr()
        }
        if (j.stand == Juckreiz.Stand.GLEICH) {
            Luft(8)
            Text("Du hast gesagt, du kommst gleich.", style = typo.bodySmall, color = farben.leise)
            TextButton({ antworten(Antwort.SPAETER) }) { Text("Doch später") }
        } else {
            Luft(10)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Knopf("Komme gleich", Modifier.weight(1.3f), voll = false) { antworten(Antwort.GLEICH) }
                Knopf("Später", Modifier.weight(1f), voll = false) { antworten(Antwort.SPAETER) }
            }
        }
    }
}
