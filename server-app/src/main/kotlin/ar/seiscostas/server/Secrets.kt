package ar.seiscostas.server

import java.nio.file.Path
import java.nio.file.StandardOpenOption.APPEND
import java.nio.file.StandardOpenOption.CREATE
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import kotlin.io.path.exists
import kotlin.io.path.readLines
import kotlin.io.path.writeText

object Secrets {
    private val random = SecureRandom()
    private const val ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789" // sin caracteres confundibles

    fun token(): String = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also(random::nextBytes))
    fun code(n: Int): String = String(CharArray(n) { ALPHABET[random.nextInt(ALPHABET.length)] })
    fun seed(): Long = random.nextLong()
    fun hash(token: String): String =
        MessageDigest.getInstance("SHA-256").digest(token.toByteArray()).joinToString("") { "%02x".format(it) }
    fun same(a: String, b: String) = MessageDigest.isEqual(a.toByteArray(), b.toByteArray())
}

/** TVs emparejadas. Guarda solo el hash, para que sigan siendo válidas tras reiniciar. */
class TvTokens(dir: Path) {
    private val file = dir.resolve("tv-tokens")
    private val hashes = (if (file.exists()) file.readLines() else emptyList()).toMutableSet()

    @Synchronized fun issue(): String = Secrets.token().also {
        val h = Secrets.hash(it)
        file.writeText(h + "\n", options = arrayOf(CREATE, APPEND))
        hashes += h
    }
    @Synchronized fun isValid(token: String) = Secrets.hash(token) in hashes
}

private val INTERNAL = Regex("(10|127)\\..*|192\\.168\\..*|172\\.(1[6-9]|2\\d|3[01])\\..*|::1|f[cd].*", RegexOption.IGNORE_CASE)

/**
 * Dirección de la persona según X-Forwarded-For. Cada proxy agrega su tramo al final y los primeros los puede inventar
 * el cliente, así que se lee de atrás para adelante salteando los proxies propios, que tienen direcciones internas.
 * El primer proxy tiene que pisar la cabecera (deploy/nginx.conf); si no, alguien de la red interna podría falsearla.
 */
fun clientOf(forwardedFor: List<String>): String? {
    val hops = forwardedFor.flatMap { it.split(',') }.map { it.trim() }.filter { it.isNotEmpty() }
    return hops.lastOrNull { !INTERNAL.matches(it) } ?: hops.lastOrNull()
}

/** Limita intentos fallidos por dirección. */
class Attempts(private val max: Int = 10, private val windowMs: Long = 60_000, private val clock: () -> Long) {
    private val failures = HashMap<String, MutableList<Long>>()
    @Synchronized fun blocked(who: String): Boolean {
        val since = clock() - windowMs
        failures.values.forEach { l -> l.removeAll { it <= since } }
        failures.values.removeIf { it.isEmpty() }
        return (failures[who]?.size ?: 0) >= max
    }
    @Synchronized fun fail(who: String) { failures.getOrPut(who, ::mutableListOf) += clock() }
}
