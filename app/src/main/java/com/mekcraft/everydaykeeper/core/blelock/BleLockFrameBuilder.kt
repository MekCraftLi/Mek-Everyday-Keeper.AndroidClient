package com.mekcraft.everydaykeeper.core.blelock

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.util.Calendar
import java.util.TimeZone

@Serializable
data class TtlockVersion(
    val protocolType: Int = 5,
    val protocolVersion: Int = 3,
    val scene: Int = 2,
    val groupId: Int = 1,
    val orgId: Int = 1,
)

data class TtlockKeyMaterial(
    val lockMac: String,
    val aesKey: ByteArray,
    val lockKeyNum: Long,
    val adminPwdNum: Long?,
    val uid: Long,
    val lockFlagPos: Int,
    val startDateMs: Long,
    val endDateMs: Long,
    val timezoneRawOffsetMs: Int,
    val version: TtlockVersion,
    val modelNum: String? = null,
)

/**
 * Pure-Kotlin TTLock V3 command frame builder matching `tt__dataTransform_lock.js`
 * and `tt__bluetooth_lock.js`.
 */
object BleLockFrameBuilder {

    private val json = Json { ignoreUnknownKeys = true }

    fun parseTtlockKeyMaterial(lockDataBase64: String): Result<TtlockKeyMaterial> = runCatching {
        val (tailMac, plainJson) = BleLockCrypto.decryptBySciener(lockDataBase64)
        val obj = json.parseToJsonElement(plainJson).jsonObject

        val lockMac = obj["lockMac"]?.jsonPrimitive?.content?.trim()?.uppercase().orEmpty()
            .ifBlank { tailMac }
        val aesKeyStr = obj["aesKeyStr"]?.jsonPrimitive?.content.orEmpty()
        val aesKey = BleLockCrypto.parseAesKeyString(aesKeyStr)
            ?: error("lockData 缺少有效 aesKeyStr")

        val rawLockKey = obj["lockKey"]?.jsonPrimitive?.content
            ?: error("lockData 缺少 lockKey")
        val decodedLockKey = BleLockCrypto.decodeTtlockCrcField(rawLockKey)?.trim()
            ?: error("lockKey CRC 解混淆失败")
        val lockKeyNum = decodedLockKey.toLongOrNull()
            ?: error("lockKey 非数字: $decodedLockKey")

        val rawAdminPwd = obj["adminPwd"]?.jsonPrimitive?.content
        val adminPwdNum = rawAdminPwd?.takeIf { it.isNotBlank() }
            ?.let { BleLockCrypto.decodeTtlockCrcField(it)?.trim()?.toLongOrNull() }

        val uid = obj["uid"]?.jsonPrimitive?.longOrNull ?: 0L
        val lockFlagPos = obj["lockFlagPos"]?.jsonPrimitive?.intOrNull ?: 0
        val startDate = obj["startDate"]?.jsonPrimitive?.longOrNull ?: 0L
        val endDate = obj["endDate"]?.jsonPrimitive?.longOrNull ?: 0L
        val tzOffset = obj["timezoneRawOffset"]?.jsonPrimitive?.intOrNull
            ?: TimeZone.getDefault().rawOffset
        val modelNum = obj["modelNum"]?.jsonPrimitive?.content

        val lvObj = obj["lockVersion"] as? JsonObject
        val version = TtlockVersion(
            protocolType = lvObj?.get("protocolType")?.jsonPrimitive?.intOrNull ?: 5,
            protocolVersion = lvObj?.get("protocolVersion")?.jsonPrimitive?.intOrNull ?: 3,
            scene = lvObj?.get("scene")?.jsonPrimitive?.intOrNull ?: 2,
            groupId = lvObj?.get("groupId")?.jsonPrimitive?.intOrNull ?: 1,
            orgId = lvObj?.get("orgId")?.jsonPrimitive?.intOrNull ?: 1,
        )

        TtlockKeyMaterial(
            lockMac = lockMac,
            aesKey = aesKey,
            lockKeyNum = lockKeyNum,
            adminPwdNum = adminPwdNum,
            uid = uid,
            lockFlagPos = lockFlagPos,
            startDateMs = startDate,
            endDateMs = endDate,
            timezoneRawOffsetMs = tzOffset,
            version = version,
            modelNum = modelNum,
        )
    }

    /**
     * Wraps `plainUserData` in AES-128-CBC (key=IV=aesKey, PKCS7) and standard TTLock V3 frame:
     * `7F 5A | protoType | protoVer | scene | groupId(2B) | orgId(2B) | cmd | AA | len | enc | CRC8 | 13 10`
     */
    fun buildTtlockFrame(
        version: TtlockVersion,
        cmd: Int,
        plainUserData: ByteArray,
        aesKey: ByteArray,
    ): ByteArray {
        val enc = BleLockCrypto.aesCbcEncrypt(plainUserData, aesKey, aesKey)
        val headerAndPayload = ByteArray(12 + enc.size)
        headerAndPayload[0] = 0x7F
        headerAndPayload[1] = 0x5A
        headerAndPayload[2] = (version.protocolType and 0xFF).toByte()
        headerAndPayload[3] = (version.protocolVersion and 0xFF).toByte()
        headerAndPayload[4] = (version.scene and 0xFF).toByte()
        headerAndPayload[5] = ((version.groupId ushr 8) and 0xFF).toByte()
        headerAndPayload[6] = (version.groupId and 0xFF).toByte()
        headerAndPayload[7] = ((version.orgId ushr 8) and 0xFF).toByte()
        headerAndPayload[8] = (version.orgId and 0xFF).toByte()
        headerAndPayload[9] = (cmd and 0xFF).toByte()
        headerAndPayload[10] = 0xAA.toByte()
        headerAndPayload[11] = (enc.size and 0xFF).toByte()
        enc.copyInto(headerAndPayload, destinationOffset = 12)

        val crc = BleLockCrypto.crc8Maxim(headerAndPayload).toByte()
        return headerAndPayload + byteArrayOf(crc, 0x13, 0x10)
    }

    /** Command 0x41: CHECK_ADMIN_COMMAND -> [adminPwd 4B BE][lockFlagPos 3B BE][uid 4B BE] */
    fun buildCheckAdminFrame(key: TtlockKeyMaterial): ByteArray {
        val adminPwd = key.adminPwdNum ?: error("非管理员凭证，无法构造 CHECK_ADMIN (0x41)")
        val userData = numberToBytesBe(adminPwd, 4) +
            numberToBytesBe(key.lockFlagPos.toLong(), 3) +
            numberToBytesBe(key.uid, 4)
        return buildTtlockFrame(key.version, 0x41, userData, key.aesKey)
    }

    /** Command 0x55: CHECK_USERTIME_COMMAND -> [start 5B][end 5B][lockFlagPos 3B BE][uid 4B BE] */
    fun buildCheckUserTimeFrame(key: TtlockKeyMaterial, bypassTimeWindow: Boolean = false): ByteArray {
        val defaultStart = byteArrayOf(0, 1, 1, 0, 0)     // 2000-01-01 00:00
        val defaultEnd = byteArrayOf(99, 12, 31, 23, 59)  // 2099-12-31 23:59

        val useDefault = bypassTimeWindow || (key.startDateMs <= 0L && key.endDateMs <= 0L)
        val startBytes = if (useDefault) defaultStart else timestampTo5Bytes(key.startDateMs, key.timezoneRawOffsetMs)
        val endBytes = if (useDefault) defaultEnd else timestampTo5Bytes(key.endDateMs, key.timezoneRawOffsetMs)

        val userData = startBytes +
            endBytes +
            numberToBytesBe(key.lockFlagPos.toLong(), 3) +
            numberToBytesBe(key.uid, 4)
        return buildTtlockFrame(key.version, 0x55, userData, key.aesKey)
    }

    /** Command 0x30: CHECK_RANDOM_COMMAND -> [lockKey + random 4B BE] */
    fun buildCheckRandomFrame(key: TtlockKeyMaterial, randomChallenge: Long): ByteArray {
        val userData = numberToBytesBe(key.lockKeyNum + randomChallenge, 4)
        return buildTtlockFrame(key.version, 0x30, userData, key.aesKey)
    }

    /** Command 0x43: CORRECT_LOCK_TIME_COMMAND -> [Y-2000, M, D, h, m, s] */
    fun buildCorrectTimeFrame(key: TtlockKeyMaterial, nowMs: Long = System.currentTimeMillis()): ByteArray {
        val userData = timestampTo6Bytes(nowMs, key.timezoneRawOffsetMs)
        return buildTtlockFrame(key.version, 0x43, userData, key.aesKey)
    }

    /** Command 0x47: UNTTLOCK_COMMAND -> [lockKey+random 4B BE][unixSec 4B BE][localTime 6B] */
    fun buildUnlockFrame(
        key: TtlockKeyMaterial,
        randomChallenge: Long,
        nowMs: Long = System.currentTimeMillis(),
    ): ByteArray {
        val unlockKey = numberToBytesBe(key.lockKeyNum + randomChallenge, 4)
        val unixSec = numberToBytesBe(nowMs / 1000L, 4)
        val localTime = timestampTo6Bytes(nowMs, key.timezoneRawOffsetMs)
        return buildTtlockFrame(key.version, 0x47, unlockKey + unixSec + localTime, key.aesKey)
    }

    fun splitChunks(data: ByteArray, chunkSize: Int = 20): List<ByteArray> {
        if (data.isEmpty()) return emptyList()
        val out = mutableListOf<ByteArray>()
        var off = 0
        while (off < data.size) {
            val end = minOf(off + chunkSize, data.size)
            out.add(data.copyOfRange(off, end))
            off = end
        }
        return out
    }

    fun numberToBytesBe(value: Long, size: Int): ByteArray {
        val out = ByteArray(size)
        var v = value
        for (i in size - 1 downTo 0) {
            out[i] = (v and 0xFFL).toByte()
            v = v ushr 8
        }
        return out
    }

    private fun timestampTo5Bytes(ms: Long, tzRawOffsetMs: Int): ByteArray {
        val cal = calendarForLockTime(ms, tzRawOffsetMs)
        return byteArrayOf(
            (cal.get(Calendar.YEAR) - 2000).coerceIn(0, 99).toByte(),
            (cal.get(Calendar.MONTH) + 1).toByte(),
            cal.get(Calendar.DAY_OF_MONTH).toByte(),
            cal.get(Calendar.HOUR_OF_DAY).toByte(),
            cal.get(Calendar.MINUTE).toByte(),
        )
    }

    private fun timestampTo6Bytes(ms: Long, tzRawOffsetMs: Int): ByteArray {
        val cal = calendarForLockTime(ms, tzRawOffsetMs)
        return byteArrayOf(
            (cal.get(Calendar.YEAR) - 2000).coerceIn(0, 99).toByte(),
            (cal.get(Calendar.MONTH) + 1).toByte(),
            cal.get(Calendar.DAY_OF_MONTH).toByte(),
            cal.get(Calendar.HOUR_OF_DAY).toByte(),
            cal.get(Calendar.MINUTE).toByte(),
            cal.get(Calendar.SECOND).toByte(),
        )
    }

    private fun calendarForLockTime(ms: Long, tzRawOffsetMs: Int): Calendar {
        val tz = TimeZone.getTimeZone("GMT")
        tz.rawOffset = tzRawOffsetMs
        return Calendar.getInstance(tz).apply { timeInMillis = ms }
    }
}
