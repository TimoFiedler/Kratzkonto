package de.timofiedler.kratzkonto.kern

import java.io.ByteArrayOutputStream
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import java.util.zip.DataFormatException
import java.util.zip.Deflater
import java.util.zip.Inflater
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Aus dem Einladungscode entstehen zwei Dinge: der Name des Kanals auf dem Server und der Schlüssel.
 * Der Server kennt nur den Kanal und sieht ausschließlich verschlüsselten Text.
 */
class Geheim(code: String) {
    private val wurzel = Mac.getInstance("HmacSHA256").run {
        init(SecretKeySpec("kratzkonto-1".toByteArray(), "HmacSHA256"))
        doFinal(Code.normal(code).toByteArray())
    }
    val kanal = "kk" + ableiten("kanal").take(15).joinToString("") { "%02x".format(it) }
    private val key = SecretKeySpec(ableiten("schluessel"), "AES")

    private fun ableiten(zweck: String) = Mac.getInstance("HmacSHA256").run {
        init(SecretKeySpec(wurzel, "HmacSHA256"))
        doFinal(zweck.toByteArray())
    }

    fun verschluesseln(text: String): String {
        val iv = ByteArray(12).also(zufall::nextBytes)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        c.updateAAD(kanal.toByteArray())
        return Base64.getUrlEncoder().withoutPadding().encodeToString(iv + c.doFinal(packen(text.toByteArray())))
    }

    /** null, wenn die Nachricht nicht mit unserem Code verschlüsselt wurde. */
    fun entschluesseln(s: String): String? = try {
        val roh = Base64.getUrlDecoder().decode(s)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, roh, 0, 12))
        c.updateAAD(kanal.toByteArray())
        String(auspacken(c.doFinal(roh, 12, roh.size - 12)))
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: DataFormatException) {
        null
    }

    private fun packen(b: ByteArray): ByteArray {
        val d = Deflater(9, true)
        d.setInput(b)
        d.finish()
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        while (!d.finished()) out.write(buf, 0, d.deflate(buf))
        d.end()
        return out.toByteArray()
    }

    private fun auspacken(b: ByteArray): ByteArray {
        val i = Inflater(true)
        i.setInput(b + 0) // Inflater ohne Header braucht ein Byte extra
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        while (!i.finished()) {
            val n = i.inflate(buf)
            if (n == 0 && (i.needsInput() || i.needsDictionary())) break
            out.write(buf, 0, n)
            if (out.size() > 1_000_000) throw DataFormatException("zu groß")
        }
        i.end()
        return out.toByteArray()
    }

    companion object {
        val zufall = SecureRandom()
        fun id(laenge: Int = 10) = buildString { repeat(laenge) { append(Code.ZEICHEN[zufall.nextInt(32)]) } }
    }
}

/** 16 Zeichen, 80 Bit Zufall. Ohne I, L, O und U, damit man nichts verwechselt. */
object Code {
    const val ZEICHEN = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
    private val MUSTER = Regex("(?<![A-Za-z0-9])[A-Za-z0-9]{4}(?:[-– ]?[A-Za-z0-9]{4}){3}(?![A-Za-z0-9])")

    fun neu() = huebsch(Geheim.id(16))

    fun huebsch(code: String) = normal(code).chunked(4).joinToString("-")

    fun normal(s: String) = s.uppercase().replace('O', '0').replace('I', '1').replace('L', '1')
        .filter { it in ZEICHEN }

    /**
     * Findet den Code auch in einer kompletten WhatsApp-Nachricht. Mit Bindestrichen geschrieben hat Vorrang,
     * sonst würden vier Wörter mit je vier Buchstaben als Code durchgehen.
     */
    fun finden(text: String): String? {
        val treffer = MUSTER.findAll(text).map { it.value }.toList()
        val bester = treffer.firstOrNull { it.count { c -> c == '-' || c == '–' } == 3 }
            ?: text.trim().takeIf { MUSTER.matches(it) } ?: return null
        return normal(bester).takeIf { it.length == 16 }?.let(::huebsch)
    }
}
