package de.timofiedler.kratzkonto.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import de.timofiedler.kratzkonto.App
import de.timofiedler.kratzkonto.R
import de.timofiedler.kratzkonto.kern.Daten
import de.timofiedler.kratzkonto.kern.Dauer
import de.timofiedler.kratzkonto.kern.Einladung
import de.timofiedler.kratzkonto.kern.Kurzcode
import kotlinx.coroutines.launch

/** Ein zweites Handy dazuholen: beim ersten Mal die andere Person, später ein neues Handy. */
@Composable
fun EinladungsBlatt(app: App, d: Daten, schliessen: () -> Unit) = Blatt(
    if (d.andere == null) "Zweite Person einladen" else "Neues Handy verbinden", schliessen
) {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    val f = farben
    val kurz by app.kurz.collectAsState()
    var sucht by remember { mutableStateOf(false) }
    var kopiert by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        app.einladungOffen(true)
        onDispose { app.einladungOffen(false) }
    }
    LaunchedEffect(Unit) {
        app.einladungAuffrischen()
        app.seiteErreichbar() // Schon mal nachsehen, damit das Teilen nachher sofort aufgeht
    }
    // Erst nachsehen, ob die Einladungsseite da ist. Ein toter Link wäre peinlich.
    fun mitText(was: (String) -> Unit) {
        if (sucht) return
        sucht = true
        scope.launch {
            try { was(Einladung.text(d, app.seiteErreichbar())) } finally { sucht = false }
        }
    }

    Text("Auf dem anderen Handy „Einladung annehmen“ antippen und das hier scannen:", color = f.leise)
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
        QrCode(Einladung.link(d), Modifier.widthIn(max = 240.dp).fillMaxWidth().testTag("qr"))
        Luft(2)
        val k = kurz
        if (k?.eingeloest == true) {
            Text("Ziffern sind benutzt", style = typo.titleLarge)
            Text(
                "Das andere Handy hat die Einladung und richtet sich gerade ein. Warst du das nicht, hatte jemand anderes die Ziffern.",
                style = typo.bodySmall, color = f.leise, textAlign = TextAlign.Center
            )
            TextButton({ app.neueZiffern() }) { Text("Neue Ziffern") }
        } else {
            val jetzt = jetztSekuendlich()
            Text("oder diese Ziffern abtippen", color = f.leise)
            Text(
                k?.let { Kurzcode.huebsch(it.ziffern) } ?: "··· ···", Modifier.testTag("kurzcode"),
                style = typo.displayMedium.ziffern, color = f.hauptText
            )
            Text(
                when {
                    k == null -> " "
                    !k.verbunden -> "Verbinde"
                    else -> "Gelten noch ${Dauer.uhr(((k.bis - jetzt) / 1000).coerceAtLeast(0))}, solange das hier offen ist"
                }, style = typo.bodySmall.ziffern, color = f.leise
            )
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Knopf(if (sucht) "Moment" else "Link schicken", Modifier.weight(1f).testTag("teilen"), R.drawable.ic_teilen) {
            mitText { text ->
                c.startActivity(
                    Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null)
                )
            }
        }
        RundKnopf(R.drawable.ic_kopieren, "Einladung kopieren", groesse = 52.dp) {
            mitText { text ->
                (c.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                    .setPrimaryClip(ClipData.newPlainText("Kratzkonto", text))
                kopiert = true
            }
        }
    }
    if (kopiert) Text("Einladung kopiert.", style = typo.titleSmall)
    if (d.server != Daten.STANDARD_SERVER) Text(
        "Bei den Ziffern muss drüben erst unter „Eigenen Server benutzen“ ${d.server} eingetragen werden. QR-Code und Link bringen das schon mit.",
        style = typo.bodySmall, color = f.leise
    )
    Text(
        "Wer die Einladung hat, kann mitlesen und mitbuchen. Also nur an die eine Person geben.",
        style = typo.bodySmall, color = f.leise
    )
}

/** Immer schwarz auf weiß, auch im dunklen Modus. Umgekehrt streiken viele Scanner. */
@Composable
private fun QrCode(text: String, m: Modifier) {
    val matrix = remember(text) {
        QRCodeWriter().encode(
            text, BarcodeFormat.QR_CODE, 0, 0,
            mapOf(EncodeHintType.MARGIN to 4, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.CHARACTER_SET to "UTF-8")
        )
    }
    Canvas(
        m.aspectRatio(1f).clip(RoundedCornerShape(16.dp)).background(Color.White).semantics { contentDescription = "QR-Code mit der Einladung" }
    ) {
        // Ganze Pixel je Kästchen, sonst entstehen graue Linien dazwischen.
        val k = (size.width / matrix.width).toInt().coerceAtLeast(1).toFloat()
        val rand = ((size.width - k * matrix.width) / 2).toInt().toFloat()
        for (y in 0 until matrix.height) for (x in 0 until matrix.width)
            if (matrix[x, y]) drawRect(Color.Black, Offset(rand + x * k, rand + y * k), Size(k, k))
    }
}
