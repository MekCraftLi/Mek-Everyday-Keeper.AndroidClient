package com.mekcraft.everydaykeeper.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.BluetoothSearching
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mekcraft.everydaykeeper.collector.BleLockScanState
import com.mekcraft.everydaykeeper.collector.LockUnlockResult
import com.mekcraft.everydaykeeper.core.blelock.BleLockCrypto
import com.mekcraft.everydaykeeper.core.blelock.BleLockProtocolAnalyzer
import com.mekcraft.everydaykeeper.core.blelock.BleLockReport
import com.mekcraft.everydaykeeper.core.blelock.BtsnoopAnalysisResult
import com.mekcraft.everydaykeeper.core.blelock.DecodedCredential
import com.mekcraft.everydaykeeper.core.blelock.DecodedLockFrame
import com.mekcraft.everydaykeeper.core.blelock.DiscoveredLockDevice
import com.mekcraft.everydaykeeper.core.blelock.FindingSeverity
import com.mekcraft.everydaykeeper.core.blelock.FrameDirection
import com.mekcraft.everydaykeeper.core.blelock.GattInspectionResult
import com.mekcraft.everydaykeeper.core.blelock.LockProtocol
import com.mekcraft.everydaykeeper.core.blelock.SecurityFinding
import com.mekcraft.everydaykeeper.data.local.SavedLockKey
import com.mekcraft.everydaykeeper.data.local.UnlockLogEntry
import com.mekcraft.everydaykeeper.ui.components.PaperSurface
import com.mekcraft.everydaykeeper.ui.components.SectionHeading
import com.mekcraft.everydaykeeper.ui.theme.KeeperColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LockAnalysisScreen(
    blePermGranted: Boolean,
    bluetoothEnabled: Boolean,
    shizukuReady: Boolean,
    scanState: BleLockScanState,
    savedKeys: List<SavedLockKey>,
    unlockLogs: List<UnlockLogEntry>,
    unlockingKeyId: String?,
    lastUnlockResult: LockUnlockResult?,
    inspectingAddress: String?,
    gattResult: GattInspectionResult?,
    btsnoopResult: BtsnoopAnalysisResult?,
    shizukuDiagText: String?,
    busyMessage: String?,
    savedReports: List<BleLockReport>,
    onRequestBlePerm: () -> Unit,
    onToggleScan: () -> Unit,
    onSaveLockKey: (label: String, macOverride: String, rawLockData: String) -> String?,
    onDeleteLockKey: (SavedLockKey) -> Unit,
    onUnlockSavedKey: (SavedLockKey, discoveredAddress: String?) -> Unit,
    onInspectGatt: (DiscoveredLockDevice) -> Unit,
    onSaveScanReport: (List<DiscoveredLockDevice>, GattInspectionResult?) -> Unit,
    onPickBtsnoopFile: (aesKeyHex: String?, sm4KeyHex: String?) -> Unit,
    onPullShizukuBtDiag: (aesKeyHex: String?, sm4KeyHex: String?) -> Unit,
    onSaveBtsnoopReport: (BtsnoopAnalysisResult) -> Unit,
    onSaveManualReport: (DecodedCredential?, List<DecodedLockFrame>) -> Unit,
    onCopyReport: (BleLockReport) -> Unit,
    onShareReport: (BleLockReport) -> Unit,
    onDeleteReport: (BleLockReport) -> Unit,
) {
    // Top-level triage: 0 = Everyday Unlock & Logs, 1 = Protocol Diagnostics & Reports
    var primaryMode by remember { mutableIntStateOf(0) }
    var diagTab by remember { mutableIntStateOf(0) }
    var locksOnlyFilter by remember { mutableStateOf(true) }

    var credentialInput by remember { mutableStateOf("") }
    var decodedCredential by remember { mutableStateOf<DecodedCredential?>(null) }
    var keyOverrideHex by remember { mutableStateOf("") }
    var rawHexInput by remember { mutableStateOf("") }
    var frameDirection by remember { mutableStateOf(FrameDirection.APP_TO_LOCK) }
    var decodedFrames by remember { mutableStateOf<List<DecodedLockFrame>>(emptyList()) }
    var expandedReportId by remember { mutableStateOf<String?>(null) }

    val effectiveAesKeyHex = keyOverrideHex.trim().ifBlank { decodedCredential?.extractedAesKeyHex.orEmpty() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        // Editorial Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "门锁",
                    style = MaterialTheme.typography.headlineSmall,
                    color = KeeperColors.TextPrimary,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    !bluetoothEnabled -> KeeperColors.Amber
                                    scanState.scanning -> KeeperColors.Primary
                                    else -> KeeperColors.TextMuted
                                },
                            ),
                    )
                    Text(
                        text = when {
                            !blePermGranted -> "尚未授予蓝牙权限"
                            !bluetoothEnabled -> "系统蓝牙已关闭"
                            scanState.scanning -> "自动探测周边门锁中 · ${scanState.devices.count { it.protocol != LockProtocol.UNKNOWN }} 台就近"
                            else -> "蓝牙就绪 · 本地钥匙 ${savedKeys.size} 把"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = KeeperColors.TextSecondary,
                    )
                }
            }
        }

        // Clean 2-Mode Recessed Rail (Everyday Unlock vs Protocol Diagnostics)
        SegmentedRail(
            options = listOf("一键开锁", "通信分析 (${savedReports.size})"),
            selectedIndex = primaryMode,
            onSelect = { primaryMode = it },
        )

        if (!blePermGranted) {
            PaperSurface {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("需要蓝牙权限", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "用于自动探测附近门锁、蓝牙一键开锁与只读 GATT 诊断。",
                            style = MaterialTheme.typography.labelSmall,
                            color = KeeperColors.TextSecondary,
                        )
                    }
                    Button(
                        onClick = onRequestBlePerm,
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text("授权")
                    }
                }
            }
        }

        if (!busyMessage.isNullOrBlank()) {
            PaperSurface {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(KeeperColors.Primary),
                    )
                    Text(
                        text = busyMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = KeeperColors.TextPrimary,
                    )
                }
            }
        }

        if (primaryMode == 0) {
            EverydayUnlockView(
                blePermGranted = blePermGranted,
                scanState = scanState,
                savedKeys = savedKeys,
                unlockLogs = unlockLogs,
                unlockingKeyId = unlockingKeyId,
                lastUnlockResult = lastUnlockResult,
                onRequestBlePerm = onRequestBlePerm,
                onSaveLockKey = onSaveLockKey,
                onDeleteLockKey = onDeleteLockKey,
                onUnlockSavedKey = onUnlockSavedKey,
                onJumpReports = {
                    primaryMode = 1
                    diagTab = 3
                },
            )
        } else {
            SegmentedRail(
                options = listOf("扫描探测", "抓包解码", "协议基线", "报告 (${savedReports.size})"),
                selectedIndex = diagTab,
                onSelect = { diagTab = it },
                compact = true,
            )

            when (diagTab) {
                0 -> BleScanDiagView(
                    blePermGranted = blePermGranted,
                    bluetoothEnabled = bluetoothEnabled,
                    scanState = scanState,
                    locksOnlyFilter = locksOnlyFilter,
                    inspectingAddress = inspectingAddress,
                    gattResult = gattResult,
                    onRequestBlePerm = onRequestBlePerm,
                    onToggleScan = onToggleScan,
                    onToggleLocksOnly = { locksOnlyFilter = !locksOnlyFilter },
                    onInspectGatt = onInspectGatt,
                    onSaveScanReport = {
                        val targets = if (locksOnlyFilter) {
                            scanState.devices.filter { it.protocol != LockProtocol.UNKNOWN }
                        } else {
                            scanState.devices
                        }
                        onSaveScanReport(targets, gattResult)
                        diagTab = 3
                    },
                )

                1 -> CaptureAndDecodeView(
                    shizukuReady = shizukuReady,
                    btsnoopResult = btsnoopResult,
                    shizukuDiagText = shizukuDiagText,
                    credentialInput = credentialInput,
                    decodedCredential = decodedCredential,
                    keyOverrideHex = keyOverrideHex,
                    effectiveAesKeyHex = effectiveAesKeyHex,
                    rawHexInput = rawHexInput,
                    frameDirection = frameDirection,
                    decodedFrames = decodedFrames,
                    onCredentialInputChange = { credentialInput = it },
                    onKeyOverrideChange = { keyOverrideHex = it },
                    onRawHexInputChange = { rawHexInput = it },
                    onFrameDirectionChange = { frameDirection = it },
                    onPickBtsnoop = { onPickBtsnoopFile(effectiveAesKeyHex.ifBlank { null }, effectiveAesKeyHex.ifBlank { null }) },
                    onPullShizuku = { onPullShizukuBtDiag(effectiveAesKeyHex.ifBlank { null }, effectiveAesKeyHex.ifBlank { null }) },
                    onSaveBtsnoopReport = { res ->
                        onSaveBtsnoopReport(res)
                        diagTab = 3
                    },
                    onDecodeCredential = {
                        val res = BleLockProtocolAnalyzer.decodeCredential(credentialInput)
                        decodedCredential = res
                        if (!res.extractedAesKeyHex.isNullOrBlank() && keyOverrideHex.isBlank()) {
                            keyOverrideHex = res.extractedAesKeyHex
                        }
                    },
                    onLoadSample = {
                        val sampleMac = "AA:BB:CC:DD:EE:FF"
                        val sampleAes = "11,22,33,44,55,66,77,88,99,AA,BB,CC,DD,EE,FF,00"
                        val encLockKey = BleLockCrypto.encodeTtlockCrcField("1234567890", salt = 37)
                        val now = System.currentTimeMillis()
                        val sampleJson = """{"lockMac":"$sampleMac","aesKeyStr":"$sampleAes","lockKey":"$encLockKey","lockVersion":{"protocolType":5,"protocolVersion":3,"scene":2,"groupId":1,"orgId":1},"startDate":${now - 3600_000L},"endDate":${now + 86400_000L},"featureValue":"1000401F","electricQuantity":88,"modelNum":"KJX-V3"}"""
                        credentialInput = BleLockCrypto.encryptBySciener(sampleJson, sampleMac)
                        val parsed = BleLockProtocolAnalyzer.decodeCredential(credentialInput, now)
                        decodedCredential = parsed
                        keyOverrideHex = parsed.extractedAesKeyHex.orEmpty()

                        val aesBytes = BleLockCrypto.parseAesKeyString(sampleAes)!!
                        val plainUnlock = byteArrayOf(
                            0x49, 0x96.toByte(), 0x02, 0xD3.toByte(),
                            0x69, 0x3B, 0xA0.toByte(), 0x10,
                            26, 12, 12, 2, 10, 0,
                        )
                        val encZone = BleLockCrypto.aesCbcEncrypt(plainUnlock, aesBytes, aesBytes)
                        val body = byteArrayOf(
                            0x7F, 0x5A, 5, 3, 2, 0, 1, 0, 1, 0x47, 0xAA.toByte(), encZone.size.toByte(),
                        ) + encZone
                        val crc = BleLockCrypto.crc8Maxim(body).toByte()
                        val ttFrame = body + byteArrayOf(crc, 0x13, 0x10)
                        val zflkNotify = byteArrayOf(0xAA.toByte(), 0x55, 0x01, 0x01, 0x0B, 0x01, 0x03, 0x02, 0x00, 0x12, 0x34)
                        rawHexInput = BleLockCrypto.bytesToHex(ttFrame) + "\n" + BleLockCrypto.bytesToHex(zflkNotify)
                        decodedFrames = decodeMultilineHex(rawHexInput, frameDirection, keyOverrideHex)
                    },
                    onDecodeFrames = {
                        decodedFrames = decodeMultilineHex(rawHexInput, frameDirection, effectiveAesKeyHex)
                    },
                    onSaveManualReport = {
                        onSaveManualReport(decodedCredential, decodedFrames)
                        diagTab = 3
                    },
                )

                2 -> ProtocolBaselineView()

                3 -> ReportsHistoryView(
                    reports = savedReports,
                    expandedReportId = expandedReportId,
                    onToggleExpand = { id -> expandedReportId = if (expandedReportId == id) null else id },
                    onCopy = onCopyReport,
                    onShare = onShareReport,
                    onDelete = onDeleteReport,
                )
            }
        }
    }
}

@Composable
private fun EverydayUnlockView(
    blePermGranted: Boolean,
    scanState: BleLockScanState,
    savedKeys: List<SavedLockKey>,
    unlockLogs: List<UnlockLogEntry>,
    unlockingKeyId: String?,
    lastUnlockResult: LockUnlockResult?,
    onRequestBlePerm: () -> Unit,
    onSaveLockKey: (label: String, macOverride: String, rawLockData: String) -> String?,
    onDeleteLockKey: (SavedLockKey) -> Unit,
    onUnlockSavedKey: (SavedLockKey, discoveredAddress: String?) -> Unit,
    onJumpReports: () -> Unit,
) {
    var showAddKeyForm by remember { mutableStateOf(savedKeys.isEmpty()) }
    var newKeyLabel by remember { mutableStateOf("") }
    var newKeyMac by remember { mutableStateOf("") }
    var newKeyData by remember { mutableStateOf("") }
    var addKeyError by remember { mutableStateOf<String?>(null) }
    var showAllLogs by remember { mutableStateOf(false) }
    val logFmt = remember { SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()) }

    // Saved Keys Focal Sheet
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "我的钥匙",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = KeeperColors.TextSecondary,
            )
            Text(
                text = if (showAddKeyForm) "收起导入" else "+ 导入本地钥匙",
                style = MaterialTheme.typography.labelMedium,
                color = KeeperColors.Primary,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable {
                    showAddKeyForm = !showAddKeyForm
                    addKeyError = null
                },
            )
        }

        if (savedKeys.isNotEmpty()) {
            PaperSurface {
                Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                    savedKeys.forEachIndexed { idx, key ->
                        if (idx > 0) HorizontalDivider(thickness = 0.5.dp, color = KeeperColors.Border)
                        val nearby = scanState.devices.firstOrNull { d ->
                            d.address.equals(key.lockMac, ignoreCase = true) ||
                                (d.parsedMac != null && d.parsedMac.equals(key.lockMac, ignoreCase = true))
                        }
                        val isUnlocking = unlockingKeyId == key.id
                        val now = System.currentTimeMillis()
                        val expired = key.validUntilMs != null && key.validUntilMs > 0L && key.validUntilMs < now

                        Column(
                            modifier = Modifier.padding(vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top,
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        text = key.label,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = KeeperColors.TextPrimary,
                                    )
                                    Text(
                                        text = "${key.lockMac} · ${key.protocol.displayName}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = FontFamily.Monospace,
                                        color = KeeperColors.TextMuted,
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.padding(top = 2.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    when {
                                                        nearby != null -> KeeperColors.Primary
                                                        expired -> KeeperColors.Rose
                                                        else -> KeeperColors.TextMuted
                                                    },
                                                ),
                                        )
                                        Text(
                                            text = when {
                                                nearby != null -> "已检测到门锁 (${nearby.rssi} dBm" + (nearby.batteryPct?.let { " · 电量 $it%" } ?: "") + ")"
                                                expired -> "电子钥匙已过期"
                                                else -> "未在广播中发现 · 靠近后可直接蓝牙连接"
                                            },
                                            style = MaterialTheme.typography.labelMedium,
                                            color = when {
                                                nearby != null -> KeeperColors.Primary
                                                expired -> KeeperColors.Rose
                                                else -> KeeperColors.TextSecondary
                                            },
                                        )
                                    }
                                    key.validUntilMs?.takeIf { it > 0L }?.let { until ->
                                        Text(
                                            text = "有效至 ${BleLockProtocolAnalyzer.formatUtc(until)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = KeeperColors.TextMuted,
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { onDeleteLockKey(key) },
                                    enabled = unlockingKeyId == null,
                                ) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = "删除钥匙",
                                        tint = KeeperColors.TextMuted,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }

                            Button(
                                onClick = {
                                    if (blePermGranted) onUnlockSavedKey(key, nearby?.address)
                                    else onRequestBlePerm()
                                },
                                enabled = unlockingKeyId == null,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = KeeperColors.Primary,
                                    contentColor = Color.White,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp),
                            ) {
                                Icon(Icons.Rounded.LockOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (isUnlocking) "正在蓝牙开锁…" else "一键蓝牙开锁",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = Color.White,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Latest Unlock Outcome Strip
        if (lastUnlockResult != null) {
            PaperSurface {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = if (lastUnlockResult.success) "开锁成功" else "开锁未完成",
                            style = MaterialTheme.typography.titleSmall,
                            color = if (lastUnlockResult.success) KeeperColors.Primary else KeeperColors.Rose,
                        )
                        Text(
                            text = lastUnlockResult.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = KeeperColors.TextSecondary,
                        )
                    }
                    TextButton(onClick = onJumpReports) {
                        Text("查看报文")
                    }
                }
            }
        }

        // Expandable Local Key Import Form
        if (showAddKeyForm) {
            PaperSurface {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("导入本地 lockData", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "钥匙仅保存在本机私有存储，不会上传至服务端；支持 TTLock Base64 与 ZFLK Hex。",
                        style = MaterialTheme.typography.labelSmall,
                        color = KeeperColors.TextMuted,
                    )
                    OutlinedTextField(
                        value = newKeyLabel,
                        onValueChange = { newKeyLabel = it },
                        label = { Text("门锁备注名（如：家钥匙）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = newKeyData,
                        onValueChange = { newKeyData = it },
                        label = { Text("粘贴 lockData") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = newKeyMac,
                        onValueChange = { newKeyMac = it },
                        label = { Text("门锁 MAC（TTLock 自动解析，ZFLK 选填）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (!addKeyError.isNullOrBlank()) {
                        Text(addKeyError!!, style = MaterialTheme.typography.labelSmall, color = KeeperColors.Rose)
                    }
                    Button(
                        onClick = {
                            val err = onSaveLockKey(newKeyLabel, newKeyMac, newKeyData)
                            if (err == null) {
                                newKeyLabel = ""
                                newKeyMac = ""
                                newKeyData = ""
                                addKeyError = null
                                showAddKeyForm = false
                            } else {
                                addKeyError = err
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("验证并保存到本地")
                    }
                }
            }
        }
    }

    // Automatic Unlock Timestamp Log
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "开锁时间记录",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = KeeperColors.TextSecondary,
            )
            if (unlockLogs.size > 4) {
                Text(
                    text = if (showAllLogs) "收起" else "查看全部 ${unlockLogs.size} 条",
                    style = MaterialTheme.typography.labelSmall,
                    color = KeeperColors.Primary,
                    modifier = Modifier.clickable { showAllLogs = !showAllLogs },
                )
            }
        }

        PaperSurface {
            Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)) {
                if (unlockLogs.isEmpty()) {
                    Text(
                        text = "暂无开锁记录。每次点击「一键蓝牙开锁」会自动记录时间、耗时与电量并同步至服务端。",
                        style = MaterialTheme.typography.bodySmall,
                        color = KeeperColors.TextMuted,
                        modifier = Modifier.padding(vertical = 10.dp),
                    )
                } else {
                    val items = if (showAllLogs) unlockLogs.take(30) else unlockLogs.take(4)
                    items.forEachIndexed { idx, log ->
                        if (idx > 0) HorizontalDivider(thickness = 0.5.dp, color = KeeperColors.BorderSubtle)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "${logFmt.format(Date(log.unlockedAtMs))}  ·  ${log.lockLabel}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = KeeperColors.TextPrimary,
                                )
                                Text(
                                    text = log.message,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = KeeperColors.TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = if (log.success) {
                                    "成功" + (log.batteryPct?.let { " · $it%" } ?: "")
                                } else {
                                    "失败"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (log.success) KeeperColors.Primary else KeeperColors.Rose,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BleScanDiagView(
    blePermGranted: Boolean,
    bluetoothEnabled: Boolean,
    scanState: BleLockScanState,
    locksOnlyFilter: Boolean,
    inspectingAddress: String?,
    gattResult: GattInspectionResult?,
    onRequestBlePerm: () -> Unit,
    onToggleScan: () -> Unit,
    onToggleLocksOnly: () -> Unit,
    onInspectGatt: (DiscoveredLockDevice) -> Unit,
    onSaveScanReport: () -> Unit,
) {
    PaperSurface {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("周边 BLE 门锁探测", style = MaterialTheme.typography.titleSmall)
                    Text(scanState.statusMessage, style = MaterialTheme.typography.labelSmall, color = KeeperColors.TextMuted)
                }
                Text("${scanState.totalPackets} 包", style = MaterialTheme.typography.labelMedium, color = KeeperColors.Cyan)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = if (blePermGranted) onToggleScan else onRequestBlePerm,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (scanState.scanning) KeeperColors.Rose else KeeperColors.Primary,
                    ),
                    modifier = Modifier.weight(1.2f),
                ) {
                    Icon(
                        imageVector = if (scanState.scanning) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.BluetoothSearching,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (scanState.scanning) "停止扫描" else "开始扫描")
                }
                OutlinedButton(
                    onClick = onToggleLocksOnly,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(if (locksOnlyFilter) "显示全部 BLE" else "仅看门锁", maxLines = 1)
                }
            }
            if (scanState.devices.isNotEmpty() || gattResult != null) {
                OutlinedButton(
                    onClick = onSaveScanReport,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("保存探测报告并同步服务端")
                }
            }
        }
    }

    if (gattResult != null) {
        GattInspectionSheet(gattResult)
    }

    val filtered = if (locksOnlyFilter) {
        scanState.devices.filter { it.protocol != LockProtocol.UNKNOWN }
    } else {
        scanState.devices
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeading(title = "发现设备", trailing = "${filtered.size} 台")
        PaperSurface {
            Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)) {
                if (filtered.isEmpty()) {
                    Text(
                        text = if (!bluetoothEnabled) "系统蓝牙未开启。" else "暂无匹配设备，请靠近门锁或点击「开始扫描」。",
                        style = MaterialTheme.typography.bodySmall,
                        color = KeeperColors.TextMuted,
                        modifier = Modifier.padding(vertical = 10.dp),
                    )
                } else {
                    filtered.forEachIndexed { idx, dev ->
                        if (idx > 0) HorizontalDivider(thickness = 0.5.dp, color = KeeperColors.BorderSubtle)
                        DiscoveredLockRow(
                            device = dev,
                            inspecting = inspectingAddress == dev.address,
                            onInspectGatt = { onInspectGatt(dev) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscoveredLockRow(
    device: DiscoveredLockDevice,
    inspecting: Boolean,
    onInspectGatt: () -> Unit,
) {
    var expanded by remember(device.address) { mutableStateOf(device.protocol != LockProtocol.UNKNOWN) }
    val accent = protocolAccent(device.protocol)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded }
            .padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = device.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${device.parsedMac ?: device.address} · ${device.protocol.displayName}",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = if (device.protocol != LockProtocol.UNKNOWN) accent else KeeperColors.TextMuted,
                )
            }
            Text(
                text = "${device.rssi} dBm" + (device.batteryPct?.let { " · $it%" } ?: ""),
                style = MaterialTheme.typography.labelMedium,
                color = KeeperColors.TextSecondary,
            )
        }

        if (expanded) {
            device.protocolVersionLabel?.let { KeyValRow("协议版本", it) }
            if (device.serviceUuids.isNotEmpty()) {
                KeyValRow("Service UUID", device.serviceUuids.joinToString(", ") { BleLockProtocolAnalyzer.normalizeShortUuid(it) })
            }
            device.manufacturerDataHex.forEach { (cid, hex) -> KeyValRow("厂商广播 $cid", hex, mono = true) }
            device.notes.forEach { n ->
                Text("• $n", style = MaterialTheme.typography.labelSmall, color = KeeperColors.TextSecondary)
            }
            if (device.connectable) {
                OutlinedButton(
                    onClick = onInspectGatt,
                    enabled = !inspecting,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (inspecting) "只读探测 GATT 中…" else "只读探测 GATT 拓扑")
                }
            }
        }
    }
}

@Composable
private fun GattInspectionSheet(res: GattInspectionResult) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeading(title = "只读 GATT 拓扑", trailing = "${res.connectRttMs}ms / ${res.discoveryRttMs}ms")
        PaperSurface {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                KeyValRow("目标设备", "${res.deviceName} (${res.address}) · ${res.detectedProtocol.displayName}")
                res.batteryLevel?.let { KeyValRow("标准电池 (0x180F)", "$it%") }
                res.deviceInfo.forEach { (k, v) -> KeyValRow("DeviceInfo.$k", v) }
                res.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = KeeperColors.Rose) }
                res.complianceNotes.forEach { note ->
                    Text("• $note", style = MaterialTheme.typography.labelSmall, color = KeeperColors.Primary)
                }
                if (res.services.isNotEmpty()) {
                    HorizontalDivider(thickness = 0.5.dp, color = KeeperColors.BorderSubtle, modifier = Modifier.padding(vertical = 4.dp))
                    res.services.forEach { svc ->
                        val shortSvc = BleLockProtocolAnalyzer.normalizeShortUuid(svc.uuid)
                        Text(
                            text = "Service $shortSvc" + (svc.protocolHint?.let { " · $it" } ?: ""),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = KeeperColors.TextPrimary,
                        )
                        svc.characteristics.forEach { ch ->
                            val shortCh = BleLockProtocolAnalyzer.normalizeShortUuid(ch.uuid)
                            val role = ch.roleHint?.let { " ($it)" } ?: ""
                            val sample = ch.sampleReadValue?.let { " = $it" } ?: ""
                            Text(
                                text = "  $shortCh$role [${ch.properties.joinToString("/")}] $sample",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = KeeperColors.TextSecondary,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CaptureAndDecodeView(
    shizukuReady: Boolean,
    btsnoopResult: BtsnoopAnalysisResult?,
    shizukuDiagText: String?,
    credentialInput: String,
    decodedCredential: DecodedCredential?,
    keyOverrideHex: String,
    effectiveAesKeyHex: String,
    rawHexInput: String,
    frameDirection: FrameDirection,
    decodedFrames: List<DecodedLockFrame>,
    onCredentialInputChange: (String) -> Unit,
    onKeyOverrideChange: (String) -> Unit,
    onRawHexInputChange: (String) -> Unit,
    onFrameDirectionChange: (FrameDirection) -> Unit,
    onPickBtsnoop: () -> Unit,
    onPullShizuku: () -> Unit,
    onSaveBtsnoopReport: (BtsnoopAnalysisResult) -> Unit,
    onDecodeCredential: () -> Unit,
    onLoadSample: () -> Unit,
    onDecodeFrames: () -> Unit,
    onSaveManualReport: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeading(title = "HCI Snoop 蓝牙抓包")
        PaperSurface {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "导入开发者选项生成的 btsnoop_hci.log / .cfa，或通过 Shizuku 拉取蓝牙诊断，自动重组解码 ATT 通信流。",
                    style = MaterialTheme.typography.bodySmall,
                    color = KeeperColors.TextSecondary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(onClick = onPickBtsnoop, shape = RoundedCornerShape(10.dp), modifier = Modifier.weight(1.1f)) {
                        Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("导入日志")
                    }
                    OutlinedButton(
                        onClick = onPullShizuku,
                        enabled = shizukuReady,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(if (shizukuReady) "Shizuku 诊断" else "Shizuku 未就绪")
                    }
                }
                if (!shizukuDiagText.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(KeeperColors.Canvas)
                            .padding(12.dp),
                    ) {
                        Text(shizukuDiagText, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                    }
                }
            }
        }
    }

    if (btsnoopResult != null) {
        PaperSurface {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(btsnoopResult.sourceName, style = MaterialTheme.typography.titleSmall)
                    Text("${btsnoopResult.reassembledFrames} 帧", style = MaterialTheme.typography.labelMedium, color = KeeperColors.Primary)
                }
                KeyValRow("HCI / ACL / ATT", "${btsnoopResult.totalRecords} / ${btsnoopResult.aclPackets} / ${btsnoopResult.attEvents}")
                KeyValRow("校验与跨度", "通过 ${btsnoopResult.checksumPassCount} · 失败 ${btsnoopResult.checksumFailCount} · ${btsnoopResult.durationMs} ms")
                btsnoopResult.findings.forEach { FindingLine(it) }
                Button(
                    onClick = { onSaveBtsnoopReport(btsnoopResult) },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("保存抓包分析报告")
                }
                if (btsnoopResult.frames.isNotEmpty()) {
                    HorizontalDivider(thickness = 0.5.dp, color = KeeperColors.BorderSubtle)
                    btsnoopResult.frames.take(12).forEachIndexed { idx, f ->
                        if (idx > 0) HorizontalDivider(thickness = 0.5.dp, color = KeeperColors.BorderSubtle)
                        DecodedFrameRow(f)
                    }
                }
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("凭证与 Hex 报文解码", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = KeeperColors.TextSecondary)
            Text(
                text = "载入样例",
                style = MaterialTheme.typography.labelMedium,
                color = KeeperColors.Primary,
                modifier = Modifier.clickable(onClick = onLoadSample),
            )
        }
        PaperSurface {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = credentialInput,
                    onValueChange = onCredentialInputChange,
                    label = { Text("lockData 凭证（TTLock Base64 / QMLocker JSON / ZFLK Hex）") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(onClick = onDecodeCredential, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Text("解密凭证并提取密钥")
                }
                if (decodedCredential != null) {
                    HorizontalDivider(thickness = 0.5.dp, color = KeeperColors.BorderSubtle)
                    Text(
                        decodedCredential.summary,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (decodedCredential.valid) KeeperColors.Primary else KeeperColors.Rose,
                    )
                    decodedCredential.error?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = KeeperColors.Rose) }
                    decodedCredential.fields.forEach { (k, v) -> KeyValRow(k, v, mono = true) }
                    if (decodedCredential.capabilities.isNotEmpty()) {
                        KeyValRow("硬件能力位", decodedCredential.capabilities.joinToString(" / "))
                    }
                    decodedCredential.findings.forEach { FindingLine(it) }
                }

                HorizontalDivider(thickness = 0.5.dp, color = KeeperColors.Border)

                OutlinedTextField(
                    value = keyOverrideHex,
                    onValueChange = onKeyOverrideChange,
                    label = { Text("16B AES/SM4 密钥（解析 lockData 后自动填入）") },
                    placeholder = { Text(effectiveAesKeyHex.ifBlank { "可选" }) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                SegmentedRail(
                    options = listOf("App -> 门锁", "门锁 -> App"),
                    selectedIndex = if (frameDirection == FrameDirection.APP_TO_LOCK) 0 else 1,
                    onSelect = { onFrameDirectionChange(if (it == 0) FrameDirection.APP_TO_LOCK else FrameDirection.LOCK_TO_APP) },
                    compact = true,
                )
                OutlinedTextField(
                    value = rawHexInput,
                    onValueChange = onRawHexInputChange,
                    label = { Text("原始 BLE 帧 Hex（支持多行）") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(onClick = onDecodeFrames, shape = RoundedCornerShape(10.dp), modifier = Modifier.weight(1f)) {
                        Text("解析报文")
                    }
                    OutlinedButton(
                        onClick = onSaveManualReport,
                        enabled = decodedFrames.isNotEmpty() || decodedCredential != null,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("保存报告")
                    }
                }
                if (decodedFrames.isNotEmpty()) {
                    HorizontalDivider(thickness = 0.5.dp, color = KeeperColors.BorderSubtle)
                    decodedFrames.forEachIndexed { idx, f ->
                        if (idx > 0) HorizontalDivider(thickness = 0.5.dp, color = KeeperColors.BorderSubtle)
                        DecodedFrameRow(f)
                    }
                }
            }
        }
    }
}

@Composable
private fun DecodedFrameRow(frame: DecodedLockFrame) {
    Column(modifier = Modifier.padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = "#${frame.index} · ${frame.commandCode} ${frame.commandName}",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = when (frame.checksumValid) {
                    true -> "CRC OK"
                    false -> "CRC FAIL"
                    null -> "${frame.byteLength}B"
                },
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = when (frame.checksumValid) {
                    true -> KeeperColors.Primary
                    false -> KeeperColors.Rose
                    null -> KeeperColors.TextMuted
                },
            )
        }
        Text("${frame.direction.label} · ${frame.protocol.displayName}", style = MaterialTheme.typography.labelSmall, color = KeeperColors.TextMuted)
        frame.statusText?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = KeeperColors.Primary) }
        frame.fields.forEach { (k, v) -> KeyValRow(k, v, mono = true) }
        frame.decryptedHex?.let { KeyValRow("明文 Hex", it, mono = true) }
        KeyValRow("原始 Hex", frame.rawHex, mono = true)
    }
}

@Composable
private fun ProtocolBaselineView() {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeading(title = "brandNo 路由与 UUID 基线")
        PaperSurface {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                KeyValRow("KJX 10004 / YD 10001", "TTLock (ttPlugin) · Service 1910 / Write FFF2 / Notify FFF4")
                HorizontalDivider(thickness = 0.5.dp, color = KeeperColors.BorderSubtle)
                KeyValRow("智房锁 10006", "ZFLK 自研 · Service AFF0 / Write AFF1 / Notify AFF2")
                HorizontalDivider(thickness = 0.5.dp, color = KeeperColors.BorderSubtle)
                KeyValRow("启明锁 Legacy", "QMLocker SM4 · Service FFF0 / Write FFF2 / Notify 任意")
                HorizontalDivider(thickness = 0.5.dp, color = KeeperColors.BorderSubtle)
                KeyValRow("第三方插件 10016 / 10039", "hxjPlugin / xzPlugin · 插件内部封装")
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeading(title = "源码交叉复核订正")
        PaperSurface {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FindingLine(
                    SecurityFinding(
                        FindingSeverity.WARN,
                        "TTLock 0x47 unlockKey 实为 lockKey + 门锁随机数 random",
                        "开锁前通过 0x41 / 0x55 取得门锁 4B 挑战随机数，再写入 0x47；serverTime 仅在 EKEY_EXPIRED 时用于 0x43 校时。",
                    ),
                )
                HorizontalDivider(thickness = 0.5.dp, color = KeeperColors.BorderSubtle)
                FindingLine(
                    SecurityFinding(
                        FindingSeverity.WARN,
                        "QMLocker SM4 使用 Zero-Padding 而非 PKCS#7",
                        "hw__sm4.js 填充全 0x00 字节（整除 16 时补 16 字节 0x00），解密端按帧头 plainLen 截断。",
                    ),
                )
                HorizontalDivider(thickness = 0.5.dp, color = KeeperColors.BorderSubtle)
                FindingLine(
                    SecurityFinding(
                        FindingSeverity.INFO,
                        "TTLock 回包按 7F5A + 长度 + CRC8 判帧",
                        "ttPlugin 不强校验回包末尾两字节为 13 10，兼容 0D 0A 等固件帧尾。",
                    ),
                )
            }
        }
    }
}

@Composable
private fun ReportsHistoryView(
    reports: List<BleLockReport>,
    expandedReportId: String?,
    onToggleExpand: (String) -> Unit,
    onCopy: (BleLockReport) -> Unit,
    onShare: (BleLockReport) -> Unit,
    onDelete: (BleLockReport) -> Unit,
) {
    val fmt = remember { SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()) }
    PaperSurface {
        Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)) {
            if (reports.isEmpty()) {
                Text(
                    "暂无分析报告。开锁、扫描探测或解析抓包后会自动生成并同步至服务端。",
                    style = MaterialTheme.typography.bodySmall,
                    color = KeeperColors.TextMuted,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            } else {
                reports.forEachIndexed { idx, report ->
                    if (idx > 0) HorizontalDivider(thickness = 0.5.dp, color = KeeperColors.BorderSubtle)
                    val expanded = expandedReportId == report.id
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggleExpand(report.id) },
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top,
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(report.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(
                                    "${fmt.format(Date(report.createdAtMs))} · ${report.summary}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = KeeperColors.TextMuted,
                                )
                            }
                            Text(
                                text = if (report.synced) "已同步" else "待同步",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (report.synced) KeeperColors.Primary else KeeperColors.Amber,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (expanded) "收起全文" else "展开 Markdown 报告",
                                style = MaterialTheme.typography.labelMedium,
                                color = KeeperColors.Primary,
                                modifier = Modifier.clickable { onToggleExpand(report.id) },
                            )
                            Row {
                                IconButton(onClick = { onCopy(report) }, modifier = Modifier.size(34.dp)) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = "复制", tint = KeeperColors.TextSecondary, modifier = Modifier.size(16.dp))
                                }
                                IconButton(onClick = { onShare(report) }, modifier = Modifier.size(34.dp)) {
                                    Icon(Icons.Rounded.Share, contentDescription = "分享", tint = KeeperColors.TextSecondary, modifier = Modifier.size(16.dp))
                                }
                                IconButton(onClick = { onDelete(report) }, modifier = Modifier.size(34.dp)) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除", tint = KeeperColors.Rose, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                        if (expanded) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(KeeperColors.Canvas)
                                    .padding(12.dp),
                            ) {
                                Text(
                                    text = report.markdown,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = KeeperColors.TextPrimary,
                                    lineHeight = 16.sp,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SegmentedRail(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    compact: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(KeeperColors.SurfaceElevated)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEachIndexed { idx, label ->
            val selected = idx == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (selected) KeeperColors.Surface else Color.Transparent)
                    .clickable { onSelect(idx) }
                    .padding(vertical = if (compact) 6.dp else 9.dp, horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelLarge,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) KeeperColors.TextPrimary else KeeperColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun FindingLine(finding: SecurityFinding) {
    val accent = when (finding.severity) {
        FindingSeverity.HIGH -> KeeperColors.Rose
        FindingSeverity.WARN -> KeeperColors.Amber
        FindingSeverity.INFO -> KeeperColors.Cyan
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = "${finding.severity.label} · ${finding.title}",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = accent,
        )
        Text(finding.detail, style = MaterialTheme.typography.labelSmall, color = KeeperColors.TextSecondary)
    }
}

@Composable
private fun KeyValRow(label: String, value: String, mono: Boolean = false) {
    Column(modifier = Modifier.padding(vertical = 2.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = KeeperColors.TextMuted)
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
            color = KeeperColors.TextPrimary,
        )
    }
}

private fun decodeMultilineHex(
    rawInput: String,
    direction: FrameDirection,
    keyHex: String,
): List<DecodedLockFrame> {
    val keyBytes = BleLockCrypto.parseAesKeyString(keyHex)
    val lines = rawInput.lines().map { it.trim() }.filter { it.isNotEmpty() }
    val out = mutableListOf<DecodedLockFrame>()
    lines.forEachIndexed { idx, line ->
        val clean = BleLockCrypto.cleanHex(line)
        if (clean.length >= 2 && clean.length % 2 == 0) {
            val bytes = BleLockCrypto.hexToBytes(clean)
            val inferredDir = if (bytes.size >= 8 && (bytes[4].toInt() and 0xFF) == 0x0B && bytes[0] != 0x7F.toByte()) {
                FrameDirection.LOCK_TO_APP
            } else {
                direction
            }
            out.add(
                BleLockProtocolAnalyzer.decodeFrame(
                    rawBytes = bytes,
                    direction = inferredDir,
                    aesKeyBytes = keyBytes,
                    sm4KeyBytes = keyBytes,
                    index = idx + 1,
                ),
            )
        }
    }
    return out
}

private fun protocolAccent(protocol: LockProtocol): Color = when (protocol) {
    LockProtocol.TTLOCK -> KeeperColors.Primary
    LockProtocol.ZFLK -> KeeperColors.Cyan
    LockProtocol.QMLOCKER -> KeeperColors.Amber
    LockProtocol.UNKNOWN -> KeeperColors.TextMuted
}
