package de.timofiedler.kratzkonto.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import de.timofiedler.kratzkonto.R
import de.timofiedler.kratzkonto.kern.Spielereien
import kotlinx.coroutines.delay
import kotlin.math.hypot

private class Kratzer(val von: Offset, val bis: Offset, val seit: Long)

private const val HALTBAR = 2600L

/** Die Bankkarte. Lässt sich mit dem Finger zerkratzen, heilt aber von selbst. */
@Composable
fun Kratzkarte(kopf: String, stand: String, fuss: String, m: Modifier = Modifier) {
    val f = farben
    val haptik = LocalHapticFeedback.current
    val spuren = remember { mutableStateListOf<Kratzer>() }
    var jetzt by remember { mutableLongStateOf(0L) }
    var strecke by remember { mutableFloatStateOf(0f) }
    var spruch by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(spuren.isNotEmpty()) {
        while (spuren.isNotEmpty()) {
            withFrameMillis { }
            jetzt = System.currentTimeMillis()
            spuren.removeAll { jetzt - it.seit > HALTBAR }
        }
    }
    LaunchedEffect(spruch) {
        if (spruch != null) {
            delay(3500)
            spruch = null
        }
    }
    Box(
        m.fillMaxWidth().heightIn(min = 196.dp).clip(RoundedCornerShape(22.dp)).background(f.haupt)
            .pointerInput(Unit) {
                var tick = 0f
                detectDragGestures { p, weg ->
                    p.consume()
                    val laenge = hypot(weg.x, weg.y)
                    spuren += Kratzer(p.position - weg, p.position, System.currentTimeMillis())
                    tick += laenge
                    strecke += laenge
                    if (tick > 60) {
                        tick = 0f
                        haptik.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    if (strecke > size.width * 9) {
                        strecke = 0f
                        spruch = Spielereien.sprueche.filter { it != spruch }.random()
                    }
                }
            }
    ) {
        // Streifen unten wie auf einer alten Sparkarte
        Canvas(Modifier.matchParentSize()) {
            val h = 12.dp.toPx()
            drawRect(f.zweit, Offset(0f, size.height - h), size.copy(height = h))
        }
        Column(Modifier.fillMaxWidth().heightIn(min = 196.dp).padding(22.dp, 20.dp, 22.dp, 28.dp), Arrangement.SpaceBetween) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(kopf, style = typo.titleMedium, color = f.aufHaupt)
                androidx.compose.material3.Icon(
                    androidx.compose.ui.res.painterResource(R.drawable.ic_kralle), null, tint = f.aufHaupt
                )
            }
            Text(stand, style = typo.displayLarge.ziffern, color = f.aufHaupt, maxLines = 1)
            Text(spruch ?: fuss, style = typo.bodyMedium, color = f.aufHaupt)
        }
        Canvas(Modifier.matchParentSize()) {
            val abstand = 13.dp.toPx()
            spuren.forEach { k ->
                val rest = 1f - ((jetzt - k.seit).coerceAtLeast(0) / HALTBAR.toFloat()).coerceIn(0f, 1f)
                val d = k.bis - k.von
                val l = hypot(d.x, d.y).coerceAtLeast(.01f)
                val quer = Offset(-d.y / l, d.x / l)
                for (i in -1..1) {
                    val v = quer * (abstand * i)
                    drawLine(
                        f.aufHaupt.copy(alpha = rest * .75f), k.von + v, k.bis + v,
                        (if (i == 0) 5.dp else 3.5.dp).toPx() * (.35f + .65f * rest), StrokeCap.Round
                    )
                }
            }
        }
    }
}
