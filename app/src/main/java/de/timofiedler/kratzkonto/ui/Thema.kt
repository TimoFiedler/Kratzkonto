package de.timofiedler.kratzkonto.ui

import de.timofiedler.kratzkonto.kern.Aussehen
import de.timofiedler.kratzkonto.kern.Farbsatz
import de.timofiedler.kratzkonto.kern.Modus
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.timofiedler.kratzkonto.R

val Bricolage = FontFamily(
    Font(R.font.bricolage_regular, FontWeight.Normal),
    Font(R.font.bricolage_semibold, FontWeight.SemiBold),
    Font(R.font.bricolage_extrabold, FontWeight.ExtraBold),
)

class Farben(f: Farbsatz) {
    val grund = Color(f.grund)
    val flaeche = Color(f.flaeche)
    val flaeche2 = Color(f.flaeche2)
    val linie = Color(f.linie)
    val schrift = Color(f.schrift)
    val leise = Color(f.leise)
    val haupt = Color(f.haupt)
    val aufHaupt = Color(f.aufHaupt)
    val zweit = Color(f.zweit)
    val aufZweit = Color(f.aufZweit)
    val hauptText = Color(f.hauptText)
    val zweitText = Color(f.zweitText)
    val dunkel = f.dunkel
}

val LocalFarben = staticCompositionLocalOf { Farben(Farbsatz.aus(Aussehen(), false)) }
val farben: Farben @Composable get() = LocalFarben.current

private fun schema(f: Farben): ColorScheme = (if (f.dunkel) darkColorScheme() else lightColorScheme()).copy(
    primary = f.hauptText, onPrimary = f.grund, primaryContainer = f.haupt, onPrimaryContainer = f.aufHaupt,
    secondary = f.zweitText, onSecondary = f.grund, secondaryContainer = f.flaeche2, onSecondaryContainer = f.schrift,
    background = f.grund, onBackground = f.schrift, surface = f.grund, onSurface = f.schrift,
    surfaceVariant = f.flaeche2, onSurfaceVariant = f.leise, surfaceContainer = f.flaeche,
    surfaceContainerLow = f.flaeche, surfaceContainerHigh = f.flaeche, surfaceContainerHighest = f.flaeche2,
    outline = f.linie, outlineVariant = f.linie, inverseSurface = f.schrift, inverseOnSurface = f.grund,
    inversePrimary = f.grund,
)

private fun s(groesse: Int, zeile: Int, w: FontWeight = FontWeight.Normal) =
    TextStyle(fontFamily = Bricolage, fontSize = groesse.sp, lineHeight = zeile.sp, fontWeight = w)

private val schriften = Typography(
    displayLarge = s(56, 60, FontWeight.ExtraBold), displayMedium = s(44, 48, FontWeight.ExtraBold),
    headlineMedium = s(28, 33, FontWeight.ExtraBold), headlineSmall = s(23, 28, FontWeight.ExtraBold),
    titleLarge = s(20, 25, FontWeight.SemiBold), titleMedium = s(17, 22, FontWeight.SemiBold),
    titleSmall = s(15, 20, FontWeight.SemiBold), bodyLarge = s(17, 24), bodyMedium = s(15, 21), bodySmall = s(13, 18),
    labelLarge = s(16, 20, FontWeight.SemiBold), labelMedium = s(13, 17, FontWeight.SemiBold),
    labelSmall = s(12, 15, FontWeight.SemiBold),
)

/** Gleich breite Ziffern, sonst zappelt die Stoppuhr. */
val TextStyle.ziffern get() = copy(fontFeatureSettings = "tnum")

@Composable
fun KratzThema(a: Aussehen, inhalt: @Composable () -> Unit) {
    val dunkel = when (a.modus) {
        Modus.SYSTEM -> isSystemInDarkTheme()
        Modus.HELL -> false
        else -> true
    }
    val f = remember(a, dunkel) { Farben(Farbsatz.aus(a, dunkel)) }
    CompositionLocalProvider(LocalFarben provides f) {
        MaterialTheme(
            colorScheme = schema(f), typography = schriften,
            shapes = Shapes(
                extraSmall = RoundedCornerShape(6.dp), small = RoundedCornerShape(8.dp),
                medium = RoundedCornerShape(12.dp), large = RoundedCornerShape(16.dp), extraLarge = RoundedCornerShape(24.dp)
            ),
            content = inhalt
        )
    }
}
