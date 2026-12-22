package de.timofiedler.kratzkonto.kern

import java.net.URLDecoder
import java.net.URLEncoder

/** Was in einer Einladung steht, egal ob sie als Link, QR-Code, Nachricht oder über den Kurzcode ankommt. */
data class Angebot(
    val code: String,
    val server: String = Daten.STANDARD_SERVER,
    val name: String = "",
    /** Das Konto hat schon zwei Leute, hier zieht nur jemand auf ein neues Handy um. */
    val umzug: Boolean = false,
)

object Einladung {
    const val APP = "https://github.com/TimoFiedler/Kratzkonto/releases/latest"
    const val SEITE = "https://timofiedler.github.io/Kratzkonto/"

    // Der Server steht unverschlüsselt im Link, denn 1.0.0 sucht nach genau diesem Muster.
    private val SERVER = Regex("(?:Server: |server=)(https?://[A-Za-z0-9.:/_-]+)")
    private val NAME = Regex("[?&]n=([^&#\\s]+)")

    /** Alles Private steht hinter dem #. Das behält der Browser für sich, der Webserver sieht es nie. */
    fun link(d: Daten) = buildString {
        append(SEITE).append('#').append(d.code)
        if (d.server != Daten.STANDARD_SERVER) append("&server=").append(d.server)
        d.meine?.let { append("&n=").append(URLEncoder.encode(it.name, "UTF-8").replace("+", "%20")) }
        if (d.andere != null) append("&u=1")
    }

    /** [mitLink] nur, wenn die Seite gerade erreichbar ist. Sonst der Text zum Kopieren und Abtippen. */
    fun text(d: Daten, mitLink: Boolean) = buildString {
        append(
            if (d.andere != null) "Hier geht es zu unserem Kratzkonto auf dem neuen Handy.\n\n"
            else "Wir haben jetzt ein Kratzkonto. Wer kratzt, bekommt die Zeit gutgeschrieben.\n\n"
        )
        if (mitLink) append("Antippen, App laden, Einladung annehmen:\n").append(link(d))
        else {
            append("1. App laden: $APP\n")
            append("2. Diese Nachricht kopieren und in der App einfügen, oder den Code abtippen:\n\n${d.code}")
            if (d.server != Daten.STANDARD_SERVER) append("\n\nServer: ${d.server}")
        }
    }

    fun lesen(text: String): Angebot? {
        val code = Code.finden(text) ?: return null
        val name = NAME.find(text)?.groupValues?.get(1)?.let {
            try { URLDecoder.decode(it, "UTF-8") } catch (_: IllegalArgumentException) { null }
        }
        return Angebot(
            code, SERVER.find(text)?.groupValues?.get(1)?.trimEnd('/') ?: Daten.STANDARD_SERVER,
            name.orEmpty().filter { !it.isISOControl() }.trim().take(24), Regex("[?&]u=1(?![^&#\\s])") in text
        )
    }
}
