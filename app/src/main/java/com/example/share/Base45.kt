package com.example.share

/** Base45 (RFC 9285): bytes to the QR alphanumeric alphabet and back. */
object Base45 {
    private const val ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ \$%*+-./:"

    fun encode(bytes: ByteArray): String {
        val out = StringBuilder(bytes.size * 3 / 2 + 2)
        var i = 0
        while (i + 1 < bytes.size) {
            val n = (bytes[i].toInt() and 0xFF) * 256 + (bytes[i + 1].toInt() and 0xFF)
            out.append(ALPHABET[n % 45]).append(ALPHABET[n / 45 % 45]).append(ALPHABET[n / 2025])
            i += 2
        }
        if (i < bytes.size) {
            val n = bytes[i].toInt() and 0xFF
            out.append(ALPHABET[n % 45]).append(ALPHABET[n / 45])
        }
        return out.toString()
    }

    /** Returns null for any character outside the alphabet, a bad length or an out-of-range group. */
    fun decode(text: String): ByteArray? {
        if (text.length % 3 == 1) return null
        val out = java.io.ByteArrayOutputStream(text.length * 2 / 3)
        var i = 0
        while (i < text.length) {
            val c = ALPHABET.indexOf(text[i])
            val d = ALPHABET.indexOf(text[i + 1])
            if (c < 0 || d < 0) return null
            if (i + 2 < text.length) {
                val e = ALPHABET.indexOf(text[i + 2])
                if (e < 0) return null
                val n = c + d * 45 + e * 2025
                if (n > 0xFFFF) return null
                out.write(n shr 8)
                out.write(n and 0xFF)
                i += 3
            } else {
                val n = c + d * 45
                if (n > 0xFF) return null
                out.write(n)
                i += 2
            }
        }
        return out.toByteArray()
    }
}
