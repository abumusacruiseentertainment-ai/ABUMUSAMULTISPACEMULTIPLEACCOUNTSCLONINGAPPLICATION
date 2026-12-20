package com.abumusa.multispace.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PinHasherTest {

    @Test
    fun hashRoundTrips() {
        val pin = "482913"
        val encoded = PinHasher.hash(pin)
        assertTrue(PinHasher.verify(pin, encoded))
        assertFalse(PinHasher.verify("482914", encoded))
    }

    @Test
    fun samePinProducesDifferentHashesBecauseSaltIsRandom() {
        val first = PinHasher.hash("1234")
        val second = PinHasher.hash("1234")
        assertNotEquals(first, second)
        assertTrue(PinHasher.verify("1234", first))
        assertTrue(PinHasher.verify("1234", second))
    }

    @Test
    fun malformedStoredValuesAreRejected() {
        assertFalse(PinHasher.verify("1234", null))
        assertFalse(PinHasher.verify("1234", ""))
        assertFalse(PinHasher.verify("1234", "plaintext"))
        assertFalse(PinHasher.verify("1234", "pbkdf2_sha256\$0\$zz\$zz"))
        assertFalse(PinHasher.verify("1234", "md5\$1000\$aa\$bb"))
    }

    @Test
    fun pinFormatValidation() {
        assertTrue(PinHasher.isValidPin("1234"))
        assertTrue(PinHasher.isValidPin("12345678"))
        assertFalse(PinHasher.isValidPin("123"))
        assertFalse(PinHasher.isValidPin("123456789"))
        assertFalse(PinHasher.isValidPin("12a4"))
        assertFalse(PinHasher.isValidPin(""))
    }
}
