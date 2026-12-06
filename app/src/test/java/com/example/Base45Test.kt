package com.example

import com.example.share.Base45
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class Base45Test {
    private val rfcExamples = listOf(
        "AB" to "BB8",
        "Hello!!" to "%69 VD92EX0",
        "base-45" to "UJCLQE7W581",
        "ietf!" to "QED8WEX0"
    )

    @Test
    fun encodesRfcExamples() {
        for ((plain, encoded) in rfcExamples) {
            assertEquals(encoded, Base45.encode(plain.toByteArray(Charsets.US_ASCII)))
        }
    }

    @Test
    fun decodesRfcExamples() {
        for ((plain, encoded) in rfcExamples) {
            assertEquals(plain, String(Base45.decode(encoded)!!, Charsets.US_ASCII))
        }
    }

    @Test
    fun roundTripsAllByteValues() {
        val all = ByteArray(256) { it.toByte() }
        for (bytes in listOf(all, ByteArray(0), all.copyOf(1), all.copyOf(2))) {
            assertEquals(bytes.toList(), Base45.decode(Base45.encode(bytes))!!.toList())
        }
    }

    @Test
    fun refusesBadInput() {
        assertNull(Base45.decode("GGW"))
        assertNull(Base45.decode("A"))
        assertNull(Base45.decode("ab"))
    }
}
