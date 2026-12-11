package com.mekcraft.everydaykeeper.core.blelock

import com.mekcraft.everydaykeeper.core.ulid.Ulid
import com.mekcraft.everydaykeeper.data.local.KeeperDao
import com.mekcraft.everydaykeeper.data.local.LocalSnapshotEntity
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Generates structured Markdown + JSON BLE door-lock communication analysis reports
 * and persists them to Room (`local_entities`, `kind = "ble_lock_report"`) so
 * [com.mekcraft.everydaykeeper.worker.SyncWorker] automatically syncs them to Keeper Server.
 */
object BleLockReportGenerator {

    const val ENTITY_KIND = "ble_lock_report"
    const val REPORT_DIR_NAME = "ble_lock_reports"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun buildReport(
        deviceId: String,
        sourceType: String,
        title: String? = null,
        devices: List<DiscoveredLockDevice> = emptyList(),
        gattInspection: GattInspectionResult? = null,
        btsnoop: BtsnoopAnalysisResult? = null,
        manualFrames: List<DecodedLockFrame> = emptyList(),
        credential: DecodedCredential? = null,
        environmentNotes: List<String> = emptyList(),
        nowMs: Long = System.currentTimeMillis(),
    ): BleLockReport {
        val allFrames = buildList {
            if (btsnoop != null) addAll(btsnoop.frames)
            addAll(manualFrames)
        }
        val protocols = buildSet {
            devices.filter { it.protocol != LockProtocol.UNKNOWN }.forEach { add(it.protocol) }
            gattInspection?.detectedProtocol?.takeIf { it != LockProtocol.UNKNOWN }?.let { add(it) }
            btsnoop?.detectedProtocols?.forEach { add(it) }
            allFrames.filter { it.protocol != LockProtocol.UNKNOWN }.forEach { add(it.protocol) }
            credential?.protocol?.takeIf { it != LockProtocol.UNKNOWN }?.let { add(it) }
        }.map { it.displayName }

        val findings = BleLockProtocolAnalyzer.auditSecurity(devices, allFrames, credential)
        val timeLabel = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(nowMs))
        val resolvedTitle = title?.takeIf { it.isNotBlank() } ?: when (sourceType) {
            "live_scan" -> "蓝牙门锁广播探测报告 ($timeLabel)"
            "gatt_probe" -> "GATT 拓扑探测报告 · ${gattInspection?.deviceName ?: "未知门锁"}"
            "btsnoop" -> "HCI Snoop 抓包通信报告 · ${btsnoop?.sourceName ?: "btsnoop"}"
            "manual_decode" -> "门锁报文与凭证解析报告 ($timeLabel)"
            else -> "门锁蓝牙通信分析报告 ($timeLabel)"
        }

        val md = buildString {
            appendLine("# $resolvedTitle")
            appendLine()
            appendLine("- **生成时间**：$timeLabel")
            appendLine("- **采集设备**：`$deviceId`")
            appendLine("- **分析来源**：`$sourceType`")
            appendLine("- **识别协议**：${if (protocols.isEmpty()) "未命中已知门锁协议" else protocols.joinToString(" / ")}")
            appendLine("- **统计摘要**：设备 ${devices.size} 台 · 通信帧 ${allFrames.size} 条 · 审计提示 ${findings.size} 项")
            appendLine()

            if (environmentNotes.isNotEmpty()) {
                appendLine("## 1. 采集环境与蓝牙诊断")
                environmentNotes.forEach { appendLine("- $it") }
                appendLine()
            }

            if (devices.isNotEmpty()) {
                appendLine("## 2. 扫描发现的蓝牙门锁 / 设备")
                appendLine()
                appendLine("| 设备名 | 协议归类 | 地址 / 广播 MAC | RSSI | 电量 | 状态标志 |")
                appendLine("|---|---|---|---|---|---|")
                for (d in devices) {
                    val macCol = if (d.parsedMac != null && !d.parsedMac.equals(d.address, ignoreCase = true)) {
                        "${d.address} (广播 `${d.parsedMac}`)"
                    } else {
                        d.parsedMac ?: d.address
                    }
                    val batCol = d.batteryPct?.let { "$it%" } ?: "-"
                    val flags = buildList {
                        if (d.isSettingMode == true) add("设置模式")
                        if (d.isOpenStatus == true) add("开锁态")
                        if (d.isTouchMode == true) add("触摸唤醒")
                        if (d.isActivated == true) add("QM已激活")
                        if (d.isGateway) add(d.gatewayModel ?: "网关")
                    }.joinToString(" / ").ifBlank { d.protocolVersionLabel ?: "-" }
                    appendLine("| ${d.name} | ${d.protocol.displayName} | $macCol | ${d.rssi} dBm | $batCol | $flags |")
                }
                appendLine()
                devices.filter { it.notes.isNotEmpty() || it.manufacturerDataHex.isNotEmpty() }.forEach { d ->
                    appendLine("### 设备明细：`${d.name}` (`${d.address}`)")
                    if (d.serviceUuids.isNotEmpty()) {
                        appendLine("- **广播 Service UUID**：`${d.serviceUuids.joinToString(", ") { BleLockProtocolAnalyzer.normalizeShortUuid(it) }}`")
                    }
                    d.manufacturerDataHex.forEach { (cid, hex) ->
                        appendLine("- **厂商广播 ($cid)**：`$hex`")
                    }
                    d.notes.forEach { appendLine("- $it") }
                    appendLine()
                }
            }

            if (gattInspection != null) {
                appendLine("## 3. 只读 GATT 服务与特征值探测")
                appendLine()
                appendLine("- **目标设备**：`${gattInspection.deviceName}` (`${gattInspection.address}`)")
                appendLine("- **协议判定**：${gattInspection.detectedProtocol.displayName}")
                appendLine("- **连接耗时**：${gattInspection.connectRttMs} ms · **服务发现耗时**：${gattInspection.discoveryRttMs} ms")
                gattInspection.batteryLevel?.let { appendLine("- **GATT 电量 (0x180F)**：$it%") }
                if (gattInspection.deviceInfo.isNotEmpty()) {
                    appendLine("- **Device Info (0x180A)**：" + gattInspection.deviceInfo.entries.joinToString(" · ") { "${it.key}=${it.value}" })
                }
                gattInspection.error?.let { appendLine("- **探测异常**：$it") }
                appendLine()
                gattInspection.services.forEach { svc ->
                    val shortSvc = BleLockProtocolAnalyzer.normalizeShortUuid(svc.uuid)
                    val hint = svc.protocolHint?.let { " — $it" }.orEmpty()
                    appendLine("- Service `$shortSvc`$hint")
                    svc.characteristics.forEach { ch ->
                        val shortCh = BleLockProtocolAnalyzer.normalizeShortUuid(ch.uuid)
                        val role = ch.roleHint?.let { " ($it)" }.orEmpty()
                        appendLine("  - Char `$shortCh`$role · [${ch.properties.joinToString("/")}]")
                    }
                }
                if (gattInspection.complianceNotes.isNotEmpty()) {
                    appendLine()
                    gattInspection.complianceNotes.forEach { appendLine("- 协议核对：$it") }
                }
                appendLine()
            }

            if (credential != null) {
                appendLine("## 4. 服务端下发凭证 (`lockData`) 解析")
                appendLine()
                appendLine("- **识别协议**：${credential.protocol.displayName}")
                appendLine("- **解析状态**：${if (credential.valid) "成功" else "失败"} · ${credential.summary}")
                credential.fields.forEach { (k, v) ->
                    appendLine("- **$k**：`$v`")
                }
                if (credential.capabilities.isNotEmpty()) {
                    appendLine("- **硬件能力位 (featureValue)**：${credential.capabilities.joinToString("、")}")
                }
                credential.error?.let { appendLine("- **错误**：$it") }
                appendLine()
            }

            if (btsnoop != null) {
                appendLine("## 5. HCI Snoop 抓包会话总览")
                appendLine()
                appendLine("- **日志来源**：`${btsnoop.sourceName}`")
                appendLine("- **记录统计**：总 HCI 记录 ${btsnoop.totalRecords} · ACL 包 ${btsnoop.aclPackets} · ATT 交互 ${btsnoop.attEvents} · 重组协议帧 ${btsnoop.reassembledFrames}")
                appendLine("- **校验结果**：通过 ${btsnoop.checksumPassCount} · 失败 ${btsnoop.checksumFailCount} · 交互跨度 ${btsnoop.durationMs} ms")
                if (btsnoop.discoveredHandles.isNotEmpty()) {
                    appendLine("- **ATT Handle 映射**：")
                    btsnoop.discoveredHandles.forEach { (h, desc) ->
                        appendLine("  - `$h` -> $desc")
                    }
                }
                btsnoop.warnings.forEach { appendLine("- 提示：$it") }
                appendLine()
            }

            if (allFrames.isNotEmpty()) {
                appendLine("## 6. 蓝牙通信帧解析明细")
                appendLine()
                appendLine("| # | 方向 | 协议 | 命令 | 校验 | 长度 | 状态 / 关键字段 |")
                appendLine("|---|---|---|---|---|---|---|")
                for (f in allFrames) {
                    val crcLabel = when (f.checksumValid) {
                        true -> "PASS"
                        false -> "FAIL"
                        null -> "-"
                    }
                    val detail = f.statusText
                        ?: f.fields.entries.take(2).joinToString("; ") { "${it.key}=${it.value}" }.ifBlank { "-" }
                    appendLine("| ${f.index} | ${f.direction.label} | ${f.protocol.primaryServiceShort} | `${f.commandCode}` ${f.commandName} | $crcLabel | ${f.byteLength}B | $detail |")
                }
                appendLine()
                allFrames.take(30).forEach { f ->
                    appendLine("### 帧 #${f.index} · `${f.commandCode}` ${f.commandName}")
                    appendLine("- **方向**：${f.direction.label} · **协议**：${f.protocol.displayName}")
                    f.attHandle?.let { appendLine("- **ATT Handle**：`$it` (${f.attUuid ?: "未知UUID"})") }
                    f.checksumDetail?.let { appendLine("- **校验**：$it") }
                    appendLine("- **原始 Hex**：`${f.rawHex}`")
                    f.decryptedHex?.let { appendLine("- **解密明文 Hex**：`$it`") }
                    f.fields.forEach { (k, v) -> appendLine("- **$k**：`$v`") }
                    f.notes.forEach { appendLine("- 备注：$it") }
                    appendLine()
                }
            }

            appendLine("## 7. 安全与互操作性审计结论")
            appendLine()
            if (findings.isEmpty()) {
                appendLine("- 本次采集未触发额外高危告警；请结合 `ble_lock` 逆向基线持续关注凭证时效与广播暴露面。")
            } else {
                findings.forEach { f ->
                    appendLine("- **[${f.severity.label}] ${f.title}**：${f.detail}")
                }
            }
            appendLine()
            appendLine("> 依据 `ble_lock` 全房通小程序逆向基线生成，仅用于本人有权使用的门锁互操作性与通信诊断。")
        }

        val summary = buildString {
            if (protocols.isNotEmpty()) append(protocols.joinToString("/")).append(" · ")
            append("设备 ${devices.size} · 帧 ${allFrames.size} · 审计 ${findings.size}")
        }

        return BleLockReport(
            id = Ulid.generate(nowMs),
            title = resolvedTitle,
            createdAtMs = nowMs,
            deviceId = deviceId,
            sourceType = sourceType,
            protocols = protocols,
            deviceCount = devices.size,
            frameCount = allFrames.size,
            findingCount = findings.size,
            summary = summary,
            markdown = md,
            synced = false,
        )
    }

    suspend fun saveReport(
        dao: KeeperDao,
        reportDir: File,
        report: BleLockReport,
    ): File {
        reportDir.mkdirs()
        val mdFile = File(reportDir, "${report.id}.md")
        mdFile.writeText(report.markdown, Charsets.UTF_8)

        val encodedJson = json.encodeToString(report)
        val hash = sha256Hex(encodedJson.toByteArray(Charsets.UTF_8))
        val entity = LocalSnapshotEntity(
            id = report.id,
            kind = ENTITY_KIND,
            deviceId = report.deviceId,
            externalKey = "ble_lock_report:${report.id}",
            dataHash = hash,
            dataJson = encodedJson,
            updatedAt = report.createdAtMs,
            synced = false,
        )
        dao.upsertEntities(listOf(entity))
        return mdFile
    }

    suspend fun loadSavedReports(dao: KeeperDao): List<BleLockReport> {
        return dao.getEntitiesByKind(ENTITY_KIND)
            .mapNotNull { ent ->
                runCatching {
                    json.decodeFromString<BleLockReport>(ent.dataJson).copy(synced = ent.synced)
                }.getOrNull()
            }
            .sortedByDescending { it.createdAtMs }
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }
}
