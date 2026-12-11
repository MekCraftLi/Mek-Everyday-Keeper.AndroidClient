package com.mekcraft.everydaykeeper

import com.mekcraft.everydaykeeper.core.blelock.BleLockCrypto
import com.mekcraft.everydaykeeper.core.blelock.BleLockFrameBuilder
import com.mekcraft.everydaykeeper.core.blelock.BleLockProtocolAnalyzer
import com.mekcraft.everydaykeeper.core.blelock.BleLockReportGenerator
import com.mekcraft.everydaykeeper.core.blelock.BtsnoopParser
import com.mekcraft.everydaykeeper.core.blelock.FrameDirection
import com.mekcraft.everydaykeeper.core.blelock.LockProtocol
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class BleLockAnalyzerTest {

    @Test
    fun sm4MatchesStandardGbT32907TestVector() {
        val key = BleLockCrypto.hexToBytes("0123456789ABCDEFFEDCBA9876543210")
        val plain = BleLockCrypto.hexToBytes("0123456789ABCDEFFEDCBA9876543210")
        val cipher = BleLockCrypto.sm4EcbEncryptNoPad(plain, key)
        assertEquals("681EDF34D206965E86B3E94F536E4246", BleLockCrypto.bytesToHex(cipher))

        val decrypted = BleLockCrypto.sm4EcbDecrypt(cipher, key)
        assertArrayEquals(plain, decrypted)
    }

    @Test
    fun ttlockScienerLockDataAndCrcFieldRoundTrip() {
        val mac = "AA:BB:CC:DD:EE:FF"
        val keyStr = "11,22,33,44,55,66,77,88,99,AA,BB,CC,DD,EE,FF,00"
        val encLockKey = BleLockCrypto.encodeTtlockCrcField("9876543210", salt = 55)
        assertEquals("9876543210", BleLockCrypto.decodeTtlockCrcField(encLockKey))

        val now = 1796280000000L
        val payloadJson = """{"lockMac":"$mac","aesKeyStr":"$keyStr","lockKey":"$encLockKey","lockVersion":{"protocolType":5,"protocolVersion":3,"scene":2,"groupId":1,"orgId":1},"startDate":${now - 1000},"endDate":${now + 3600000},"featureValue":"1000401F","electricQuantity":92}"""
        val lockData = BleLockCrypto.encryptBySciener(payloadJson, mac)

        val cred = BleLockProtocolAnalyzer.decodeCredential(lockData, now)
        assertTrue("Expected valid credential: ${cred.error}", cred.valid)
        assertEquals(LockProtocol.TTLOCK, cred.protocol)
        assertEquals(mac, cred.lockMac)
        assertEquals("112233445566778899AABBCCDDEEFF00", cred.extractedAesKeyHex)
        assertEquals("9876543210", cred.extractedLockKey)
        assertTrue(cred.capabilities.contains("键盘密码"))
        assertTrue(cred.capabilities.contains("IC卡"))
        assertTrue(cred.capabilities.contains("远程开锁开关"))
    }

    @Test
    fun ttlockAdvertisementAndUnlockFrameDecodeCorrectly() {
        // TTLock V3 17B manufacturer data: companyId = 0x0305 (bytes 05 03), payload = 15B
        val mfgPayload = byteArrayOf(
            2,    // scene
            0x0D, // flags: openStatus(1) | isSettingMode(4) | touchMode(8)
            85,   // battery 85%
            0, 0, 0, 0, 0, 0,
            0xFF.toByte(), 0xEE.toByte(), 0xDD.toByte(), 0xCC.toByte(), 0xBB.toByte(), 0xAA.toByte(), // reversed MAC
        )
        val dev = BleLockProtocolAnalyzer.analyzeAdvertisement(
            address = "11:22:33:44:55:66",
            name = "KJX_Lock",
            rssi = -54,
            serviceUuids = listOf(BleLockProtocolAnalyzer.TTLOCK_SERVICE_UUID),
            manufacturerData = mapOf(0x0305 to mfgPayload),
        )
        assertEquals(LockProtocol.TTLOCK, dev.protocol)
        assertEquals("AA:BB:CC:DD:EE:FF", dev.parsedMac)
        assertEquals(85, dev.batteryPct)
        assertEquals(true, dev.isSettingMode)
        assertEquals(true, dev.isOpenStatus)
        assertEquals(true, dev.isTouchMode)

        // Build encrypted TTLock 0x47 unlock frame
        val aesKey = BleLockCrypto.hexToBytes("112233445566778899AABBCCDDEEFF00")
        val plainUserData = byteArrayOf(
            0x12, 0x34, 0x56, 0x78, // lockKey + random
            0x69, 0x3B, 0xA0.toByte(), 0x10, // unix sec
            26, 12, 12, 2, 15, 30, // local time
        )
        val enc = BleLockCrypto.aesCbcEncrypt(plainUserData, aesKey, aesKey)
        val body = byteArrayOf(0x7F, 0x5A, 5, 3, 2, 0, 1, 0, 1, 0x47, 0xAA.toByte(), enc.size.toByte()) + enc
        val crc = BleLockCrypto.crc8Maxim(body).toByte()
        val frame = body + byteArrayOf(crc, 0x13, 0x10)

        val decoded = BleLockProtocolAnalyzer.decodeFrame(
            rawBytes = frame,
            direction = FrameDirection.APP_TO_LOCK,
            aesKeyBytes = aesKey,
        )
        assertEquals(LockProtocol.TTLOCK, decoded.protocol)
        assertEquals("0x47", decoded.commandCode)
        assertEquals(true, decoded.checksumValid)
        assertNotNull(decoded.decryptedHex)
        assertEquals("2026-12-12 02:15:30", decoded.fields["本地时间"])
    }

    @Test
    fun zflkAdvertisementAndTlvResponseDecodeCorrectly() {
        val mfgPayload = byteArrayOf(
            77, // byte[2] battery
            0x00,
            0x10, 0x20, 0x30, 0x40, 0x50, 0x60, // byte[4..9] MAC
        )
        val dev = BleLockProtocolAnalyzer.analyzeAdvertisement(
            address = "10:20:30:40:50:60",
            name = "ZFLK-Door",
            rssi = -60,
            serviceUuids = listOf(BleLockProtocolAnalyzer.ZFLK_SERVICE_UUID),
            manufacturerData = mapOf(0x0001 to mfgPayload),
        )
        assertEquals(LockProtocol.ZFLK, dev.protocol)
        assertEquals("10:20:30:40:50:60", dev.parsedMac)
        assertEquals(77, dev.batteryPct)

        // [3B header][type=01][id=0B][attrNum=01][len=03 key=02 val=00][CRC16=1234]
        val notify = byteArrayOf(0xAA.toByte(), 0x55, 0x01, 0x01, 0x0B, 0x01, 0x03, 0x02, 0x00, 0x12, 0x34)
        val decoded = BleLockProtocolAnalyzer.decodeFrame(notify, LockProtocol.ZFLK, FrameDirection.LOCK_TO_APP)
        assertEquals(LockProtocol.ZFLK, decoded.protocol)
        assertEquals("0x0B", decoded.commandCode)
        assertEquals("00", decoded.fields["TLV[0x02]"])
        assertTrue(decoded.statusText?.contains("开锁成功") == true)
    }

    @Test
    fun qmLockerZeroPadSm4AndKermitFrameDecodeCorrectly() {
        val commKey = BleLockCrypto.hexToBytes("00112233445566778899AABBCCDDEEFF")
        // 3005 response: [30 05][challenge 4B][status=00][power=64 (100%)]
        val plain = BleLockCrypto.hexToBytes("3005AABBCCDD0064")
        val enc = BleLockCrypto.sm4EcbEncryptZeroPad(plain, commKey)
        val hdr = BleLockCrypto.hexToBytes("EF01EE0201000113") +
            byteArrayOf(((enc.size ushr 8) and 0xFF).toByte(), (enc.size and 0xFF).toByte()) +
            byteArrayOf(((plain.size ushr 8) and 0xFF).toByte(), (plain.size and 0xFF).toByte())
        val body = hdr + enc
        val crc = BleLockCrypto.crc16Kermit(body)
        val fullFrame = body + byteArrayOf(((crc ushr 8) and 0xFF).toByte(), (crc and 0xFF).toByte())

        val decoded = BleLockProtocolAnalyzer.decodeFrame(
            rawBytes = fullFrame,
            direction = FrameDirection.LOCK_TO_APP,
            sm4KeyBytes = commKey,
        )
        assertEquals(LockProtocol.QMLOCKER, decoded.protocol)
        assertEquals(true, decoded.checksumValid)
        assertEquals("3005", decoded.commandCode)
        assertEquals("AABBCCDD", decoded.fields["挑战值"])
        assertEquals("100%", decoded.fields["电量"])
        assertTrue(decoded.statusText?.contains("开锁成功") == true)
    }

    @Test
    fun btsnoopParserReassemblesChunkedTtlockAndGeneratesReport() {
        val aesKey = BleLockCrypto.hexToBytes("112233445566778899AABBCCDDEEFF00")

        // Build a 31-byte TTLock 0x47 unlock request (split across two 20B/11B ATT writes)
        val plainReq = byteArrayOf(0x01, 0x02, 0x03, 0x04, 0x69, 0x3B, 0xA0.toByte(), 0x10, 26, 12, 12, 2, 20, 0)
        val encReq = BleLockCrypto.aesCbcEncrypt(plainReq, aesKey, aesKey)
        val reqBody = byteArrayOf(0x7F, 0x5A, 5, 3, 2, 0, 1, 0, 1, 0x47, 0xAA.toByte(), encReq.size.toByte()) + encReq
        val reqFrame = reqBody + byteArrayOf(BleLockCrypto.crc8Maxim(reqBody).toByte(), 0x13, 0x10)

        // Build a 31-byte TTLock 0x47 success notify response: [cmd=0x47, ok=1, battery=90, uid=4B, uniqueId=4B]
        val plainResp = byteArrayOf(0x47, 1, 90, 0, 0, 0, 7, 0, 0, 0, 99)
        val encResp = BleLockCrypto.aesCbcEncrypt(plainResp, aesKey, aesKey)
        val respBody = byteArrayOf(0x7F, 0x5A, 5, 3, 2, 0, 1, 0, 1, 0x47, 0xAA.toByte(), encResp.size.toByte()) + encResp
        val respFrame = respBody + byteArrayOf(BleLockCrypto.crc8Maxim(respBody).toByte(), 0x13, 0x10)

        val snoop = buildSyntheticBtsnoop(
            listOf(
                // Characteristic discovery: handle 0x0012 -> FFF2, handle 0x0015 -> FFF4
                Triple(
                    true,
                    1796280000000L,
                    byteArrayOf(
                        0x09, 7,
                        0x11, 0x00, 0x08, 0x12, 0x00, 0xF2.toByte(), 0xFF.toByte(),
                        0x14, 0x00, 0x10, 0x15, 0x00, 0xF4.toByte(), 0xFF.toByte(),
                    ),
                ),
                // Chunk 1 of ATT Write Request to handle 0x0012 (20 bytes)
                Triple(false, 1796280000100L, byteArrayOf(0x12, 0x12, 0x00) + reqFrame.copyOfRange(0, 20)),
                // Chunk 2 of ATT Write Request to handle 0x0012 (remaining 11 bytes)
                Triple(false, 1796280000140L, byteArrayOf(0x12, 0x12, 0x00) + reqFrame.copyOfRange(20, reqFrame.size)),
                // Chunk 1 of ATT Notify from handle 0x0015
                Triple(true, 1796280000300L, byteArrayOf(0x1B, 0x15, 0x00) + respFrame.copyOfRange(0, 20)),
                // Chunk 2 of ATT Notify from handle 0x0015
                Triple(true, 1796280000330L, byteArrayOf(0x1B, 0x15, 0x00) + respFrame.copyOfRange(20, respFrame.size)),
            ),
        )

        val parsed = BtsnoopParser.parseBytes(snoop, "test_unlock.cfa", aesKeyBytes = aesKey)
        assertEquals(5, parsed.totalRecords)
        assertEquals(2, parsed.reassembledFrames)
        assertEquals(2, parsed.checksumPassCount)
        assertEquals(0, parsed.checksumFailCount)
        assertTrue(parsed.detectedProtocols.contains(LockProtocol.TTLOCK))
        assertTrue(parsed.discoveredHandles["0x0012"]?.contains("FFF2") == true)
        assertTrue(parsed.discoveredHandles["0x0015"]?.contains("FFF4") == true)
        assertEquals("2026-12-12 02:20:00", parsed.frames[0].fields["本地时间"])
        assertEquals("90%", parsed.frames[1].fields["回传电量"])
        assertEquals("成功 (OK)", parsed.frames[1].statusText)

        val report = BleLockReportGenerator.buildReport(
            deviceId = "android-test",
            sourceType = "btsnoop",
            btsnoop = parsed,
        )
        assertFalse(report.markdown.isBlank())
        assertTrue(report.markdown.contains("test_unlock.cfa"))
        assertTrue(report.markdown.contains("UNTTLOCK"))
        assertTrue(report.markdown.contains("90%"))
    }

    @Test
    fun ttlockFrameBuilderBuildsValidAuthAndUnlockFrames() {
        val mac = "50:06:E7:52:D2:44"
        val keyStr = "11,22,33,44,55,66,77,88,99,AA,BB,CC,DD,EE,FF,00"
        val encLockKey = BleLockCrypto.encodeTtlockCrcField("1000000", salt = 21)
        val now = 1796280000000L
        val payloadJson = """{"lockMac":"$mac","aesKeyStr":"$keyStr","lockKey":"$encLockKey","uid":42,"lockFlagPos":0,"lockVersion":{"protocolType":5,"protocolVersion":3,"scene":2,"groupId":1,"orgId":1},"startDate":${now - 3600_000L},"endDate":${now + 86400_000L},"timezoneRawOffset":28800000,"modelNum":"SN8503"}"""
        val lockData = BleLockCrypto.encryptBySciener(payloadJson, mac)

        val keyMat = BleLockFrameBuilder.parseTtlockKeyMaterial(lockData).getOrThrow()
        assertEquals(mac, keyMat.lockMac)
        assertEquals(1000000L, keyMat.lockKeyNum)
        assertEquals(42L, keyMat.uid)

        val checkUser = BleLockFrameBuilder.buildCheckUserTimeFrame(keyMat)
        val decUser = BleLockProtocolAnalyzer.decodeFrame(checkUser, LockProtocol.TTLOCK, FrameDirection.APP_TO_LOCK, keyMat.aesKey)
        assertEquals(true, decUser.checksumValid)
        assertEquals("0x55", decUser.commandCode)
        assertEquals("42", decUser.fields["UID"])

        val randomChallenge = 12345L
        val unlockFrame = BleLockFrameBuilder.buildUnlockFrame(keyMat, randomChallenge, now)
        val decUnlock = BleLockProtocolAnalyzer.decodeFrame(unlockFrame, LockProtocol.TTLOCK, FrameDirection.APP_TO_LOCK, keyMat.aesKey)
        assertEquals(true, decUnlock.checksumValid)
        assertEquals("0x47", decUnlock.commandCode)
        assertTrue(decUnlock.fields["unlockKey (lockKey+random)"]?.startsWith("1012345 ") == true)
        assertEquals(2, BleLockFrameBuilder.splitChunks(unlockFrame, 20).size)
    }

    private fun buildSyntheticBtsnoop(attPdus: List<Triple<Boolean, Long, ByteArray>>): ByteArray {
        val out = ByteArrayOutputStream()
        out.write("btsnoop\u0000".toByteArray(Charsets.US_ASCII))
        val hdr = ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN)
        hdr.putInt(1)    // version
        hdr.putInt(1002) // HCI UART H4
        out.write(hdr.array())

        for ((isReceived, tsMs, attPdu) in attPdus) {
            val l2capLen = attPdu.size
            val aclPayloadLen = 4 + l2capLen
            val hciPkt = ByteBuffer.allocate(1 + 4 + aclPayloadLen).order(ByteOrder.LITTLE_ENDIAN)
            hciPkt.put(0x02) // ACL Data
            hciPkt.putShort(0x2040) // handle=0x040, PB=2 (first auto-flushable)
            hciPkt.putShort(aclPayloadLen.toShort())
            hciPkt.putShort(l2capLen.toShort())
            hciPkt.putShort(0x0004) // ATT CID
            hciPkt.put(attPdu)
            val pktBytes = hciPkt.array()

            val recHdr = ByteBuffer.allocate(24).order(ByteOrder.BIG_ENDIAN)
            recHdr.putInt(pktBytes.size)
            recHdr.putInt(pktBytes.size)
            recHdr.putInt(if (isReceived) 1 else 0)
            recHdr.putInt(0)
            recHdr.putLong(BtsnoopParser.BTSNOOP_EPOCH_DELTA_US + tsMs * 1000L)
            out.write(recHdr.array())
            out.write(pktBytes)
        }
        return out.toByteArray()
    }
}
