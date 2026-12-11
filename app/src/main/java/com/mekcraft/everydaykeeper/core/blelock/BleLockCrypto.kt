package com.mekcraft.everydaykeeper.core.blelock

import java.security.MessageDigest
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pure JVM/Android (API 26+) cryptographic and checksum primitives used by
 * TTLock, ZFLK, and QMLocker BLE lock protocols.
 */
object BleLockCrypto {

    // TTLock default handshake AES key (used prior to per-lock key negotiation)
    val TTLOCK_DEFAULT_AES_KEY: ByteArray = byteArrayOf(
        0x98.toByte(), 0x76, 0x23, 0xE8.toByte(), 0xA9.toByte(), 0x23, 0xA1.toByte(), 0xBB.toByte(),
        0x3D, 0x9E.toByte(), 0x7D, 0x03, 0x78, 0x12, 0x45, 0x88.toByte(),
    )

    // Dallas/Maxim 1-Wire CRC-8 table computed programmatically (reflected poly 0x8C)
    private val CRC8_MAXIM_TABLE: IntArray = IntArray(256) { idx ->
        var crc = idx
        repeat(8) {
            crc = if ((crc and 1) != 0) (crc ushr 1) xor 0x8C else (crc ushr 1)
        }
        crc and 0xFF
    }

    fun crc8Maxim(data: ByteArray, offset: Int = 0, length: Int = data.size - offset): Int {
        var crc = 0
        for (i in offset until (offset + length)) {
            crc = CRC8_MAXIM_TABLE[(crc xor (data[i].toInt() and 0xFF)) and 0xFF]
        }
        return crc and 0xFF
    }

    /**
     * Standard CRC-16/KERMIT (poly 0x8408 reflected, init 0x0000, byte-swapped output).
     */
    fun crc16Kermit(data: ByteArray, offset: Int = 0, length: Int = data.size - offset): Int {
        var crc = 0x0000
        for (i in offset until (offset + length)) {
            crc = crc xor (data[i].toInt() and 0xFF)
            repeat(8) {
                crc = if ((crc and 1) != 0) (crc ushr 1) xor 0x8408 else (crc ushr 1)
            }
        }
        val lo = crc and 0xFF
        val hi = (crc ushr 8) and 0xFF
        return (lo shl 8) or hi
    }

    /**
     * Standard CRC-16/MODBUS (poly 0xA001 reflected, init 0xFFFF).
     */
    fun crc16Modbus(data: ByteArray, offset: Int = 0, length: Int = data.size - offset): Int {
        var crc = 0xFFFF
        for (i in offset until (offset + length)) {
            crc = crc xor (data[i].toInt() and 0xFF)
            repeat(8) {
                crc = if ((crc and 1) != 0) (crc ushr 1) xor 0xA001 else (crc ushr 1)
            }
        }
        return crc and 0xFFFF
    }

    fun aesCbcEncrypt(plain: ByteArray, key: ByteArray, iv: ByteArray = key): ByteArray {
        require(key.size == 16 && iv.size == 16) { "AES-128 requires 16-byte key and IV" }
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return cipher.doFinal(plain)
    }

    fun aesCbcDecrypt(encrypted: ByteArray, key: ByteArray, iv: ByteArray = key): ByteArray {
        require(key.size == 16 && iv.size == 16) { "AES-128 requires 16-byte key and IV" }
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return cipher.doFinal(encrypted)
    }

    /**
     * Derives the 16-byte Sciener/TTLock lockData AES key from a 6-byte MAC.
     * Matches `mac.substr(0, 9) + mac.substr(10)` on `"AA:BB:CC:DD:EE:FF"`.
     */
    fun deriveScienerKeyFromMac(mac: String): ByteArray {
        val upper = mac.trim().uppercase()
        require(upper.length == 17) { "Invalid MAC format: $mac" }
        val derived = upper.substring(0, 9) + upper.substring(10)
        return derived.toByteArray(Charsets.US_ASCII)
    }

    fun decryptBySciener(lockDataBase64: String): Pair<String, String> {
        val raw = Base64.getDecoder().decode(lockDataBase64.trim().replace("\\s+".toRegex(), ""))
        require(raw.size > 22) { "lockData too short (${raw.size} bytes)" }
        val macBytes = raw.copyOfRange(raw.size - 6, raw.size)
        val mac = bytesToMac(macBytes)
        val key = deriveScienerKeyFromMac(mac)
        val cipherBytes = raw.copyOfRange(0, raw.size - 6)
        val plain = aesCbcDecrypt(cipherBytes, key, key)
        return mac to plain.toString(Charsets.UTF_8)
    }

    fun encryptBySciener(jsonPlain: String, mac: String): String {
        val upperMac = mac.trim().uppercase()
        val key = deriveScienerKeyFromMac(upperMac)
        val enc = aesCbcEncrypt(jsonPlain.toByteArray(Charsets.UTF_8), key, key)
        val macBytes = macToBytes(upperMac)
        return Base64.getEncoder().encodeToString(enc + macBytes)
    }

    /**
     * Decodes TTLock obfuscated numeric fields (`lockKey`, `adminPwd`, `hotelInfo`).
     * Format: Base64(comma-separated decimal bytes where last byte is random XOR salt).
     */
    fun decodeTtlockCrcField(base64Encoded: String): String? {
        return runCatching {
            val ascii = Base64.getDecoder().decode(base64Encoded.trim()).toString(Charsets.US_ASCII)
            val nums = ascii.split(",").filter { it.isNotBlank() }.map { it.trim().toInt() and 0xFF }
            if (nums.size < 2) return null
            val n = nums.size - 1
            val salt = nums[n]
            val mask = CRC8_MAXIM_TABLE[n % 256]
            val out = ByteArray(n) { i -> ((nums[i] xor salt xor mask) and 0xFF).toByte() }
            out.toString(Charsets.US_ASCII)
        }.getOrNull()
    }

    fun encodeTtlockCrcField(plainAscii: String, salt: Int = 42): String {
        val bytes = plainAscii.toByteArray(Charsets.US_ASCII)
        val n = bytes.size
        val mask = CRC8_MAXIM_TABLE[n % 256]
        val s = salt and 0x7F
        val encoded = ArrayList<Int>(n + 1)
        for (b in bytes) {
            encoded.add(((b.toInt() and 0xFF) xor s xor mask) and 0xFF)
        }
        encoded.add(s)
        return Base64.getEncoder().encodeToString(encoded.joinToString(",").toByteArray(Charsets.US_ASCII))
    }

    /**
     * Parses TTLock `aesKeyStr` (either comma-separated hex bytes like `"98,76,..."` or 32-char hex).
     */
    fun parseAesKeyString(aesKeyStr: String): ByteArray? {
        val trimmed = aesKeyStr.trim()
        if (trimmed.isEmpty()) return null
        return runCatching {
            if (trimmed.contains(",")) {
                val parts = trimmed.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                if (parts.size != 16) return null
                ByteArray(16) { idx -> parts[idx].toInt(16).toByte() }
            } else {
                val hex = cleanHex(trimmed)
                if (hex.length != 32) return null
                hexToBytes(hex)
            }
        }.getOrNull()
    }

    fun md5Bytes(input: ByteArray): ByteArray = MessageDigest.getInstance("MD5").digest(input)

    fun decodeQmKeyData(lockId: String, keyDataHex: String): Map<String, String>? {
        if (lockId.isEmpty()) return null
        return runCatching {
            val bytes = hexToBytes(cleanHex(keyDataHex))
            val key = lockId.toByteArray(Charsets.US_ASCII)
            val decoded = ByteArray(bytes.size) { i ->
                ((bytes[i].toInt() and 0xFF) xor (key[i % key.size].toInt() and 0xFF)).toByte()
            }.toString(Charsets.US_ASCII)
            val parts = decoded.split("|")
            val map = linkedMapOf<String, String>()
            val names = listOf("lockUserId", "authLockUserId", "startTime", "endTime", "userRole", "keyType")
            parts.forEachIndexed { idx, value ->
                map[names.getOrElse(idx) { "field_$idx" }] = value
            }
            map
        }.getOrNull()
    }

    fun cleanHex(raw: String): String =
        raw.replace("0x", "", ignoreCase = true)
            .replace("[^0-9a-fA-F]".toRegex(), "")
            .uppercase()

    fun hexToBytes(hex: String): ByteArray {
        val clean = cleanHex(hex)
        require(clean.length % 2 == 0) { "Hex string must have even length" }
        return ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }

    fun bytesToHex(bytes: ByteArray, separator: String = ""): String =
        bytes.joinToString(separator) { "%02X".format(it.toInt() and 0xFF) }

    fun bytesToMac(bytes: ByteArray): String {
        require(bytes.size == 6) { "MAC must be 6 bytes" }
        return bytes.joinToString(":") { "%02X".format(it.toInt() and 0xFF) }
    }

    fun macToBytes(mac: String): ByteArray {
        val parts = mac.trim().split(":")
        require(parts.size == 6) { "Invalid MAC: $mac" }
        return ByteArray(6) { i -> parts[i].toInt(16).toByte() }
    }

    fun uint32Be(bytes: ByteArray, offset: Int): Long {
        return ((bytes[offset].toLong() and 0xFF) shl 24) or
            ((bytes[offset + 1].toLong() and 0xFF) shl 16) or
            ((bytes[offset + 2].toLong() and 0xFF) shl 8) or
            (bytes[offset + 3].toLong() and 0xFF)
    }

    fun uint16Be(bytes: ByteArray, offset: Int): Int {
        return ((bytes[offset].toInt() and 0xFF) shl 8) or (bytes[offset + 1].toInt() and 0xFF)
    }

    // ---- SM4 Block Cipher (GB/T 32907-2016), ECB with QMLocker zero-padding ----

    private val SM4_FK = intArrayOf(
        0xA3B1BAC6.toInt(),
        0x56AA3350,
        0x677D9197,
        0xB27022DC.toInt(),
    )

    private val SM4_CK: IntArray = IntArray(32) { i ->
        var ck = 0
        for (j in 0 until 4) {
            val b = ((4 * i + j) * 7) and 0xFF
            ck = (ck shl 8) or b
        }
        ck
    }

    // Standard SM4 S-Box derived via GF(2^8) affine + multiplicative inverse (GB/T 32907-2016)
    private val SM4_SBOX: IntArray = buildSm4Sbox()

    private fun buildSm4Sbox(): IntArray {
        fun gfMul(a: Int, b: Int): Int {
            var x = a and 0xFF
            var y = b and 0xFF
            var p = 0
            repeat(8) {
                if ((y and 1) != 0) p = p xor x
                val hi = (x and 0x80) != 0
                x = (x shl 1) and 0xFF
                if (hi) x = x xor 0xF5 // irreducible polynomial x^8 + x^7 + x^6 + x^5 + x^4 + x^2 + 1 (0x1F5)
                y = y ushr 1
            }
            return p
        }

        fun gfInv(a: Int): Int {
            if (a == 0) return 0
            // a^254 in GF(2^8)
            var res = 1
            var base = a
            var exp = 254
            while (exp > 0) {
                if ((exp and 1) != 0) res = gfMul(res, base)
                base = gfMul(base, base)
                exp = exp ushr 1
            }
            return res
        }

        fun affine(x: Int): Int {
            // Standard SM4 affine matrix A1/A2 (row 0 = 0xD3, cyclic right-rotate by 1 per row) + constant 0xD3
            var out = 0
            var row = 0xD3
            repeat(8) {
                val parity = Integer.bitCount(x and row) and 1
                out = (out shl 1) or parity
                row = ((row ushr 1) or ((row and 1) shl 7)) and 0xFF
            }
            return (out xor 0xD3) and 0xFF
        }

        return IntArray(256) { i ->
            val pre = affine(i)
            val inv = gfInv(pre)
            affine(inv)
        }
    }

    private fun rotl32(v: Int, bits: Int): Int = (v shl bits) or (v ushr (32 - bits))

    private fun sm4Tau(word: Int): Int {
        val b0 = SM4_SBOX[(word ushr 24) and 0xFF]
        val b1 = SM4_SBOX[(word ushr 16) and 0xFF]
        val b2 = SM4_SBOX[(word ushr 8) and 0xFF]
        val b3 = SM4_SBOX[word and 0xFF]
        return (b0 shl 24) or (b1 shl 16) or (b2 shl 8) or b3
    }

    private fun sm4L(b: Int): Int = b xor rotl32(b, 2) xor rotl32(b, 10) xor rotl32(b, 18) xor rotl32(b, 24)

    private fun sm4LPrime(b: Int): Int = b xor rotl32(b, 13) xor rotl32(b, 23)

    private fun sm4KeySchedule(key: ByteArray, decrypt: Boolean): IntArray {
        require(key.size == 16) { "SM4 key must be 16 bytes" }
        val k = IntArray(36)
        for (i in 0 until 4) {
            val mk = ((key[i * 4].toInt() and 0xFF) shl 24) or
                ((key[i * 4 + 1].toInt() and 0xFF) shl 16) or
                ((key[i * 4 + 2].toInt() and 0xFF) shl 8) or
                (key[i * 4 + 3].toInt() and 0xFF)
            k[i] = mk xor SM4_FK[i]
        }
        val rk = IntArray(32)
        for (i in 0 until 32) {
            val next = k[i] xor sm4LPrime(sm4Tau(k[i + 1] xor k[i + 2] xor k[i + 3] xor SM4_CK[i]))
            k[i + 4] = next
            if (decrypt) rk[31 - i] = next else rk[i] = next
        }
        return rk
    }

    private fun sm4CryptBlock(input: ByteArray, inOff: Int, output: ByteArray, outOff: Int, rk: IntArray) {
        val x = IntArray(36)
        for (i in 0 until 4) {
            x[i] = ((input[inOff + i * 4].toInt() and 0xFF) shl 24) or
                ((input[inOff + i * 4 + 1].toInt() and 0xFF) shl 16) or
                ((input[inOff + i * 4 + 2].toInt() and 0xFF) shl 8) or
                (input[inOff + i * 4 + 3].toInt() and 0xFF)
        }
        for (i in 0 until 32) {
            x[i + 4] = x[i] xor sm4L(sm4Tau(x[i + 1] xor x[i + 2] xor x[i + 3] xor rk[i]))
        }
        for (i in 0 until 4) {
            val word = x[35 - i]
            output[outOff + i * 4] = (word ushr 24).toByte()
            output[outOff + i * 4 + 1] = (word ushr 16).toByte()
            output[outOff + i * 4 + 2] = (word ushr 8).toByte()
            output[outOff + i * 4 + 3] = word.toByte()
        }
    }

    /**
     * SM4-ECB encryption with QMLocker's zero-padding (always appends 1..16 zero bytes).
     */
    fun sm4EcbEncryptZeroPad(plain: ByteArray, key: ByteArray): ByteArray {
        val padLen = 16 - (plain.size % 16)
        val padded = ByteArray(plain.size + padLen)
        plain.copyInto(padded)
        val rk = sm4KeySchedule(key, decrypt = false)
        val out = ByteArray(padded.size)
        var off = 0
        while (off < padded.size) {
            sm4CryptBlock(padded, off, out, off, rk)
            off += 16
        }
        return out
    }

    fun sm4EcbEncryptNoPad(blockAligned: ByteArray, key: ByteArray): ByteArray {
        require(blockAligned.size % 16 == 0) { "Input must be 16-byte aligned" }
        val rk = sm4KeySchedule(key, decrypt = false)
        val out = ByteArray(blockAligned.size)
        var off = 0
        while (off < blockAligned.size) {
            sm4CryptBlock(blockAligned, off, out, off, rk)
            off += 16
        }
        return out
    }

    fun sm4EcbDecrypt(cipher: ByteArray, key: ByteArray): ByteArray {
        require(cipher.size % 16 == 0 && cipher.isNotEmpty()) { "SM4 ciphertext must be non-empty 16-byte multiple" }
        val rk = sm4KeySchedule(key, decrypt = true)
        val out = ByteArray(cipher.size)
        var off = 0
        while (off < cipher.size) {
            sm4CryptBlock(cipher, off, out, off, rk)
            off += 16
        }
        return out
    }
}
