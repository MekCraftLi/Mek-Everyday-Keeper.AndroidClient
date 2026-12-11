package com.mekcraft.everydaykeeper.core.blelock

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.math.BigInteger
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Protocol dissector and credential analyzer based on the reverse-engineered
 * specifications in `ble_lock/report.md` and `ble_lock/annotated/`.
 */
object BleLockProtocolAnalyzer {

    const val TTLOCK_SERVICE_UUID = "00001910-0000-1000-8000-00805F9B34FB"
    const val TTLOCK_WRITE_UUID = "0000FFF2-0000-1000-8000-00805F9B34FB"
    const val TTLOCK_NOTIFY_UUID = "0000FFF4-0000-1000-8000-00805F9B34FB"
    const val TTLOCK_OTA_SERVICE_UUID = "73631912-6965-6E65-7269-736669727374"
    const val TTPLUG_SERVICE_UUID = "00001911-0000-1000-8000-00805F9B34FB"

    const val ZFLK_SERVICE_UUID = "0000AFF0-0000-1000-8000-00805F9B34FB"
    const val ZFLK_WRITE_UUID = "0000AFF1-0000-1000-8000-00805F9B34FB"
    const val ZFLK_NOTIFY_UUID = "0000AFF2-0000-1000-8000-00805F9B34FB"

    const val QMLOCKER_SERVICE_UUID = "0000FFF0-0000-1000-8000-00805F9B34FB"
    const val QMLOCKER_WRITE_UUID = "0000FFF2-0000-1000-8000-00805F9B34FB"

    private val json = Json { ignoreUnknownKeys = true }

    private val TTLOCK_COMMANDS = mapOf(
        0x01 to "GET_DEVICE_FEATURE (读取特征值)",
        0x02 to "INIT_LOCK_UPDATE (固件升级初始化)",
        0x03 to "MANAGE_PASSCODE (密码管理)",
        0x05 to "MANAGE_ICCARD (IC卡管理)",
        0x06 to "MANAGE_FINGERPRINT (指纹管理)",
        0x07 to "GET_VALID_PASSCODE (查询有效密码)",
        0x14 to "GET_TTLOCK_STATUS (查询锁状态)",
        0x19 to "GET_AESKEY (握手获取AES密钥)",
        0x25 to "READ_RECORD (读取开锁记录)",
        0x30 to "CHECK_RANDOM (随机数校验)",
        0x31 to "INIT_PASSCODE (初始化键盘密码)",
        0x36 to "MANAGE_AUTO_LOCK (自动闭锁设置)",
        0x37 to "REMOTE_UNLOCK_SWITCH (远程开锁开关)",
        0x41 to "CHECK_ADMIN (管理员身份验证)",
        0x43 to "CORRECT_LOCK_TIME (校准门锁时间)",
        0x45 to "GET_LOCK_VERSION / ECHO (版本/回显)",
        0x47 to "UNTTLOCK (蓝牙开锁)",
        0x52 to "RESET_LOCK (重置门锁)",
        0x53 to "SET_ADMIN_PASSCODE (设置管理员密码)",
        0x55 to "CHECK_USERTIME (普通用户时效校验)",
        0x56 to "ADD_ADMIN (添加管理员)",
        0x57 to "FINISH_LOCK_INIT (完成初始化)",
        0x58 to "TTLOCK (蓝牙闭锁)",
        0x62 to "MANAGE_SOUND_VOLUME (音量设置)",
        0x64 to "MANAGE_HOTELINFO (酒店卡配置)",
        0x65 to "GET_ADMIN_PASSCODE (读取管理员密码)",
        0x66 to "MANAGE_PASSAGE_MODE (常开模式)",
        0x68 to "MANAGE_LOCK_CONFIG (门锁开关配置)",
        0x90 to "READ_LOCK_DEVICE_INFO (读取硬件/固件信息)",
        0xF2 to "SCAN_WIFI (扫描Wi-Fi)",
        0xF3 to "CONFIG_WIFI (配置Wi-Fi)",
        0xF4 to "CONFIG_IP (配置IP)",
        0xF5 to "CONFIG_SERVER (配置服务器)",
    )

    private val TTLOCK_ERROR_CODES = mapOf(
        0 to "OK",
        1 to "CRC_CHECK_ERROR (CRC校验失败)",
        2 to "NOT_ADMIN_ERROR (非管理员)",
        3 to "CHECK_ADMIN_FAILED (管理员校验失败)",
        5 to "LOCK_IN_SETTING_MODE (处于设置模式)",
        6 to "NO_ADMIN_ERROR (无管理员)",
        7 to "NOT_SETTING_MODE (非设置模式)",
        8 to "DYNAMIC_CODE_ERROR (动态随机数错误)",
        10 to "LOW_BATTERY (低电量)",
        13 to "LOW_LOCKFLAG_POSITION (重置位过低)",
        14 to "EKEY_EXPIRED (电子钥匙已过期)",
        17 to "UNEFFECT_EKEY (钥匙尚未生效)",
        18 to "NOT_LOGIN (未登录/未认证)",
        27 to "INVALID_COMMAND (无效指令)",
        28 to "LOCK_FROZEN (门锁已冻结)",
        30 to "DOOR_LOCKED (已反锁)",
        31 to "RECORD_NOT_EXIST (记录不存在)",
        36 to "LOCK_OPERATING (门锁忙碌中)",
    )

    private val QMLOCKER_COMMANDS = mapOf(
        "300A" to "READ_LOCK_INFO (读取锁信息)",
        "3091" to "GET_COMMON_KEY (握手获取CommKey/SignKey)",
        "3090" to "GET_LOCK_KEY (获取锁密钥)",
        "3005" to "OPEN_DOOR (蓝牙开锁)",
        "3001" to "ADD_USER (添加蓝牙用户)",
        "3002" to "DELETE_USER (删除蓝牙用户)",
        "3009" to "SYNC_TIME (同步时间)",
        "3020" to "OFFLINE_RECORD (离线开锁记录)",
        "3021" to "NB_ADDR_REQ (请求NB地址)",
        "3030" to "MANAGE_CREDENTIAL (密码/IC卡/静音/NB配置)",
    )

    private val TTLOCK_FEATURE_BITS = mapOf(
        0 to "键盘密码",
        1 to "IC卡",
        2 to "指纹",
        3 to "手环",
        4 to "自动闭锁",
        7 to "密码管理",
        8 to "指令闭锁",
        10 to "网关开锁",
        12 to "循环密码",
        13 to "门磁",
        14 to "远程开锁开关",
        15 to "语音开关",
        16 to "NB-IoT",
        19 to "酒店卡",
        22 to "常开模式",
        27 to "身份证",
        28 to "防撬报警",
        29 to "重置按键",
        30 to "反锁开关",
        38 to "BLE 5G",
        43 to "音量调节",
        44 to "二维码",
        53 to "人脸识别",
        55 to "CPU卡",
        56 to "Wi-Fi",
        63 to "双因素认证",
        70 to "掌静脉",
    )

    fun normalizeShortUuid(uuid: String): String {
        val u = uuid.trim().uppercase()
        return if (u.length == 36 && u.endsWith("-0000-1000-8000-00805F9B34FB") && u.startsWith("0000")) {
            u.substring(4, 8)
        } else {
            u
        }
    }

    fun protocolHintForUuid(uuid: String): String? {
        return when (normalizeShortUuid(uuid)) {
            "1910" -> "TTLock 主服务 (KJX 10004 / YD 10001)"
            "1911" -> "TTPlug 网关服务"
            "FFF4" -> "TTLock Notify 特征"
            "AFF0" -> "ZFLK 智房锁主服务 (10006)"
            "AFF1" -> "ZFLK Write 特征"
            "AFF2" -> "ZFLK Notify 特征"
            "FFF0" -> "QMLocker / 电表主服务"
            "FFF2" -> "TTLock / QMLocker Write 特征"
            "180A" -> "Device Information (标准设备信息)"
            "180F" -> "Battery Service (标准电池服务)"
            else -> if (uuid.equals(TTLOCK_OTA_SERVICE_UUID, ignoreCase = true)) "TTLock OTA 服务" else null
        }
    }

    /**
     * Classifies a BLE advertisement packet and extracts lock telemetry.
     *
     * @param manufacturerData Map of Android `companyId` (uint16 LE) to payload bytes (excluding the 2B companyId).
     */
    fun analyzeAdvertisement(
        address: String,
        name: String?,
        rssi: Int,
        serviceUuids: List<String>,
        manufacturerData: Map<Int, ByteArray>,
        connectable: Boolean = true,
        nowMs: Long = System.currentTimeMillis(),
    ): DiscoveredLockDevice {
        val cleanName = name?.trim().orEmpty().ifBlank { "Unnamed BLE" }
        val normalizedServices = serviceUuids.map { it.uppercase() }
        val shortServices = normalizedServices.map { normalizeShortUuid(it) }.toSet()
        val notes = mutableListOf<String>()
        val mfgHex = linkedMapOf<String, String>()

        // Rebuild full WeChat-equivalent advertisData buffers: [companyIdLo, companyIdHi, ...payload]
        val fullMfgBuffers = mutableListOf<ByteArray>()
        for ((cid, payload) in manufacturerData) {
            val full = ByteArray(2 + payload.size)
            full[0] = (cid and 0xFF).toByte()
            full[1] = ((cid ushr 8) and 0xFF).toByte()
            payload.copyInto(full, destinationOffset = 2)
            fullMfgBuffers.add(full)
            mfgHex["0x%04X".format(cid and 0xFFFF)] = BleLockCrypto.bytesToHex(full)
        }

        // 1. TTLock V3 Lock (17B full manufacturer data: b[0]=5, b[1]=3) or TTPlug Gateway (8B) or Service 1910/1911
        val ttlockV3Buf = fullMfgBuffers.firstOrNull {
            it.size == 17 && (it[0].toInt() and 0xFF) == 5 && (it[1].toInt() and 0xFF) == 3
        }
        if (ttlockV3Buf != null || "1910" in shortServices || "1911" in shortServices) {
            if (ttlockV3Buf != null) {
                val scene = ttlockV3Buf[2].toInt() and 0xFF
                val flags = ttlockV3Buf[3].toInt() and 0xFF
                val battery = ttlockV3Buf[4].toInt() and 0xFF
                val macReversed = ttlockV3Buf.copyOfRange(11, 17).reversedArray()
                val parsedMac = BleLockCrypto.bytesToMac(macReversed)
                val openStatus = (flags and 0x01) != 0
                val settingMode = (flags and 0x04) != 0
                val touchMode = (flags and 0x08) != 0
                notes.add("命中 TTLock V3 17B 广播特征 (protocolType=5, version=3, scene=$scene)")
                if (settingMode) notes.add("门锁处于初始化/配对设置模式 (isSettingMode=true)")
                if (battery in 0..100) notes.add("广播明文暴露电量 $battery% 与真实 MAC $parsedMac")
                return DiscoveredLockDevice(
                    address = address,
                    name = cleanName,
                    rssi = rssi,
                    protocol = LockProtocol.TTLOCK,
                    serviceUuids = normalizedServices,
                    manufacturerDataHex = mfgHex,
                    parsedMac = parsedMac,
                    batteryPct = battery.takeIf { it in 0..100 },
                    protocolVersionLabel = "TTLock V3 (5.3 / scene=$scene)",
                    isSettingMode = settingMode,
                    isOpenStatus = openStatus,
                    isTouchMode = touchMode,
                    connectable = connectable,
                    firstSeenMs = nowMs,
                    lastSeenMs = nowMs,
                    notes = notes,
                )
            }
            val ttplugBuf = fullMfgBuffers.firstOrNull {
                it.size == 8 && ((it[0].toInt() and 0xFF) == 17 || (it[0].toInt() and 0xFF) == 18)
            }
            if (ttplugBuf != null || "1911" in shortServices) {
                val model = ttplugBuf?.let {
                    when (it[1].toInt() and 0xFF) {
                        25 -> "TTPlug G2"
                        32 -> "TTPlug G4"
                        33 -> "TTPlug G3"
                        else -> "TTPlug Gateway"
                    }
                } ?: "TTPlug Gateway"
                val parsedMac = ttplugBuf?.let { BleLockCrypto.bytesToMac(it.copyOfRange(2, 8).reversedArray()) }
                val settingMode = ttplugBuf?.let { (it[0].toInt() and 0xFF) == 17 }
                notes.add("命中 TTLock 网关服务 ($model)")
                return DiscoveredLockDevice(
                    address = address,
                    name = cleanName,
                    rssi = rssi,
                    protocol = LockProtocol.TTLOCK,
                    serviceUuids = normalizedServices,
                    manufacturerDataHex = mfgHex,
                    parsedMac = parsedMac,
                    protocolVersionLabel = model,
                    isSettingMode = settingMode,
                    isGateway = true,
                    gatewayModel = model,
                    connectable = connectable,
                    firstSeenMs = nowMs,
                    lastSeenMs = nowMs,
                    notes = notes,
                )
            }
            notes.add("命中 TTLock GATT 服务 UUID 0x1910 (KJX 10004 / YD 10001)")
            return DiscoveredLockDevice(
                address = address,
                name = cleanName,
                rssi = rssi,
                protocol = LockProtocol.TTLOCK,
                serviceUuids = normalizedServices,
                manufacturerDataHex = mfgHex,
                protocolVersionLabel = "TTLock (UUID 1910)",
                connectable = connectable,
                firstSeenMs = nowMs,
                lastSeenMs = nowMs,
                notes = notes,
            )
        }

        // 2. ZFLK 智房锁 (brandNo 10006): Service AFF0
        if ("AFF0" in shortServices) {
            val mfg = fullMfgBuffers.firstOrNull { it.size >= 10 }
            val battery = mfg?.let { it[2].toInt() and 0xFF }
            val parsedMac = mfg?.let { BleLockCrypto.bytesToMac(it.copyOfRange(4, 10)) }
            notes.add("命中 ZFLK 智房锁服务 UUID 0xAFF0 (brandNo 10006)")
            if (parsedMac != null) notes.add("从广播解析 MAC=$parsedMac, 电量字节=0x%02X".format(battery ?: 0))
            return DiscoveredLockDevice(
                address = address,
                name = cleanName,
                rssi = rssi,
                protocol = LockProtocol.ZFLK,
                serviceUuids = normalizedServices,
                manufacturerDataHex = mfgHex,
                parsedMac = parsedMac,
                batteryPct = battery?.takeIf { it in 0..100 },
                protocolVersionLabel = "ZFLK (AFF0/AFF1/AFF2)",
                connectable = connectable,
                firstSeenMs = nowMs,
                lastSeenMs = nowMs,
                notes = notes,
            )
        }

        // 3. QMLocker 启明锁 (SM4 遗留): Service FFF0, name prefix TP/TMC, or mfg contains 514D01000000
        val qmActive = fullMfgBuffers.any { BleLockCrypto.bytesToHex(it).contains("514D01000000") }
        val qmNameMatch = cleanName.startsWith("TP") || cleanName.startsWith("TMC")
        if (qmActive || ("FFF0" in shortServices && qmNameMatch) || (qmNameMatch && connectable)) {
            notes.add("命中 QMLocker 启明锁特征 (SM4 遗留协议, FFF0/FFF2)")
            if (qmActive) notes.add("广播包含激活标记 514D01000000 (已激活)")
            return DiscoveredLockDevice(
                address = address,
                name = cleanName,
                rssi = rssi,
                protocol = LockProtocol.QMLOCKER,
                serviceUuids = normalizedServices,
                manufacturerDataHex = mfgHex,
                protocolVersionLabel = "QMLocker SM4",
                isActivated = qmActive,
                connectable = connectable,
                firstSeenMs = nowMs,
                lastSeenMs = nowMs,
                notes = notes,
            )
        }

        // Generic FFF0 device (could be QMLocker or Ammeter)
        if ("FFF0" in shortServices) {
            notes.add("广播含 0xFFF0 服务（可能为 QMLocker 门锁或全房通蓝牙电表，需进一步 GATT 确认）")
        }

        return DiscoveredLockDevice(
            address = address,
            name = cleanName,
            rssi = rssi,
            protocol = LockProtocol.UNKNOWN,
            serviceUuids = normalizedServices,
            manufacturerDataHex = mfgHex,
            connectable = connectable,
            firstSeenMs = nowMs,
            lastSeenMs = nowMs,
            notes = notes,
        )
    }

    /**
     * Decodes a complete BLE protocol frame (auto-detecting TTLock / QMLocker / ZFLK).
     */
    fun decodeFrame(
        rawBytes: ByteArray,
        protocolHint: LockProtocol? = null,
        direction: FrameDirection = FrameDirection.UNKNOWN,
        aesKeyBytes: ByteArray? = null,
        sm4KeyBytes: ByteArray? = null,
        index: Int = 0,
        timestampMs: Long? = null,
        attHandle: String? = null,
        attUuid: String? = null,
    ): DecodedLockFrame {
        val hex = BleLockCrypto.bytesToHex(rawBytes)
        if (rawBytes.isEmpty()) {
            return DecodedLockFrame(
                index = index,
                timestampMs = timestampMs,
                direction = direction,
                protocol = protocolHint ?: LockProtocol.UNKNOWN,
                attHandle = attHandle,
                attUuid = attUuid,
                rawHex = "",
                byteLength = 0,
                commandCode = "-",
                commandName = "空报文",
            )
        }

        val detected = when {
            rawBytes.size >= 15 &&
                (rawBytes[0].toInt() and 0xFF) == 0x7F &&
                (rawBytes[1].toInt() and 0xFF) == 0x5A -> LockProtocol.TTLOCK

            rawBytes.size >= 14 &&
                (rawBytes[0].toInt() and 0xFF) == 0xEF &&
                (rawBytes[1].toInt() and 0xFF) == 0x01 &&
                (rawBytes[2].toInt() and 0xFF) == 0xEE &&
                (rawBytes[3].toInt() and 0xFF) == 0x02 -> LockProtocol.QMLOCKER

            protocolHint == LockProtocol.ZFLK -> LockProtocol.ZFLK
            attUuid != null && normalizeShortUuid(attUuid) in setOf("AFF1", "AFF2") -> LockProtocol.ZFLK
            rawBytes.size >= 8 && direction == FrameDirection.LOCK_TO_APP &&
                looksLikeZflkNotify(rawBytes) -> LockProtocol.ZFLK

            else -> protocolHint ?: LockProtocol.UNKNOWN
        }

        return when (detected) {
            LockProtocol.TTLOCK -> decodeTtlockFrame(
                rawBytes, hex, direction, aesKeyBytes, index, timestampMs, attHandle, attUuid,
            )
            LockProtocol.QMLOCKER -> decodeQmLockerFrame(
                rawBytes, hex, direction, sm4KeyBytes, index, timestampMs, attHandle, attUuid,
            )
            LockProtocol.ZFLK -> decodeZflkFrame(
                rawBytes, hex, direction, index, timestampMs, attHandle, attUuid,
            )
            LockProtocol.UNKNOWN -> DecodedLockFrame(
                index = index,
                timestampMs = timestampMs,
                direction = direction,
                protocol = LockProtocol.UNKNOWN,
                attHandle = attHandle,
                attUuid = attUuid,
                rawHex = hex,
                byteLength = rawBytes.size,
                commandCode = if (rawBytes.size >= 2) BleLockCrypto.bytesToHex(rawBytes.copyOfRange(0, 2)) else hex,
                commandName = "未识别协议帧",
                notes = listOf("未命中 TTLock (7F5A)、QMLocker (EF01EE02) 或 ZFLK (AFF1/AFF2) 特征"),
            )
        }
    }

    private fun decodeTtlockFrame(
        raw: ByteArray,
        hex: String,
        direction: FrameDirection,
        aesKeyBytes: ByteArray?,
        index: Int,
        timestampMs: Long?,
        attHandle: String?,
        attUuid: String?,
    ): DecodedLockFrame {
        val fields = linkedMapOf<String, String>()
        val notes = mutableListOf<String>()

        if (raw.size < 15) {
            return DecodedLockFrame(
                index = index,
                timestampMs = timestampMs,
                direction = direction,
                protocol = LockProtocol.TTLOCK,
                attHandle = attHandle,
                attUuid = attUuid,
                rawHex = hex,
                byteLength = raw.size,
                commandCode = "-",
                commandName = "TTLock 不完整帧",
                checksumValid = false,
                checksumDetail = "长度不足 15 字节 (${raw.size}B)",
            )
        }

        val protoType = raw[2].toInt() and 0xFF
        val protoVer = raw[3].toInt() and 0xFF
        val scene = raw[4].toInt() and 0xFF
        val groupId = BleLockCrypto.uint16Be(raw, 5)
        val orgId = BleLockCrypto.uint16Be(raw, 7)
        val cmd = raw[9].toInt() and 0xFF
        val encFlag = raw[10].toInt() and 0xFF
        val dataLen = raw[11].toInt() and 0xFF
        val t0 = raw[raw.size - 2].toInt() and 0xFF
        val t1 = raw[raw.size - 1].toInt() and 0xFF
        val hasFooter = (t0 == 0x13 && t1 == 0x10) || (t0 == 0x0D && t1 == 0x0A)

        val actualPayloadLen = raw.size - 15
        val expectedCrc = raw[raw.size - 3].toInt() and 0xFF
        val computedCrc = BleLockCrypto.crc8Maxim(raw, 0, raw.size - 3)
        val crcOk = hasFooter && expectedCrc == computedCrc && actualPayloadLen == dataLen

        fields["协议版本"] = "type=$protoType, ver=$protoVer, scene=$scene"
        fields["分组/组织"] = "groupId=$groupId, orgId=$orgId"
        fields["加密标志"] = "0x%02X".format(encFlag)
        fields["密文区长度"] = "$dataLen B (实际 ${actualPayloadLen}B)"
        if (!hasFooter) notes.add("帧尾非标准 13 10")
        if (actualPayloadLen != dataLen) notes.add("声明长度($dataLen)与实际载荷($actualPayloadLen)不一致")

        val cmdHex = "0x%02X".format(cmd)
        val cmdName = TTLOCK_COMMANDS[cmd] ?: "TTLock 未知命令 ($cmdHex)"
        val cipherZone = if (actualPayloadLen > 0) raw.copyOfRange(12, raw.size - 3) else ByteArray(0)

        var decryptedHex: String? = null
        var statusText: String? = null

        if (cipherZone.isNotEmpty() && cipherZone.size % 16 == 0) {
            val candidateKeys = mutableListOf<Pair<String, ByteArray>>()
            if (aesKeyBytes != null && aesKeyBytes.size == 16) {
                candidateKeys.add("锁专属 aesKeyStr" to aesKeyBytes)
            }
            candidateKeys.add("硬编码初始 LOCK_AES_KEY" to BleLockCrypto.TTLOCK_DEFAULT_AES_KEY)

            for ((keyLabel, key) in candidateKeys) {
                val plain = runCatching { BleLockCrypto.aesCbcDecrypt(cipherZone, key, key) }.getOrNull()
                if (plain != null && plain.isNotEmpty()) {
                    // Validate plausibility: response starts with cmd byte, or user key explicitly provided
                    val looksLikeResponse = direction == FrameDirection.LOCK_TO_APP &&
                        (plain[0].toInt() and 0xFF) == cmd
                    val plausible = looksLikeResponse ||
                        (keyLabel.startsWith("锁专属")) ||
                        (cmd == 0x19 || cmd == 0x45 || cmd == 0x52)
                    if (plausible) {
                        decryptedHex = BleLockCrypto.bytesToHex(plain)
                        fields["解密密钥"] = keyLabel
                        fields["明文长度"] = "${plain.size} B"
                        statusText = parseTtlockDecryptedPayload(cmd, direction, plain, fields, notes)
                        break
                    }
                }
            }
            if (decryptedHex == null) {
                notes.add("载荷已使用 AES-128-CBC 加密，提供 lockData 或 aesKeyStr 后可解密明文字段")
            }
        }

        return DecodedLockFrame(
            index = index,
            timestampMs = timestampMs,
            direction = direction,
            protocol = LockProtocol.TTLOCK,
            attHandle = attHandle,
            attUuid = attUuid,
            rawHex = hex,
            byteLength = raw.size,
            commandCode = cmdHex,
            commandName = cmdName,
            checksumValid = crcOk,
            checksumDetail = "CRC8=0x%02X (计算 0x%02X)".format(expectedCrc, computedCrc),
            encrypted = encFlag == 0xAA && cipherZone.isNotEmpty(),
            decryptedHex = decryptedHex,
            statusText = statusText,
            fields = fields,
            notes = notes,
        )
    }

    private fun parseTtlockDecryptedPayload(
        cmd: Int,
        direction: FrameDirection,
        plain: ByteArray,
        fields: MutableMap<String, String>,
        notes: MutableList<String>,
    ): String? {
        if (direction == FrameDirection.LOCK_TO_APP || (plain.size >= 2 && (plain[0].toInt() and 0xFF) == cmd)) {
            val respCmd = plain[0].toInt() and 0xFF
            if (respCmd == cmd && plain.size >= 2) {
                val okFlag = plain[1].toInt() and 0xFF
                if (okFlag == 1) {
                    if (plain.size >= 3) {
                        val b2 = plain[2].toInt() and 0xFF
                        if (cmd == 0x47 || cmd == 0x58 || cmd == 0x57 || cmd == 0x43) {
                            fields["回传电量"] = "$b2%"
                        }
                    }
                    when (cmd) {
                        0x41, 0x55 -> if (plain.size >= 6) {
                            val rnd = BleLockCrypto.uint32Be(plain, 2)
                            fields["门锁挑战随机数"] = "$rnd (0x%08X)".format(rnd)
                            notes.add("下一步开锁指令将使用 lockKey + $rnd 构造 unlockKey")
                        }
                        0x47, 0x58 -> if (plain.size >= 11) {
                            val uid = BleLockCrypto.uint32Be(plain, 3)
                            val uniqueId = BleLockCrypto.uint32Be(plain, 7)
                            fields["UID"] = uid.toString()
                            fields["UniqueID"] = uniqueId.toString()
                        }
                        0x19 -> if (plain.size >= 18) {
                            fields["协商 AES Key"] = BleLockCrypto.bytesToHex(plain.copyOfRange(2, 18))
                        }
                    }
                    return "成功 (OK)"
                } else {
                    val errCode = if (plain.size >= 3) plain[2].toInt() and 0xFF else -1
                    val errText = TTLOCK_ERROR_CODES[errCode] ?: "错误码 $errCode"
                    fields["错误码"] = "$errCode ($errText)"
                    return "失败: $errText"
                }
            }
        }

        // Request payload dissection (App -> Lock)
        when (cmd) {
            0x47, 0x58 -> {
                if (plain.size >= 8) {
                    val unlockKeySum = BleLockCrypto.uint32Be(plain, 0)
                    val unixSec = BleLockCrypto.uint32Be(plain, 4)
                    fields["unlockKey (lockKey+random)"] = "$unlockKeySum (0x%08X)".format(unlockKeySum)
                    fields["Unix 时间戳"] = "$unixSec (${formatUtc(unixSec * 1000L)})"
                }
                if (plain.size >= 14 && cmd == 0x47) {
                    val y = 2000 + (plain[8].toInt() and 0xFF)
                    val mo = plain[9].toInt() and 0xFF
                    val d = plain[10].toInt() and 0xFF
                    val h = plain[11].toInt() and 0xFF
                    val mi = plain[12].toInt() and 0xFF
                    val s = plain[13].toInt() and 0xFF
                    fields["本地时间"] = "%04d-%02d-%02d %02d:%02d:%02d".format(y, mo, d, h, mi, s)
                }
                return if (cmd == 0x47) "开锁请求明文已解出" else "闭锁请求明文已解出"
            }
            0x55 -> if (plain.size >= 17) {
                fields["有效期起"] = formatTtlock5BTime(plain, 0)
                fields["有效期止"] = formatTtlock5BTime(plain, 5)
                val uid = BleLockCrypto.uint32Be(plain, 13)
                fields["UID"] = uid.toString()
                return "普通用户时效验证请求"
            }
            0x30 -> if (plain.size >= 4) {
                val sum = BleLockCrypto.uint32Be(plain, 0)
                fields["随机数应答 (lockKey+random)"] = "$sum (0x%08X)".format(sum)
                return "随机数握手应答"
            }
            0x43 -> if (plain.size >= 6) {
                val y = 2000 + (plain[0].toInt() and 0xFF)
                val mo = plain[1].toInt() and 0xFF
                val d = plain[2].toInt() and 0xFF
                val h = plain[3].toInt() and 0xFF
                val mi = plain[4].toInt() and 0xFF
                val s = plain[5].toInt() and 0xFF
                fields["校准目标时间"] = "%04d-%02d-%02d %02d:%02d:%02d".format(y, mo, d, h, mi, s)
                return "时间校准请求"
            }
            0x19 -> {
                val vendor = plain.toString(Charsets.US_ASCII).trim('\u0000')
                if (vendor.isNotEmpty()) fields["厂商标识"] = vendor
                return "初始 AES Key 请求"
            }
        }
        return "已解密 (${plain.size}B)"
    }

    private fun formatTtlock5BTime(buf: ByteArray, off: Int): String {
        val y = 2000 + (buf[off].toInt() and 0xFF)
        val mo = buf[off + 1].toInt() and 0xFF
        val d = buf[off + 2].toInt() and 0xFF
        val h = buf[off + 3].toInt() and 0xFF
        val mi = buf[off + 4].toInt() and 0xFF
        return "%04d-%02d-%02d %02d:%02d".format(y, mo, d, h, mi)
    }

    private fun decodeQmLockerFrame(
        raw: ByteArray,
        hex: String,
        direction: FrameDirection,
        sm4KeyBytes: ByteArray?,
        index: Int,
        timestampMs: Long?,
        attHandle: String?,
        attUuid: String?,
    ): DecodedLockFrame {
        val fields = linkedMapOf<String, String>()
        val notes = mutableListOf<String>()

        val frameType = raw[7].toInt() and 0xFF
        val encLen = BleLockCrypto.uint16Be(raw, 8)
        val plainLen = BleLockCrypto.uint16Be(raw, 10)
        val expectedFrameLen = encLen + 14
        val crcOk: Boolean
        val crcDetail: String
        if (raw.size >= 14) {
            val expectedCrc = BleLockCrypto.uint16Be(raw, raw.size - 2)
            val computedCrc = BleLockCrypto.crc16Kermit(raw, 0, raw.size - 2)
            crcOk = expectedCrc == computedCrc && raw.size == expectedFrameLen
            crcDetail = "CRC16-KERMIT=0x%04X (计算 0x%04X)".format(expectedCrc, computedCrc)
        } else {
            crcOk = false
            crcDetail = "帧长度不足"
        }

        val cipherMode = frameType and 0x0F
        val isEncrypted = cipherMode == 2 || cipherMode == 3
        fields["帧类型"] = "0x%02X (%s)".format(
            frameType,
            when (cipherMode) {
                0 -> "明文帧 (300a / 配置)"
                2 -> "SM4 握手加密 (lockId)"
                3 -> "SM4 业务加密 (commKey)"
                else -> "未知类型"
            },
        )
        fields["载荷长度"] = "encLen=$encLen B, plainLen=$plainLen B"
        if (raw.size != expectedFrameLen) {
            notes.add("声明总长 ${expectedFrameLen}B 与实际 ${raw.size}B 不一致")
        }

        val payload = if (raw.size > 14) raw.copyOfRange(12, raw.size - 2) else ByteArray(0)
        var plainPayload: ByteArray? = if (!isEncrypted) payload else null
        var decryptedHex: String? = null

        if (isEncrypted && sm4KeyBytes != null && sm4KeyBytes.size == 16 && payload.size % 16 == 0 && payload.isNotEmpty()) {
            val dec = runCatching { BleLockCrypto.sm4EcbDecrypt(payload, sm4KeyBytes) }.getOrNull()
            if (dec != null) {
                val trimmed = if (plainLen in 1..dec.size) dec.copyOfRange(0, plainLen) else dec
                plainPayload = trimmed
                decryptedHex = BleLockCrypto.bytesToHex(trimmed)
                fields["SM4 解密"] = "成功 (ECB + Zero-Padding, ${trimmed.size}B)"
            }
        } else if (isEncrypted) {
            notes.add("载荷已 SM4-ECB-ZeroPad 加密，提供 16B commKey 或 lockId 后可解密")
        }

        var cmdCode = "0x%02X".format(frameType)
        var cmdName = "QMLocker 加密帧"
        var statusText: String? = null

        if (plainPayload != null && plainPayload.size >= 2) {
            cmdCode = BleLockCrypto.bytesToHex(plainPayload.copyOfRange(0, 2))
            cmdName = QMLOCKER_COMMANDS[cmdCode] ?: "QMLocker 命令 0x$cmdCode"
            if (plainPayload.size >= 3) {
                when (cmdCode) {
                    "3005" -> if (direction == FrameDirection.LOCK_TO_APP && plainPayload.size >= 8) {
                        val challenge = BleLockCrypto.bytesToHex(plainPayload.copyOfRange(2, 6))
                        val st = plainPayload[6].toInt() and 0xFF
                        val power = plainPayload[7].toInt() and 0xFF
                        fields["挑战值"] = challenge
                        fields["状态"] = "0x%02X".format(st)
                        fields["电量"] = "$power%"
                        statusText = when (st) {
                            0x00 -> "开锁成功 (电量 $power%)"
                            0x06 -> "需要携带挑战值 $challenge 签名重发"
                            else -> "失败 (0x%02X)".format(st)
                        }
                    }
                    "3091" -> if (direction == FrameDirection.LOCK_TO_APP && plainPayload.size >= 35) {
                        val st = plainPayload[2].toInt() and 0xFF
                        fields["状态"] = "0x%02X".format(st)
                        if (st == 0x00) {
                            fields["CommKey"] = BleLockCrypto.bytesToHex(plainPayload.copyOfRange(3, 19))
                            fields["SignKey"] = BleLockCrypto.bytesToHex(plainPayload.copyOfRange(19, 35))
                            statusText = "握手成功 (已提取 CommKey/SignKey)"
                        } else {
                            statusText = "握手失败 (0x%02X)".format(st)
                        }
                    }
                    "300A" -> if (direction == FrameDirection.LOCK_TO_APP && plainPayload.size >= 8) {
                        val st = plainPayload[2].toInt() and 0xFF
                        fields["状态"] = "0x%02X".format(st)
                        if (st == 0x00 && plainPayload.size >= 8) {
                            val sw = "${plainPayload[3].toInt() and 0xFF}.${plainPayload[4].toInt() and 0xFF}.${plainPayload[5].toInt() and 0xFF}.${plainPayload[6].toInt() and 0xFF}"
                            val pwr = plainPayload[7].toInt() and 0xFF
                            fields["软件版本"] = sw
                            fields["电量"] = "$pwr%"
                            statusText = "锁信息读取成功 (v$sw, $pwr%)"
                        }
                    }
                }
            }
        }

        return DecodedLockFrame(
            index = index,
            timestampMs = timestampMs,
            direction = direction,
            protocol = LockProtocol.QMLOCKER,
            attHandle = attHandle,
            attUuid = attUuid,
            rawHex = hex,
            byteLength = raw.size,
            commandCode = cmdCode,
            commandName = cmdName,
            checksumValid = crcOk,
            checksumDetail = crcDetail,
            encrypted = isEncrypted,
            decryptedHex = decryptedHex,
            statusText = statusText,
            fields = fields,
            notes = notes,
        )
    }

    private fun looksLikeZflkNotify(raw: ByteArray): Boolean {
        if (raw.size < 8) return false
        val bodyLen = raw.size - 5 // strip 3B header + 2B CRC
        if (bodyLen < 3) return false
        val attrCount = raw[5].toInt() and 0xFF
        if (attrCount == 0 || attrCount > 16) return false
        var pos = 6
        var parsed = 0
        val end = raw.size - 2
        while (pos < end) {
            val len = raw[pos].toInt() and 0xFF
            if (len < 2 || pos + len > end) return false
            pos += len
            parsed++
        }
        return pos == end && parsed == attrCount
    }

    private fun decodeZflkFrame(
        raw: ByteArray,
        hex: String,
        direction: FrameDirection,
        index: Int,
        timestampMs: Long?,
        attHandle: String?,
        attUuid: String?,
    ): DecodedLockFrame {
        val fields = linkedMapOf<String, String>()
        val notes = mutableListOf<String>()

        if (raw.size < 8) {
            return DecodedLockFrame(
                index = index,
                timestampMs = timestampMs,
                direction = direction,
                protocol = LockProtocol.ZFLK,
                attHandle = attHandle,
                attUuid = attUuid,
                rawHex = hex,
                byteLength = raw.size,
                commandCode = "-",
                commandName = "ZFLK 短帧",
                notes = listOf("长度不足 8 字节，无法按标准 TLV 通知帧解析"),
            )
        }

        val headerHex = BleLockCrypto.bytesToHex(raw.copyOfRange(0, 3))
        val typeByte = raw[3].toInt() and 0xFF
        val idByte = raw[4].toInt() and 0xFF
        val attrNum = raw[5].toInt() and 0xFF
        val crcTail = BleLockCrypto.bytesToHex(raw.copyOfRange(raw.size - 2, raw.size))

        fields["帧头 (3B)"] = headerHex
        fields["type"] = "0x%02X".format(typeByte)
        fields["id (命令字)"] = "0x%02X".format(idByte)
        fields["attrNumber"] = attrNum.toString()
        fields["尾部校验 (2B)"] = crcTail

        val tlvs = linkedMapOf<String, String>()
        var pos = 6
        val end = raw.size - 2
        var tlvConsistent = true
        while (pos < end) {
            val len = raw[pos].toInt() and 0xFF
            if (len < 2 || pos + len > end) {
                tlvConsistent = false
                break
            }
            val keyHex = "%02X".format(raw[pos + 1].toInt() and 0xFF)
            val valHex = BleLockCrypto.bytesToHex(raw.copyOfRange(pos + 2, pos + len))
            tlvs[keyHex] = valHex
            fields["TLV[0x$keyHex]"] = valHex
            pos += len
        }

        if (direction == FrameDirection.APP_TO_LOCK) {
            notes.add("ZFLK 下行开锁报文由服务端直接签发，客户端仅 hex->bytes 写入 AFF1")
        }

        val statusText = when {
            idByte == 0x0B && tlvs["02"] == "00" -> "开锁成功 (id=0x0B, attr[0x02]=0x00)"
            idByte == 0x0B && tlvs["02"] != null -> "开锁响应状态 0x${tlvs["02"]}"
            tlvConsistent && tlvs.size == attrNum -> "TLV 完整解析 (${tlvs.size} 项属性)"
            else -> if (direction == FrameDirection.APP_TO_LOCK) "服务端签发下行帧 (${raw.size}B)" else "非标准 TLV 结构"
        }

        val cmdName = when {
            idByte == 0x0B -> "ZFLK 开锁控制/回显 (0x0B)"
            direction == FrameDirection.APP_TO_LOCK -> "ZFLK 下行报文 (0x%02X)".format(idByte)
            else -> "ZFLK 通知帧 (0x%02X)".format(idByte)
        }

        return DecodedLockFrame(
            index = index,
            timestampMs = timestampMs,
            direction = direction,
            protocol = LockProtocol.ZFLK,
            attHandle = attHandle,
            attUuid = attUuid,
            rawHex = hex,
            byteLength = raw.size,
            commandCode = "0x%02X".format(idByte),
            commandName = cmdName,
            checksumValid = if (tlvConsistent && tlvs.size == attrNum) true else null,
            checksumDetail = "尾部 2B CRC16=$crcTail (TLV 结构${if (tlvConsistent) "一致" else "非TLV/加密"})",
            encrypted = !tlvConsistent && direction == FrameDirection.APP_TO_LOCK,
            statusText = statusText,
            fields = fields,
            notes = notes,
        )
    }

    /**
     * Parses a server-issued `lockData` credential across TTLock (Sciener Base64),
     * QMLocker (JSON), and ZFLK (Hex).
     */
    fun decodeCredential(rawInput: String, nowMs: Long = System.currentTimeMillis()): DecodedCredential {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return DecodedCredential(
                protocol = LockProtocol.UNKNOWN,
                valid = false,
                summary = "输入为空",
                error = "请粘贴 TTLock lockData (Base64)、QMLocker JSON 或 ZFLK Hex 报文",
            )
        }

        // 1. Try QMLocker JSON credential
        if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
            return decodeQmCredential(trimmed)
        }

        // 2. Try TTLock Sciener Base64 lockData
        val ttResult = runCatching { decodeTtlockCredential(trimmed, nowMs) }.getOrNull()
        if (ttResult != null && ttResult.valid) {
            return ttResult
        }

        // 3. Try ZFLK Hex lockData
        val hex = BleLockCrypto.cleanHex(trimmed)
        if (hex.length >= 16 && hex.length % 2 == 0 && hex.length == trimmed.replace("\\s+".toRegex(), "").length) {
            val bytes = BleLockCrypto.hexToBytes(hex)
            val decodedFrame = decodeZflkFrame(bytes, hex, FrameDirection.APP_TO_LOCK, 0, null, null, ZFLK_WRITE_UUID)
            return DecodedCredential(
                protocol = LockProtocol.ZFLK,
                valid = true,
                summary = "ZFLK 服务端签发开锁报文 (${bytes.size} 字节)",
                fields = linkedMapOf(
                    "报文长度" to "${bytes.size} B",
                    "写入目标" to "Service AFF0 -> Characteristic AFF1",
                    "响应监听" to "Characteristic AFF2 (成功条件: id=0x0B & TLV[0x02]=0x00)",
                    "帧头预览" to hex.take(16) + if (hex.length > 16) "..." else "",
                ) + decodedFrame.fields,
                findings = listOf(
                    SecurityFinding(
                        severity = FindingSeverity.INFO,
                        title = "ZFLK 凭证为预生成 BLE 下行帧",
                        detail = "客户端无本地加密计算，仅将服务端返回的 hex 报文转为字节写入 AFF1；安全性完全依赖服务端时效与锁端防重放机制。",
                    ),
                ),
            )
        }

        return DecodedCredential(
            protocol = LockProtocol.UNKNOWN,
            valid = false,
            summary = "无法识别的凭证格式",
            error = ttResult?.error ?: "未能按 TTLock Base64、QMLocker JSON 或 ZFLK Hex 解析，请检查输入是否完整。",
        )
    }

    private fun decodeTtlockCredential(base64Input: String, nowMs: Long): DecodedCredential {
        val (tailMac, plainJsonStr) = BleLockCrypto.decryptBySciener(base64Input)
        val obj = json.parseToJsonElement(plainJsonStr).jsonObject
        val fields = linkedMapOf<String, String>()
        val findings = mutableListOf<SecurityFinding>()

        val lockMac = obj["lockMac"]?.jsonPrimitive?.content ?: tailMac
        val aesKeyStr = obj["aesKeyStr"]?.jsonPrimitive?.content.orEmpty()
        val aesBytes = BleLockCrypto.parseAesKeyString(aesKeyStr)
        val aesHex = aesBytes?.let { BleLockCrypto.bytesToHex(it) }
        val rawLockKey = obj["lockKey"]?.jsonPrimitive?.content
        val decodedLockKey = rawLockKey?.let { BleLockCrypto.decodeTtlockCrcField(it) }
        val rawAdminPwd = obj["adminPwd"]?.jsonPrimitive?.content
        val decodedAdminPwd = rawAdminPwd?.let { BleLockCrypto.decodeTtlockCrcField(it) }
        val startDate = obj["startDate"]?.jsonPrimitive?.longOrNull
        val endDate = obj["endDate"]?.jsonPrimitive?.longOrNull
        val featureValue = obj["featureValue"]?.jsonPrimitive?.content
            ?: obj["specialValue"]?.jsonPrimitive?.content
        val capabilities = decodeTtlockFeatureBits(featureValue)

        fields["门锁 MAC (尾部6B)"] = tailMac
        fields["JSON lockMac"] = lockMac
        if (aesHex != null) fields["BLE 通信 AES Key (16B)"] = aesHex
        if (decodedLockKey != null) fields["开锁密钥 lockKey (CRC解混淆)"] = decodedLockKey
        if (decodedAdminPwd != null) fields["管理员口令 adminPwd"] = decodedAdminPwd
        obj["modelNum"]?.jsonPrimitive?.content?.let { fields["型号"] = it }
        obj["hardwareRevision"]?.jsonPrimitive?.content?.let { fields["硬件版本"] = it }
        obj["firmwareRevision"]?.jsonPrimitive?.content?.let { fields["固件版本"] = it }
        obj["electricQuantity"]?.jsonPrimitive?.intOrNull?.let { fields["记录电量"] = "$it%" }
        (obj["lockVersion"] as? JsonObject)?.let { lv ->
            fields["lockVersion"] = "type=${lv["protocolType"]}, ver=${lv["protocolVersion"]}, scene=${lv["scene"]}, group=${lv["groupId"]}, org=${lv["orgId"]}"
        }
        if (startDate != null && startDate > 0) fields["有效期起"] = formatUtc(startDate)
        if (endDate != null && endDate > 0) fields["有效期止"] = formatUtc(endDate)

        findings.add(
            SecurityFinding(
                severity = FindingSeverity.WARN,
                title = "lockData 外层使用可推导的静态 MAC 派生密钥",
                detail = "Sciener lockData 外层 AES-128-CBC 密钥直接由末尾明文 6B MAC 构造 (mac[0..8]+mac[10..16]) 且 key=IV，任何截获 lockData 的主体均可离线还原每锁 aesKeyStr 与 lockKey。",
            ),
        )
        if (!decodedAdminPwd.isNullOrBlank()) {
            findings.add(
                SecurityFinding(
                    severity = FindingSeverity.HIGH,
                    title = "凭证包含管理员权限 (adminPwd)",
                    detail = "该 lockData 携带 adminPwd，具备高权限管理接口（重置/改密/录卡等）能力，请勿泄露。",
                ),
            )
        }
        if (endDate != null && endDate > 0 && endDate < nowMs) {
            findings.add(
                SecurityFinding(
                    severity = FindingSeverity.WARN,
                    title = "电子钥匙已过期",
                    detail = "endDate (${formatUtc(endDate)}) 早于当前时间，蓝牙开锁将被门锁拒绝 (EKEY_EXPIRED=14)。",
                ),
            )
        }

        return DecodedCredential(
            protocol = LockProtocol.TTLOCK,
            valid = true,
            summary = "TTLock lockData 解析成功 · MAC $lockMac",
            lockMac = lockMac,
            extractedAesKeyHex = aesHex,
            extractedLockKey = decodedLockKey,
            validFromMs = startDate,
            validUntilMs = endDate,
            capabilities = capabilities,
            fields = fields,
            findings = findings,
        )
    }

    private fun decodeQmCredential(jsonInput: String): DecodedCredential {
        return runCatching {
            val obj = json.parseToJsonElement(jsonInput).jsonObject
            val lockId = obj["lockId"]?.jsonPrimitive?.content.orEmpty()
            val keyId = obj["keyId"]?.jsonPrimitive?.content.orEmpty()
            val keyData = obj["keyData"]?.jsonPrimitive?.content.orEmpty()
            val innerLockData = obj["lockData"]?.jsonPrimitive?.content.orEmpty()

            val fields = linkedMapOf<String, String>()
            val findings = mutableListOf<SecurityFinding>()
            fields["lockId"] = lockId
            fields["keyId"] = keyId

            if (lockId.isNotEmpty() && keyData.isNotEmpty()) {
                val decodedKeyData = BleLockCrypto.decodeQmKeyData(lockId, keyData)
                decodedKeyData?.forEach { (k, v) -> fields["keyData.$k"] = v }
            }

            var seedHex: String? = null
            if (lockId.isNotEmpty() && innerLockData.isNotEmpty()) {
                val md5Key = BleLockCrypto.md5Bytes(("QMRZ$lockId").toByteArray(Charsets.US_ASCII))
                val cipher = BleLockCrypto.hexToBytes(innerLockData)
                if (cipher.size >= 16 && cipher.size % 16 == 0) {
                    val plain = BleLockCrypto.sm4EcbDecrypt(cipher, md5Key)
                    seedHex = BleLockCrypto.bytesToHex(plain.copyOfRange(0, 16))
                    fields["握手种子 (SM4 解密前16B)"] = seedHex
                }
            }

            findings.add(
                SecurityFinding(
                    severity = FindingSeverity.WARN,
                    title = "QMLocker 凭证使用固定前缀 MD5 与重复 XOR",
                    detail = "keyData 仅与 ASCII lockId 做循环 XOR，内层 lockData 以 MD5(\"QMRZ\"+lockId) 为 SM4-ECB 密钥解密；同时 0x3091 握手使用明文 lockId ASCII 字节加密 CommKey/SignKey。",
                ),
            )

            DecodedCredential(
                protocol = LockProtocol.QMLOCKER,
                valid = lockId.isNotEmpty(),
                summary = "QMLocker 凭证解析成功 · lockId=$lockId",
                extractedAesKeyHex = seedHex,
                fields = fields,
                findings = findings,
            )
        }.getOrElse { err ->
            DecodedCredential(
                protocol = LockProtocol.QMLOCKER,
                valid = false,
                summary = "QMLocker JSON 凭证解析失败",
                error = err.message,
            )
        }
    }

    fun decodeTtlockFeatureBits(featureValue: String?): List<String> {
        if (featureValue.isNullOrBlank()) return emptyList()
        val bigInt = runCatching {
            if (featureValue.all { it.isDigit() } && featureValue.length <= 12) {
                BigInteger(featureValue, 10)
            } else {
                BigInteger(featureValue.trim(), 16)
            }
        }.getOrNull() ?: return emptyList()

        val out = mutableListOf<String>()
        for ((bit, label) in TTLOCK_FEATURE_BITS) {
            if (bigInt.testBit(bit)) out.add(label)
        }
        return out
    }

    fun auditSecurity(
        devices: List<DiscoveredLockDevice>,
        frames: List<DecodedLockFrame>,
        credential: DecodedCredential? = null,
    ): List<SecurityFinding> {
        val findings = mutableListOf<SecurityFinding>()
        credential?.findings?.let { findings.addAll(it) }

        val settingLocks = devices.filter { it.isSettingMode == true }
        if (settingLocks.isNotEmpty()) {
            findings.add(
                SecurityFinding(
                    severity = FindingSeverity.HIGH,
                    title = "发现 ${settingLocks.size} 台门锁处于可初始化设置模式",
                    detail = settingLocks.joinToString { "${it.name} (${it.parsedMac ?: it.address})" } +
                        " 广播 isSettingMode=true，未绑定管理员前存在被邻近设备抢先初始化风险。",
                ),
            )
        }

        val lowBatteryLocks = devices.filter { (it.batteryPct ?: 100) in 1..20 }
        if (lowBatteryLocks.isNotEmpty()) {
            findings.add(
                SecurityFinding(
                    severity = FindingSeverity.WARN,
                    title = "发现低电量门锁 (<=20%)",
                    detail = lowBatteryLocks.joinToString { "${it.name}: ${it.batteryPct}%" },
                ),
            )
        }

        if (devices.any { it.protocol == LockProtocol.TTLOCK && it.parsedMac != null }) {
            findings.add(
                SecurityFinding(
                    severity = FindingSeverity.INFO,
                    title = "广播明文暴露门锁状态与真实 MAC",
                    detail = "TTLock V3 广播帧明文携带 6B 真实 MAC、电量百分比及门锁开闭/触摸状态位，可供邻近被动探测识别设备指纹。",
                ),
            )
        }

        val badCrc = frames.count { it.checksumValid == false }
        if (badCrc > 0) {
            findings.add(
                SecurityFinding(
                    severity = FindingSeverity.WARN,
                    title = "检测到 $badCrc 条校验失败或不完整通信帧",
                    detail = "可能由 BLE 分包丢帧、MTU 截断或非门锁自定义通道数据导致。",
                ),
            )
        }

        val hasTtUnlock = frames.any { it.protocol == LockProtocol.TTLOCK && it.commandCode == "0x47" }
        val hasChallenge = frames.any { it.protocol == LockProtocol.TTLOCK && it.commandCode in setOf("0x41", "0x55") }
        if (hasTtUnlock && hasChallenge) {
            findings.add(
                SecurityFinding(
                    severity = FindingSeverity.INFO,
                    title = "已观测到 TTLock 完整挑战-应答开锁流",
                    detail = "包含身份校验获取门锁 4B 随机数 (0x41/0x55) 及随后的加密开锁命令 (0x47)，具备基于随机数与时间戳的防重放保护。",
                ),
            )
        }

        if (frames.any { it.protocol == LockProtocol.QMLOCKER && it.commandCode == "3091" }) {
            findings.add(
                SecurityFinding(
                    severity = FindingSeverity.WARN,
                    title = "捕获到 QMLocker 0x3091 密钥协商帧",
                    detail = "0x3091 使用 SM4-ECB (密钥为 ASCII lockId) 传输 CommKey/SignKey，且 ECB 模式不具备语义安全（相同明文块密文一致）。",
                ),
            )
        }

        return findings.distinctBy { it.title }
    }

    fun formatUtc(ms: Long): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        fmt.timeZone = TimeZone.getDefault()
        return fmt.format(Date(ms))
    }
}
