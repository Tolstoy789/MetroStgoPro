package com.metrostgo.app.domain.bip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BipCardNumberTest {

    @Test
    fun `normalize keeps only digits`() {
        assertEquals("12345678", BipCardNumber.normalize(" 1234-5678 "))
        assertEquals("98765432", BipCardNumber.normalize("9876.5432"))
    }

    @Test
    fun `normalize rejects too short or empty`() {
        assertNull(BipCardNumber.normalize("12"))
        assertNull(BipCardNumber.normalize("abc"))
        assertNull(BipCardNumber.normalize(""))
    }

    @Test
    fun `normalize rejects too long`() {
        assertNull(BipCardNumber.normalize("1234567890123456"))
    }

    @Test
    fun `uidToHex is uppercase without separators`() {
        val uid = byteArrayOf(0x86.toByte(), 0x59, 0xB6.toByte(), 0xF1.toByte())
        assertEquals("8659B6F1", BipCardNumber.uidToHex(uid))
    }

    @Test
    fun `candidatesFromUid gives big and little endian decimals`() {
        val uid = byteArrayOf(0x86.toByte(), 0x59, 0xB6.toByte(), 0xF1.toByte())
        val candidates = BipCardNumber.candidatesFromUid(uid)
        // Big-endian: 0x8659B6F1, little-endian: 0xF1B65986.
        assertTrue(candidates.contains(0x8659B6F1L.toString()))
        assertTrue(candidates.contains(0xF1B65986L.toString()))
    }

    @Test
    fun `candidatesFromUid handles empty or oversized uid`() {
        assertTrue(BipCardNumber.candidatesFromUid(ByteArray(0)).isEmpty())
        assertTrue(BipCardNumber.candidatesFromUid(ByteArray(9)).isEmpty())
    }
}
