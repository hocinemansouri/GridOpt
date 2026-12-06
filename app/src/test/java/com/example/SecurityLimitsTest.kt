package com.example

import com.example.data.model.QuizTemplate
import com.example.omr.BoundedIo
import com.example.omr.BoundedZipReader
import com.example.omr.ExamSpreadsheetCodec
import com.example.omr.RosterSpreadsheetCodec
import com.example.omr.ZipReadLimits
import com.example.server.AccessDecision
import com.example.server.HostAccessGuard
import com.example.server.HostSecurity
import com.example.server.PinAttemptLimiter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Plain JVM tests (no Robolectric) for the crash and LAN-exposure hardening:
 * bounded zip/stream reading, PIN brute-force lockout and HTTP request checks.
 */
class SecurityLimitsTest {

    private fun zipOf(vararg entries: Pair<String, ByteArray>): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { zos ->
            for ((name, data) in entries) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(data)
                zos.closeEntry()
            }
        }
        return bos.toByteArray()
    }

    private val smallLimits = ZipReadLimits(
        maxEntries = 10,
        maxEntryBytes = 1_000_000L,
        maxKeptBytes = 1_500_000L,
        maxInflatedBytes = 2_000_000L
    )

    // --- Bounded zip reading -------------------------------------------------

    @Test
    fun `zip reader returns kept entries with normalized lowercase names`() {
        val zip = zipOf(
            "/xl/Workbook.xml" to "<workbook/>".toByteArray(),
            "xl/media/logo.png" to ByteArray(500)
        )
        val entries = BoundedZipReader.readEntries(zip, smallLimits) { it.endsWith(".xml") }
        assertEquals(setOf("xl/workbook.xml"), entries.keys)
        assertEquals("<workbook/>", String(entries.getValue("xl/workbook.xml")))
    }

    @Test
    fun `zip reader rejects an entry that inflates past the per-entry limit`() {
        // 1.2 MB of zeros compresses to a few KB: a miniature zip bomb.
        val zip = zipOf("xl/worksheets/sheet1.xml" to ByteArray(1_200_000))
        assertTrue(zip.size < 20_000)
        assertThrows(IllegalArgumentException::class.java) {
            BoundedZipReader.readEntries(zip, smallLimits)
        }
    }

    @Test
    fun `zip reader rejects archives whose kept entries exceed the total cap`() {
        val zip = zipOf(
            "a.xml" to ByteArray(800_000),
            "b.xml" to ByteArray(800_000)
        )
        assertThrows(IllegalArgumentException::class.java) {
            BoundedZipReader.readEntries(zip, smallLimits)
        }
    }

    @Test
    fun `zip reader counts skipped entries toward the inflated cap`() {
        val zip = zipOf(
            "xl/workbook.xml" to "<workbook/>".toByteArray(),
            "xl/media/huge.bin" to ByteArray(2_500_000)
        )
        assertThrows(IllegalArgumentException::class.java) {
            BoundedZipReader.readEntries(zip, smallLimits) { it.endsWith(".xml") }
        }
    }

    @Test
    fun `zip reader rejects archives with too many entries`() {
        val many = (1..11).map { "f$it.xml" to "x".toByteArray() }.toTypedArray()
        assertThrows(IllegalArgumentException::class.java) {
            BoundedZipReader.readEntries(zipOf(*many), smallLimits)
        }
    }

    @Test
    fun `excel and roster imports report a zip bomb as a too-large error`() {
        // 17 MB of zeros inside a ~17 KB file: over the 16 MB per-entry limit.
        val bomb = zipOf("xl/worksheets/sheet1.xml" to ByteArray(17 * 1024 * 1024))
        assertTrue(bomb.size < 100_000)

        val exam = ExamSpreadsheetCodec.parseSpreadsheetBytes(bomb, QuizTemplate(title = "Bomb"))
        assertTrue(exam.isFailure)
        assertTrue(exam.exceptionOrNull()?.message.orEmpty().contains("too large"))

        val roster = RosterSpreadsheetCodec.parseSpreadsheetBytes(bomb)
        assertTrue(roster.isFailure)
        assertTrue(roster.exceptionOrNull()?.message.orEmpty().contains("too large"))
    }

    @Test
    fun `bounded stream read accepts input up to the cap and rejects larger input`() {
        assertEquals(10, BoundedIo.readAtMost(ByteArrayInputStream(ByteArray(10)), 10).size)
        assertThrows(IllegalArgumentException::class.java) {
            BoundedIo.readAtMost(ByteArrayInputStream(ByteArray(11)), 10)
        }
    }

    // --- PIN brute-force lockout ---------------------------------------------

    @Test
    fun `limiter locks a client out after five distinct wrong pins`() {
        val limiter = PinAttemptLimiter()
        val ip = "192.168.1.40"
        for (pin in listOf("0000", "0001", "0002", "0003")) {
            limiter.recordFailure(ip, pin, nowMillis = 1_000L)
        }
        assertEquals(0L, limiter.lockoutRemainingMillis(ip, nowMillis = 1_000L))
        limiter.recordFailure(ip, "0004", nowMillis = 1_000L)
        assertTrue(limiter.lockoutRemainingMillis(ip, nowMillis = 1_000L) > 0L)
    }

    @Test
    fun `limiter ignores repeats of the same wrong pin such as a stale cookie`() {
        val limiter = PinAttemptLimiter()
        repeat(20) { limiter.recordFailure("10.0.0.7", "1111", nowMillis = 5_000L) }
        assertEquals(0L, limiter.lockoutRemainingMillis("10.0.0.7", nowMillis = 5_000L))
    }

    @Test
    fun `lockout expires and the next lockout lasts longer`() {
        val limiter = PinAttemptLimiter(maxFailures = 2, baseLockoutMillis = 1_000L, maxLockoutMillis = 60_000L)
        val ip = "10.0.0.8"
        limiter.recordFailure(ip, "1", nowMillis = 0L)
        limiter.recordFailure(ip, "2", nowMillis = 0L)
        val first = limiter.lockoutRemainingMillis(ip, nowMillis = 0L)
        assertEquals(1_000L, first)
        assertEquals(0L, limiter.lockoutRemainingMillis(ip, nowMillis = 1_000L))

        limiter.recordFailure(ip, "3", nowMillis = 1_000L)
        limiter.recordFailure(ip, "4", nowMillis = 1_000L)
        assertEquals(2_000L, limiter.lockoutRemainingMillis(ip, nowMillis = 1_000L))
    }

    @Test
    fun `lockout duration is capped`() {
        val limiter = PinAttemptLimiter(maxFailures = 1, baseLockoutMillis = 1_000L, maxLockoutMillis = 3_000L)
        var now = 0L
        repeat(6) { i ->
            limiter.recordFailure("ip", "p$i", nowMillis = now)
            val remaining = limiter.lockoutRemainingMillis("ip", nowMillis = now)
            assertTrue(remaining in 1L..3_000L)
            now += remaining
        }
    }

    @Test
    fun `a correct pin clears earlier failures`() {
        val limiter = PinAttemptLimiter(maxFailures = 3)
        limiter.recordFailure("ip", "1", nowMillis = 0L)
        limiter.recordFailure("ip", "2", nowMillis = 0L)
        limiter.recordSuccess("ip")
        limiter.recordFailure("ip", "3", nowMillis = 0L)
        limiter.recordFailure("ip", "4", nowMillis = 0L)
        assertEquals(0L, limiter.lockoutRemainingMillis("ip", nowMillis = 0L))
    }

    @Test
    fun `one client's lockout does not affect another client`() {
        val limiter = PinAttemptLimiter(maxFailures = 1)
        limiter.recordFailure("attacker", "9999", nowMillis = 0L)
        assertTrue(limiter.lockoutRemainingMillis("attacker", nowMillis = 0L) > 0L)
        assertEquals(0L, limiter.lockoutRemainingMillis("teacher", nowMillis = 0L))
    }

    // --- PIN helpers -----------------------------------------------------------

    @Test
    fun `generated default pin is six digits and varies`() {
        val pins = (1..20).map { HostSecurity.generateDefaultPin() }
        assertTrue(pins.all { it.matches(Regex("\\d{6}")) })
        assertTrue(pins.toSet().size > 1)
    }

    @Test
    fun `pin comparison requires an exact match`() {
        assertTrue(HostSecurity.pinMatches("482913", "482913"))
        assertFalse(HostSecurity.pinMatches("48291", "482913"))
        assertFalse(HostSecurity.pinMatches("4829130", "482913"))
        assertFalse(HostSecurity.pinMatches(null, "482913"))
        assertFalse(HostSecurity.pinMatches("", ""))
    }

    @Test
    fun `pins shorter than four digits keep the current pin`() {
        assertEquals("482913", HostSecurity.normalizePin("12", current = "482913"))
        assertEquals("482913", HostSecurity.normalizePin("ab", current = "482913"))
        assertEquals("1234", HostSecurity.normalizePin("12-34", current = "482913"))
        assertEquals("12345678", HostSecurity.normalizePin("1234567890", current = "482913"))
    }

    // --- Request checks ----------------------------------------------------------

    @Test
    fun `host header must be an ip address or localhost`() {
        assertTrue(HostSecurity.isAllowedHostHeader("192.168.1.5:8080"))
        assertTrue(HostSecurity.isAllowedHostHeader("127.0.0.1"))
        assertTrue(HostSecurity.isAllowedHostHeader("[::1]:8080"))
        assertTrue(HostSecurity.isAllowedHostHeader("[fe80::1%25wlan0]:8080"))
        assertTrue(HostSecurity.isAllowedHostHeader("LOCALHOST:8080"))
        assertTrue(HostSecurity.isAllowedHostHeader(null))
        assertFalse(HostSecurity.isAllowedHostHeader("attacker.example.com"))
        assertFalse(HostSecurity.isAllowedHostHeader("attacker.example.com:8080"))
        assertFalse(HostSecurity.isAllowedHostHeader("192.168.1.5.attacker.com"))
        assertFalse(HostSecurity.isAllowedHostHeader("999.1.1.1"))
    }

    @Test
    fun `writes from another origin are rejected`() {
        val host = "192.168.1.5:8080"
        assertTrue(HostSecurity.isAllowedOrigin("GET", "http://attacker.example.com", host))
        assertTrue(HostSecurity.isAllowedOrigin("POST", null, host))
        assertTrue(HostSecurity.isAllowedOrigin("POST", "http://192.168.1.5:8080", host))
        assertTrue(HostSecurity.isAllowedOrigin("DELETE", "http://192.168.1.5:8080", host))
        assertFalse(HostSecurity.isAllowedOrigin("POST", "http://attacker.example.com", host))
        assertFalse(HostSecurity.isAllowedOrigin("PUT", "http://192.168.1.5:9090", host))
        assertFalse(HostSecurity.isAllowedOrigin("DELETE", "null", host))
    }

    @Test
    fun `header values cannot carry line breaks or non-ascii characters`() {
        assertEquals("aSet-Cookie: x=1", HostSecurity.sanitizeHeaderValue("a\r\nSet-Cookie: x=1"))
        assertEquals("exam_.pdf", HostSecurity.sanitizeHeaderValue("exam_ا.pdf"))
    }

    // --- Access guard (what the LAN server runs before routing) -----------------

    private var clockMillis = 1_000_000L
    private val guard = HostAccessGuard(PinAttemptLimiter(), clock = { clockMillis })
    private val lanHost = mapOf("host" to "192.168.1.5:8080")

    private fun check(
        pinEnabled: Boolean = true,
        method: String = "GET",
        path: String = "/api/quizzes",
        headers: Map<String, String> = lanHost,
        query: Map<String, String> = emptyMap(),
        client: String = "192.168.1.40"
    ) = guard.check(
        method = method,
        path = path,
        headers = headers,
        queryParams = query,
        clientKey = client,
        pinEnabled = pinEnabled,
        pinCode = "482913"
    )

    @Test
    fun `guard lets requests through when the pin is off`() {
        assertEquals(AccessDecision.Allowed(), check(pinEnabled = false))
    }

    @Test
    fun `guard blocks a foreign host name even when the pin is off`() {
        val decision = check(pinEnabled = false, headers = mapOf("host" to "rebind.attacker.example:8080"))
        assertEquals(AccessDecision.ForbiddenHost, decision)
    }

    @Test
    fun `guard blocks cross-site writes even when the pin is off`() {
        val decision = check(
            pinEnabled = false,
            method = "POST",
            headers = lanHost + ("origin" to "http://attacker.example")
        )
        assertEquals(AccessDecision.ForbiddenOrigin, decision)
    }

    @Test
    fun `guard asks for a pin and does not count requests that carry none`() {
        repeat(10) { assertEquals(AccessDecision.PinRequired(wrongPin = false), check()) }
    }

    @Test
    fun `health check needs no pin`() {
        assertEquals(AccessDecision.Allowed(), check(path = "/api/health"))
    }

    @Test
    fun `correct pin is accepted from the query, header or cookie`() {
        assertEquals(
            AccessDecision.Allowed(setPinCookie = "482913"),
            check(path = "/", query = mapOf("pin" to "482913"))
        )
        assertEquals(AccessDecision.Allowed(), check(headers = lanHost + ("x-optigrade-pin" to "482913")))
        assertEquals(
            AccessDecision.Allowed(),
            check(headers = lanHost + ("cookie" to "theme=dark; optigrade_pin=482913"))
        )
    }

    @Test
    fun `five wrong pins lock the client out, even for the right pin, until the lockout ends`() {
        for (guess in listOf("000000", "111111", "222222", "333333")) {
            assertEquals(AccessDecision.PinRequired(wrongPin = true), check(path = "/", query = mapOf("pin" to guess)))
        }
        assertEquals(AccessDecision.LockedOut(retryAfterSeconds = 30), check(path = "/", query = mapOf("pin" to "444444")))
        assertEquals(AccessDecision.LockedOut(retryAfterSeconds = 30), check(path = "/", query = mapOf("pin" to "482913")))
        // Another device on the network is unaffected.
        assertEquals(AccessDecision.Allowed(), check(headers = lanHost + ("x-optigrade-pin" to "482913"), client = "192.168.1.41"))

        clockMillis += 30_000L
        assertEquals(
            AccessDecision.Allowed(setPinCookie = "482913"),
            check(path = "/", query = mapOf("pin" to "482913"))
        )
    }

    @Test
    fun `a repeated stale cookie never locks the teacher out`() {
        repeat(20) {
            assertEquals(
                AccessDecision.PinRequired(wrongPin = false),
                check(headers = lanHost + ("cookie" to "optigrade_pin=2026"))
            )
        }
    }

    @Test
    fun `a constant decoy pin cannot hide changing guesses in another field`() {
        repeat(4) { i ->
            check(query = mapOf("pin" to "0000"), headers = lanHost + ("x-optigrade-pin" to "10000$i"))
        }
        val decision = check(query = mapOf("pin" to "0000"), headers = lanHost + ("x-optigrade-pin" to "100009"))
        assertTrue(decision is AccessDecision.LockedOut)
    }

    @Test
    fun `attachment filenames keep only safe characters`() {
        assertEquals(
            "attachment; filename=\"Quiz_QG___-1_sheet.png\"",
            HostSecurity.attachmentDisposition("Quiz_QG\"\r\n-1_sheet.png")
        )
        assertEquals(
            "attachment; filename=\"download.pdf\"",
            HostSecurity.attachmentDisposition("امتحان.pdf")
        )
    }
}
