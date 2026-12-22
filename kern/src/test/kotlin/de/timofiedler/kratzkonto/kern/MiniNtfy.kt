package de.timofiedler.kratzkonto.kern

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.Executors

/** Der kleine Teil von ntfy, den die App benutzt. Lebt nur während der Tests im selben Prozess. */
class MiniNtfy : AutoCloseable {
    private data class M(val id: String, val kanal: String, val text: String)

    private val posts = mutableListOf<M>()
    private var nr = 0
    private val schloss = Object()
    private val pool = Executors.newCachedThreadPool { Thread(it).apply { isDaemon = true } }
    private val http = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    val url get() = "http://127.0.0.1:${http.address.port}"

    init {
        http.executor = pool
        http.createContext("/") { x ->
            val teile = x.requestURI.path.trim('/').split('/')
            val kanal = teile[0]
            if (x.requestMethod == "POST") {
                val text = x.requestBody.readBytes().decodeToString()
                val zuGross = text.length > 4096
                if (!zuGross) synchronized(schloss) {
                    posts += M("m${nr++}x", kanal, text)
                    schloss.notifyAll()
                }
                x.sendResponseHeaders(if (zuGross) 413 else 200, -1)
                x.close()
            } else {
                val q = x.requestURI.query.split('&').associate { it.substringBefore('=') to it.substringAfter('=') }
                x.sendResponseHeaders(200, 0)
                val out = x.responseBody
                fun zeile(s: String) { out.write((s + "\n").toByteArray()); out.flush() }
                fun neue(seit: String) = synchronized(schloss) {
                    // Wie das Original: Was in derselben Sekunde kam wie "seit", wird noch mal geschickt.
                    val i = posts.indexOfFirst { it.id == seit }
                    posts.drop((i - 2).coerceAtLeast(0)).filter { it.kanal == kanal && it.id != seit }
                }
                fun schreiben(m: M) =
                    zeile("""{"id":"${m.id}","time":1,"event":"message","topic":"$kanal","message":"${m.text}"}""")
                runCatching {
                    if (q["poll"] == "1") neue(q["since"]!!).forEach(::schreiben)
                    else {
                        zeile("""{"id":"o","event":"open","topic":"$kanal"}""")
                        var seit = q["since"]!!
                        val raus = mutableSetOf<String>()
                        while (true) {
                            neue(seit).filter { it.id !in raus }.forEach { schreiben(it); seit = it.id; raus += it.id }
                            synchronized(schloss) { schloss.wait(200) }
                            zeile("""{"id":"k","event":"keepalive","topic":"$kanal"}""")
                        }
                    }
                }
                x.close()
            }
        }
        http.start()
    }

    /** Nach zwölf Stunden ist bei ntfy alles weg. */
    fun vergessen() = synchronized(schloss) { posts.clear() }

    override fun close() {
        http.stop(0)
        pool.shutdownNow()
    }
}
