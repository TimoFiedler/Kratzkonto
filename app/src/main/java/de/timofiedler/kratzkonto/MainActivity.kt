package de.timofiedler.kratzkonto

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import de.timofiedler.kratzkonto.kern.Einladung
import kotlinx.coroutines.flow.collectLatest
import de.timofiedler.kratzkonto.kern.Daten
import de.timofiedler.kratzkonto.ui.AuszugSeite
import de.timofiedler.kratzkonto.ui.Beitritt
import de.timofiedler.kratzkonto.ui.BuchungsBlatt
import de.timofiedler.kratzkonto.ui.EinstellungenSeite
import de.timofiedler.kratzkonto.ui.Einstieg
import de.timofiedler.kratzkonto.ui.KontoSeite
import de.timofiedler.kratzkonto.ui.KratzSeite
import de.timofiedler.kratzkonto.ui.KratzThema
import de.timofiedler.kratzkonto.ui.Warten
import de.timofiedler.kratzkonto.ui.Zeichen
import de.timofiedler.kratzkonto.ui.farben
import de.timofiedler.kratzkonto.ui.typo

@OptIn(ExperimentalComposeUiApi::class)
class MainActivity : ComponentActivity() {
    override fun onCreate(alt: Bundle?) {
        super.onCreate(alt)
        enableEdgeToEdge()
        if (alt == null) auswerten(intent)
        setContent {
            val aussehen by app.aussehen.collectAsState()
            KratzThema(aussehen) {
                val f = farben
                LaunchedEffect(f.dunkel) {
                    val klar = android.graphics.Color.TRANSPARENT
                    val stil = if (f.dunkel) SystemBarStyle.dark(klar) else SystemBarStyle.light(klar, f.schrift.toArgb())
                    enableEdgeToEdge(stil, stil)
                }
                Box(Modifier.fillMaxSize().background(f.grund).semantics { testTagsAsResourceId = true }) {
                    val d by app.daten.collectAsState()
                    val eingang by app.eingang.collectAsState()
                    var annehmen by rememberSaveable { mutableStateOf(false) }
                    androidx.compose.runtime.CompositionLocalProvider(
                        androidx.compose.material3.LocalContentColor provides f.schrift
                    ) {
                        when {
                            d.code.isEmpty() -> Einstieg(app)
                            d.wartet -> Warten(app, d)
                            d.leer && (annehmen || eingang != null) -> {
                                LaunchedEffect(Unit) { annehmen = true }
                                Beitritt(app, d) { annehmen = false }
                            }
                            else -> {
                                LaunchedEffect(Unit) { annehmen = false }
                                Huelle(app, d) { annehmen = true }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        auswerten(intent)
    }

    override fun onStart() {
        super.onStart()
        app.lauschen("app", true)
        app.dienstPruefen()
        app.nachVersionSehen()
    }

    override fun onStop() {
        app.lauschen("app", false)
        super.onStop()
    }

    private fun auswerten(i: Intent) {
        // Aus der Liste der letzten Apps kommt der alte Auftrag noch mal. Der ist aber längst erledigt.
        if (i.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        i.getStringExtra("reiter")?.let { app.sprung.value = it }
        if (app.daten.value.angemeldet) when (i.getStringExtra("tun")) {
            "kratzen" -> app.kratzenStarten()
            "stopp" -> if (app.uhr.value.aktiv) {
                if (app.uhr.value.laeuft) app.uhrPause()
                app.sprung.value = "uhr"
            }
        }
        val text = when (i.action) {
            Intent.ACTION_VIEW -> i.dataString
            Intent.ACTION_SEND -> i.getStringExtra(Intent.EXTRA_TEXT)
            else -> null
        } ?: return
        val d = app.daten.value
        val angebot = Einladung.lesen(text)
        when {
            angebot == null -> app.hinweis("Da war keine Einladung drin.")
            angebot.code == d.code -> app.hinweis(if (d.leer) "Das ist deine eigene Einladung." else "Zu diesem Konto gehörst du schon.")
            d.code.isEmpty() || d.leer -> app.eingang.value = angebot
            d.wartet -> { // Vom alten Versuch ist noch nichts da, was man verlieren könnte.
                app.verlassen()
                app.eingang.value = angebot
            }
            else -> app.hinweis("Du hast schon ein Konto mit ${d.andere?.name}. Mehr als eins geht nicht.")
        }
    }
}

private enum class Reiter(val id: String, val text: String, @DrawableRes val icon: Int) {
    KONTO("konto", "Konto", R.drawable.ic_karte),
    KRATZEN("kratzen", "Kratzen", R.drawable.ic_kralle),
    AUSZUG("auszug", "Auszug", R.drawable.ic_auszug),
    MEHR("mehr", "Mehr", R.drawable.ic_regler),
}

@Composable
private fun Huelle(app: App, d: Daten, annehmen: () -> Unit) {
    var reiter by rememberSaveable { mutableStateOf(Reiter.KONTO) }
    var blatt by rememberSaveable { mutableStateOf<String?>(null) }
    val leiste = remember { SnackbarHostState() }
    val f = farben

    val frage = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        app.dienstPruefen()
        if (Build.VERSION.SDK_INT >= 33) frage.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    LaunchedEffect(Unit) { app.hinweise.collectLatest { leiste.showSnackbar(it) } }
    val sprung by app.sprung.collectAsState()
    LaunchedEffect(sprung) {
        Reiter.entries.firstOrNull { it.id == sprung }?.let { reiter = it }
        if (sprung == "uhr") {
            reiter = Reiter.KRATZEN
            if (app.uhr.value.aktiv) blatt = "uhr"
        }
        app.sprung.value = null
    }
    val neueVersion by app.neueVersion.collectAsState()
    BackHandler(reiter != Reiter.KONTO) { reiter = Reiter.KONTO }

    Scaffold(
        containerColor = f.grund, contentColor = f.schrift,
        snackbarHost = { SnackbarHost(leiste) },
        bottomBar = {
            NavigationBar(containerColor = f.flaeche) {
                Reiter.entries.forEach { r ->
                    NavigationBarItem(
                        reiter == r, { reiter = r }, {
                            BadgedBox({ if (r == Reiter.MEHR && neueVersion != null) Badge(containerColor = f.zweitText) }) { Zeichen(r.icon, null) }
                        }, Modifier.testTag("reiter_${r.id}"),
                        label = { Text(r.text, style = typo.labelMedium) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = f.aufHaupt, indicatorColor = f.haupt, selectedTextColor = f.schrift,
                            unselectedIconColor = f.leise, unselectedTextColor = f.leise
                        )
                    )
                }
            }
        }
    ) { rand ->
        val innen = PaddingValues(20.dp, 16.dp, 20.dp, rand.calculateBottomPadding() + 24.dp)
        // Oben fest abschneiden, damit beim Scrollen nichts hinter die Uhrzeit rutscht.
        Box(Modifier.padding(top = rand.calculateTopPadding())) {
        if (reiter == Reiter.AUSZUG) AuszugSeite(app, d, innen, { blatt = "neu" }) { blatt = it.id }
        else key(reiter) {
            Column(
                Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(innen),
                Arrangement.spacedBy(14.dp)
            ) {
                when (reiter) {
                    Reiter.KRATZEN -> KratzSeite(app, d) { blatt = "uhr" }
                    Reiter.MEHR -> EinstellungenSeite(app, d)
                    else -> KontoSeite(app, d, { blatt = it.id }, annehmen, { reiter = Reiter.KRATZEN }) { reiter = Reiter.AUSZUG }
                }
            }
        }
        }
    }
    blatt?.let { BuchungsBlatt(app, d, it) { blatt = null } }
}
