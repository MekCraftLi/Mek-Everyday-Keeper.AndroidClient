package com.mekcraft.everydaykeeper.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.vector.ImageVector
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
    var subTab by remember { mutableIntStateOf(0) }
    var locksOnlyFilter by remember { mutableStateOf(false) }

    // Manual credential & frame decoder states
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
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "门锁蓝牙通信分析",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = KeeperColors.TextPrimary,
                )
                Text(
                    text = "基于 ble_lock 逆向基线 · TTLock / ZFLK / QMLocker",
                    style = MaterialTheme.typography.labelSmall,
                    color = KeeperColors.TextMuted,
                )
            }
            StatusPill(
                text = if (scanState.scanning) "扫描中" else if (bluetoothEnabled) "蓝牙就绪" else "蓝牙关闭",
                color = when {
                    scanState.scanning -> KeeperColors.Cyan
                    bluetoothEnabled -> KeeperColors.Emerald
                    else -> KeeperColors.Amber
                },
            )
        }

        // Sub-navigation chips
        val subTabs = listOf(
            "扫描探测" to Icons.Rounded.Radar,
            "抓包解析" to Icons.Rounded.Terminal,
            "协议基线" to Icons.Rounded.Security,
            "报告 (${savedReports.size})" to Icons.Rounded.Description,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            subTabs.forEachIndexed { idx, (label, icon) ->
                FilterChip(
                    selected = subTab == idx,
                    onClick = { subTab = idx },
                    label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                    leadingIcon = {
                        Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = KeeperColors.Indigo.copy(alpha = 0.22f),
                        selectedLabelColor = KeeperColors.TextPrimary,
                        selectedLeadingIconColor = KeeperColors.Indigo,
                        containerColor = KeeperColors.Surface,
                        labelColor = KeeperColors.TextSecondary,
                        iconColor = KeeperColors.TextMuted,
                    ),
                )
            }
        }

        if (!busyMessage.isNullOrBlank()) {
            BannerCard(
                icon = Icons.Rounded.Memory,
                accent = KeeperColors.Cyan,
                title = "正在执行分析",
                subtitle = busyMessage,
            )
        }

        when (subTab) {
            0 -> ScanAndGattTab(
                blePermGranted = blePermGranted,
                bluetoothEnabled = bluetoothEnabled,
                scanState = scanState,
                savedKeys = savedKeys,
                unlockLogs = unlockLogs,
                unlockingKeyId = unlockingKeyId,
                lastUnlockResult = lastUnlockResult,
                locksOnlyFilter = locksOnlyFilter,
                inspectingAddress = inspectingAddress,
                gattResult = gattResult,
                onRequestBlePerm = onRequestBlePerm,
                onToggleScan = onToggleScan,
                onToggleLocksOnly = { locksOnlyFilter = !locksOnlyFilter },
                onSaveLockKey = onSaveLockKey,
                onDeleteLockKey = onDeleteLockKey,
                onUnlockSavedKey = onUnlockSavedKey,
                onInspectGatt = onInspectGatt,
                onSaveScanReport = {
                    val targets = if (locksOnlyFilter) {
                        scanState.devices.filter { it.protocol != LockProtocol.UNKNOWN }
                    } else {
                        scanState.devices
                    }
                    onSaveScanReport(targets, gattResult)
                    subTab = 3
                },
            )

            1 -> CaptureAndDecodeTab(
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
                    subTab = 3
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

                    // Build a real TTLock 0x47 unlock frame encrypted with sampleAes + a ZFLK success notify frame
                    val aesBytes = BleLockCrypto.parseAesKeyString(sampleAes)!!
                    val plainUnlock = byteArrayOf(
                        0x49, 0x96.toByte(), 0x02, 0xD3.toByte(), // unlockKey
                        0x69, 0x3B, 0xA0.toByte(), 0x10,          // unix sec
                        26, 12, 12, 2, 10, 0,                     // local time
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
                    subTab = 3
                },
            )

            2 -> ProtocolBaselineTab()

            3 -> ReportsHistoryTab(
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

@Composable
private fun ScanAndGattTab(
    blePermGranted: Boolean,
    bluetoothEnabled: Boolean,
    scanState: BleLockScanState,
    savedKeys: List<SavedLockKey>,
    unlockLogs: List<UnlockLogEntry>,
    unlockingKeyId: String?,
    lastUnlockResult: LockUnlockResult?,
    locksOnlyFilter: Boolean,
    inspectingAddress: String?,
    gattResult: GattInspectionResult?,
    onRequestBlePerm: () -> Unit,
    onToggleScan: () -> Unit,
    onToggleLocksOnly: () -> Unit,
    onSaveLockKey: (label: String, macOverride: String, rawLockData: String) -> String?,
    onDeleteLockKey: (SavedLockKey) -> Unit,
    onUnlockSavedKey: (SavedLockKey, discoveredAddress: String?) -> Unit,
    onInspectGatt: (DiscoveredLockDevice) -> Unit,
    onSaveScanReport: () -> Unit,
) {
    var showAddKeyForm by remember { mutableStateOf(false) }
    var newKeyLabel by remember { mutableStateOf("") }
    var newKeyMac by remember { mutableStateOf("") }
    var newKeyData by remember { mutableStateOf("") }
    var addKeyError by remember { mutableStateOf<String?>(null) }
    var showAllLogs by remember { mutableStateOf(false) }
    val logFmt = remember { SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()) }

    if (!blePermGranted) {
        BannerCard(
            icon = Icons.Rounded.Bluetooth,
            accent = KeeperColors.Amber,
            title = "需要蓝牙扫描与连接权限",
            subtitle = "授权 BLUETOOTH_SCAN / BLUETOOTH_CONNECT 后即可自动探测附近门锁、一键蓝牙开锁与只读 GATT 探测。",
            actionLabel = "立即授权",
            onAction = onRequestBlePerm,
        )
    }

    // Hero Card: Saved Local Keys + Auto-Detect + One-Tap Unlock
    SectionCard(borderColor = KeeperColors.Emerald.copy(alpha = 0.45f)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.LockOpen, contentDescription = null, tint = KeeperColors.Emerald, modifier = Modifier.size(18.dp))
                Text("我的门锁 · 本地一键开锁", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }
            OutlinedButton(onClick = {
                showAddKeyForm = !showAddKeyForm
                addKeyError = null
            }) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (showAddKeyForm) "收起" else "导入钥匙", style = MaterialTheme.typography.labelSmall)
            }
        }

        if (showAddKeyForm) {
            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = KeeperColors.Border)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = newKeyLabel,
                onValueChange = { newKeyLabel = it },
                label = { Text("门锁备注名（选填，如：主卧门锁）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = newKeyData,
                onValueChange = { newKeyData = it },
                label = { Text("粘贴本地 lockData（TTLock Base64 或 ZFLK Hex）") },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = newKeyMac,
                onValueChange = { newKeyMac = it },
                label = { Text("门锁 MAC（TTLock 自动识别，ZFLK 必填）") },
                placeholder = { Text("如 50:06:E7:52:D2:44") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (!addKeyError.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(addKeyError!!, style = MaterialTheme.typography.labelSmall, color = KeeperColors.Rose)
            }
            Spacer(Modifier.height(8.dp))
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
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("验证并保存到手机本地（不上传密钥）")
            }
        }

        if (savedKeys.isEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = "尚未导入本地门锁钥匙。点击右上角「导入钥匙」粘贴有效 lockData，即可离线自动探测附近门锁并一键蓝牙开锁。",
                style = MaterialTheme.typography.labelSmall,
                color = KeeperColors.TextMuted,
            )
        } else {
            Spacer(Modifier.height(10.dp))
            savedKeys.forEach { key ->
                val nearby = scanState.devices.firstOrNull { d ->
                    d.address.equals(key.lockMac, ignoreCase = true) ||
                        (d.parsedMac != null && d.parsedMac.equals(key.lockMac, ignoreCase = true))
                }
                val isUnlocking = unlockingKeyId == key.id
                val now = System.currentTimeMillis()
                val expired = key.validUntilMs != null && key.validUntilMs > 0L && key.validUntilMs < now

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(KeeperColors.Canvas)
                        .border(
                            width = 1.dp,
                            color = if (nearby != null) KeeperColors.Emerald.copy(alpha = 0.6f) else KeeperColors.Border,
                            shape = RoundedCornerShape(12.dp),
                        )
                        .padding(12.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(key.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = "${key.lockMac} · ${key.protocol.displayName}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = KeeperColors.TextMuted,
                                )
                            }
                            StatusPill(
                                text = when {
                                    nearby != null -> "已靠近 ${nearby.rssi} dBm" + (nearby.batteryPct?.let { " · $it%" } ?: "")
                                    expired -> "已过期"
                                    else -> "待靠近/可直连"
                                },
                                color = when {
                                    nearby != null -> KeeperColors.Emerald
                                    expired -> KeeperColors.Rose
                                    else -> KeeperColors.TextSecondary
                                },
                            )
                        }
                        key.validUntilMs?.takeIf { it > 0L }?.let { until ->
                            Text(
                                text = "钥匙有效期至：${BleLockProtocolAnalyzer.formatUtc(until)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (expired) KeeperColors.Rose else KeeperColors.TextSecondary,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = {
                                    if (blePermGranted) {
                                        onUnlockSavedKey(key, nearby?.address)
                                    } else {
                                        onRequestBlePerm()
                                    }
                                },
                                enabled = unlockingKeyId == null,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (nearby != null) KeeperColors.Emerald else KeeperColors.Indigo,
                                ),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.LockOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (isUnlocking) "正在蓝牙开锁…" else "一键开锁")
                            }
                            IconButton(
                                onClick = { onDeleteLockKey(key) },
                                enabled = unlockingKeyId == null,
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除本地钥匙", tint = KeeperColors.Rose, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }

        if (lastUnlockResult != null) {
            Spacer(Modifier.height(8.dp))
            BannerCard(
                icon = if (lastUnlockResult.success) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                accent = if (lastUnlockResult.success) KeeperColors.Emerald else KeeperColors.Rose,
                title = if (lastUnlockResult.success) "蓝牙开锁成功" else "蓝牙开锁未完成",
                subtitle = "${lastUnlockResult.message} · 已自动记录开锁时间并保存通信报告",
            )
        }
    }

    // Unlock Timestamp History Card
    if (unlockLogs.isNotEmpty()) {
        SectionCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.History, contentDescription = null, tint = KeeperColors.Cyan, modifier = Modifier.size(17.dp))
                    Text("自动开锁时间记录 (${unlockLogs.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                }
                if (unlockLogs.size > 3) {
                    Text(
                        text = if (showAllLogs) "收起" else "展开全部",
                        style = MaterialTheme.typography.labelSmall,
                        color = KeeperColors.Indigo,
                        modifier = Modifier.clickable { showAllLogs = !showAllLogs },
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            val visibleLogs = if (showAllLogs) unlockLogs.take(20) else unlockLogs.take(3)
            visibleLogs.forEachIndexed { idx, log ->
                if (idx > 0) HorizontalDivider(color = KeeperColors.Border, modifier = Modifier.padding(vertical = 4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${logFmt.format(Date(log.unlockedAtMs))} · ${log.lockLabel}",
                            style = MaterialTheme.typography.bodySmall,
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
                    StatusPill(
                        text = if (log.success) {
                            "成功" + (log.batteryPct?.let { " $it%" } ?: "")
                        } else {
                            "失败"
                        },
                        color = if (log.success) KeeperColors.Emerald else KeeperColors.Rose,
                    )
                }
            }
        }
    }

    // Scan Control Card
    SectionCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("附近门锁被动探测", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(scanState.statusMessage, style = MaterialTheme.typography.labelSmall, color = KeeperColors.TextSecondary)
            }
            Text(
                text = "${scanState.totalPackets} 包",
                style = MaterialTheme.typography.labelMedium,
                color = KeeperColors.Cyan,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = if (blePermGranted) onToggleScan else onRequestBlePerm,
                colors = if (scanState.scanning) {
                    ButtonDefaults.buttonColors(containerColor = KeeperColors.Rose)
                } else {
                    ButtonDefaults.buttonColors(containerColor = KeeperColors.Indigo)
                },
                modifier = Modifier.weight(1.2f),
            ) {
                Icon(
                    imageVector = if (scanState.scanning) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.BluetoothSearching,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(if (scanState.scanning) "停止扫描" else "开始扫描门锁")
            }
            OutlinedButton(
                onClick = onToggleLocksOnly,
                modifier = Modifier.weight(1f),
            ) {
                Text(if (locksOnlyFilter) "显示全部 BLE" else "仅看已识别门锁", maxLines = 1)
            }
        }
        if (scanState.devices.isNotEmpty() || gattResult != null) {
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = onSaveScanReport,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("生成并保存探测报告（自动同步服务端）")
            }
        }
    }

    // GATT Inspection Result Card
    if (gattResult != null) {
        GattInspectionCard(gattResult)
    }

    val filtered = if (locksOnlyFilter) {
        scanState.devices.filter { it.protocol != LockProtocol.UNKNOWN }
    } else {
        scanState.devices
    }

    if (filtered.isEmpty()) {
        SectionCard {
            Text(
                text = if (!bluetoothEnabled) {
                    "系统蓝牙未开启，请先在系统设置中打开蓝牙。"
                } else if (scanState.scanning) {
                    "正在等待周围门锁广播… 可靠近门锁或轻触门锁键盘唤醒低功耗广播。"
                } else {
                    "暂无发现设备。点击「开始扫描门锁」即可自动识别 TTLock (1910/0x0305)、ZFLK (AFF0) 与 QMLocker (FFF0/TP/TMC)。"
                },
                style = MaterialTheme.typography.bodySmall,
                color = KeeperColors.TextMuted,
            )
        }
    } else {
        filtered.forEach { dev ->
            DiscoveredLockCard(
                device = dev,
                inspecting = inspectingAddress == dev.address,
                onInspectGatt = { onInspectGatt(dev) },
            )
        }
    }
}

@Composable
private fun DiscoveredLockCard(
    device: DiscoveredLockDevice,
    inspecting: Boolean,
    onInspectGatt: () -> Unit,
) {
    val accent = protocolAccent(device.protocol)
    var expanded by remember(device.address) { mutableStateOf(device.protocol != LockProtocol.UNKNOWN) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(KeeperColors.Surface)
            .border(
                width = 1.dp,
                color = if (device.protocol != LockProtocol.UNKNOWN) accent.copy(alpha = 0.45f) else KeeperColors.Border,
                shape = RoundedCornerShape(16.dp),
            )
            .clickable { expanded = !expanded }
            .padding(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = if (device.protocol != LockProtocol.UNKNOWN) Icons.Rounded.Lock else Icons.Rounded.Bluetooth,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(20.dp),
                    )
                    Column {
                        Text(
                            text = device.name,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = KeeperColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${device.parsedMac ?: device.address} · ${device.packetCount} 包",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = KeeperColors.TextMuted,
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    StatusPill(device.protocol.displayName, accent)
                    Text(
                        text = "${device.rssi} dBm" + (device.batteryPct?.let { " · 电量 $it%" } ?: ""),
                        style = MaterialTheme.typography.labelSmall,
                        color = KeeperColors.TextSecondary,
                    )
                }
            }

            if (expanded) {
                HorizontalDivider(color = KeeperColors.Border)
                if (device.protocolVersionLabel != null) {
                    KeyValRow("协议版本", device.protocolVersionLabel)
                }
                if (device.parsedMac != null && !device.parsedMac.equals(device.address, ignoreCase = true)) {
                    KeyValRow("系统随机地址", device.address)
                    KeyValRow("广播解析 MAC", device.parsedMac)
                }
                val flags = buildList {
                    device.isSettingMode?.let { add("设置模式=$it") }
                    device.isOpenStatus?.let { add("开锁状态=$it") }
                    device.isTouchMode?.let { add("触摸唤醒=$it") }
                    device.isActivated?.let { add("已激活=$it") }
                }
                if (flags.isNotEmpty()) {
                    KeyValRow("广播状态位", flags.joinToString(" · "))
                }
                if (device.serviceUuids.isNotEmpty()) {
                    KeyValRow(
                        "Service UUID",
                        device.serviceUuids.joinToString(", ") { BleLockProtocolAnalyzer.normalizeShortUuid(it) },
                    )
                }
                device.manufacturerDataHex.forEach { (cid, hex) ->
                    KeyValRow("厂商数据 $cid", hex, mono = true)
                }
                device.notes.forEach { note ->
                    Text("• $note", style = MaterialTheme.typography.labelSmall, color = KeeperColors.TextSecondary)
                }
                if (device.connectable) {
                    OutlinedButton(
                        onClick = onInspectGatt,
                        enabled = !inspecting,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (inspecting) "正在只读探测 GATT 服务…" else "只读探测 GATT 拓扑（不写入锁）")
                    }
                }
            }
        }
    }
}

@Composable
private fun GattInspectionCard(res: GattInspectionResult) {
    val accent = if (res.error != null) KeeperColors.Rose else protocolAccent(res.detectedProtocol)
    SectionCard(borderColor = accent.copy(alpha = 0.5f)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("只读 GATT 探测结果", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            StatusPill(res.detectedProtocol.displayName, accent)
        }
        Spacer(Modifier.height(6.dp))
        KeyValRow("目标设备", "${res.deviceName} (${res.address})")
        KeyValRow("连接 / 服务发现耗时", "${res.connectRttMs} ms / ${res.discoveryRttMs} ms")
        res.batteryLevel?.let { KeyValRow("标准电池服务 (0x180F)", "$it%") }
        res.deviceInfo.forEach { (k, v) -> KeyValRow("DeviceInfo.$k", v) }
        res.error?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = KeeperColors.Rose)
        }
        if (res.complianceNotes.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            res.complianceNotes.forEach { note ->
                Text("• $note", style = MaterialTheme.typography.labelSmall, color = KeeperColors.Emerald)
            }
        }
        if (res.services.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            HorizontalDivider(color = KeeperColors.Border)
            Spacer(Modifier.height(6.dp))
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
                        text = "  └ $shortCh$role [${ch.properties.joinToString("/")}] $sample",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = KeeperColors.TextSecondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun CaptureAndDecodeTab(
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
    // 1. HCI Snoop Capture Analyzer
    SectionCard {
        Text("Android HCI Snoop 蓝牙抓包分析", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(
            text = "在「开发者选项」开启「启用蓝牙 HCI 信息收集日志」，使用微信小程序全房通开锁一次后，导入 btsnoop_hci.log / .cfa 或通过 Shizuku 拉取，即可自动重组并解码 ATT Write/Notify 通信流。",
            style = MaterialTheme.typography.labelSmall,
            color = KeeperColors.TextSecondary,
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = onPickBtsnoop,
                modifier = Modifier.weight(1.1f),
            ) {
                Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("导入 Snoop 日志")
            }
            OutlinedButton(
                onClick = onPullShizuku,
                enabled = shizukuReady,
                modifier = Modifier.weight(1f),
            ) {
                Text(if (shizukuReady) "Shizuku 诊断拉取" else "Shizuku 未授权")
            }
        }
        if (!shizukuDiagText.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(KeeperColors.Canvas)
                    .border(1.dp, KeeperColors.Border, RoundedCornerShape(10.dp))
                    .padding(10.dp),
            ) {
                Text(
                    text = shizukuDiagText,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = KeeperColors.TextSecondary,
                )
            }
        }
    }

    if (btsnoopResult != null) {
        SectionCard(borderColor = KeeperColors.Cyan.copy(alpha = 0.5f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("抓包解析结果 · ${btsnoopResult.sourceName}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                StatusPill("${btsnoopResult.reassembledFrames} 帧", KeeperColors.Cyan)
            }
            Spacer(Modifier.height(6.dp))
            KeyValRow("HCI / ACL / ATT", "${btsnoopResult.totalRecords} / ${btsnoopResult.aclPackets} / ${btsnoopResult.attEvents}")
            KeyValRow("识别协议", btsnoopResult.detectedProtocols.joinToString(" / ") { it.displayName }.ifBlank { "未命中已知门锁" })
            KeyValRow("校验统计 / 耗时", "通过 ${btsnoopResult.checksumPassCount} · 失败 ${btsnoopResult.checksumFailCount} · ${btsnoopResult.durationMs} ms")
            if (btsnoopResult.discoveredHandles.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                btsnoopResult.discoveredHandles.entries.take(8).forEach { (h, desc) ->
                    KeyValRow("Handle $h", desc, mono = true)
                }
            }
            btsnoopResult.warnings.forEach { w ->
                Text("• $w", style = MaterialTheme.typography.labelSmall, color = KeeperColors.Amber)
            }
            if (btsnoopResult.findings.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                btsnoopResult.findings.forEach { FindingRow(it) }
            }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { onSaveBtsnoopReport(btsnoopResult) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("保存抓包通信分析报告")
            }
            if (btsnoopResult.frames.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = KeeperColors.Border)
                Spacer(Modifier.height(8.dp))
                btsnoopResult.frames.take(15).forEach { frame ->
                    DecodedFrameCard(frame)
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }

    // 2. Credential (lockData) Analyzer
    SectionCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.Key, contentDescription = null, tint = KeeperColors.Amber, modifier = Modifier.size(18.dp))
                Text("凭证 lockData 解密分析", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }
            OutlinedButton(onClick = onLoadSample) {
                Text("载入样例", style = MaterialTheme.typography.labelSmall)
            }
        }
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = credentialInput,
            onValueChange = onCredentialInputChange,
            label = { Text("TTLock Base64 / QMLocker JSON / ZFLK Hex") },
            minLines = 2,
            maxLines = 4,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = onDecodeCredential,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("解析凭证并提取通信密钥")
        }
        if (decodedCredential != null) {
            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = KeeperColors.Border)
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(decodedCredential.summary, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                StatusPill(
                    if (decodedCredential.valid) decodedCredential.protocol.primaryServiceShort else "失败",
                    if (decodedCredential.valid) KeeperColors.Emerald else KeeperColors.Rose,
                )
            }
            decodedCredential.error?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = KeeperColors.Rose)
            }
            decodedCredential.fields.forEach { (k, v) ->
                KeyValRow(k, v, mono = true)
            }
            if (decodedCredential.capabilities.isNotEmpty()) {
                KeyValRow("硬件能力位", decodedCredential.capabilities.joinToString(" / "))
            }
            decodedCredential.findings.forEach { FindingRow(it) }
        }
    }

    // 3. Raw Hex Frame Dissector
    SectionCard {
        Text("原始 Hex 通信帧解码器", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = keyOverrideHex,
            onValueChange = onKeyOverrideChange,
            label = { Text("可选 16B AES/SM4 密钥（Hex 或逗号分隔）") },
            placeholder = { Text(if (effectiveAesKeyHex.isNotBlank()) effectiveAesKeyHex else "解析 lockData 后自动填入") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                FrameDirection.APP_TO_LOCK to "App -> 门锁",
                FrameDirection.LOCK_TO_APP to "门锁 -> App",
            ).forEach { (dir, lbl) ->
                FilterChip(
                    selected = frameDirection == dir,
                    onClick = { onFrameDirectionChange(dir) },
                    label = { Text(lbl, style = MaterialTheme.typography.labelSmall) },
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = rawHexInput,
            onValueChange = onRawHexInputChange,
            label = { Text("粘贴 BLE 帧 Hex（支持多行，每行一帧）") },
            minLines = 3,
            maxLines = 6,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(onClick = onDecodeFrames, modifier = Modifier.weight(1f)) {
                Text("解析报文")
            }
            OutlinedButton(
                onClick = onSaveManualReport,
                enabled = decodedFrames.isNotEmpty() || decodedCredential != null,
                modifier = Modifier.weight(1f),
            ) {
                Text("生成并保存报告")
            }
        }
        if (decodedFrames.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            decodedFrames.forEach { f ->
                DecodedFrameCard(f)
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun DecodedFrameCard(frame: DecodedLockFrame) {
    val accent = protocolAccent(frame.protocol)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(KeeperColors.Canvas)
            .border(1.dp, KeeperColors.Border, RoundedCornerShape(12.dp))
            .padding(12.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "#${frame.index} · ${frame.commandCode} ${frame.commandName}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = KeeperColors.TextPrimary,
                    modifier = Modifier.weight(1f),
                )
                StatusPill(
                    text = when (frame.checksumValid) {
                        true -> "CRC OK"
                        false -> "CRC FAIL"
                        null -> "${frame.byteLength}B"
                    },
                    color = when (frame.checksumValid) {
                        true -> KeeperColors.Emerald
                        false -> KeeperColors.Rose
                        null -> accent
                    },
                )
            }
            Text(
                text = "${frame.direction.label} · ${frame.protocol.displayName}" +
                    (frame.attHandle?.let { " · Handle $it" } ?: ""),
                style = MaterialTheme.typography.labelSmall,
                color = KeeperColors.TextMuted,
            )
            frame.statusText?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = KeeperColors.Emerald, fontWeight = FontWeight.Medium)
            }
            frame.checksumDetail?.let { KeyValRow("校验", it) }
            frame.fields.forEach { (k, v) -> KeyValRow(k, v, mono = true) }
            frame.decryptedHex?.let { KeyValRow("明文 Hex", it, mono = true) }
            KeyValRow("原始 Hex", frame.rawHex, mono = true)
            frame.notes.forEach { n ->
                Text("• $n", style = MaterialTheme.typography.labelSmall, color = KeeperColors.Amber)
            }
        }
    }
}

@Composable
private fun ProtocolBaselineTab() {
    SectionCard(borderColor = KeeperColors.Indigo.copy(alpha = 0.45f)) {
        Text("ble_lock 逆向基线与源码复核结论", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text(
            text = "微信小程序「全房通」(wx281ff3fbceae8924) 按 brandNo 分发至多套独立 BLE 协议实现；所有开锁凭证均由服务端 /api/wechat/smart/lock/unlock 下发，客户端不具备离线无凭证生成密钥能力。",
            style = MaterialTheme.typography.bodySmall,
            color = KeeperColors.TextSecondary,
        )
    }

    SectionCard {
        Text("1. brandNo 路由与 UUID 矩阵", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        KeyValRow("KJX 10004 / YD 10001", "TTLock (ttPlugin) · Service 1910 / Write FFF2 / Notify FFF4")
        KeyValRow("智房锁 10006", "ZFLK 自研 · Service AFF0 / Write AFF1 / Notify AFF2")
        KeyValRow("启明锁 Legacy", "QMLocker SM4 · Service FFF0 / Write FFF2 / Notify 任意")
        KeyValRow("第三方插件 10016 / 10039", "hxjPlugin / xzPlugin · 插件内部处理 BLE")
    }

    SectionCard(borderColor = KeeperColors.Amber.copy(alpha = 0.45f)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Rounded.Verified, contentDescription = null, tint = KeeperColors.Amber, modifier = Modifier.size(18.dp))
            Text("2. 源码交叉复核补充与订正", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(6.dp))
        FindingRow(
            SecurityFinding(
                severity = FindingSeverity.WARN,
                title = "TTLock 0x47 开锁 unlockKey 订正",
                detail = "实测 tt__bluetooth_lock.js 与 tt__dataTransform_lock.js：开锁前先发 CHECK_ADMIN (0x41) 或 CHECK_USERTIME (0x55) 取回门锁 4B 随机数 random，随后 0x47 发送 unlockKey = decryptCrc(lockKey) + random（而非 + serverTime）；serverTime 仅在 EKEY_EXPIRED 时用于 0x43 校时。",
            ),
        )
        Spacer(Modifier.height(6.dp))
        FindingRow(
            SecurityFinding(
                severity = FindingSeverity.WARN,
                title = "QMLocker SM4 填充方式订正",
                detail = "复核 hw__sm4.js 第 77-85 行：sm4_enc 使用固定全 0 字节填充 (Zero-Padding，且长度整除 16 时补满 16 字节 0x00)，并非 PKCS#7。",
            ),
        )
        Spacer(Modifier.height(6.dp))
        FindingRow(
            SecurityFinding(
                severity = FindingSeverity.INFO,
                title = "TTLock 17B 广播格式与 QMLocker 激活标记",
                detail = "TTLock V3 厂商广播 (CompanyID 0x0305, 17B): [05, 03, scene, flags(open/setting/touch), battery%, ..., 6B倒序MAC]；QMLocker 广播含 514D01000000 标记已激活。",
            ),
        )
    }

    SectionCard {
        Text("3. 三套协议帧结构速查", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        KeyValRow("TTLock 帧", "7F 5A | ver(3B) | grp(2B) | org(2B) | cmd | AA | len | AES-128-CBC(userData) | CRC8 | 13 10", mono = true)
        KeyValRow("ZFLK 通知帧", "[3B头] | type | id(0x0B) | attrNum | [len|key|val]... | CRC16 (attr[02]==00成功)", mono = true)
        KeyValRow("QMLocker 帧", "EF 01 EE 02 01 00 01 <type> | encLen(2B) | plainLen(2B) | SM4-ECB-ZeroPad | CRC16-KERMIT", mono = true)
    }
}

@Composable
private fun ReportsHistoryTab(
    reports: List<BleLockReport>,
    expandedReportId: String?,
    onToggleExpand: (String) -> Unit,
    onCopy: (BleLockReport) -> Unit,
    onShare: (BleLockReport) -> Unit,
    onDelete: (BleLockReport) -> Unit,
) {
    if (reports.isEmpty()) {
        SectionCard {
            Text(
                text = "尚未生成门锁通信分析报告。请在「扫描探测」或「抓包解析」页面采集并点击「生成并保存报告」，报告会持久化至本地并随守护服务自动同步至 Mek-Everyday-Keeper 服务端。",
                style = MaterialTheme.typography.bodySmall,
                color = KeeperColors.TextMuted,
            )
        }
        return
    }

    val fmt = remember { SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()) }

    reports.forEach { report ->
        val expanded = expandedReportId == report.id
        SectionCard(
            borderColor = if (expanded) KeeperColors.Indigo.copy(alpha = 0.5f) else KeeperColors.Border,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggleExpand(report.id) },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(report.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = "${fmt.format(Date(report.createdAtMs))} · ${report.summary}",
                        style = MaterialTheme.typography.labelSmall,
                        color = KeeperColors.TextMuted,
                    )
                }
                StatusPill(
                    text = if (report.synced) "已同步" else "待同步",
                    color = if (report.synced) KeeperColors.Emerald else KeeperColors.Amber,
                )
            }

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(onClick = { onToggleExpand(report.id) }, modifier = Modifier.weight(1f)) {
                    Text(if (expanded) "收起全文" else "查看报告", style = MaterialTheme.typography.labelSmall)
                }
                IconButton(onClick = { onCopy(report) }) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = "复制 Markdown", tint = KeeperColors.TextSecondary, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = { onShare(report) }) {
                    Icon(Icons.Rounded.Share, contentDescription = "分享报告", tint = KeeperColors.Indigo, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = { onDelete(report) }) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除", tint = KeeperColors.Rose, modifier = Modifier.size(18.dp))
                }
            }

            if (expanded) {
                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = KeeperColors.Border)
                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(KeeperColors.Canvas)
                        .border(1.dp, KeeperColors.Border, RoundedCornerShape(10.dp))
                        .padding(10.dp),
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

@Composable
private fun SectionCard(
    borderColor: Color = KeeperColors.Border,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(KeeperColors.Surface)
            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            .padding(14.dp),
    ) {
        Column { content() }
    }
}

@Composable
private fun BannerCard(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(accent.copy(alpha = 0.12f))
            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            .padding(12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = KeeperColors.TextPrimary)
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = KeeperColors.TextSecondary)
            }
            if (actionLabel != null && onAction != null) {
                OutlinedButton(onClick = onAction) {
                    Text(actionLabel, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun FindingRow(finding: SecurityFinding) {
    val (color, icon) = when (finding.severity) {
        FindingSeverity.HIGH -> KeeperColors.Rose to Icons.Rounded.ErrorOutline
        FindingSeverity.WARN -> KeeperColors.Amber to Icons.Rounded.WarningAmber
        FindingSeverity.INFO -> KeeperColors.Cyan to Icons.Rounded.CheckCircle
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(color.copy(alpha = 0.08f))
            .border(1.dp, color.copy(alpha = 0.3f), RoundedCornerShape(10.dp))
            .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(16.dp).padding(top = 1.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "[${finding.severity.label}] ${finding.title}",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = color,
            )
            Text(finding.detail, style = MaterialTheme.typography.labelSmall, color = KeeperColors.TextSecondary)
        }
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

@Composable
private fun StatusPill(text: String, color: Color) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(color.copy(alpha = 0.16f))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(color),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

private fun protocolAccent(protocol: LockProtocol): Color = when (protocol) {
    LockProtocol.TTLOCK -> KeeperColors.Indigo
    LockProtocol.ZFLK -> KeeperColors.Emerald
    LockProtocol.QMLOCKER -> KeeperColors.Amber
    LockProtocol.UNKNOWN -> KeeperColors.TextMuted
}
