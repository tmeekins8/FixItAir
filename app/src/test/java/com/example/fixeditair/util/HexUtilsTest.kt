package com.example.fixeditair.util

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class HexUtilsTest {

    @Test
    fun hexToByteArray_validHex_convertsCorrectly() {
        val hex = "0102030A0F"
        val expected = byteArrayOf(0x01, 0x02, 0x03, 0x0A.toByte(), 0x0F.toByte())
        val actual = HexUtils.hexToByteArray(hex)
        assertArrayEquals(expected, actual)
    }

    @Test
    fun hexToByteArray_hexWithPrefixAndSpaces_convertsCorrectly() {
        val hex = "0x01 02 03 0A 0F"
        val expected = byteArrayOf(0x01, 0x02, 0x03, 0x0A.toByte(), 0x0F.toByte())
        val actual = HexUtils.hexToByteArray(hex)
        assertArrayEquals(expected, actual)
    }

    @Test
    fun hexToByteArray_invalidLength_returnsEmptyArray() {
        val hex = "01020"
        val actual = HexUtils.hexToByteArray(hex)
        assertArrayEquals(byteArrayOf(), actual)
    }

    @Test
    fun hexToByteArray_invalidCharacters_returnsEmptyArray() {
        val hex = "01ZZ03"
        val actual = HexUtils.hexToByteArray(hex)
        assertArrayEquals(byteArrayOf(), actual)
    }

    @Test
    fun byteArrayToHex_validBytes_convertsCorrectly() {
        val bytes = byteArrayOf(0x01, 0x02, 0x0A.toByte(), 0xFF.toByte())
        val expected = "01020AFF"
        val actual = HexUtils.byteArrayToHex(bytes)
        assertEquals(expected, actual)
    }

    @Test
    fun byteArrayToHex_emptyArray_returnsEmptyString() {
        assertEquals("", HexUtils.byteArrayToHex(byteArrayOf()))
    }
}
