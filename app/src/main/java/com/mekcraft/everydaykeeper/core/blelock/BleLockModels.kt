package com.mekcraft.everydaykeeper.core.blelock

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class LockProtocol(
    val displayName: String,
    val brandCodes: String,
    val primaryServiceShort: String,
) {
    TTLOCK("TTLock (KJX/YD)", "10004 / 10001", "1910"),
    ZFLK("ZFLK 智房锁", "10006", "AFF0"),
    QMLOCKER("QMLocker 启明锁 (SM4)", "Legacy", "FFF0"),
    UNKNOWN("未知蓝牙门锁/设备", "-", "-"),
}

@Serializable
enum class FrameDirection(val label: String) {
    APP_TO_LOCK("App -> 门锁 (Write)"),
    LOCK_TO_APP("门锁 -> App (Notify)"),
    UNKNOWN("未知方向"),
}

@Serializable
enum class FindingSeverity(val label: String) {
    INFO("信息"),
    WARN("注意"),
    HIGH("风险"),
}

@Serializable
data class SecurityFinding(
    val severity: FindingSeverity,
    val title: String,
    val detail: String,
)

@Serializable
data class DiscoveredLockDevice(
    val address: String,
    val name: String,
    val rssi: Int,
    val protocol: LockProtocol,
    val serviceUuids: List<String> = emptyList(),
    val manufacturerDataHex: Map<String, String> = emptyMap(),
    val parsedMac: String? = null,
    val batteryPct: Int? = null,
    val protocolVersionLabel: String? = null,
    val isSettingMode: Boolean? = null,
    val isOpenStatus: Boolean? = null,
    val isTouchMode: Boolean? = null,
    val isActivated: Boolean? = null,
    val isGateway: Boolean = false,
    val gatewayModel: String? = null,
    val connectable: Boolean = true,
    val packetCount: Int = 1,
    val firstSeenMs: Long = 0L,
    val lastSeenMs: Long = 0L,
    val notes: List<String> = emptyList(),
)

@Serializable
data class GattCharacteristicSnapshot(
    val uuid: String,
    val properties: List<String>,
    val roleHint: String? = null,
    val sampleReadValue: String? = null,
)

@Serializable
data class GattServiceSnapshot(
    val uuid: String,
    val isPrimary: Boolean,
    val protocolHint: String? = null,
    val characteristics: List<GattCharacteristicSnapshot> = emptyList(),
)

@Serializable
data class GattInspectionResult(
    val address: String,
    val deviceName: String,
    val detectedProtocol: LockProtocol,
    val connectRttMs: Long,
    val discoveryRttMs: Long,
    val services: List<GattServiceSnapshot> = emptyList(),
    val deviceInfo: Map<String, String> = emptyMap(),
    val batteryLevel: Int? = null,
    val complianceNotes: List<String> = emptyList(),
    val error: String? = null,
    val inspectedAtMs: Long = 0L,
)

@Serializable
data class DecodedLockFrame(
    val index: Int = 0,
    val timestampMs: Long? = null,
    val direction: FrameDirection = FrameDirection.UNKNOWN,
    val protocol: LockProtocol = LockProtocol.UNKNOWN,
    val attHandle: String? = null,
    val attUuid: String? = null,
    val rawHex: String,
    val byteLength: Int,
    val commandCode: String,
    val commandName: String,
    val checksumValid: Boolean? = null,
    val checksumDetail: String? = null,
    val encrypted: Boolean = false,
    val decryptedHex: String? = null,
    val statusText: String? = null,
    val fields: Map<String, String> = emptyMap(),
    val notes: List<String> = emptyList(),
)

@Serializable
data class DecodedCredential(
    val protocol: LockProtocol,
    val valid: Boolean,
    val summary: String,
    val lockMac: String? = null,
    val extractedAesKeyHex: String? = null,
    val extractedLockKey: String? = null,
    val validFromMs: Long? = null,
    val validUntilMs: Long? = null,
    val capabilities: List<String> = emptyList(),
    val fields: Map<String, String> = emptyMap(),
    val findings: List<SecurityFinding> = emptyList(),
    val error: String? = null,
)

@Serializable
data class BtsnoopAnalysisResult(
    val sourceName: String,
    val totalRecords: Int,
    val aclPackets: Int,
    val attEvents: Int,
    val reassembledFrames: Int,
    val detectedProtocols: List<LockProtocol>,
    val discoveredHandles: Map<String, String>,
    val frames: List<DecodedLockFrame>,
    val durationMs: Long = 0L,
    val checksumPassCount: Int = 0,
    val checksumFailCount: Int = 0,
    val findings: List<SecurityFinding> = emptyList(),
    val warnings: List<String> = emptyList(),
)

@Serializable
data class BleLockReport(
    val id: String,
    val title: String,
    @SerialName("created_at") val createdAtMs: Long,
    @SerialName("device_id") val deviceId: String,
    @SerialName("source_type") val sourceType: String, // live_scan | gatt_probe | btsnoop | manual_decode
    val protocols: List<String>,
    @SerialName("device_count") val deviceCount: Int,
    @SerialName("frame_count") val frameCount: Int,
    @SerialName("finding_count") val findingCount: Int,
    val summary: String,
    val markdown: String,
    val synced: Boolean = false,
)
