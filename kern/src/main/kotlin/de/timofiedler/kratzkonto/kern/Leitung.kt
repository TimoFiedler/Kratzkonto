package de.timofiedler.kratzkonto.kern

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class Post(val id: String, val text: String)

/** Redet mit einem ntfy-Server: ntfy.sh oder ein selbst gehosteter. */
class Leitung(private val server: String, private val kanal: String) {
    @Volatile private var strom: HttpURLConnection? = null
    @Volatile private var zu = false

    fun senden(text: String) {
        val c = oeffnen("$server/$kanal", 15_000)
        try {
            c.requestMethod = "POST"
            c.doOutput = true
            c.setRequestProperty("Content-Type", "text/plain")
            c.setRequestProperty("Firebase", "no")
            c.outputStream.use { it.write(text.toByteArray()) }
            pruefen(c)
            c.inputStream.use { it.readBytes() }
        } finally {
            c.disconnect()
        }
    }

    fun abholen(seit: String): List<Post> {
        val c = oeffnen("$server/$kanal/json?poll=1&since=$seit", 20_000)
        try {
            pruefen(c)
            return c.inputStream.bufferedReader().useLines { z -> z.mapNotNull(::lesen).toList() }
        } finally {
            c.disconnect()
        }
    }

    /** Blockiert, bis die Verbindung abreißt oder [trennen] aufgerufen wird. ntfy meldet sich alle 45 s. */
    fun lauschen(seit: String, verbunden: () -> Unit, beiPost: (Post) -> Unit) {
        val c = oeffnen("$server/$kanal/json?since=$seit", 100_000)
        strom = c
        try {
            if (zu) return
            pruefen(c)
            if (zu) return
            verbunden()
            c.inputStream.bufferedReader().useLines { z -> z.takeWhile { !zu }.forEach { lesen(it)?.let(beiPost) } }
        } finally {
            strom = null
            c.disconnect()
        }
    }

    fun trennen() {
        zu = true
        strom?.disconnect()
    }

    private fun oeffnen(url: String, lesezeit: Int) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 12_000
        readTimeout = lesezeit
        setRequestProperty("User-Agent", "Kratzkonto")
    }

    private fun pruefen(c: HttpURLConnection) {
        if (c.responseCode !in 200..299) throw IOException("Server antwortet mit ${c.responseCode}")
    }

    private companion object {
        val ID = Regex("\"id\":\"([A-Za-z0-9_-]+)\"")
        val TEXT = Regex("\"message\":\"([A-Za-z0-9_-]+)\"")

        // Unsere Nachrichten sind reines Base64url, da reicht das ohne JSON-Bibliothek.
        fun lesen(zeile: String): Post? {
            if ("\"event\":\"message\"" !in zeile) return null
            val id = ID.find(zeile)?.groupValues?.get(1) ?: return null
            return Post(id, TEXT.find(zeile)?.groupValues?.get(1) ?: "")
        }
    }
}
