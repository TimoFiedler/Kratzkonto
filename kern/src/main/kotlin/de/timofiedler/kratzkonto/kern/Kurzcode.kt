package de.timofiedler.kratzkonto.kern

import java.io.IOException
import java.math.BigInteger
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.interfaces.ECPublicKey
import java.security.spec.ECFieldFp
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.concurrent.thread

/**
 * Sechs Ziffern zum Abtippen. Sie sind nie der Schlüssel, dafür wären sie viel zu schnell durchprobiert.
 * Sie legen nur fest, auf welchem Kanal sich zwei Handys treffen. Dort tauschen sie öffentliche
 * Schlüssel (ECDH, P-256) und der [Gastgeber] schickt die echte Einladung mit AES-GCM verschlüsselt zurück.
 *
 * Wer nur mitliest, erfährt nichts. Wer die Ziffern kennt und schneller ist, bekommt die Einladung.
 * Das fällt auf, weil der Kurzcode danach verbraucht ist und der richtige [Gast] eine Absage bekommt.
 *
 * Nachrichten: H + Schlüssel (Gast), A + Marke + Schlüssel + Geheimtext (Gastgeber), N + Marke (schon vergeben).
 */
object Kurzcode {
    const val GILT_MS = 10 * 60_000L
    internal const val SCHLUESSEL_LAENGE = 122 // 91 Byte in Base64url
    internal const val MARKE_LAENGE = 22

    fun neu() = Geheim.zufall.nextInt(1_000_000).toString().padStart(6, '0')

    /** Nur die Ziffern, oder null, wenn es nicht genau sechs sind. */
    fun lesen(s: String) = s.filterNot { it.isWhitespace() || it == '-' }.takeIf { z -> z.length == 6 && z.all { it in '0'..'9' } }

    fun huebsch(z: String) = z.take(3) + " " + z.drop(3)

    internal fun kanal(ziffern: String) =
        "kz" + hmac("kratzkonto-kurz-1".toByteArray(), ziffern).take(15).joinToString("") { "%02x".format(it) }

    internal fun hmac(key: ByteArray, text: String) = Mac.getInstance("HmacSHA256").run {
        init(SecretKeySpec(key, "HmacSHA256"))
        doFinal(text.toByteArray())
    }

    internal fun b64(b: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(b)

    /** Erkennt, für welchen Gast eine Antwort gedacht ist. */
    internal fun marke(oeffentlich: String) =
        b64(MessageDigest.getInstance("SHA-256").digest(oeffentlich.toByteArray()).copyOf(16))

    internal class Seite(private val ziffern: String) {
        private val paar: KeyPair =
            KeyPairGenerator.getInstance("EC").run { initialize(ECGenParameterSpec("secp256r1")); generateKeyPair() }
        val oeffentlich = b64(paar.public.encoded)

        private fun schluessel(fremd: String, gast: String, wirt: String): SecretKeySpec {
            val k = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(Base64.getUrlDecoder().decode(fremd))) as ECPublicKey
            pruefen(k)
            val geheim = KeyAgreement.getInstance("ECDH").run { init(paar.private); doPhase(k, true); generateSecret() }
            return SecretKeySpec(hmac(geheim, "kratzkonto-kurz-1|$ziffern|$gast|$wirt"), "AES")
        }

        /** Nur Punkte, die wirklich auf unserer Kurve liegen. */
        private fun pruefen(k: ECPublicKey) {
            val kurve = (paar.public as ECPublicKey).params.curve
            val p = (kurve.field as ECFieldFp).p
            val (x, y) = k.w.affineX to k.w.affineY
            val gut = k.params.curve == kurve && x.signum() >= 0 && x < p && y.signum() >= 0 && y < p &&
                (y * y - (x * x * x + kurve.a * x + kurve.b)).mod(p) == BigInteger.ZERO
            if (!gut) throw GeneralSecurityException("falsche Kurve")
        }

        fun verschluesseln(text: String, gast: String): String {
            val iv = ByteArray(12).also(Geheim.zufall::nextBytes)
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.ENCRYPT_MODE, schluessel(gast, gast, oeffentlich), GCMParameterSpec(128, iv))
            return b64(iv + c.doFinal(text.toByteArray()))
        }

        fun entschluesseln(text: String, wirt: String): String {
            val roh = Base64.getUrlDecoder().decode(text)
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, schluessel(wirt, oeffentlich, wirt), GCMParameterSpec(128, roh, 0, 12))
            return String(c.doFinal(roh, 12, roh.size - 12))
        }
    }
}

/** Das Handy, das die Ziffern anzeigt. Gibt die Einladung genau einmal heraus. */
class Gastgeber(
    server: String, private val einladung: String, val ziffern: String = Kurzcode.neu(),
    /** Wird bei jeder Antwort geprüft, denn schlafende Handys halten sich nicht an Wecker. */
    private val bis: Long = Long.MAX_VALUE,
    private val jetzt: () -> Long = System::currentTimeMillis,
) {
    private val leitung = Leitung(server, Kurzcode.kanal(ziffern))
    private val seite = Kurzcode.Seite(ziffern)
    private var gast: String? = null
    private var antwort = ""
    private var absagen = 0
    private var seit = "all"

    /** Blockiert, bis die Verbindung abreißt oder [trennen] kommt. Danach darf man es einfach noch mal aufrufen. */
    fun bedienen(verbunden: () -> Unit, eingeloest: () -> Unit) = leitung.lauschen(seit, verbunden) { p ->
        val neu = gast == null
        antworten(p.text)?.let(leitung::senden)
        seit = p.id // Erst nach dem Senden, sonst ginge die Antwort bei einem Abriss verloren.
        if (neu && gast != null) eingeloest()
    }

    internal fun antworten(text: String): String? {
        if (!text.startsWith("H") || text.length != 1 + Kurzcode.SCHLUESSEL_LAENGE || jetzt() >= bis) return null
        val fremd = text.drop(1)
        if (gast == null) try {
            antwort = "A" + Kurzcode.marke(fremd) + seite.oeffentlich + seite.verschluesseln(einladung, fremd)
            gast = fremd
        } catch (_: GeneralSecurityException) {
            return null
        } catch (_: IllegalArgumentException) {
            return null
        }
        return when {
            gast == fremd -> antwort
            absagen++ < 5 -> "N" + Kurzcode.marke(fremd)
            else -> null
        }
    }

    fun trennen() = leitung.trennen()
}

/** Das Handy, auf dem die Ziffern eingetippt werden. */
class Gast(server: String, ziffern: String) {
    sealed interface Ergebnis {
        data class Da(val angebot: Angebot) : Ergebnis
        data object Vergeben : Ergebnis
        data object KeineAntwort : Ergebnis
    }

    private val leitung = Leitung(server, Kurzcode.kanal(ziffern))
    private val seite = Kurzcode.Seite(ziffern)
    @Volatile private var ergebnis: Ergebnis? = null
    @Volatile private var vorbei = false

    /** Blockiert höchstens [ms] Millisekunden. IOException heißt: Der Server ist nicht erreichbar. */
    fun holen(ms: Long = 20_000): Ergebnis {
        val wecker = thread(isDaemon = true) {
            try {
                Thread.sleep(ms)
                abbrechen()
            } catch (_: InterruptedException) {
                // Antwort war schneller
            }
        }
        try {
            leitung.lauschen("all", { leitung.senden("H" + seite.oeffentlich) }) { p ->
                if (ergebnis == null) lesen(p.text)?.let { ergebnis = it; leitung.trennen() }
            }
        } catch (e: IOException) {
            if (ergebnis == null && !vorbei) throw e
        } finally {
            wecker.interrupt()
        }
        return ergebnis ?: if (vorbei) Ergebnis.KeineAntwort else throw IOException("Verbindung abgerissen")
    }

    fun abbrechen() {
        vorbei = true
        leitung.trennen()
    }

    private fun lesen(text: String): Ergebnis? {
        val marke = Kurzcode.marke(seite.oeffentlich)
        val kopf = 1 + Kurzcode.MARKE_LAENGE
        return when {
            text == "N$marke" -> Ergebnis.Vergeben
            text.startsWith("A$marke") && text.length > kopf + Kurzcode.SCHLUESSEL_LAENGE -> try {
                val rest = text.drop(kopf)
                Einladung.lesen(seite.entschluesseln(rest.drop(Kurzcode.SCHLUESSEL_LAENGE), rest.take(Kurzcode.SCHLUESSEL_LAENGE)))
                    ?.let(Ergebnis::Da)
            } catch (_: GeneralSecurityException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }
            else -> null
        }
    }
}
