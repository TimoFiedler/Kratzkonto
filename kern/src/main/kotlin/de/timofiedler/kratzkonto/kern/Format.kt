package de.timofiedler.kratzkonto.kern

/** Ein Datensatz pro Zeile, Felder mit Tab getrennt. Gleiches Format auf der Leitung und in der Datei. */
object Format {
    fun zeile(vararg f: Any) = f.joinToString("\t") { schuetzen(it.toString()) }

    fun felder(zeile: String) = zeile.split('\t').map(::entschuetzen)

    private fun schuetzen(s: String) =
        s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n").replace("\r", "")

    private fun entschuetzen(s: String): String {
        if ('\\' !in s) return s
        val out = StringBuilder()
        var i = 0
        while (i < s.length) {
            val c = s[i++]
            if (c == '\\' && i < s.length) {
                when (val n = s[i++]) {
                    't' -> out.append('\t')
                    'n' -> out.append('\n')
                    else -> out.append(n)
                }
            } else out.append(c)
        }
        return out.toString()
    }

    fun schreiben(e: Eintrag): String = when (e) {
        is Person -> zeile("P", e.id, e.name, e.emoji, e.rev, e.by)
        is Startwert -> zeile("S", e.person, e.sek, e.von, e.rev, e.by)
        is Buchung -> zeile(
            "B", e.id, e.kratzer, e.beginn, e.sek, e.notiz, if (e.geloescht) 1 else 0, e.urSek, e.von, e.rev, e.by,
            e.art
        )
        is Bewertung -> zeile("W", e.buchung, e.krallen, e.von, e.rev, e.by)
        else -> error("unbekannter Eintrag")
    }

    /** Liefert null bei allem, was nicht passt. Eine neuere App-Version darf also ruhig mehr schicken. */
    fun lesen(f: List<String>): Eintrag? = try {
        when (f[0]) {
            "P" -> Person(f[1], f[2].take(24), f[3].take(16), f[4].toLong(), f[5])
            "S" -> Startwert(f[1], f[2].toLong().coerceIn(-Daten.MAX_SEK, Daten.MAX_SEK), f[3], f[4].toLong(), f[5])
            "B" -> Buchung(
                f[1], f[2], f[3].toLong(), f[4].toLong().coerceIn(0, Daten.MAX_SEK), f[5].take(200), f[6] == "1",
                f[7].toLong(), f[8], f[9].toLong(), f[10],
                f.getOrElse(11) { "" }.take(8)
            )
            "W" -> Bewertung(f[1], f[2].toInt().coerceIn(1, 5), f[3], f[4].toLong(), f[5])
            else -> null
        }
    } catch (_: IndexOutOfBoundsException) {
        null
    } catch (_: NumberFormatException) {
        null
    }

    fun punkt(f: List<String>, ab: Int): Punkt? {
        val x = f.getOrNull(ab)?.toIntOrNull() ?: return null
        val y = f.getOrNull(ab + 1)?.toIntOrNull() ?: return null
        return Punkt(x.coerceIn(0, 1000), y.coerceIn(0, 1000))
    }

    fun schreiben(d: Daten): String = buildList {
        add(
            zeile(
                "K", 1, d.code, d.server, d.geraet, d.ich, d.wunschName, d.wunschEmoji, if (d.wartet) 1 else 0,
                if (d.hallo) 1 else 0, d.seit, d.letzterAbruf, d.versuche,
                d.gesehen.joinToString(","),
                // Ab hier 1.1.0. Neues immer nur anhängen und beim Lesen mit Standardwert rechnen.
                d.stufe, d.stufen.entries.joinToString(",") { "${it.key}:${it.value}" }
            )
        )
        d.offen.forEach { add(zeile("O", it)) }
        d.juckreiz?.let { add(zeile("J", it.person, it.text, it.zeit, it.punkt?.x ?: "", it.punkt?.y ?: "", it.stand)) }
        d.alle().forEach { add(schreiben(it)) }
    }.joinToString("\n")

    fun lesen(text: String): Daten {
        var d = Daten()
        text.lineSequence().filter { it.isNotEmpty() }.forEach { z ->
            val f = felder(z)
            when (f[0]) {
                "K" -> d = d.copy(
                    code = f[2], server = f[3], geraet = f[4], ich = f[5], wunschName = f[6], wunschEmoji = f[7],
                    wartet = f[8] == "1", hallo = f[9] == "1", seit = f[10], letzterAbruf = f[11].toLong(),
                    versuche = f[12].toInt(),
                    gesehen = f.getOrElse(13) { "" }.split(',').filter { it.isNotEmpty() },
                    stufe = f.getOrNull(14)?.toIntOrNull() ?: 1,
                    stufen = f.getOrElse(15) { "" }.split(',').mapNotNull { s ->
                        s.substringAfterLast(':').toIntOrNull()?.let { s.substringBeforeLast(':') to it }
                    }.toMap()
                )
                "O" -> d = d.copy(offen = d.offen + f[1])
                "J" -> d = d.copy(
                    juckreiz = runCatching { Juckreiz(f[1], f[2], punkt(f, 4), f[3].toLong(), Juckreiz.Stand.valueOf(f[6])) }.getOrNull()
                )
                else -> when (val e = lesen(f)) {
                    is Person -> d = d.copy(personen = d.personen + (e.id to e))
                    is Startwert -> d = d.copy(start = d.start + (e.person to e))
                    is Buchung -> d = d.copy(buchungen = d.buchungen + (e.id to e))
                    is Bewertung -> d = d.copy(bewertungen = d.bewertungen + (e.buchung to e))
                    else -> Unit
                }
            }
        }
        return d
    }
}
