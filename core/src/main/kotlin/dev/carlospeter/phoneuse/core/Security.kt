package dev.carlospeter.phoneuse.core

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

object Secrets {
    private val random = SecureRandom()

    fun token(bytes: Int = 32): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(bytes).also(random::nextBytes))

    fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    /** PKCE S256: BASE64URL(SHA256(verifier)) without padding. */
    fun challenge(verifier: String): String = Base64.getUrlEncoder().withoutPadding()
        .encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))

    /** Compares without leaking, through timing, how much of the value matched. */
    fun same(a: String, b: String) = MessageDigest.isEqual(a.toByteArray(), b.toByteArray())

    private fun pbkdf2(password: String, salt: ByteArray, iterations: Int): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(password.toCharArray(), salt, iterations, 256)).encoded

    fun hashPassword(password: String, iterations: Int = 260_000): String {
        val salt = ByteArray(16).also(random::nextBytes)
        val e = Base64.getEncoder()
        return "$iterations:${e.encodeToString(salt)}:${e.encodeToString(pbkdf2(password, salt, iterations))}"
    }

    fun checkPassword(password: String, stored: String): Boolean {
        val parts = stored.split(':')
        if (parts.size != 3 || password.isEmpty()) return false
        val iterations = parts[0].toIntOrNull() ?: return false
        val d = Base64.getDecoder()
        return MessageDigest.isEqual(pbkdf2(password, d.decode(parts[1]), iterations), d.decode(parts[2]))
    }
}

/** At most [limit] events in any [windowMs]. */
class RateLimit(private val limit: Int, private val windowMs: Long, private val clock: () -> Long = System::currentTimeMillis) {
    private val events = ArrayDeque<Long>()

    /** Null when the event is allowed, else the seconds to wait. */
    @Synchronized
    fun take(): Int? {
        val now = clock()
        while (events.isNotEmpty() && now - events.first() >= windowMs) events.removeFirst()
        if (events.size >= limit) return ((windowMs - (now - events.first())) / 1000 + 1).toInt()
        events.addLast(now)
        return null
    }
}
