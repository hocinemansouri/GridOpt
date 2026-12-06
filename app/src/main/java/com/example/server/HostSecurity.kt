package com.example.server

import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale

/** Pure helpers that protect the LAN host portal. No Android dependencies, so they run in plain JVM tests. */
object HostSecurity {
    const val MIN_PIN_LENGTH = 4
    const val MAX_PIN_LENGTH = 8
    private const val DEFAULT_PIN_LENGTH = 6

    private val secureRandom = SecureRandom()
    private val ipv4Regex = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})(:\d{1,5})?$""")
    private val ipv6Regex = Regex("""^\[[0-9a-fA-F:.]+(%[0-9A-Za-z._~-]+)?](:\d{1,5})?$""")
    private val localhostRegex = Regex("""^localhost(:\d{1,5})?$""", RegexOption.IGNORE_CASE)
    private val unsafeFilenameChar = Regex("[^A-Za-z0-9._-]")

    /** A random 6-digit PIN for first use, instead of a fixed, guessable default. */
    fun generateDefaultPin(): String =
        (1..DEFAULT_PIN_LENGTH).joinToString("") { secureRandom.nextInt(10).toString() }

    /** Keeps digits only (at most 8). Fewer than 4 digits is too weak, so [current] is kept. */
    fun normalizePin(input: String, current: String): String {
        val digits = input.filter { it.isDigit() }.take(MAX_PIN_LENGTH)
        return if (digits.length >= MIN_PIN_LENGTH) digits else current
    }

    /** Constant-time comparison so response timing doesn't reveal how much of a guess was right. */
    fun pinMatches(supplied: String?, expected: String): Boolean {
        if (supplied.isNullOrEmpty() || expected.isEmpty()) return false
        return MessageDigest.isEqual(
            supplied.toByteArray(Charsets.UTF_8),
            expected.toByteArray(Charsets.UTF_8)
        )
    }

    /**
     * The portal is reached by IP address. Rejecting any other Host name blocks DNS-rebinding
     * attacks, where a web page on an attacker's domain points that domain at the phone.
     * A missing Host header (non-browser clients) is allowed.
     */
    fun isAllowedHostHeader(host: String?): Boolean {
        if (host.isNullOrBlank()) return true
        val h = host.trim()
        if (localhostRegex.matches(h) || ipv6Regex.matches(h)) return true
        val m = ipv4Regex.matchEntire(h) ?: return false
        return (1..4).all { idx -> (m.groupValues[idx].toIntOrNull() ?: 256) <= 255 }
    }

    /**
     * Browsers send an Origin header on cross-site writes. A write (anything but GET/HEAD/OPTIONS)
     * is allowed only when it carries no Origin (non-browser client) or an Origin matching the Host,
     * which blocks cross-site request forgery from other web pages.
     */
    fun isAllowedOrigin(method: String, origin: String?, host: String?): Boolean {
        val m = method.uppercase(Locale.US)
        if (m == "GET" || m == "HEAD" || m == "OPTIONS") return true
        if (origin == null) return true
        if (origin.isBlank() || origin.trim().equals("null", ignoreCase = true)) return false
        val originAuthority = runCatching { URI(origin.trim()).rawAuthority }.getOrNull() ?: return false
        return host != null && originAuthority.equals(host.trim(), ignoreCase = true)
    }

    /** Removes CR/LF and any character outside printable ASCII so a value can't inject extra headers. */
    fun sanitizeHeaderValue(value: String): String =
        value.filter { it in ' '..'~' }

    /** Builds a Content-Disposition value with a filename limited to [A-Za-z0-9._-]. */
    fun attachmentDisposition(filename: String): String {
        var safe = unsafeFilenameChar.replace(filename, "_")
        val dot = safe.lastIndexOf('.')
        val base = if (dot >= 0) safe.substring(0, dot) else safe
        val ext = if (dot >= 0) safe.substring(dot) else ""
        if (base.none { it.isLetterOrDigit() }) safe = "download$ext"
        return "attachment; filename=\"$safe\""
    }
}

/** What the LAN server should do with a request before routing it. */
sealed interface AccessDecision {
    /** Serve the request. [setPinCookie] is set when the right PIN arrived in the query string. */
    data class Allowed(val setPinCookie: String? = null) : AccessDecision
    data object ForbiddenHost : AccessDecision
    data object ForbiddenOrigin : AccessDecision
    data class PinRequired(val wrongPin: Boolean) : AccessDecision
    data class LockedOut(val retryAfterSeconds: Long) : AccessDecision
}

/**
 * Runs the Host, Origin and PIN checks for one request. [headers] must use lowercase names.
 * Wrong PINs are counted per [clientKey] (the client IP) by [limiter].
 */
class HostAccessGuard(
    private val limiter: PinAttemptLimiter = PinAttemptLimiter(),
    private val clock: () -> Long = System::currentTimeMillis
) {
    fun check(
        method: String,
        path: String,
        headers: Map<String, String>,
        queryParams: Map<String, String>,
        clientKey: String,
        pinEnabled: Boolean,
        pinCode: String
    ): AccessDecision {
        val host = headers["host"]
        if (!HostSecurity.isAllowedHostHeader(host)) return AccessDecision.ForbiddenHost
        if (!HostSecurity.isAllowedOrigin(method, headers["origin"], host)) return AccessDecision.ForbiddenOrigin
        if (!pinEnabled || path == HEALTH_PATH) return AccessDecision.Allowed()

        val now = clock()
        lockout(clientKey, now)?.let { return it }

        val queryPin = queryParams["pin"]?.takeIf { it.isNotEmpty() }
        val supplied = listOfNotNull(
            queryPin,
            headers["x-optigrade-pin"]?.takeIf { it.isNotEmpty() },
            cookiePin(headers["cookie"])
        )
        if (supplied.any { HostSecurity.pinMatches(it, pinCode) }) {
            limiter.recordSuccess(clientKey)
            return AccessDecision.Allowed(
                setPinCookie = queryPin?.takeIf { HostSecurity.pinMatches(it, pinCode) }
            )
        }
        if (supplied.isEmpty()) return AccessDecision.PinRequired(wrongPin = false)

        // All supplied values form one attempt, so a fixed decoy in one field
        // can't hide changing guesses in another.
        limiter.recordFailure(clientKey, supplied.joinToString("\n"), now)
        return lockout(clientKey, now) ?: AccessDecision.PinRequired(wrongPin = queryPin != null)
    }

    private fun lockout(clientKey: String, now: Long): AccessDecision.LockedOut? {
        val remaining = limiter.lockoutRemainingMillis(clientKey, now)
        if (remaining <= 0L) return null
        return AccessDecision.LockedOut(retryAfterSeconds = (remaining + 999L) / 1000L)
    }

    private fun cookiePin(cookieHeader: String?): String? =
        cookieHeader.orEmpty().split(";")
            .map { it.trim() }
            .firstOrNull { it.startsWith("$PIN_COOKIE=") }
            ?.substringAfter("$PIN_COOKIE=")
            ?.takeIf { it.isNotEmpty() }

    companion object {
        const val PIN_COOKIE = "optigrade_pin"
        const val HEALTH_PATH = "/api/health"
    }
}

/**
 * Counts wrong PIN attempts per client and locks a client out after [maxFailures] distinct
 * wrong PINs. Each further lockout doubles in length, up to [maxLockoutMillis]. Repeating the
 * same wrong value (e.g. a stale cookie after the PIN changed) counts once. Thread-safe.
 */
class PinAttemptLimiter(
    private val maxFailures: Int = 5,
    private val baseLockoutMillis: Long = 30_000L,
    private val maxLockoutMillis: Long = 15 * 60_000L
) {
    private class ClientRecord {
        var failures = 0
        var lastFailedPin: String? = null
        var lockouts = 0
        var lockedUntilMillis = 0L
    }

    private val records = HashMap<String, ClientRecord>()

    @Synchronized
    fun lockoutRemainingMillis(clientKey: String, nowMillis: Long): Long {
        val rec = records[clientKey] ?: return 0L
        return (rec.lockedUntilMillis - nowMillis).coerceAtLeast(0L)
    }

    @Synchronized
    fun recordFailure(clientKey: String, attemptedPin: String, nowMillis: Long) {
        pruneIfLarge(nowMillis)
        val rec = records.getOrPut(clientKey) { ClientRecord() }
        if (rec.lockedUntilMillis > nowMillis) return
        if (attemptedPin == rec.lastFailedPin) return
        rec.lastFailedPin = attemptedPin
        rec.failures++
        if (rec.failures >= maxFailures) {
            val shift = rec.lockouts.coerceAtMost(20)
            val duration = (baseLockoutMillis shl shift).coerceIn(baseLockoutMillis, maxLockoutMillis)
            rec.lockedUntilMillis = nowMillis + duration
            rec.lockouts++
            rec.failures = 0
            rec.lastFailedPin = null
        }
    }

    @Synchronized
    fun recordSuccess(clientKey: String) {
        records.remove(clientKey)
    }

    private fun pruneIfLarge(nowMillis: Long) {
        if (records.size < MAX_TRACKED_CLIENTS) return
        records.entries.removeAll { it.value.lockedUntilMillis <= nowMillis }
        if (records.size >= MAX_TRACKED_CLIENTS) records.clear()
    }

    private companion object {
        const val MAX_TRACKED_CLIENTS = 512
    }
}
