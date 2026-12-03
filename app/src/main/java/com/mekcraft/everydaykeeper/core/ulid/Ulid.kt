package com.mekcraft.everydaykeeper.core.ulid

import java.security.SecureRandom

/**
 * Generates standard 26-character Crockford Base32 ULID strings compatible with
 * the Go keeper-server and Rust desktop-client.
 */
object Ulid {
    private val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ".toCharArray()
    private val random = SecureRandom()

    fun generate(timeMs: Long = System.currentTimeMillis()): String {
        val chars = CharArray(26)
        var t = timeMs
        for (i in 9 downTo 0) {
            chars[i] = ALPHABET[(t and 0x1FL).toInt()]
            t = t ushr 5
        }
        val randBytes = ByteArray(10)
        random.nextBytes(randBytes)
        // Encode 80 random bits into 16 Base32 characters
        var bitBuf = 0
        var bitsLeft = 0
        var idx = 10
        for (b in randBytes) {
            bitBuf = (bitBuf shl 8) or (b.toInt() and 0xFF)
            bitsLeft += 8
            while (bitsLeft >= 5 && idx < 26) {
                bitsLeft -= 5
                chars[idx++] = ALPHABET[(bitBuf ushr bitsLeft) and 0x1F]
            }
        }
        return String(chars)
    }
}
