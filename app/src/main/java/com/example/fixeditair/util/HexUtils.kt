package com.example.fixeditair.util

object HexUtils {
    private val HEX_CHARS = charArrayOf(
        '0', '1', '2', '3', '4', '5', '6', '7',
        '8', '9', 'A', 'B', 'C', 'D', 'E', 'F'
    )

    fun hexToByteArray(hexString: String): ByteArray {
        val len = hexString.length
        if (len == 0) return byteArrayOf()

        // First pass: count valid hex digits, skipping spaces and "0x"/"0X" prefixes
        var digitCount = 0
        var i = 0
        while (i < len) {
            val c = hexString[i]
            when {
                c == ' ' -> i++
                c == '0' && i + 1 < len && (hexString[i + 1] == 'x' || hexString[i + 1] == 'X') -> i += 2
                Character.digit(c, 16) != -1 -> {
                    digitCount++
                    i++
                }
                else -> return byteArrayOf()
            }
        }

        if (digitCount == 0 || (digitCount and 1) != 0) {
            return byteArrayOf()
        }

        val result = ByteArray(digitCount ushr 1)
        var outIndex = 0
        var highNibble = -1
        i = 0
        while (i < len) {
            val c = hexString[i]
            when {
                c == ' ' -> i++
                c == '0' && i + 1 < len && (hexString[i + 1] == 'x' || hexString[i + 1] == 'X') -> i += 2
                else -> {
                    val nibble = Character.digit(c, 16)
                    if (highNibble == -1) {
                        highNibble = nibble
                    } else {
                        result[outIndex++] = ((highNibble shl 4) or nibble).toByte()
                        highNibble = -1
                    }
                    i++
                }
            }
        }
        return result
    }

    fun byteArrayToHex(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        val chars = CharArray(bytes.size shl 1)
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            chars[i shl 1] = HEX_CHARS[v ushr 4]
            chars[(i shl 1) + 1] = HEX_CHARS[v and 0x0F]
        }
        return String(chars)
    }
}
